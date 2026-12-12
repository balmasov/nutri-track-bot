package com.nutritrack.bot.appapi.packs;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

/**
 * A pack that was built but is not published yet.
 *
 * @param file             the gzipped SQLite file, under a temporary name
 * @param size             bytes of {@code file}
 * @param uncompressedSize bytes of the SQLite file inside
 * @param sha256           of {@code file}, lower-case hex
 * @param contentSha256    digest of the rows (see {@link PackBuilder})
 * @param rowCounts        rows per table the pack fills
 * @param sourceReleases   per source dataset, the release file the data came from
 */
public record BuiltPack(PackName name, String version, Instant builtAt, Path file, long size, long uncompressedSize,
                        String sha256, String contentSha256, Map<String, Long> rowCounts,
                        Map<String, String> sourceReleases) {

    PackManifest.Entry toEntry(String fingerprint) {
        return new PackManifest.Entry(name.id(), version, builtAt, size, uncompressedSize, sha256, rowCounts,
                sourceReleases, name.licence().id(), name.licence().url(), name.licence().notice(),
                name.licence().attribution(), PackSchema.MIN_APP_SCHEMA_VERSION, contentSha256, fingerprint);
    }
}
