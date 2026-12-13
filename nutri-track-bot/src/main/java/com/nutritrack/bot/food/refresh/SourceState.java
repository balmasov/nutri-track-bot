package com.nutritrack.bot.food.refresh;

import java.time.Instant;
import java.util.Objects;

/**
 * What a source says about its file without downloading it, and the record of what was loaded last time.
 *
 * @param location     URL or path
 * @param fileName     last segment of the location (FDC file names carry the release date)
 * @param etag         HTTP ETag, or null (local files, servers without ETags)
 * @param size         bytes, or null when unknown
 * @param lastModified HTTP Last-Modified or the file's modification time, or null
 */
public record SourceState(String location, String fileName, String etag, Long size, Instant lastModified) {

    /**
     * Has the source a different file than the one loaded last time?
     * <p>
     * A different name is a different file (a new FDC release). With the same name the strongest evidence
     * both sides have decides: ETag, else size, else modification time. (FDC has replaced a release under
     * its old name before, so the name alone is not enough.) Nothing to compare: not changed.
     *
     * @param loaded what was loaded last time, or null when nothing was
     */
    public boolean differsFrom(SourceState loaded) {
        if (loaded == null) {
            return true;
        }
        if (!Objects.equals(fileName, loaded.fileName)) {
            return true;
        }
        if (etag != null && loaded.etag != null) {
            return !etag.equals(loaded.etag);
        }
        if (size != null && loaded.size != null) {
            return !size.equals(loaded.size);
        }
        if (lastModified != null && loaded.lastModified != null) {
            return !lastModified.equals(loaded.lastModified);
        }
        return false;
    }

    /** The last path segment of a URL or path ("…/a/b.zip" → "b.zip"). */
    public static String fileNameOf(String location) {
        String trimmed = location.replace('\\', '/');
        int query = trimmed.indexOf('?');
        if (query >= 0) {
            trimmed = trimmed.substring(0, query);
        }
        while (trimmed.endsWith("/") && trimmed.length() > 1) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }
}
