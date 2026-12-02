package com.nutritrack.bot.food.fdc;

/** Outcome of importing one FDC dataset. */
public record FdcImportReport(FdcDataset dataset,
                              String location,
                              long stagedFoods,
                              long stagedNutrients,
                              long stagedPortions,
                              long duplicatesDropped,
                              int upserted,
                              int skipped,
                              int deactivated) {

    @Override
    public String toString() {
        return dataset + ": staged " + stagedFoods + " foods, " + stagedNutrients + " nutrient values, "
                + stagedPortions + " portions; upserted " + upserted + ", skipped " + skipped
                + " (no energy" + (dataset.requiresCompleteMacros() ? " or incomplete macros" : "")
                + (dataset == FdcDataset.BRANDED ? " or implausible values" : "") + "), "
                + "deactivated " + deactivated
                + (duplicatesDropped > 0 ? ", GTIN duplicates dropped " + duplicatesDropped : "");
    }
}
