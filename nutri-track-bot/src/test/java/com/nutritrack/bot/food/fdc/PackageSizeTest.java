package com.nutritrack.bot.food.fdc;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Real {@code package_weight} values of the FDC Branded release. */
class PackageSizeTest {

    @Test
    void metricAmountWins() {
        assertThat(PackageSize.parse("15 OZ/425 g", "g")).isEqualTo(425.0);
        assertThat(PackageSize.parse("6 oz/170 g", "g")).isEqualTo(170.0);
        assertThat(PackageSize.parse("425 GRM", "g")).isEqualTo(425.0);
        assertThat(PackageSize.parse("1.5 kg", "g")).isEqualTo(1500.0);
    }

    @Test
    void usUnitsAreConverted() {
        assertThat(PackageSize.parse("6 ONZ", "g")).isCloseTo(170.1, within(0.05));
        assertThat(PackageSize.parse("1 LBR", "g")).isCloseTo(453.6, within(0.05));
        assertThat(PackageSize.parse("15 ONZ", "g")).isCloseTo(425.2, within(0.05));
    }

    @Test
    void liquidsInMillilitres() {
        assertThat(PackageSize.parse("355 MLT", "ml")).isEqualTo(355.0);
        assertThat(PackageSize.parse("2 L", "ml")).isEqualTo(2000.0);
        assertThat(PackageSize.parse("20 FOZ", "ml")).isCloseTo(591.5, within(0.05));
        assertThat(PackageSize.parse("12 fl oz/355 mL", "ml")).isEqualTo(355.0);
        assertThat(PackageSize.parse("12 x 355 ml", "ml")).isEqualTo(4260.0);
    }

    @Test
    void unknownOrWrongDimensionIsNull() {
        assertThat(PackageSize.parse(null, "g")).isNull();
        assertThat(PackageSize.parse("", "g")).isNull();
        assertThat(PackageSize.parse("1 EA", "g")).isNull();
        assertThat(PackageSize.parse("355 ml", "g")).isNull();
        assertThat(PackageSize.parse("0 g", "g")).isNull();
    }
}
