package com.nutritrack.bot.food.refresh;

import com.nutritrack.bot.appapi.packs.PackService;
import com.nutritrack.bot.food.refresh.DataRefreshService.Trigger;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The line the operator greps for ({@code deploy/check.sh}, RUNBOOK "Weekly refresh"): its format is a contract. */
class RefreshStatusLineTest {

    private static SourceState file(String name, Long size) {
        return new SourceState("https://example.org/" + name, name, null, size, null);
    }

    private static DatasetResult imported(String dataset, SourceState source) {
        return new DatasetResult(dataset, source, DatasetResult.Outcome.IMPORTED, 1, 2, 3, null);
    }

    @Test
    void aSuccessfulRunNamesWhatWasLoadedAndHowBigItIs() {
        String line = DataRefreshService.statusLine(12, Trigger.SCHEDULE, "success", 4210,
                List.of(imported("fdc_branded", file("branded.zip", 450L)), imported("off", file("off.gz", 14_000L)),
                        DatasetResult.unchanged("fdc_fndds", file("fndds.zip", 99L), null)),
                List.of(new PackService.Published("branded", "2026-12-27.1", 40L),
                        new PackService.Published("off_us", "2026-12-27.1", 30L)), 2_000L, null);

        assertThat(line).isEqualTo("data-refresh status=success run=12 trigger=schedule duration_s=4210 "
                + "imported=fdc_branded,off downloaded_bytes=14450 "
                + "packs=branded:2026-12-27.1:40,off_us:2026-12-27.1:30 database_bytes=2000");
    }

    @Test
    void severalDatasetsOfOneFileCountItsSizeOnceAndAnUnknownSizeIsNoError() {
        SourceState all = file("all.zip", 100L);
        String line = DataRefreshService.statusLine(1, Trigger.MANUAL, "success", 5,
                List.of(imported("fdc_fndds", all), imported("fdc_foundation", all), imported("off", file("off.gz", null))),
                List.of(), 7L, null);

        assertThat(line).contains("downloaded_bytes=100 packs=- ");
    }

    @Test
    void aFailedRunHasItsErrorOnTheSameLine() {
        String line = DataRefreshService.statusLine(13, Trigger.MANUAL, "failed", 9, List.of(), List.of(), null,
                "FDC source \"x\" cannot be used:\n  food.csv is missing");

        assertThat(line).isEqualTo("data-refresh status=failed run=13 trigger=manual duration_s=9 imported=- "
                + "downloaded_bytes=0 packs=- database_bytes=? "
                + "error=\"FDC source 'x' cannot be used: food.csv is missing\"");
    }
}
