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
import java.util.zip.ZipEntry;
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
