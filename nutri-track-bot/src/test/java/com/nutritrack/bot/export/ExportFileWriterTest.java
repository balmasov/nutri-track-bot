package com.nutritrack.bot.export;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.nutritrack.bot.export.ExportTable.col;
import static org.assertj.core.api.Assertions.assertThat;

/** Splitting into parts below the size cap, header repetition, per-part attribution; files parsed back. */
class ExportFileWriterTest {

    private static final ExportTable ROWS = new ExportTable("diary", List.of(col("n"), col("date"), col("item", 40),
            col("kcal"), col("source")));
    private static final ExportTable OTHER = new ExportTable("products", List.of(col("name"), col("kcal")));
    private static final long CAP = 40 * 1024;

    private final List<Path> files = new ArrayList<>();

    @AfterEach
    void deleteFiles() throws IOException {
        for (Path file : files) {
            Files.deleteIfExists(file);
        }
    }

    @Test
    void csvExportIsSplitIntoZipsBelowTheCapAndKeepsEveryRowInOrder() throws IOException {
        List<Path> parts = write(ExportFormat.CSV, 3000, 2500);

        assertThat(parts).hasSizeGreaterThan(2);
        List<Map<String, String>> all = new ArrayList<>();
        List<String> products = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            assertThat(Files.size(parts.get(i))).isLessThanOrEqualTo(CAP);
            Map<String, String> entries = ExportFiles.unzip(Files.readAllBytes(parts.get(i)));
            assertThat(entries).containsKey("README.txt");
            assertThat(entries.get("README.txt")).contains("part " + (i + 1));
            // only the part with the Open Food Facts row carries the ODbL line
            boolean hasOff = entries.containsKey("diary.csv")
                    && ExportFiles.csv(entries.get("diary.csv")).stream().anyMatch(r -> r.get("source").equals("off"));
            assertThat(entries.get("README.txt").contains("ODbL")).isEqualTo(hasOff);
            if (entries.containsKey("diary.csv")) {
                assertThat(ExportFiles.csvHeader(entries.get("diary.csv")))
                        .containsExactly("n", "date", "item", "kcal", "source");
                all.addAll(ExportFiles.csv(entries.get("diary.csv")));
            }
            if (entries.containsKey("products.csv")) {
                ExportFiles.csv(entries.get("products.csv")).forEach(r -> products.add(r.get("name")));
            }
        }
        assertThat(all).hasSize(3000);
        for (int n = 0; n < all.size(); n++) {
            assertThat(all.get(n).get("n")).isEqualTo(String.valueOf(n));
        }
        assertThat(all.get(7)).containsEntry("date", "2026-01-08").containsEntry("kcal", "70.5")
                .containsEntry("item", "Rice, \"white\", cooked №7");
        assertThat(all.get(8).get("kcal")).isEmpty();
        assertThat(products).containsExactly("p0", "p1", "p2");
        assertThat(all.stream().filter(r -> r.get("source").equals("off")).count()).isEqualTo(1);
    }

    @Test
    void xlsxExportIsSplitIntoWorkbooksBelowTheCapWithTypedCells() throws IOException {
        List<Path> parts = write(ExportFormat.XLSX, 3000, 2500);

        assertThat(parts).hasSizeGreaterThan(1);
        int rows = 0;
        for (int i = 0; i < parts.size(); i++) {
            assertThat(Files.size(parts.get(i))).isLessThanOrEqualTo(CAP);
            try (XSSFWorkbook workbook = ExportFiles.xlsx(Files.readAllBytes(parts.get(i)))) {
                assertThat(workbook.getSheetName(workbook.getNumberOfSheets() - 1)).isEqualTo("about");
                List<String> about = ExportFiles.lines(workbook.getSheet("about"));
                assertThat(about).contains("part " + (i + 1));
                if (workbook.getSheet("diary") != null) {
                    List<Map<String, Object>> diary = ExportFiles.rows(workbook.getSheet("diary"));
                    for (Map<String, Object> row : diary) {
                        assertThat(row.get("n")).isEqualTo((double) rows);
                        rows++;
                    }
                    if (i == 0) {
                        assertThat(diary.get(7)).containsEntry("date", LocalDate.of(2026, 1, 8))
                                .containsEntry("kcal", 70.5).containsEntry("item", "Rice, \"white\", cooked №7");
                        assertThat(diary.get(8).get("kcal")).isNull();
                    }
                }
            }
        }
        assertThat(rows).isEqualTo(3000);
    }

    @Test
    void smallExportIsOneFileWithoutPartNote() throws IOException {
        List<Path> parts = write(ExportFormat.CSV, 10, 0);

        assertThat(parts).hasSize(1);
        Map<String, String> entries = ExportFiles.unzip(Files.readAllBytes(parts.get(0)));
        assertThat(entries.keySet()).containsExactly("diary.csv", "products.csv", "README.txt");
        assertThat(entries.get("README.txt")).isEqualTo("about split=false\r\n");
        assertThat(ExportFiles.csv(entries.get("diary.csv"))).hasSize(10);
    }

    @Test
    void abortDeletesEverything() throws IOException {
        ExportFileWriter writer = ExportFileWriter.of(ExportFormat.CSV, CAP, part -> List.of("about"));
        writer.start(ROWS);
        for (int n = 0; n < 3000; n++) {
            writer.row(row(n), false);
        }
        writer.abort();
        assertThat(writer.finish()).isEmpty();
    }

    /** {@code count} diary rows (row {@code offRow} from Open Food Facts), then three product rows. */
    private List<Path> write(ExportFormat format, int count, int offRow) throws IOException {
        ExportFileWriter writer = ExportFileWriter.of(format, CAP, part -> part.split()
                ? List.of("about", "part " + part.number(), part.containsOff() ? "ODbL" : "")
                : List.of("about split=false"));
        writer.start(ROWS);
        for (int n = 0; n < count; n++) {
            List<Object> row = row(n);
            boolean off = n == offRow;
            if (off) {
                row.set(4, "off");
            }
            writer.row(row, off);
        }
        writer.start(OTHER);
        for (int n = 0; n < 3; n++) {
            writer.row(List.of("p" + n, 100), false);
        }
        List<Path> parts = writer.finish();
        files.addAll(parts);
        return parts;
    }

    private static List<Object> row(int n) {
        return new ArrayList<>(Arrays.asList(n, LocalDate.of(2026, 1, 1).plusDays(n % 365),
                "Rice, \"white\", cooked №" + n, n % 8 == 0 ? null : new BigDecimal("70.50").add(BigDecimal.valueOf(n - 7)),
                "fdc_sr_legacy"));
    }
}
