package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FoodStateParserTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Rice, white, long-grain, regular, raw, enriched | RAW | ",
            "Rice, white, long-grain, regular, enriched, cooked | COOKED | cooked",
            "Chicken, broilers or fryers, breast, meat only, cooked, roasted | COOKED | roasted",
            "Beans, kidney, mature seeds, cooked, boiled, without salt | COOKED | boiled",
            "Chicken breast, baked, broiled, or roasted, skin not eaten, from raw | COOKED | roasted",
            "Chicken breast, NS as to cooking method, skin eaten | COOKED | ",
            "Pasta, dry, enriched | DRY | ",
            "Buckwheat groats, roasted, dry | DRY | ",
            "Buckwheat groats, roasted, cooked | COOKED | roasted",
            "Peanuts, all types, dry-roasted, with salt | COOKED | roasted",
            "Seeds, sunflower seed kernels, dry roasted, without salt | COOKED | roasted",
            "Rice, white, glutinous, unenriched, uncooked | RAW | ",
            "Soup, chicken noodle, canned, condensed, prepared with equal volume water | PREPARED | ",
            "Peas and carrots, frozen, unprepared | AS_SOLD | ",
            "Eggs, scrambled | COOKED | scrambled",
            "Milk, whole, 3.25% milkfat | UNKNOWN | ",
            "Kefir | UNKNOWN | ",
    })
    void parsesState(String description, PrepState state, String method) {
        FoodStateParser.Parsed parsed = FoodStateParser.parse(description);
        assertThat(parsed.state()).isEqualTo(state);
        assertThat(parsed.method()).isEqualTo(method);
    }

    @Test
    void blankIsUnknown() {
        assertThat(FoodStateParser.parse(" ").state()).isEqualTo(PrepState.UNKNOWN);
        assertThat(FoodStateParser.parse(null).state()).isEqualTo(PrepState.UNKNOWN);
    }

    @Test
    void baseKeyIgnoresStateWordsAndSalt() {
        assertThat(FoodStateParser.baseKey("Rice, white, long-grain, regular, raw, enriched"))
                .isEqualTo(FoodStateParser.baseKey("Rice, white, long-grain, regular, enriched, cooked"));
        assertThat(FoodStateParser.baseKey("Beans, kidney, mature seeds, raw"))
                .isEqualTo(FoodStateParser.baseKey("Beans, kidney, mature seeds, cooked, boiled, without salt"));
        assertThat(FoodStateParser.baseKey("Pasta, dry, enriched"))
                .isEqualTo(FoodStateParser.baseKey("Pasta, cooked, enriched, without added salt"));
    }

    @Test
    void baseKeyKeepsCoatings() {
        assertThat(FoodStateParser.baseKey("Chicken, broilers or fryers, breast, meat and skin, raw"))
                .isNotEqualTo(FoodStateParser.baseKey("Chicken, broilers or fryers, breast, meat and skin, cooked, fried, batter"));
    }
}
