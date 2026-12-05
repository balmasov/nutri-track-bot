package com.nutritrack.bot.barcode.label;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LabelInputTest {

    private static final LabelInput.Values EXPECTED = new LabelInput.Values(230, 8, 37, 3);

    @Test
    void fourNumbersInLabelOrder() {
        assertThat(LabelInput.parse("230 8 37 3")).contains(EXPECTED);
        assertThat(LabelInput.parse(" 230, 8, 37, 3 ")).contains(EXPECTED);
        assertThat(LabelInput.parse("230/8/37/3")).contains(EXPECTED);
        assertThat(LabelInput.parse("110 0,5 23 2,5")).contains(new LabelInput.Values(110, 0.5, 23, 2.5));
    }

    @Test
    void labelledValuesInAnyOrder() {
        assertThat(LabelInput.parse("230 kcal fat 8 carbs 37 protein 3")).contains(EXPECTED);
        assertThat(LabelInput.parse("p3 f8 c37 230")).contains(EXPECTED);
        assertThat(LabelInput.parse("calories 230, total fat 8g, total carbohydrate 37g, protein 3g")).contains(EXPECTED);
        assertThat(LabelInput.parse("230 ккал б3 ж8 у37")).contains(EXPECTED);
        assertThat(LabelInput.parse("Белки 3 жиры 8 углеводы 37 калории 230")).contains(EXPECTED);
    }

    @Test
    void incompleteOrAmbiguousInputIsRejected() {
        assertThat(LabelInput.parse("230 8 37")).isEmpty();
        assertThat(LabelInput.parse("230 kcal fat 8")).isEmpty();
        assertThat(LabelInput.parse("230 240 fat 8 carbs 37 protein 3")).isEmpty();
        assertThat(LabelInput.parse("crunchy granola")).isEmpty();
        assertThat(LabelInput.parse(null)).isEmpty();
    }
}
