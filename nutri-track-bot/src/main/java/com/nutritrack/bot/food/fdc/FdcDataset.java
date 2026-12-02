package com.nutritrack.bot.food.fdc;

import com.nutritrack.bot.food.model.FoodSource;

/** FDC data types the importer loads, in import order. */
public enum FdcDataset {

    SR_LEGACY("sr_legacy_food", "sr_legacy_food.csv", FoodSource.FDC_SR_LEGACY),
    FNDDS("survey_fndds_food", "survey_fndds_food.csv", FoodSource.FDC_FNDDS),
    FOUNDATION("foundation_food", "foundation_food.csv", FoodSource.FDC_FOUNDATION),
    BRANDED("branded_food", "branded_food.csv", FoodSource.FDC_BRANDED);

    private final String dataType;
    private final String markerFile;
    private final FoodSource source;

    FdcDataset(String dataType, String markerFile, FoodSource source) {
        this.dataType = dataType;
        this.markerFile = markerFile;
        this.source = source;
    }

    /** Value of {@code food.data_type} in food.csv. */
    public String dataType() {
        return dataType;
    }

    /** The data-type specific file whose presence identifies the dataset in an archive. */
    public String markerFile() {
        return markerFile;
    }

    public FoodSource source() {
        return source;
    }

    /**
     * Foundation foods are lab-analyzed but often incomplete: they are only used when energy, protein,
     * fat and carbohydrate are all present; otherwise the SR Legacy / FNDDS values stay in use.
     */
    public boolean requiresCompleteMacros() {
        return this == FOUNDATION;
    }
}
