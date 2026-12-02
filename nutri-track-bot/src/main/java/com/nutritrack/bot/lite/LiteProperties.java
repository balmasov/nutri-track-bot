package com.nutritrack.bot.lite;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code lite.*}: lite mode (prompt 07).
 *
 * @param energyDenseKcal     a food, product (per 100 g/ml) or recipe (per 100 g cooked) is energy-dense from
 *                            this many kcal; the same value is the Flyway placeholder of V8
 * @param offerMinDaysOfUse   the lite-mode offer needs a first logged day at least this many days ago
 * @param offerWindowDays     the offer looks at this many days before today
 * @param offerMinMissedDays  ... of which at least this many have no entries
 */
@ConfigurationProperties(prefix = "lite")
public record LiteProperties(
        @DefaultValue("250") double energyDenseKcal,
        @DefaultValue("7") int offerMinDaysOfUse,
        @DefaultValue("7") int offerWindowDays,
        @DefaultValue("3") int offerMinMissedDays) {

    public LiteOfferRule offerRule() {
        return new LiteOfferRule(offerMinDaysOfUse, offerWindowDays, offerMinMissedDays);
    }

    /** Whether {@code kcalPer100} (per 100 g, or per 100 g cooked for a recipe) is energy-dense; unknown is not. */
    public boolean energyDense(Double kcalPer100) {
        return EnergyDensity.energyDense(kcalPer100, energyDenseKcal);
    }
}
