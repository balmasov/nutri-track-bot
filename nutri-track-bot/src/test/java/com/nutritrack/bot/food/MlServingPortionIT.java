package com.nutritrack.bot.food;

import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A label serving in millilitres is no weight (S3-01, issue #32): FDC Branded maple syrup, 60 ml "4 Tbsp", was
 * written as a "1 serving (4 Tbsp)" portion of 60 g, which the app received in its packs. The importer writes no
 * such portion any more, and V10 removes the ones written before; the label serving stays.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(properties = {"bot.mode=none", "off.live.enabled=false"})
@Import(TestTelegramConfig.class)
class MlServingPortionIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    FdcImporter importer;
    @Autowired
    JdbcTemplate jdbc;

    private long maple;

    @BeforeAll
    void importMapleSyrup() throws Exception {
        Path root = Path.of(Objects.requireNonNull(getClass().getResource("/fdc")).toURI());
        importer.importAll(List.of(zip(root.resolve("branded-ml"))));
        maple = jdbc.queryForObject(
                "SELECT id FROM nutri_bot.food WHERE source = 'fdc_branded' AND source_ref = '2141234'", Long.class);
    }

    @Test
    void anMlServingStaysALabelServingAndBecomesNoPortion() {
        Map<String, Object> food = jdbc.queryForMap("SELECT basis_unit FROM nutri_bot.food WHERE id = ?", maple);
        assertThat(food).containsEntry("basis_unit", "ml");
        Map<String, Object> serving = jdbc.queryForMap(
                "SELECT serving_size, serving_unit, household_text FROM nutri_bot.branded_serving WHERE food_id = ?", maple);
        assertThat(((Number) serving.get("serving_size")).doubleValue()).isEqualTo(60.0);
        assertThat(serving).containsEntry("serving_unit", "ml").containsEntry("household_text", "4 Tbsp");
        assertThat(portions()).isZero();
    }

    @Test
    void theMigrationRemovesTheMlPortionsWrittenBefore() throws IOException, URISyntaxException {
        // What the importer wrote before, and a portion it did not write (kept).
        jdbc.update("""
                INSERT INTO nutri_bot.food_portion (food_id, description, gram_weight, is_default, seq)
                VALUES (?, '1 serving (4 Tbsp)', 60.0, true, 0), (?, '1 cup', 320.0, false, 1)""", maple, maple);
        assertThat(portions()).isEqualTo(2);

        Path migration = Path.of(Objects.requireNonNull(
                getClass().getResource("/db/migration/V10__drop_ml_serving_portions.sql")).toURI());
        jdbc.execute(Files.readString(migration, StandardCharsets.UTF_8));

        assertThat(jdbc.queryForList("SELECT description FROM nutri_bot.food_portion WHERE food_id = ?", String.class, maple))
                .containsExactly("1 cup");
        jdbc.update("DELETE FROM nutri_bot.food_portion WHERE food_id = ?", maple);
    }

    private int portions() {
        return jdbc.queryForObject("SELECT count(*) FROM nutri_bot.food_portion WHERE food_id = ?", Integer.class, maple);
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
