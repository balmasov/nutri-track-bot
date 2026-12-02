package com.nutritrack.bot.recipe;

import com.nutritrack.bot.food.model.Nutrients;
import com.nutritrack.bot.food.model.PrepState;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

class RecipeMathTest {

    static final Nutrients BUCKWHEAT = new Nutrients(346.0, 11.7, 2.7, 75.0, null, null, null);
    static final Nutrients CHICKEN = new Nutrients(120.0, 22.5, 2.6, 0.0, null, null, null);
    static final Nutrients OIL = new Nutrients(884.0, 0.0, 100.0, 0.0, null, null, null);
    static final Nutrients WATER = new Nutrients(0.0, 0.0, 0.0, 0.0, null, null, null);

    static final List<RecipeMath.Ingredient> POT = List.of(
            new RecipeMath.Ingredient(1, 200, BUCKWHEAT, PrepState.DRY),
            new RecipeMath.Ingredient(2, 400, CHICKEN, PrepState.RAW),
            new RecipeMath.Ingredient(3, 15, OIL, PrepState.UNKNOWN),
            new RecipeMath.Ingredient(4, 500, WATER, PrepState.UNKNOWN));

    @Test
    void totalsAreTheSumOfIngredientsByRawGrams() {
        Nutrients totals = RecipeMath.totals(POT);

        assertThat(totals.kcal()).isCloseTo(2 * 346 + 4 * 120 + 0.15 * 884, within(1e-9));
        assertThat(totals.protein()).isCloseTo(2 * 11.7 + 4 * 22.5, within(1e-9));
        assertThat(totals.fat()).isCloseTo(2 * 2.7 + 4 * 2.6 + 15, within(1e-9));
        assertThat(totals.carbs()).isCloseTo(150, within(1e-9));
    }

    @Test
    void aMissingValueOfOneIngredientMakesTheTotalUnknownNotZero() {
        Nutrients noCarbs = new Nutrients(100.0, 1.0, 1.0, null, null, null, null);
        Nutrients totals = RecipeMath.totals(List.of(new RecipeMath.Ingredient(1, 100, BUCKWHEAT, PrepState.DRY),
                new RecipeMath.Ingredient(2, 100, noCarbs, PrepState.RAW)));

        assertThat(totals.carbs()).isNull();
        assertThat(totals.kcal()).isCloseTo(446, within(1e-9));
    }

    @Test
    void rawTotalLeavesOutZeroCalorieIngredients() {
        assertThat(RecipeMath.rawTotal(POT)).isEqualTo(615.0);
        assertThat(RecipeMath.rawTotal(List.of(new RecipeMath.Ingredient(4, 500, WATER, PrepState.UNKNOWN)))).isNull();
    }

    @Test
    void cookedWeightSubtractsTheTare() {
        assertThat(RecipeMath.cookedWeight(2850, 1250.0)).isEqualTo(1600);
        assertThat(RecipeMath.cookedWeight(1600, null)).isEqualTo(1600);
        assertThatThrownBy(() -> RecipeMath.cookedWeight(1200, 1250.0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RecipeMath.cookedWeight(1250, 1250.0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void per100CookedIsTotalsOverCookedWeight() {
        Nutrients totals = new Nutrients(1600.0, 80.0, 40.0, 200.0, null, null, null);

        Nutrients per100 = RecipeMath.per100Cooked(totals, 1600);

        assertThat(per100.kcal()).isCloseTo(100, within(1e-9));
        assertThat(per100.protein()).isCloseTo(5, within(1e-9));
        assertThat(per100.fat()).isCloseTo(2.5, within(1e-9));
        assertThat(per100.carbs()).isCloseTo(12.5, within(1e-9));
    }

    @Test
    void rawEquivalentIsTheOriginalBotFormula() {
        // README: 150 g raw rice became 370 g; 45 g raw = 111 g cooked
        assertThat(RecipeMath.cookedGramsForRaw(45, 150, 370)).isCloseTo(111, within(1e-9));
        // BotFlowIT legacy expectation: 35 g of 200 → 430 = 75.25 g
        assertThat(RecipeMath.cookedGramsForRaw(35, 200, 430)).isCloseTo(75.25, within(1e-9));
    }

    @Test
    void rawEquivalentPortionHasTheSameShareOfTotals() {
        Nutrients totals = RecipeMath.totals(POT);
        double raw = RecipeMath.rawTotal(POT);
        double cooked = 1600;

        double cookedGrams = RecipeMath.cookedGramsForRaw(70, raw, cooked);
        Nutrients portion = RecipeMath.portion(totals, cookedGrams, cooked);

        assertThat(portion.kcal()).isCloseTo(totals.kcal() * 70 / raw, within(1e-9));
    }

    @Test
    void cookedPortionAndFractionsOfThePot() {
        Nutrients totals = new Nutrients(1600.0, 80.0, 40.0, 200.0, null, null, null);

        assertThat(RecipeMath.portion(totals, 250, 1600).kcal()).isCloseTo(250, within(1e-9));
        assertThat(RecipeMath.fractionGrams(0.25, 1600)).isEqualTo(400);
        assertThat(RecipeMath.portion(totals, RecipeMath.fractionGrams(0.25, 1600), 1600).kcal())
                .isCloseTo(400, within(1e-9));
        assertThat(RecipeMath.portion(totals, RecipeMath.fractionGrams(1.0 / 3, 1600), 1600).protein())
                .isCloseTo(80.0 / 3, within(1e-9));
        assertThat(RecipeMath.portion(totals, RecipeMath.fractionGrams(1, 1600), 1600)).isEqualTo(totals.scale(1.0));
    }

    @Test
    void portionsKeepFullPrecision() {
        Nutrients totals = new Nutrients(1000.0, null, null, null, null, null, null);

        assertThat(RecipeMath.portion(totals, 1, 3).kcal()).isEqualTo(1000.0 / 3);
    }

    @Test
    void singleFoodIgnoresWaterAndCookedFoods() {
        RecipeMath.Ingredient buckwheat = new RecipeMath.Ingredient(1, 100, BUCKWHEAT, PrepState.DRY);
        RecipeMath.Ingredient water = new RecipeMath.Ingredient(4, 300, WATER, PrepState.UNKNOWN);

        assertThat(RecipeMath.singleFood(List.of(buckwheat, water))).contains(buckwheat);
        assertThat(RecipeMath.singleFood(POT)).isEmpty();
        assertThat(RecipeMath.singleFood(List.of(new RecipeMath.Ingredient(5, 100, BUCKWHEAT, PrepState.COOKED)))).isEmpty();
        assertThat(RecipeMath.yield(280, 100)).isCloseTo(2.8, within(1e-9));
    }
}
