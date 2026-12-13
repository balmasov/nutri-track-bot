package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FoodIdRangeTest {

    @Test
    void serverFoodIdsMustStayBelowTheAppsUserProductIds() {
        // UserProductService.USER_ID_BASE in the app
        assertThat(FoodIdRange.APP_USER_ID_BASE).isEqualTo(1_000_000_000_000L);

        assertThatCode(() -> FoodIdRange.requireBelowUserIds(0)).doesNotThrowAnyException();
        assertThatCode(() -> FoodIdRange.requireBelowUserIds(999_999_999_999L)).doesNotThrowAnyException();
        assertThatThrownBy(() -> FoodIdRange.requireBelowUserIds(1_000_000_000_000L))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("1000000000000");
        assertThatThrownBy(() -> FoodIdRange.requireBelowUserIds(Long.MAX_VALUE)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void warnsFromHalfOfTheRange() {
        assertThat(FoodIdRange.pastHalf(499_999_999_999L)).isFalse();
        assertThat(FoodIdRange.pastHalf(500_000_000_000L)).isTrue();
    }

    @Test
    void searchNameIsTheNormalizedBrandAndName() {
        // the same text the app's ReferenceDataWriter stores: lower case, ё -> е, punctuation -> space
        assertThat(AppTables.searchName(null, "Buckwheat groats, roasted, dry")).isEqualTo("buckwheat groats roasted dry");
        assertThat(AppTables.searchName("SUN-MAID", "California Golden Raisins")).isEqualTo("sun maid california golden raisins");
    }

    @Test
    void apiChildRowsCarryNoId() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", 7L);
        row.put("food_id", 3L);
        row.put("description", "1 cup");

        assertThat(AppTables.withoutId(row)).containsOnlyKeys("food_id", "description");
        assertThat(row).containsKey("id");
    }

    @Test
    void appTablesKeepTheAppsColumnOrder() {
        assertThat(AppTables.FOOD.columnNames()).startsWith("id", "source", "source_ref", "name_en", "brand", "search_name")
                .endsWith("energy_dense", "superseded_by", "active");
        // search_name is computed, not selected
        assertThat(AppTables.FOOD.select()).doesNotContain("search_name").startsWith("SELECT f.id, f.source");
        assertThat(AppTables.OFF_PRODUCT.columnNames()).endsWith("origin", "package_quantity", "fetched_at");
    }
}
