package com.nutritrack.bot.food.refresh;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** After a download: is the file the one that is loaded after all? (The probe can be answered by another server.) */
class SameReleaseTest {

    private static final String NAME = "FoodData_Central_foundation_food_csv_2026-10-29.zip";
    private static final Instant NOVEMBER = Instant.parse("2026-11-19T14:27:08Z");
    private static final Instant OCTOBER = Instant.parse("2026-10-28T18:48:19Z");

    private static SourceState state(String name, String etag, Long size, Instant modified) {
        return new SourceState("https://fdc.example/fdc-datasets/" + name, name, etag, size, modified);
    }

    private static final Map<String, SourceState> LOADED =
            Map.of("fdc_foundation", state(NAME, "\"6aff073c-403cd3\"", 4_209_875L, NOVEMBER));

    @Test
    void sameNameAndSizeOfTheDownloadIsTheLoadedFile() {
        // the HEAD had said 1 127 612 bytes and another ETag; the GET brought the loaded file again
        assertThat(DataRefreshService.sameAsLoaded(state(NAME, "\"6aff073c-403cd3\"", 4_209_875L, NOVEMBER), LOADED))
                .contains("same file");
        assertThat(DataRefreshService.sameAsLoaded(state(NAME, null, 4_209_875L, null), LOADED)).contains("same file");
    }

    @Test
    void anOlderCopyUnderTheSameNameDoesNotReplaceTheLoadedOne() {
        assertThat(DataRefreshService.sameAsLoaded(state(NAME, "\"6ae24373-1134bc\"", 1_127_612L, OCTOBER), LOADED))
                .contains("older copy");
    }

    @Test
    void aHeadAnsweredByAServerWithAnOlderCopyNeedsNoDownload() {
        // Branded, December 2026: same size on both servers, another ETag and an older date on one of them
        assertThat(DataRefreshService.olderThanLoaded(state(NAME, "\"6ae24372-1af04656\"", 4_209_875L, OCTOBER), LOADED))
                .contains("older copy");
        assertThat(DataRefreshService.olderThanLoaded(state(NAME, "\"7000-1af04656\"", 4_209_875L,
                NOVEMBER.plusSeconds(60)), LOADED)).isNull();
        assertThat(DataRefreshService.olderThanLoaded(state(NAME, "\"7000-1af04656\"", 4_209_875L, null), LOADED)).isNull();
    }

    @Test
    void theSameFileFromANewerCopyIsRememberedWithTheNewerDate() {
        SourceState loaded = state(NAME, "\"6ae24372-403cd3\"", 4_209_875L, OCTOBER);
        SourceState newerCopy = state(NAME, "\"6aff073c-403cd3\"", 4_209_875L, NOVEMBER);
        assertThat(DataRefreshService.newerRecord(newerCopy, loaded)).isEqualTo(newerCopy);
        assertThat(DataRefreshService.newerRecord(loaded, newerCopy)).isEqualTo(newerCopy);
        // a cached file has no date: the record stays
        assertThat(DataRefreshService.newerRecord(state(NAME, null, 4_209_875L, null), loaded)).isEqualTo(loaded);
        // another size is not the same file
        SourceState other = state(NAME, "\"x\"", 1_127_612L, NOVEMBER);
        assertThat(DataRefreshService.newerRecord(other, loaded)).isEqualTo(loaded);
    }

    @Test
    void aNewerCopyOrAnotherReleaseIsImported() {
        assertThat(DataRefreshService.sameAsLoaded(
                state(NAME, "\"7000-403cd4\"", 4_209_876L, NOVEMBER.plusSeconds(86_400)), LOADED)).isNull();
        assertThat(DataRefreshService.sameAsLoaded(
                state("FoodData_Central_foundation_food_csv_2027-04-29.zip", null, 4_209_875L, OCTOBER), LOADED)).isNull();
        // a dataset the plain importer loaded is known by name only: nothing to compare, so it is imported
        assertThat(DataRefreshService.sameAsLoaded(state(NAME, null, 4_209_875L, NOVEMBER),
                Map.of("fdc_foundation", state(NAME, null, null, null)))).isNull();
    }
}
