package com.nutritrack.bot.diary.bot;

import com.nutritrack.bot.core.CallbackData;
import com.nutritrack.bot.diary.model.Meal;
import com.nutritrack.bot.food.product.ProductRef;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DraftAndCallbackIdsTest {

    @Test
    void draftRoundTripsThroughCallbackData() {
        Draft draft = new Draft(2_646_170L, 141.7475, Meal.LUNCH, false);
        assertThat(draft.encode()).isEqualTo("2646170_141.7_l");
        assertThat(Draft.decode(draft.encode())).hasValue(new Draft(2_646_170L, 141.7, Meal.LUNCH, false));
        Draft approx = new Draft(1, 250, Meal.SNACK, true);
        assertThat(Draft.decode(approx.encode())).hasValue(approx);
        // the largest ids and amounts still fit Telegram's 64 bytes
        CallbackData data = CallbackData.of(LogBotService.FEATURE, LogBotService.CONFIRM,
                new Draft(Long.MAX_VALUE, 99_999.9, Meal.BREAKFAST, true).encode());
        assertThat(data.encode().length()).isLessThanOrEqualTo(CallbackData.MAX_BYTES);
    }

    @Test
    void draftKeepsAtLeastOneGram() {
        assertThat(new Draft(1, 5, Meal.LUNCH, false).withGrams(-45).grams()).isEqualTo(1);
        assertThat(Draft.decode("1_0_l")).isEmpty();
        assertThat(Draft.decode("x_10_l")).isEmpty();
        assertThat(Draft.decode("1_10_z")).isEmpty();
    }

    @Test
    void servingsAndOpenFoodFactsDrafts() {
        Draft serving = Draft.servings(ProductRef.food(42), 1, Meal.LUNCH);
        assertThat(serving.encode()).isEqualTo("42_1s_l");
        assertThat(Draft.decode("42_1s_l")).hasValue(serving);
        assertThat(Draft.decode("42_0.5s_b")).hasValue(Draft.servings(ProductRef.food(42), 0.5, Meal.BREAKFAST));

        Draft off = Draft.servings(ProductRef.off("70000000017"), 2, Meal.SNACK);
        assertThat(off.encode()).isEqualTo("o70000000017_2s_s");
        assertThat(Draft.decode(off.encode())).hasValue(off);
        Draft offGrams = Draft.grams(ProductRef.off("12345678901234"), 425, Meal.DINNER);
        assertThat(Draft.decode(offGrams.encode())).hasValue(offGrams);
        assertThat(CallbackData.of(LogBotService.FEATURE, LogBotService.CONFIRM,
                new Draft(ProductRef.off("99999999999999"), 99_999.9, false, Meal.BREAKFAST, true).encode())
                .encode().length()).isLessThanOrEqualTo(CallbackData.MAX_BYTES);

        assertThat(serving.withServings(0).amount()).isEqualTo(Draft.MIN_SERVINGS);
        assertThat(serving.withGrams(40).servings()).isFalse();
        assertThat(Draft.decode("o0123_1s_l")).isEmpty();
        assertThat(Draft.decode("oabc_1s_l")).isEmpty();
        assertThat(Draft.decode("42_s_l")).isEmpty();
    }

    @Test
    void datesAndCompoundIds() {
        LocalDate date = LocalDate.of(2026, 12, 2);
        assertThat(CallbackIds.date(date)).isEqualTo("20261202");
        assertThat(CallbackIds.date("20261202")).hasValue(date);
        assertThat(CallbackIds.dateMeal(CallbackIds.dateMeal(date, Meal.DINNER)))
                .hasValue(new CallbackIds.DateMeal(date, Meal.DINNER));
        assertThat(CallbackIds.idAnd("123_-14.2")).hasValue(new CallbackIds.IdAnd(123, "-14.2"));
        assertThat(CallbackIds.idAnd("abc_1")).isEmpty();
    }
}
