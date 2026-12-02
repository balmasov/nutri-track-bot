package com.nutritrack.bot.barcode.label;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ServingInputTest {

    @Test
    void householdTextUsesTheMetricAmountInParentheses() {
        assertThat(ServingInput.parse("1/4 cup (40g)")).contains(new ServingInput.Serving(40, "g", "1/4 cup (40g)"));
        assertThat(ServingInput.parse("1 can (355 mL)")).contains(new ServingInput.Serving(355, "ml", "1 can (355 mL)"));
        assertThat(ServingInput.parse("8 fl oz (240 mL)")).contains(new ServingInput.Serving(240, "ml", "8 fl oz (240 mL)"));
    }

    @Test
    void unitsAreConverted() {
        assertThat(ServingInput.parse("1 oz")).contains(new ServingInput.Serving(28.3, "g", "1 oz"));
        assertThat(ServingInput.parse("8 fl oz")).contains(new ServingInput.Serving(236.6, "ml", "8 fl oz"));
        assertThat(ServingInput.parse("30 г")).contains(new ServingInput.Serving(30, "g", "30 г"));
        assertThat(ServingInput.parse("28")).contains(new ServingInput.Serving(28, "g", "28 g"));
    }

    @Test
    void rejectsTextWithoutAnAmount() {
        assertThat(ServingInput.parse("1 cup")).isEmpty();
        assertThat(ServingInput.parse("0 g")).isEmpty();
        assertThat(ServingInput.parse("")).isEmpty();
    }
}
