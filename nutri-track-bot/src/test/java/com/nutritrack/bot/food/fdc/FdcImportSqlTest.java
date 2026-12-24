package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.appapi.FoodIdRange;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The statement that writes the foods of a release: where a food's id comes from, and that it never changes. */
class FdcImportSqlTest {

    @ParameterizedTest
    @EnumSource(FdcDataset.class)
    void aNewFoodIsNumberedByItsFdcIdNotByTheSequence(FdcDataset dataset) {
        String sql = FdcImportRepository.upsertFoodsSql(dataset);

        assertThat(sql).contains("INSERT INTO nutri_bot.food (id, source, source_ref,");
        assertThat(sql).contains("SELECT " + FoodIdRange.FDC_ID_BASE + " + s.fdc_id, ?, s.fdc_id::text,");
    }

    @ParameterizedTest
    @EnumSource(FdcDataset.class)
    void aFoodThatIsAlreadyHereKeepsItsId(FdcDataset dataset) {
        String sql = FdcImportRepository.upsertFoodsSql(dataset);

        String update = sql.substring(sql.indexOf("ON CONFLICT (source, source_ref) DO UPDATE SET"));
        assertThat(update).doesNotContainPattern("(?<![a-z_])id\\s*=");
        assertThat(update).doesNotContain("source_ref =");
    }
}
