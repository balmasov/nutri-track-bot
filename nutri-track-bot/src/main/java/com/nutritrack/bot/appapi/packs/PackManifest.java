package com.nutritrack.bot.appapi.packs;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The pack manifest as it is stored in {@code manifest.json} of the packs directory: the current version
 * of every pack, and the earlier versions whose files are still kept so a download in flight can finish.
 * The app gets {@link #toPublic}, without the internal fields.
 *
 * @param generatedAt when the manifest was last written
 * @param packs       the current version of each pack, in {@link PackName} order
 * @param retained    earlier versions still on disk, newest first
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record PackManifest(Instant generatedAt, List<Entry> packs, List<Entry> retained) {

    public static final PackManifest EMPTY = new PackManifest(null, List.of(), List.of());

    public PackManifest {
        packs = packs == null ? List.of() : List.copyOf(packs);
        retained = retained == null ? List.of() : List.copyOf(retained);
    }

    /**
     * @param name                {@link PackName#id()}
     * @param version             {@code YYYY-MM-DD.N}: build date (UTC) and a counter within the day
     * @param size                bytes of the {@code .sqlite.gz} file
     * @param uncompressedSize    bytes of the SQLite file inside
     * @param sha256              of the {@code .sqlite.gz} file, lower-case hex
     * @param rowCounts           rows per table the pack fills
     * @param sourceReleases      per source dataset, the release file the data came from
     * @param licence             licence id, e.g. {@code CC0-1.0} or {@code ODbL-1.0}
     * @param licenceNotice       the notice that must travel with the data
     * @param attribution         how to name the source
     * @param minAppSchemaVersion lowest app database schema version that can read the pack
     * @param contentSha256       internal: digest of the rows, to see that a rebuilt pack holds the same data
     * @param fingerprint         internal: cheap database summary the pack was built from
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Entry(String name, String version, Instant builtAt, long size, long uncompressedSize, String sha256,
                        Map<String, Long> rowCounts, Map<String, String> sourceReleases, String licence,
                        String licenceUrl, String licenceNotice, String attribution, int minAppSchemaVersion,
                        String contentSha256, String fingerprint) {

        Entry withFingerprint(String newFingerprint) {
            return new Entry(name, version, builtAt, size, uncompressedSize, sha256, rowCounts, sourceReleases, licence,
                    licenceUrl, licenceNotice, attribution, minAppSchemaVersion, contentSha256, newFingerprint);
        }
    }

    /** What the app sees. {@code path} is relative to the API host. */
    public record PublicManifest(Instant generatedAt, List<PublicEntry> packs) {
    }

    public record PublicEntry(String name, String version, String path, Instant builtAt, long size, long uncompressedSize,
                              String sha256, Map<String, Long> rowCounts, Map<String, String> sourceReleases,
                              String licence, String licenceUrl, String licenceNotice, String attribution,
                              int minAppSchemaVersion) {
    }

    public Optional<Entry> current(PackName name) {
        return packs.stream().filter(entry -> entry.name().equals(name.id())).findFirst();
    }

    /** A version whose file is on disk: the current one or a retained one. */
    public Optional<Entry> find(String name, String version) {
        List<Entry> all = new ArrayList<>(packs);
        all.addAll(retained);
        return all.stream().filter(entry -> entry.name().equals(name) && entry.version().equals(version)).findFirst();
    }

    /**
     * @param pathPrefix the URL path of the packs, e.g. {@code /api/app/v1/packs}
     */
    public PublicManifest toPublic(String pathPrefix) {
        return new PublicManifest(generatedAt, packs.stream()
                .map(e -> new PublicEntry(e.name(), e.version(), pathPrefix + "/" + e.name() + "/" + fileName(e.version()),
                        e.builtAt(), e.size(), e.uncompressedSize(), e.sha256(), e.rowCounts(), e.sourceReleases(),
                        e.licence(), e.licenceUrl(), e.licenceNotice(), e.attribution(), e.minAppSchemaVersion()))
                .toList());
    }

    public static String fileName(String version) {
        return version + ".sqlite.gz";
    }

    /** A pack version: build date and a counter within that date. Orders by date, then counter. */
    public record Version(LocalDate date, int number) implements Comparable<Version> {

        private static final Pattern FORMAT = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})\\.(\\d{1,6})");
        private static final Comparator<Version> ORDER =
                Comparator.comparing(Version::date).thenComparingInt(Version::number);

        public static Optional<Version> parse(String text) {
            Matcher matcher = text == null ? null : FORMAT.matcher(text);
            if (matcher == null || !matcher.matches()) {
                return Optional.empty();
            }
            try {
                return Optional.of(new Version(LocalDate.parse(matcher.group(1)), Integer.parseInt(matcher.group(2))));
            } catch (DateTimeParseException e) {
                return Optional.empty();
            }
        }

        @Override
        public int compareTo(Version other) {
            return ORDER.compare(this, other);
        }

        @Override
        public String toString() {
            return date + "." + number;
        }
    }

    /**
     * The version of the next build on {@code date}: counter 1, or one more than the highest counter
     * already used on that date.
     */
    public static String nextVersion(LocalDate date, List<String> usedVersions) {
        int highest = usedVersions.stream()
                .map(Version::parse)
                .flatMap(Optional::stream)
                .filter(version -> version.date().equals(date))
                .mapToInt(Version::number)
                .max()
                .orElse(0);
        return new Version(date, highest + 1).toString();
    }
}
