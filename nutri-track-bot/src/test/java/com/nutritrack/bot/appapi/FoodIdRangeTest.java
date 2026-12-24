package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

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
    void anFdcFoodHasTheSameIdInEveryDatabase() {
        // The base must never change: packs and phones already hold these ids.
        assertThat(FoodIdRange.FDC_ID_BASE).isEqualTo(10_000_000_000L);
        assertThat(FoodIdRange.fdcFoodId(1)).isEqualTo(10_000_000_001L);
        assertThat(FoodIdRange.fdcFoodId(2_708_402)).isEqualTo(10_002_708_402L);

        // Far above anything a database's own sequence has given out, below the app's own products, and below
        // the half of the range that makes the startup check warn.
        long highest = FoodIdRange.fdcFoodId(100_000_000);
        assertThatCode(() -> FoodIdRange.requireBelowUserIds(highest)).doesNotThrowAnyException();
        assertThat(FoodIdRange.pastHalf(highest)).isFalse();

        assertThatThrownBy(() -> FoodIdRange.fdcFoodId(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FoodIdRange.fdcFoodId(-5)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FoodIdRange.fdcFoodId(FoodIdRange.APP_USER_ID_BASE - FoodIdRange.FDC_ID_BASE))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aSourceHasOneBlockOfIdsAndAKeyNeverLeavesIt() {
        assertThat(FoodIdRange.BLOCK_SIZE).isEqualTo(1_000_000_000L);
        assertThat(FoodIdRange.Block.FDC.number()).isEqualTo(10);
        assertThat(FoodIdRange.Block.FDC.base()).isEqualTo(FoodIdRange.FDC_ID_BASE);

        // The last key of the block, and the first one that would be a food of the next source (block 11).
        assertThat(FoodIdRange.fdcFoodId(999_999_999)).isEqualTo(10_999_999_999L);
        assertThatThrownBy(() -> FoodIdRange.fdcFoodId(1_000_000_000))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("FDC").hasMessageContaining("1000000000");

        assertThat(FoodIdRange.Block.FDC.holds(10_000_000_001L)).isTrue();
        assertThat(FoodIdRange.Block.FDC.holds(10_999_999_999L)).isTrue();
        assertThat(FoodIdRange.Block.FDC.holds(10_000_000_000L)).isFalse(); // the base itself is nobody's id
        assertThat(FoodIdRange.Block.FDC.holds(11_000_000_000L)).isFalse();
        assertThat(FoodIdRange.Block.FDC.holds(2_708_402)).isFalse(); // an id of the sequence
    }

    /** Holds for every source that is added later, without a change here. */
    @Test
    void noTwoSourcesShareABlockAndEveryBlockIsBetweenTheSequenceAndTheAppsOwnIds() {
        Set<Integer> numbers = new HashSet<>();
        for (FoodIdRange.Block block : FoodIdRange.Block.values()) {
            assertThat(numbers.add(block.number())).as("block %s of %s is taken", block.number(), block).isTrue();
            assertThat(block.number()).as("%s: blocks below belong to the sequence", block)
                    .isGreaterThanOrEqualTo(FoodIdRange.FIRST_SOURCE_BLOCK);
            assertThat(block.base()).isEqualTo(block.number() * FoodIdRange.BLOCK_SIZE);

            long first = block.id(1);
            long last = block.id(FoodIdRange.BLOCK_SIZE - 1);
            assertThat(first).isEqualTo(block.base() + 1);
            assertThat(block.holds(first) && block.holds(last)).isTrue();
            assertThatCode(() -> FoodIdRange.requireBelowUserIds(last)).doesNotThrowAnyException();
            assertThat(FoodIdRange.pastHalf(last)).as("%s reaches the half of the range", block).isFalse();
            for (FoodIdRange.Block other : FoodIdRange.Block.values()) {
                if (other != block) {
                    assertThat(other.holds(first) || other.holds(last)).as("%s overlaps %s", block, other).isFalse();
                }
            }
        }
        // What is released never moves: phones and published packs hold these ids.
        assertThat(FoodIdRange.Block.valueOf("FDC").number()).isEqualTo(10);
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
