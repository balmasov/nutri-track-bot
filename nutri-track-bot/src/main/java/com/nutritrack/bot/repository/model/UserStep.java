package com.nutritrack.bot.repository.model;

public enum UserStep {

    STEEPLES,
    COMMAND,
    /** /settings → "Other time zone": waiting for an IANA time zone id. */
    SETTINGS_TIMEZONE,
    /** Today → "Save meal": waiting for the saved meal's name. */
    SAVED_MEAL_NAMING,
    /** Recipes → New recipe: waiting for the dish name. */
    RECIPE_NAMING,
    /** Building a recipe version: waiting for ingredients ("buckwheat 200 g"). */
    RECIPE_INGREDIENTS,
    /** A recipe without ingredients (weights only): waiting for the raw weight. */
    RECIPE_RAW_WEIGHT,
    /** Waiting for the cooked weight (gross in the chosen cookware, or net). */
    RECIPE_WEIGHT,
    /** Log portion → cooked / raw-equivalent grams: waiting for the amount. */
    RECIPE_PORTION,
    /** /cookware → Add pot: waiting for "name weight". */
    COOKWARE_INPUT,
    /** New pot while weighing a recipe: waiting for "name weight", then back to the weighing. */
    RECIPE_COOKWARE_INPUT,
    /** "Type the digits" after a photo: waiting for the barcode digits. */
    BARCODE_DIGITS,
    /** "Enter g / oz" on a scanned product: waiting for the amount. */
    BARCODE_AMOUNT,
    /** Add a product from the label: waiting for its name. */
    PRODUCT_NAME,
    /** Add a product from the label: waiting for the serving size. */
    PRODUCT_SERVING,
    /** Add a product from the label: waiting for kcal, fat, carbs, protein. */
    PRODUCT_VALUES,
    /** /reminders → Other time: waiting for a time such as 12:45 or 7:30 pm. */
    REMINDER_TIME,
    /** Raw ↔ cooked → "My factor": waiting for the user's factor (cooked ÷ raw weight) of a food. */
    YIELD_FACTOR,
    /** Raw ↔ cooked → "Weigh it once": waiting for the raw weight that goes into a single-ingredient recipe. */
    YIELD_RAW_WEIGHT;

    public static UserStep get(String value) {
        for (UserStep enumConstant : values()) {
            if (enumConstant.name().equalsIgnoreCase(value)) {
                return enumConstant;
            }
        }
        throw new IllegalArgumentException("No enum constant " + value);
    }
}
