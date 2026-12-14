package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reading a release to the end: what makes a download usable or not. */
class FdcArchiveTest {

    private static final String FOOD = "\"fdc_id\",\"description\"\n\"1\",\"Apple\"\n\"2\",\"Pear\"\n";

    @TempDir
    Path dir;

    @Test
    void countsTheLinesAfterTheHeader() throws IOException {
        Path zip = write("ok.zip", zip(ZipEntry.DEFLATED, FOOD));
        try (FdcArchive archive = FdcArchive.open(zip)) {
            assertThat(archive.dataLines("food.csv")).isEqualTo(2);
        }
    }

    @Test
    void aFileWithOnlyTheHeaderHasNoRows() throws IOException {
        Path zip = write("empty.zip", zip(ZipEntry.DEFLATED, "\"fdc_id\",\"description\"\n"));
        try (FdcArchive archive = FdcArchive.open(zip)) {
            assertThat(archive.dataLines("food.csv")).isZero();
        }
    }

    @Test
    void aTruncatedZipDoesNotOpen() throws IOException {
        byte[] whole = zip(ZipEntry.DEFLATED, FOOD.repeat(100));
        Path zip = write("cut.zip", Arrays.copyOf(whole, whole.length / 2));
        assertThatThrownBy(() -> FdcArchive.open(zip).close()).isInstanceOf(IOException.class);
    }

    @Test
    void damagedBytesInsideAnEntryAreFound() throws IOException {
        // A stored (uncompressed) entry inflates without complaint: only the checksum tells.
        byte[] bytes = zip(ZipEntry.STORED, FOOD);
        int at = indexOf(bytes, "Apple".getBytes(StandardCharsets.UTF_8));
        bytes[at] = 'X';
        Path zip = write("damaged.zip", bytes);
        try (FdcArchive archive = FdcArchive.open(zip)) {
            assertThatThrownBy(() -> archive.dataLines("food.csv")).isInstanceOf(IOException.class)
                    .hasMessageContaining("CRC");
        }
    }

    @Test
    void aMissingFileIsAnError() throws IOException {
        Path zip = write("ok.zip", zip(ZipEntry.DEFLATED, FOOD));
        try (FdcArchive archive = FdcArchive.open(zip)) {
            assertThatThrownBy(() -> archive.dataLines("food_nutrient.csv")).isInstanceOf(IOException.class)
                    .hasMessageContaining("food_nutrient.csv");
        }
    }

    @Test
    void anExtractedDirectoryIsReadToo() throws IOException {
        Files.createDirectories(dir.resolve("release/FoodData_Central_csv"));
        Files.writeString(dir.resolve("release/FoodData_Central_csv/food.csv"), FOOD);
        try (FdcArchive archive = FdcArchive.open(dir.resolve("release"))) {
            assertThat(archive.dataLines("food.csv")).isEqualTo(2);
        }
    }

    private Path write(String name, byte[] bytes) throws IOException {
        return Files.write(dir.resolve(name), bytes);
    }

    private static byte[] zip(int method, String food) throws IOException {
        byte[] content = food.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            ZipEntry entry = new ZipEntry("FoodData_Central_csv/food.csv");
            entry.setMethod(method);
            if (method == ZipEntry.STORED) {
                CRC32 crc = new CRC32();
                crc.update(content);
                entry.setSize(content.length);
                entry.setCompressedSize(content.length);
                entry.setCrc(crc.getValue());
            }
            zip.putNextEntry(entry);
            zip.write(content);
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }

    private static int indexOf(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        throw new AssertionError("not found");
    }
}
