package com.nutritrack.bot.food;

import com.nutritrack.bot.appapi.packs.PackSigner;
import com.nutritrack.bot.appapi.packs.PackStore;
import com.nutritrack.bot.food.fdc.FdcImportProperties;
import com.nutritrack.bot.food.fdc.FdcImportReport;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.food.fdc.FdcSourceResolver;
import com.nutritrack.bot.food.off.OffDumpImporter;
import com.nutritrack.bot.food.off.OffProperties;
import com.nutritrack.bot.food.refresh.DataRefreshService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One-off import mode (see {@link ImportCommand}):
 * <ul>
 *     <li>{@code --import-fdc[=<zip-or-dir-or-url>,...]} — FDC CSV releases; without a value the
 *         {@code fdc.import.sources} (FDC_IMPORT_SOURCES) are used;</li>
 *     <li>{@code --import-off[=<jsonl(.gz)-path-or-url>]} — Open Food Facts dump; default {@code off.dump-url};</li>
 *     <li>{@code --refresh-data} — the weekly data refresh now ({@link DataRefreshService}): new FDC releases,
 *         the Open Food Facts dump, then the offline packs; fails (non-zero exit code) when the refresh failed;</li>
 *     <li>{@code --sign-packs} — signs the manifest of the packs that are published, with APP_PACKS_SIGNING_KEY,
 *         when it has no valid signature (the key is new here, or it was replaced); nothing is built and no pack
 *         gets a new version. Fails without a key. The refresh does the same at its end.</li>
 * </ul>
 * Does nothing in normal bot runs.
 */
@Component
public class ImportRunner implements ApplicationRunner {

    private static final Logger logger = LoggerFactory.getLogger(ImportRunner.class);

    private final FdcImporter fdcImporter;
    private final FdcImportProperties fdcProperties;
    private final OffDumpImporter offImporter;
    private final OffProperties offProperties;

    private final DataRefreshService dataRefresh;
    private final PackStore packStore;
    private final PackSigner packSigner;

    public ImportRunner(FdcImporter fdcImporter, FdcImportProperties fdcProperties, OffDumpImporter offImporter,
                        OffProperties offProperties, DataRefreshService dataRefresh, PackStore packStore,
                        PackSigner packSigner) {
        this.packStore = packStore;
        this.packSigner = packSigner;
        this.fdcImporter = fdcImporter;
        this.fdcProperties = fdcProperties;
        this.offImporter = offImporter;
        this.offProperties = offProperties;
        this.dataRefresh = dataRefresh;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (args.containsOption(ImportCommand.IMPORT_FDC)) {
            List<String> sources = values(args, ImportCommand.IMPORT_FDC);
            if (sources.isEmpty()) {
                sources = fdcProperties.sources();
            }
            if (sources.isEmpty()) {
                throw new IllegalArgumentException("--import-fdc needs sources: --import-fdc=<zip,...> or FDC_IMPORT_SOURCES");
            }
            FdcSourceResolver resolver = new FdcSourceResolver(Path.of(fdcProperties.cacheDir()));
            List<Path> archives = new ArrayList<>();
            for (String source : sources) {
                try {
                    archives.add(resolver.resolve(source));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            List<FdcImportReport> reports = fdcImporter.importAll(archives);
            reports.forEach(report -> logger.info("FDC import result: {}", report));
        }
        if (args.containsOption(ImportCommand.IMPORT_OFF)) {
            List<String> locations = values(args, ImportCommand.IMPORT_OFF);
            offImporter.importFrom(locations.isEmpty() ? offProperties.dumpUrl() : locations.get(0));
        }
        if (args.containsOption(ImportCommand.REFRESH_DATA)) {
            DataRefreshService.Report report = dataRefresh.run(DataRefreshService.Trigger.MANUAL)
                    .orElseThrow(() -> new IllegalStateException("Another data refresh is running; try again later"));
            if (report.failed()) {
                // A non-zero exit code for cron and CI; the details are in the log and in data_refresh_run.
                throw new IllegalStateException("Data refresh #" + report.runId() + " failed: " + report.error());
            }
        }
        if (args.containsOption(ImportCommand.SIGN_PACKS)) {
            if (!packSigner.enabled()) {
                throw new IllegalStateException("--sign-packs needs APP_PACKS_SIGNING_KEY");
            }
            if (packStore.manifest().packs().isEmpty()) {
                logger.info("No packs are published yet: nothing to sign");
            } else if (!packStore.signIfNeeded()) {
                logger.info("The pack manifest already has a valid signature");
            }
        }
    }

    private static List<String> values(ApplicationArguments args, String option) {
        List<String> values = args.getOptionValues(option);
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .flatMap(v -> Arrays.stream(v.split(",")))
                .map(String::strip)
                .filter(v -> !v.isEmpty())
                .toList();
    }
}
