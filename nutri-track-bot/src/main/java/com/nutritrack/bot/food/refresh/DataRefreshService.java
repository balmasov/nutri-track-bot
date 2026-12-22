package com.nutritrack.bot.food.refresh;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.appapi.packs.PackName;
import com.nutritrack.bot.appapi.packs.PackService;
import com.nutritrack.bot.food.fdc.FdcArchive;
import com.nutritrack.bot.food.fdc.FdcDataset;
import com.nutritrack.bot.food.fdc.FdcImportProperties;
import com.nutritrack.bot.food.fdc.FdcImportReport;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.fdc.FdcReleaseName;
import com.nutritrack.bot.food.fdc.FdcSourceResolver;
import com.nutritrack.bot.food.off.OffDumpImporter;
import com.nutritrack.bot.food.off.OffProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * One refresh of the reference data and the offline packs (weekly job, or {@code --refresh-data}):
 * <ol>
 *     <li><b>FDC.</b> The latest release of each dataset is read from the FDC download page; for a dataset
 *     the page does not give (or when the page cannot be read) the configured FDC_IMPORT_SOURCES are used.
 *     A source whose file is the one loaded last time (name, ETag, size) is skipped. Changed files are
 *     all downloaded and checked first, then imported with {@link FdcImporter} one source at a time
 *     (upsert by {@code source + source_ref}; foods that left a release are deactivated, never deleted).</li>
 *     <li><b>Open Food Facts.</b> The dump, with {@link OffDumpImporter}, unless its file is unchanged.</li>
 *     <li><b>Packs</b> are rebuilt for the data that changed ({@link PackService}).</li>
 * </ol>
 * The run and what it did per dataset are recorded in {@code data_refresh_run} / {@code data_refresh_dataset}.
 * <p>
 * <b>Failures.</b> An FDC dataset is merged in one transaction and post-processed right after, so it is
 * either completely loaded or not at all; the first failure stops the run, later steps are not started and
 * no pack is published (the published packs and their manifest stay as they are). Open Food Facts rows
 * are complete products each; a dump import that breaks off keeps the rows of the previous dump.
 * Only one refresh runs at a time (advisory lock), across all instances and the importer container.
 */
@Service
public class DataRefreshService {

    private static final Logger logger = LoggerFactory.getLogger(DataRefreshService.class);

    /** Advisory lock key ("NutriRef"): one refresh at a time. */
    static final long REFRESH_LOCK = 0x4e75747269526566L;

    public enum Trigger {
        SCHEDULE, MANUAL;

        public String dbValue() {
            return name().toLowerCase();
        }
    }

    /**
     * @param status {@code success} (something was imported or published), {@code unchanged} or {@code failed}
     * @param error  null unless failed
     */
    public record Report(long runId, String status, List<DatasetResult> datasets, List<PackService.Published> packs,
                         String error) {

        public boolean failed() {
            return "failed".equals(status);
        }
    }

    /** A source to look at, and the datasets it holds as far as its name or content tells (may be empty). */
    private record Candidate(String location, Set<FdcDataset> datasets) {
    }

    /**
     * A source whose file differs from what is loaded, as far as the probe can tell.
     *
     * @param loaded what is loaded for its datasets (dataset → file), empty when nothing is
     */
    private record Changed(Candidate candidate, SourceState state, boolean replacedUnderSameName,
                           Map<String, SourceState> loaded) {
    }

    /** Downloads of one FDC source before the run gives up on it (see {@link #downloadVerified}). */
    static final int DOWNLOAD_ATTEMPTS = 4;

    private final DataSource dataSource;
    private final DataRefreshRepository repository;
    private final DataRefreshProperties properties;
    private final FdcImportProperties fdcProperties;
    private final FdcImporter fdcImporter;
    private final OffDumpImporter offImporter;
    private final OffProperties offProperties;
    private final PackService packs;
    private final SourceProbe fdcProbe;
    private final SourceProbe offProbe;
    private final ObjectMapper json = new ObjectMapper();

    public DataRefreshService(JdbcTemplate jdbc, DataRefreshRepository repository, DataRefreshProperties properties,
                              FdcImportProperties fdcProperties, FdcImporter fdcImporter, OffDumpImporter offImporter,
                              OffProperties offProperties, PackService packs) {
        this.dataSource = jdbc.getDataSource();
        this.repository = repository;
        this.properties = properties;
        this.fdcProperties = fdcProperties;
        this.fdcImporter = fdcImporter;
        this.offImporter = offImporter;
        this.offProperties = offProperties;
        this.packs = packs;
        this.fdcProbe = new SourceProbe(FdcSourceResolver.USER_AGENT, properties.httpTimeout());
        this.offProbe = new SourceProbe(offProperties.userAgent(), properties.httpTimeout());
    }

    /**
     * Runs a refresh.
     *
     * @return the outcome (also when it failed: nothing is thrown for a failed run), or empty when another
     * refresh is running and this one was skipped
     */
    public Optional<Report> run(Trigger trigger) {
        try (Connection lock = dataSource.getConnection()) {
            if (!advisory(lock, "pg_try_advisory_lock")) {
                logger.warn("Another data refresh is running; this {} run is skipped", trigger.dbValue());
                return Optional.empty();
            }
            try {
                return Optional.of(refresh(trigger));
            } finally {
                try {
                    advisory(lock, "pg_advisory_unlock");
                } catch (SQLException e) {
                    // The run is over and recorded; a lost session has given the lock back by itself.
                    logger.warn("The data refresh lock could not be released explicitly: {}", e.getMessage());
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The data refresh lock could not be taken", e);
        }
    }

    private Report refresh(Trigger trigger) {
        long started = System.nanoTime();
        long runId = repository.start(trigger);
        logger.info("Data refresh #{} ({}) started", runId, trigger.dbValue());
        List<DatasetResult> datasets = new ArrayList<>();
        List<PackService.Published> published = List.of();
        String error = null;
        try {
            boolean fdcImported = refreshFdc(runId, datasets);
            boolean offImported = refreshOff(runId, datasets);
            Set<PackName> imported = EnumSet.noneOf(PackName.class);
            if (fdcImported) {
                // Post-processing after any FDC import touches generic and branded foods alike.
                imported.add(PackName.GENERIC);
                imported.add(PackName.BRANDED);
            }
            if (offImported) {
                imported.add(PackName.OFF_US);
            }
            published = packs.rebuild(imported, sourceReleases());
        } catch (RuntimeException e) {
            error = describe(e);
            logger.error("Data refresh #{} failed", runId, e);
        }
        boolean anyImported = datasets.stream().anyMatch(result -> result.outcome() == DatasetResult.Outcome.IMPORTED);
        String status = error != null ? "failed" : anyImported || !published.isEmpty() ? "success" : "unchanged";
        repository.finish(runId, status, toJson(published), error);

        String packSummary = published.isEmpty() ? "no pack published" : "packs published: " + published.stream()
                .map(pack -> pack.name() + " " + pack.version() + " (" + pack.size() + " bytes)")
                .collect(Collectors.joining(", "));
        logger.info("Data refresh #{} ({}) {} in {} s: {}; {}{}", runId, trigger.dbValue(), status,
                (System.nanoTime() - started) / 1_000_000_000,
                datasets.isEmpty() ? "no dataset looked at"
                        : datasets.stream().map(DatasetResult::summary).collect(Collectors.joining("; ")),
                packSummary, error == null ? "" : "; error: " + error);
        String line = statusLine(runId, trigger, status, (System.nanoTime() - started) / 1_000_000_000, datasets,
                published, databaseBytes(), error);
        if (error == null) {
            logger.info(line);
        } else {
            logger.error(line);
        }
        return new Report(runId, status, List.copyOf(datasets), published, error);
    }

    /**
     * The one line an operator (or {@code deploy/check.sh}) looks for after a run: how it ended, how long it took and
     * the sizes. {@code key=value} pairs in a fixed order; {@code downloaded_bytes} counts the files imported now.
     */
    static String statusLine(long runId, Trigger trigger, String status, long seconds, List<DatasetResult> datasets,
                             List<PackService.Published> packs, Long databaseBytes, String error) {
        List<DatasetResult> imported = datasets.stream()
                .filter(result -> result.outcome() == DatasetResult.Outcome.IMPORTED).toList();
        // Several datasets can come from one file.
        long downloaded = imported.stream().map(DatasetResult::source)
                .filter(source -> source.size() != null)
                .collect(Collectors.toMap(SourceState::location, SourceState::size, Long::max)).values().stream()
                .mapToLong(Long::longValue).sum();
        return "data-refresh status=" + status + " run=" + runId + " trigger=" + trigger.dbValue()
                + " duration_s=" + seconds
                + " imported=" + (imported.isEmpty() ? "-"
                        : imported.stream().map(DatasetResult::dataset).collect(Collectors.joining(",")))
                + " downloaded_bytes=" + downloaded
                + " packs=" + (packs.isEmpty() ? "-" : packs.stream()
                        .map(pack -> pack.name() + ":" + pack.version() + ":" + pack.size()).collect(Collectors.joining(",")))
                + " database_bytes=" + (databaseBytes == null ? "?" : databaseBytes)
                + (error == null ? "" : " error=\"" + error.replace('"', '\'').replaceAll("\\s+", " ") + "\"");
    }

    /** Only for the log line: a failed run may have lost the database, and that must not hide its error. */
    private Long databaseBytes() {
        try {
            return repository.databaseBytes();
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- FDC ----------------------------------------------------------------------------------------

    /** @return true when at least one dataset was imported */
    private boolean refreshFdc(long runId, List<DatasetResult> results) {
        List<Changed> changed = new ArrayList<>();
        for (Candidate candidate : fdcCandidates()) {
            SourceState state;
            try {
                state = fdcProbe.probe(candidate.location());
            } catch (IOException e) {
                SourceState unknown = new SourceState(candidate.location(), SourceState.fileNameOf(candidate.location()),
                        null, null, null);
                throw fail(runId, results, candidate, unknown, "FDC source " + candidate.location() + " is not available", e);
            }
            Map<String, SourceState> loaded = loaded(candidate);
            boolean differs = loaded.isEmpty() || loaded.values().stream().anyMatch(state::differsFrom);
            String older = differs ? olderThanLoaded(state, loaded) : null;
            // A download would be compared the same way and thrown away: Branded is 450 MB.
            String same = differs && older == null ? sameAsLoaded(state, loaded) : null;
            if (!differs || older != null || same != null) {
                for (Map.Entry<String, SourceState> entry : loaded.entrySet()) {
                    // Keep the record of the loaded file; for an unchanged file refresh what the source says about it.
                    SourceState known = differs ? newerRecord(state, entry.getValue()) : state;
                    record(runId, results, DatasetResult.unchanged(entry.getKey(), known, older == null ? same : older));
                }
                continue;
            }
            boolean sameName = loaded.values().stream().anyMatch(last -> state.fileName().equals(last.fileName()));
            changed.add(new Changed(candidate, state, sameName, loaded));
        }
        if (changed.isEmpty()) {
            return false;
        }

        // Everything that changed is downloaded and checked before the first import starts.
        FdcSourceResolver resolver = new FdcSourceResolver(Path.of(fdcProperties.cacheDir()));
        Map<Changed, Path> archives = new LinkedHashMap<>();
        for (Changed probed : changed) {
            Changed source = probed;
            try {
                FdcSourceResolver.Download download = downloadVerified(resolver, probed);
                // From here on the source is what was downloaded, not what the HEAD request said.
                source = new Changed(probed.candidate(), served(probed.state(), download), probed.replacedUnderSameName(),
                        probed.loaded());
                if (download.downloaded() && probed.state().size() != null && probed.state().size() != download.size()) {
                    logger.warn("{} was announced with {} bytes but {} bytes were downloaded; the download was verified",
                            probed.state().fileName(), probed.state().size(), download.size());
                }
                String same = sameAsLoaded(source.state(), source.loaded());
                if (same != null) {
                    for (Map.Entry<String, SourceState> entry : source.loaded().entrySet()) {
                        record(runId, results, DatasetResult.unchanged(entry.getKey(),
                                newerRecord(source.state(), entry.getValue()), same));
                    }
                    continue;
                }
                archives.put(source, download.file());
            } catch (IOException | RuntimeException e) {
                throw fail(runId, results, source.candidate(), source.state(),
                        "FDC source " + source.candidate().location() + " cannot be used", e);
            }
        }
        if (archives.isEmpty()) {
            return false;
        }

        // One source at a time: each import ends with post-processing, so what is loaded is complete.
        for (Map.Entry<Changed, Path> entry : archives.entrySet()) {
            Changed source = entry.getKey();
            try {
                Map<String, Long> before = repository.foodCounts();
                List<FdcImportReport> reports = fdcImporter.importAll(List.of(entry.getValue()));
                Map<String, Long> after = repository.foodCounts();
                for (FdcImportReport report : reports) {
                    String dataset = report.dataset().source().dbValue();
                    int added = (int) Math.max(0, after.getOrDefault(dataset, 0L) - before.getOrDefault(dataset, 0L));
                    record(runId, results, new DatasetResult(dataset, source.state(), DatasetResult.Outcome.IMPORTED,
                            added, Math.max(0, report.upserted() - added), report.deactivated(), null));
                }
                resolver.deleteOlderReleases(entry.getValue());
            } catch (RuntimeException e) {
                throw fail(runId, results, source.candidate(), source.state(),
                        "FDC import of " + source.state().fileName() + " failed", e);
            }
        }
        return true;
    }

    /**
     * The sources to look at, in import order: the latest release of each dataset from the download page,
     * and the configured sources for datasets the page did not give.
     */
    private List<Candidate> fdcCandidates() {
        Map<FdcDataset, FdcReleaseDiscovery.Release> discovered = new EnumMap<>(FdcDataset.class);
        if (properties.fdcDiscoveryEnabled()) {
            try {
                discovered.putAll(new FdcReleaseDiscovery(properties.fdcDiscoveryUrl(), properties.httpTimeout()).discover());
                if (discovered.size() < FdcDataset.values().length) {
                    logger.warn("The FDC download page lists releases only for {}; FDC_IMPORT_SOURCES are used for the rest",
                            discovered.keySet());
                }
            } catch (IOException | RuntimeException e) {
                logger.warn("FDC release discovery failed ({}); FDC_IMPORT_SOURCES are used", e.toString());
            }
        }
        List<Candidate> candidates = new ArrayList<>();
        Set<FdcDataset> covered = EnumSet.noneOf(FdcDataset.class);
        for (FdcReleaseDiscovery.Release release : discovered.values()) {
            candidates.add(new Candidate(release.url(), EnumSet.of(release.dataset())));
            covered.add(release.dataset());
        }
        for (String source : fdcProperties.sources()) {
            Set<FdcDataset> datasets = datasetsOf(source);
            boolean needed = datasets.isEmpty() ? discovered.isEmpty() : Collections.disjoint(covered, datasets);
            if (needed) {
                candidates.add(new Candidate(source, datasets));
                covered.addAll(datasets);
            }
        }
        candidates.sort(Comparator.comparingInt(candidate -> candidate.datasets().stream()
                .mapToInt(Enum::ordinal).min().orElse(Integer.MAX_VALUE)));
        return candidates;
    }

    /** The datasets of a source, from its file name or (local files) its content; empty when it cannot be told yet. */
    private static Set<FdcDataset> datasetsOf(String location) {
        Optional<FdcReleaseName> name = FdcReleaseName.parse(SourceState.fileNameOf(location));
        if (name.isPresent()) {
            return EnumSet.of(name.get().dataset());
        }
        if (!FdcSourceResolver.isUrl(location) && Files.exists(Path.of(location))) {
            try (FdcArchive archive = FdcArchive.open(Path.of(location))) {
                return datasetsIn(archive);
            } catch (IOException e) {
                return EnumSet.noneOf(FdcDataset.class);
            }
        }
        return EnumSet.noneOf(FdcDataset.class);
    }

    private static Set<FdcDataset> datasetsIn(FdcArchive archive) {
        Set<FdcDataset> datasets = EnumSet.noneOf(FdcDataset.class);
        Arrays.stream(FdcDataset.values()).filter(dataset -> archive.has(dataset.markerFile())).forEach(datasets::add);
        return datasets;
    }

    /**
     * What is loaded for the datasets of a source: per dataset the file a refresh recorded, else the file
     * the plain importer loaded (name only). A dataset that was never loaded is missing; empty: nothing known.
     */
    private Map<String, SourceState> loaded(Candidate candidate) {
        if (candidate.datasets().isEmpty()) {
            return repository.lastLoadedFrom(candidate.location());
        }
        Map<String, SourceState> loaded = new LinkedHashMap<>();
        for (FdcDataset dataset : candidate.datasets()) {
            String name = dataset.source().dbValue();
            Optional<SourceState> last = repository.lastLoaded(name).or(() -> repository.lastImported(name));
            if (last.isEmpty()) {
                return Map.of(); // a dataset of this source was never loaded: load the source
            }
            loaded.put(name, last.get());
        }
        return loaded;
    }

    /**
     * A note when the source offers an older release than the loaded one (never go back), else null. With the
     * same file name, an older Last-Modified than the loaded copy's means the server that answered has a stale copy
     * (fdc.nal.usda.gov's servers do not all hold the same one): nothing to download.
     */
    static String olderThanLoaded(SourceState offered, Map<String, SourceState> loaded) {
        for (SourceState last : loaded.values()) {
            if (offered.fileName().equals(last.fileName()) && offered.lastModified() != null
                    && last.lastModified() != null && offered.lastModified().isBefore(last.lastModified())) {
                return "the source's server has an older copy of " + offered.fileName() + " (" + offered.lastModified()
                        + ") than the loaded one (" + last.lastModified() + ")";
            }
        }
        FdcReleaseName release = FdcReleaseName.parse(offered.fileName()).orElse(null);
        if (release == null) {
            return null;
        }
        for (SourceState last : loaded.values()) {
            FdcReleaseName lastRelease = FdcReleaseName.parse(last.fileName()).orElse(null);
            if (lastRelease != null && lastRelease.dataset() == release.dataset() && release.isOlderThan(lastRelease)) {
                return "the source offers " + offered.fileName() + ", older than the loaded release";
            }
        }
        return null;
    }

    /**
     * A downloaded file must be a readable FDC release with the expected dataset before anything is imported: the
     * zip opens, the dataset's marker file, {@code food.csv} and {@code food_nutrient.csv} are there, read to the end
     * without damage, and have rows. A cut-off or damaged download fails here and is deleted.
     */
    private static void check(Path archivePath, Candidate candidate) throws IOException {
        try (FdcArchive archive = FdcArchive.open(archivePath)) {
            Set<FdcDataset> found = datasetsIn(archive);
            if (found.isEmpty() || !found.containsAll(candidate.datasets())) {
                throw new IOException("not the expected FDC CSV release (datasets found: "
                        + found + ", expected: " + candidate.datasets() + ")");
            }
            List<String> required = new ArrayList<>();
            found.stream().map(FdcDataset::markerFile).forEach(required::add);
            required.add("food.csv");
            required.add("food_nutrient.csv");
            for (String file : required) {
                if (!archive.has(file)) {
                    throw new IOException(file + " is missing");
                }
                if (archive.dataLines(file) == 0) {
                    throw new IOException(file + " has no rows");
                }
            }
        } catch (IOException e) {
            if (FdcSourceResolver.isUrl(candidate.location())) {
                Files.deleteIfExists(archivePath); // a broken download must not be reused by the next run
            }
            throw new IOException(archivePath.getFileName() + " is not a usable FDC release: " + e.getMessage(), e);
        }
    }

    /**
     * Downloads a source and checks it; a download that breaks off or fails the check is fetched again, up to
     * {@link #DOWNLOAD_ATTEMPTS} times. fdc.nal.usda.gov's servers do not all hold the same copy of a release (in
     * December 2026 one of them had a Foundation zip without food.csv and food_nutrient.csv under the current name),
     * so another request can bring the good file. When every attempt fails, the last failure fails the run.
     */
    private static FdcSourceResolver.Download downloadVerified(FdcSourceResolver resolver, Changed source) throws IOException {
        String location = source.candidate().location();
        boolean url = FdcSourceResolver.isUrl(location);
        for (int attempt = 1; ; attempt++) {
            try {
                FdcSourceResolver.Download download = resolver.fetch(location, source.replacedUnderSameName() || attempt > 1);
                check(download.file(), source.candidate());
                return download;
            } catch (IOException e) {
                if (!url || attempt >= DOWNLOAD_ATTEMPTS) {
                    throw e;
                }
                logger.warn("{} (attempt {} of {}); downloading it again", e.getMessage(), attempt, DOWNLOAD_ATTEMPTS);
            }
        }
    }

    /**
     * The source as downloaded: the GET's ETag and Last-Modified and the size of the file on disk. A local file is
     * what the probe said; a cached download has only its size.
     */
    private static SourceState served(SourceState probed, FdcSourceResolver.Download download) {
        if (!FdcSourceResolver.isUrl(probed.location())) {
            return probed;
        }
        if (!download.downloaded()) {
            // a cached copy: only its size is known
            return new SourceState(probed.location(), probed.fileName(), null, download.size(), null);
        }
        return new SourceState(probed.location(), probed.fileName(), download.etag(), download.size(), download.lastModified());
    }

    /**
     * What to remember for a download that turned out to be the loaded file: the download's ETag and date when its
     * copy is the newer one, so the next runs skip servers with the older copy ({@link #olderThanLoaded}).
     */
    static SourceState newerRecord(SourceState served, SourceState loaded) {
        boolean sameFile = served.fileName().equals(loaded.fileName()) && served.size() != null
                && served.size().equals(loaded.size());
        boolean newer = served.lastModified() != null
                && (loaded.lastModified() == null || served.lastModified().isAfter(loaded.lastModified()));
        return sameFile && newer ? served : loaded;
    }

    /**
     * A note when the file the source offers, or the one that was downloaded, is the loaded one after all, else null.
     * Same name and same size: the same release (fdc.nal.usda.gov's servers hold copies of one file with different
     * dates, and with them different ETags). Same name and an older Last-Modified than the loaded copy: a stale copy
     * of the release, which must not replace the loaded one.
     */
    static String sameAsLoaded(SourceState served, Map<String, SourceState> loaded) {
        for (SourceState last : loaded.values()) {
            if (!served.fileName().equals(last.fileName())) {
                continue;
            }
            if (served.size() != null && served.size().equals(last.size())) {
                return served.fileName() + " has the size of the loaded one (" + served.size()
                        + " bytes): the same file";
            }
            if (served.lastModified() != null && last.lastModified() != null
                    && served.lastModified().isBefore(last.lastModified())) {
                return "the source served an older copy of " + served.fileName() + " (" + served.lastModified()
                        + ") than the loaded one (" + last.lastModified() + ")";
            }
        }
        return null;
    }

    // ---- Open Food Facts ----------------------------------------------------------------------------

    /** @return true when the dump was imported */
    private boolean refreshOff(long runId, List<DatasetResult> results) {
        if (!properties.offEnabled()) {
            return false;
        }
        String location = offProperties.dumpUrl();
        SourceState state;
        try {
            state = offProbe.probe(location);
        } catch (IOException e) {
            SourceState unknown = new SourceState(location, SourceState.fileNameOf(location), null, null, null);
            record(runId, results, DatasetResult.failed(DatasetResult.OFF, unknown, describe(e)));
            throw new IllegalStateException("The Open Food Facts dump " + location + " is not available", e);
        }
        if (!state.differsFrom(repository.lastLoaded(DatasetResult.OFF).orElse(null))) {
            record(runId, results, DatasetResult.unchanged(DatasetResult.OFF, state, null));
            return false;
        }
        try {
            long before = repository.offProductCount();
            OffDumpImporter.Report report = offImporter.importFrom(location);
            long after = repository.offProductCount();
            int added = (int) Math.max(0, after - before + report.removed());
            record(runId, results, new DatasetResult(DatasetResult.OFF, state, DatasetResult.Outcome.IMPORTED, added,
                    (int) Math.max(0, report.kept() - added), report.removed(), null));
            return true;
        } catch (RuntimeException e) {
            record(runId, results, DatasetResult.failed(DatasetResult.OFF, state, describe(e)));
            throw new IllegalStateException("The Open Food Facts import failed", e);
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------

    /** Per pack: source dataset → the release its data came from (for the manifest and {@code pack_meta}). */
    private Map<PackName, Map<String, String>> sourceReleases() {
        Map<PackName, Map<String, String>> releases = new EnumMap<>(PackName.class);
        for (PackName pack : PackName.values()) {
            Map<String, String> files = new TreeMap<>();
            for (String dataset : pack.datasets()) {
                Optional<SourceState> loaded = repository.lastLoaded(dataset);
                if (loaded.isEmpty() && !DatasetResult.OFF.equals(dataset)) {
                    loaded = repository.lastImported(dataset);
                }
                loaded.ifPresent(state -> files.put(dataset, DatasetResult.OFF.equals(dataset) && state.lastModified() != null
                        ? state.fileName() + " " + state.lastModified() // the dump has no release name: say when it was made
                        : state.fileName()));
            }
            releases.put(pack, files);
        }
        return releases;
    }

    private void record(long runId, List<DatasetResult> results, DatasetResult result) {
        results.add(result);
        repository.dataset(runId, result);
    }

    /** Records the datasets of a source as failed and returns the exception that stops the run. */
    private IllegalStateException fail(long runId, List<DatasetResult> results, Candidate candidate, SourceState state,
                                       String message, Exception cause) {
        List<String> names = candidate.datasets().isEmpty() ? List.of("fdc")
                : candidate.datasets().stream().map(dataset -> dataset.source().dbValue()).toList();
        for (String name : names) {
            record(runId, results, DatasetResult.failed(name, state, describe(cause)));
        }
        return new IllegalStateException(message, cause);
    }

    /** The message chain of an exception, short enough for the run table and a log line. */
    private static String describe(Throwable e) {
        StringBuilder text = new StringBuilder();
        for (Throwable cause = e; cause != null && text.length() < 1500; cause = cause.getCause()) {
            String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            if (text.indexOf(message) < 0) {
                text.append(text.isEmpty() ? "" : ": ").append(message);
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return text.length() > 2000 ? text.substring(0, 2000) : text.toString();
    }

    private String toJson(List<PackService.Published> published) {
        try {
            return json.writeValueAsString(published);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean advisory(Connection connection, String function) throws SQLException {
        try (var statement = connection.prepareStatement("SELECT " + function + "(?)")) {
            statement.setLong(1, REFRESH_LOCK);
            try (var result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }
}
