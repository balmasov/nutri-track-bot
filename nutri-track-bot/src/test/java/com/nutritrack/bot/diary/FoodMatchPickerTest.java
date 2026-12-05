package com.nutritrack.bot.diary;

import com.nutritrack.bot.food.model.FoodItem;
import com.nutritrack.bot.food.model.FoodSource;
import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import com.nutritrack.bot.food.search.FoodHit;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FoodMatchPickerTest {

    @Test
    void singleHitOrBetterBucketIsConfident() {
        FoodHit kefir = hit(1, PrepState.UNKNOWN, FoodHit.ALIAS_EXACT);
        assertThat(FoodMatchPicker.pick(List.of(kefir), null)).hasValue(kefir);
        FoodHit other = hit(2, PrepState.UNKNOWN, FoodHit.NAME);
        assertThat(FoodMatchPicker.pick(List.of(kefir, other), null)).hasValue(kefir);
    }

    @Test
    void tiesAreAmbiguousUnlessTheRequestedStateIsUnique() {
        FoodHit cooked = hit(1, PrepState.COOKED, FoodHit.ALIAS_EXACT);
        FoodHit dry = hit(2, PrepState.DRY, FoodHit.ALIAS_EXACT);
        FoodHit unknown = hit(3, PrepState.UNKNOWN, FoodHit.ALIAS_EXACT);
        assertThat(FoodMatchPicker.pick(List.of(cooked, dry, unknown), null)).isEmpty();
        assertThat(FoodMatchPicker.pick(List.of(cooked, dry, unknown), PrepState.COOKED)).hasValue(cooked);
        // "raw" also accepts dry foods, and two cooked variants stay ambiguous
        assertThat(FoodMatchPicker.pick(List.of(dry, cooked), PrepState.RAW)).hasValue(dry);
        FoodHit cooked2 = hit(4, PrepState.COOKED, FoodHit.ALIAS_EXACT);
        assertThat(FoodMatchPicker.pick(List.of(cooked, cooked2), PrepState.COOKED)).isEmpty();
        assertThat(FoodMatchPicker.pick(List.of(), null)).isEmpty();
    }

    private static FoodHit hit(long id, PrepState state, int match) {
        return new FoodHit(new FoodItem(id, FoodSource.FDC_SR_LEGACY, String.valueOf(id), "food " + id, null, state, null,
                "g", Nutrients.EMPTY, 1008, 4, true), match);
    }
}
