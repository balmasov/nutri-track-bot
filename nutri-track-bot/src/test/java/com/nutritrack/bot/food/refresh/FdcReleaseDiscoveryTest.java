package com.nutritrack.bot.food.refresh;

import com.nutritrack.bot.food.fdc.FdcDataset;
import com.nutritrack.bot.food.fdc.FdcReleaseName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Release discovery on a trimmed copy of the real FDC download page ({@code fdc-download/download-datasets.html}). */
class FdcReleaseDiscoveryTest {

    private static final URI PAGE = URI.create("https://fdc.nal.usda.gov/download-datasets/");

    @Test
    void findsTheLatestCsvReleaseOfEveryDatasetOnTheRealPage() throws IOException {
        Map<FdcDataset, FdcReleaseDiscovery.Release> releases = FdcReleaseDiscovery.parse(realPage(), PAGE);

        assertThat(releases).containsOnlyKeys(FdcDataset.values());
        assertThat(releases.get(FdcDataset.FOUNDATION).url())
                .isEqualTo("https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_foundation_food_csv_2026-10-29.zip");
        assertThat(releases.get(FdcDataset.BRANDED).fileName()).isEqualTo("FoodData_Central_branded_food_csv_2026-10-29.zip");
        assertThat(releases.get(FdcDataset.BRANDED).date()).isEqualTo("2026-10-29");
        // FNDDS and SR Legacy are released rarely: the newest link is still the latest release
        assertThat(releases.get(FdcDataset.FNDDS).fileName()).isEqualTo("FoodData_Central_survey_food_csv_2024-10-31.zip");
        assertThat(releases.get(FdcDataset.SR_LEGACY).fileName()).isEqualTo("FoodData_Central_sr_legacy_food_csv_2018-04.zip");
    }

    @Test
    void theNewestDateWinsWhateverTheOrderOnThePage() {
        String html = """
                <a href="/fdc-datasets/FoodData_Central_branded_food_csv_2026-04-30.zip">April</a>
                <a href='/fdc-datasets/FoodData_Central_branded_food_csv_2027-04-29.zip'>newest</a>
                <a href="/fdc-datasets/FoodData_Central_branded_food_csv_2026-10-29.zip">October</a>
                <a href="/fdc-datasets/FoodData_Central_branded_food_csv_%202019-04-02.zip">2019, with a space in the name</a>
                """;

        Map<FdcDataset, FdcReleaseDiscovery.Release> releases = FdcReleaseDiscovery.parse(html, PAGE);

        assertThat(releases).containsOnlyKeys(FdcDataset.BRANDED);
        assertThat(releases.get(FdcDataset.BRANDED).date()).isEqualTo("2027-04-29");
    }

    @Test
    void ignoresJsonFullDownloadsSupportingDataAndOtherHosts() {
        String html = """
                <a href="/fdc-datasets/FoodData_Central_foundation_food_json_2026-10-29.zip">JSON</a>
                <a href="/fdc-datasets/FoodData_Central_csv_2026-10-29.zip">all data types</a>
                <a href="/fdc-datasets/FoodData_Central_Supporting_Data_csv_2022-10-28.zip">supporting data</a>
                <a href="https://evil.example.com/fdc-datasets/FoodData_Central_foundation_food_csv_2030-01-01.zip">other host</a>
                <a href="/elsewhere/FoodData_Central_foundation_food_csv_2030-01-01.zip">other directory</a>
                <a href="ftp://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_foundation_food_csv_2030-01-01.zip">other scheme</a>
                """;

        assertThat(FdcReleaseDiscovery.parse(html, PAGE)).isEmpty();
    }

    @Test
    void aPageWithoutLinksGivesNothing() {
        assertThat(FdcReleaseDiscovery.parse("<html><body>Service unavailable</body></html>", PAGE)).isEmpty();
    }

    @Test
    void releaseNamesGiveDatasetAndDate() {
        FdcReleaseName sr = FdcReleaseName.parse("FoodData_Central_sr_legacy_food_csv_2018-04.zip").orElseThrow();
        assertThat(sr.dataset()).isEqualTo(FdcDataset.SR_LEGACY);
        assertThat(sr.date()).isEqualTo("2018-04");
        assertThat(FdcReleaseName.parse("FoodData_Central_survey_food_csv_2024-10-31.zip").orElseThrow().dataset())
                .isEqualTo(FdcDataset.FNDDS);

        FdcReleaseName april = FdcReleaseName.parse("FoodData_Central_branded_food_csv_2026-04-30.zip").orElseThrow();
        FdcReleaseName october = FdcReleaseName.parse("FoodData_Central_branded_food_csv_2026-10-29.zip").orElseThrow();
        assertThat(april.isOlderThan(october)).isTrue();
        assertThat(october.isOlderThan(april)).isFalse();
        assertThat(october.isOlderThan(october)).isFalse();

        assertThat(FdcReleaseName.parse("FoodData_Central_csv_2026-10-29.zip")).isEmpty();
        assertThat(FdcReleaseName.parse("branded.zip")).isEmpty();
        assertThat(FdcReleaseName.parse(null)).isEmpty();
    }

    private static String realPage() throws IOException {
        try (InputStream in = FdcReleaseDiscoveryTest.class.getResourceAsStream("/fdc-download/download-datasets.html")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
