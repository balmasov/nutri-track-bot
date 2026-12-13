package com.nutritrack.bot.food.refresh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Change detection: is the file a source offers the one that was loaded last time? */
class SourceStateTest {

    private static final Instant MODIFIED = Instant.parse("2026-10-29T12:00:00Z");

    private static SourceState state(String file, String etag, Long size, Instant modified) {
        return new SourceState("https://fdc.example/fdc-datasets/" + file, file, etag, size, modified);
    }

    @Test
    void nothingLoadedYetMeansChanged() {
        assertThat(state("a.zip", "\"e1\"", 10L, MODIFIED).differsFrom(null)).isTrue();
    }

    @Test
    void aNewFileNameIsANewRelease() {
        SourceState loaded = state("FoodData_Central_branded_food_csv_2026-04-30.zip", "\"e1\"", 10L, MODIFIED);
        SourceState offered = state("FoodData_Central_branded_food_csv_2026-10-29.zip", "\"e1\"", 10L, MODIFIED);
        assertThat(offered.differsFrom(loaded)).isTrue();
    }

    @Test
    void sameNameSameEtagIsUnchangedEvenWhenTheDateMoved() {
        SourceState loaded = state("a.zip", "\"6ae24373-1134bc\"", 10L, MODIFIED);
        assertThat(state("a.zip", "\"6ae24373-1134bc\"", 10L, MODIFIED.plusSeconds(60)).differsFrom(loaded)).isFalse();
    }

    @Test
    void sameNameOtherEtagIsAReplacedFile() {
        // FDC corrected a release under its old file name: only the ETag tells
        SourceState loaded = state("a.zip", "\"6ae24373-1134bc\"", 10L, MODIFIED);
        assertThat(state("a.zip", "\"7bf35484-1134bc\"", 10L, MODIFIED).differsFrom(loaded)).isTrue();
    }

    @Test
    void withoutEtagsTheSizeDecidesThenTheModificationTime() {
        SourceState loaded = state("a.zip", null, 10L, MODIFIED);
        assertThat(state("a.zip", null, 11L, MODIFIED).differsFrom(loaded)).isTrue();
        assertThat(state("a.zip", null, 10L, MODIFIED.plusSeconds(1)).differsFrom(loaded)).isFalse();
        assertThat(state("a.zip", "\"new\"", 10L, MODIFIED).differsFrom(loaded)).isFalse();

        SourceState onlyTime = state("a.zip", null, null, MODIFIED);
        assertThat(state("a.zip", null, null, MODIFIED.plusSeconds(1)).differsFrom(onlyTime)).isTrue();
        assertThat(state("a.zip", null, null, MODIFIED).differsFrom(onlyTime)).isFalse();
    }

    @Test
    void onlyTheNameKnownFromAnEarlierPlainImportIsUnchanged() {
        // --import-fdc recorded no ETag: the same file name is taken as the same file
        SourceState loaded = state("a.zip", null, null, null);
        assertThat(state("a.zip", "\"e1\"", 10L, MODIFIED).differsFrom(loaded)).isFalse();
    }

    @Test
    void fileNameIsTheLastSegment() {
        assertThat(SourceState.fileNameOf("https://fdc.nal.usda.gov/fdc-datasets/FoodData_Central_sr_legacy_food_csv_2018-04.zip"))
                .isEqualTo("FoodData_Central_sr_legacy_food_csv_2018-04.zip");
        assertThat(SourceState.fileNameOf("https://static.example.org/data/products.jsonl.gz?x=1")).isEqualTo("products.jsonl.gz");
        assertThat(SourceState.fileNameOf("C:\\data\\import\\branded.zip")).isEqualTo("branded.zip");
        assertThat(SourceState.fileNameOf("/data/fdc/sr_legacy/")).isEqualTo("sr_legacy");
    }

    @Test
    void probeOfLocalFilesAndDirectories(@TempDir Path dir) throws IOException {
        SourceProbe probe = new SourceProbe("test", Duration.ofSeconds(5));
        Path file = Files.writeString(dir.resolve("dump.jsonl"), "{}\n");
        Files.createDirectories(dir.resolve("release"));
        Files.writeString(dir.resolve("release").resolve("food.csv"), "12345");
        Files.writeString(dir.resolve("release").resolve("nutrient.csv"), "123");

        SourceState single = probe.probe(file.toString());
        assertThat(single.fileName()).isEqualTo("dump.jsonl");
        assertThat(single.size()).isEqualTo(3);
        assertThat(single.etag()).isNull();
        assertThat(single.lastModified()).isNotNull();
        assertThat(probe.probe(file.toString()).differsFrom(single)).isFalse();

        SourceState directory = probe.probe(dir.resolve("release").toString());
        assertThat(directory.fileName()).isEqualTo("release");
        assertThat(directory.size()).isEqualTo(8);

        Files.writeString(dir.resolve("release").resolve("food.csv"), "123456");
        assertThat(probe.probe(dir.resolve("release").toString()).differsFrom(directory)).isTrue();

        assertThatThrownBy(() -> probe.probe(dir.resolve("missing.zip").toString())).isInstanceOf(IOException.class);
    }
}
