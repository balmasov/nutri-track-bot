package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PortionDescriptionsTest {

    @Test
    void fnddsUsesPortionDescriptionAndIgnoresTheNumericModifier() {
        assertThat(PortionDescriptions.describe(null, "undetermined", "1 cup", "10205")).isEqualTo("1 cup");
    }

    @Test
    void srLegacyCombinesAmountAndModifier() {
        assertThat(PortionDescriptions.describe("1", "undetermined", null, "cup, chopped or diced"))
                .isEqualTo("1 cup, chopped or diced");
        assertThat(PortionDescriptions.describe("0.5", "undetermined", "", "breast, bone and skin removed"))
                .isEqualTo("0.5 breast, bone and skin removed");
    }

    @Test
    void foundationCombinesAmountUnitAndModifier() {
        assertThat(PortionDescriptions.describe("1.0", "cup", null, "drained")).isEqualTo("1 cup drained");
        assertThat(PortionDescriptions.describe("2.0", "tablespoon", "", "")).isEqualTo("2 tablespoon");
    }

    @Test
    void nothingButANumberIsNoPortion() {
        assertThat(PortionDescriptions.describe("1.0", "undetermined", null, null)).isNull();
        assertThat(PortionDescriptions.describe("1", null, null, "90000")).isNull();
    }
}
