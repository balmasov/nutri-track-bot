package com.nutritrack.bot.diary.model;

import java.util.Collection;

/** Sum of entry snapshots. A value is null only if no entry has it; {@code incomplete} if some entries lack one. */
public record Totals(Double kcal, Double protein, Double fat, Double carbs, boolean incomplete) {

    public static Totals of(Collection<DiaryEntry> entries) {
        Sum kcal = new Sum();
        Sum protein = new Sum();
        Sum fat = new Sum();
        Sum carbs = new Sum();
        for (DiaryEntry e : entries) {
            kcal.add(e.kcal());
            protein.add(e.protein());
            fat.add(e.fat());
            carbs.add(e.carbs());
        }
        boolean incomplete = kcal.missing || protein.missing || fat.missing || carbs.missing;
        return new Totals(kcal.value(), protein.value(), fat.value(), carbs.value(), incomplete && !entries.isEmpty());
    }

    private static final class Sum {
        private double total;
        private boolean any;
        private boolean missing;

        void add(Double value) {
            if (value == null) {
                missing = true;
            } else {
                total += value;
                any = true;
            }
        }

        Double value() {
            return any ? total : null;
        }
    }
}
