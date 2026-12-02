package com.nutritrack.bot.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The trimmed real FDC releases in {@code src/test/resources/fdc} (Branded as a zip, like the real download). */
public final class FdcFixtures {

    private FdcFixtures() {
    }

    public static List<Path> all() throws URISyntaxException, IOException {
        Path root = Path.of(FdcFixtures.class.getResource("/fdc").toURI());
        return List.of(root.resolve("sr_legacy"), root.resolve("fndds"), root.resolve("foundation"),
                zip(root.resolve("branded")));
    }

    private static Path zip(Path directory) throws IOException {
        Path zip = Files.createTempFile("FoodData_Central_branded_food_csv_fixture", ".zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zipOut = new ZipOutputStream(out);
             Stream<Path> files = Files.list(directory)) {
            for (Path file : files.sorted().toList()) {
                zipOut.putNextEntry(new ZipEntry("FoodData_Central_branded_food_csv_fixture/" + file.getFileName()));
                Files.copy(file, zipOut);
                zipOut.closeEntry();
            }
        }
        return zip;
    }
}
