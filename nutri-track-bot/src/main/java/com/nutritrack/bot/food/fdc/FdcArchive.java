package com.nutritrack.bot.food.fdc;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.CheckedInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

/**
 * An FDC CSV release: either the downloaded zip or an extracted directory. Files are found by their
 * base name (e.g. {@code food.csv}) wherever they are inside (the zips have a top-level folder).
 */
public final class FdcArchive implements Closeable {

    private final Path location;
    private final ZipFile zip;

    private FdcArchive(Path location, ZipFile zip) {
        this.location = location;
        this.zip = zip;
    }

    public static FdcArchive open(Path location) throws IOException {
        if (Files.isDirectory(location)) {
            return new FdcArchive(location, null);
        }
        return new FdcArchive(location, new ZipFile(location.toFile(), StandardCharsets.UTF_8));
    }

    public Path location() {
        return location;
    }

    public boolean has(String fileName) {
        try {
            return find(fileName).isPresent();
        } catch (IOException e) {
            return false;
        }
    }

    /** Opens {@code fileName} as UTF-8 text; fails if it is missing. */
    public Reader reader(String fileName) throws IOException {
        Object found = find(fileName).orElseThrow(() -> new IOException(fileName + " not found in " + location));
        if (found instanceof ZipEntry entry) {
            return new BufferedReader(new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8), 1 << 16);
        }
        return Files.newBufferedReader((Path) found, StandardCharsets.UTF_8);
    }

    /**
     * Reads {@code fileName} to the end and counts its lines after the header: a damaged entry fails here (an
     * inflate error, or a CRC that does not match the zip's), so does a missing file. A quoted CSV field can span
     * lines, so the count tells an empty file from a filled one, not the exact number of records.
     */
    public long dataLines(String fileName) throws IOException {
        Object found = find(fileName).orElseThrow(() -> new IOException(fileName + " not found in " + location));
        if (found instanceof ZipEntry entry) {
            CheckedInputStream in = new CheckedInputStream(zip.getInputStream(entry), new CRC32());
            long lines;
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8), 1 << 16)) {
                lines = countLines(reader);
                in.skip(Long.MAX_VALUE); // whatever the reader left, so the checksum covers the whole entry
                if (entry.getCrc() != -1 && in.getChecksum().getValue() != entry.getCrc()) {
                    throw new ZipException(entry.getName() + " is damaged (CRC mismatch)");
                }
            }
            return lines;
        }
        try (BufferedReader reader = Files.newBufferedReader((Path) found, StandardCharsets.UTF_8)) {
            return countLines(reader);
        }
    }

    private static long countLines(BufferedReader reader) throws IOException {
        long lines = 0;
        boolean header = true;
        String line;
        while ((line = reader.readLine()) != null) {
            if (header) {
                header = false;
            } else if (!line.isBlank()) {
                lines++;
            }
        }
        return lines;
    }

    private Optional<?> find(String fileName) throws IOException {
        if (zip != null) {
            return zip.stream()
                    .filter(e -> !e.isDirectory())
                    .filter(e -> e.getName().equals(fileName) || e.getName().endsWith("/" + fileName))
                    .findFirst();
        }
        try (Stream<Path> files = Files.walk(location, 3)) {
            return files.filter(p -> p.getFileName().toString().equals(fileName)).findFirst();
        }
    }

    @Override
    public void close() throws IOException {
        if (zip != null) {
            zip.close();
        }
    }
}
