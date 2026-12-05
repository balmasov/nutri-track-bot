package com.nutritrack.shared.food.model

/**
 * Where a nutrition value comes from, with its confidence tier (higher is better):
 * `foundation > sr_legacy = fndds > branded > off > user`.
 */
enum class FoodSource(val dbValue: String, val confidence: Int, val generic: Boolean) {
    FDC_FOUNDATION("fdc_foundation", 5, true),
    FDC_SR_LEGACY("fdc_sr_legacy", 4, true),
    FDC_FNDDS("fdc_fndds", 4, true),
    FDC_BRANDED("fdc_branded", 3, false),
    OFF("off", 2, false),
    USER("user", 1, false),
    LABEL_OCR("label_ocr", 1, false),
    AI_ESTIMATE("ai_estimate", 0, false);

    companion object {
        fun fromDb(value: String): FoodSource =
            entries.firstOrNull { it.dbValue == value } ?: throw IllegalArgumentException("Unknown food source $value")
    }
}

/** Preparation state of a food as described by its source. */
enum class PrepState {
    RAW, DRY, COOKED, AS_SOLD, PREPARED, UNKNOWN;

    val dbValue: String get() = name.lowercase()

    /** Raw or dry: the uncooked side of a raw/cooked pair. */
    val uncooked: Boolean get() = this == RAW || this == DRY

    companion object {
        fun fromDb(value: String?): PrepState = entries.firstOrNull { it.dbValue == value } ?: UNKNOWN
    }
}
