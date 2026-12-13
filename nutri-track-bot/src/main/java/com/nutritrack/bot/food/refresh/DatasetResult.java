package com.nutritrack.bot.food.refresh;

/**
 * What a refresh did with one dataset.
 *
 * @param dataset         {@code fdc_sr_legacy}, {@code fdc_fndds}, {@code fdc_foundation}, {@code fdc_branded}
 *                        or {@code off}
 * @param source          the file looked at
 * @param rowsNew         rows the import added (null when nothing was imported)
 * @param rowsUpdated     rows the import refreshed
 * @param rowsDeactivated FDC: foods that left the release (kept with {@code active = false});
 *                        Open Food Facts: rows of earlier dumps that were removed
 */
public record DatasetResult(String dataset, SourceState source, Outcome outcome, Integer rowsNew, Integer rowsUpdated,
                            Integer rowsDeactivated, String note) {

    public static final String OFF = "off";

    public enum Outcome {
        IMPORTED, UNCHANGED, FAILED;

        public String dbValue() {
            return name().toLowerCase();
        }
    }

    public static DatasetResult unchanged(String dataset, SourceState source, String note) {
        return new DatasetResult(dataset, source, Outcome.UNCHANGED, null, null, null, note);
    }

    public static DatasetResult failed(String dataset, SourceState source, String error) {
        return new DatasetResult(dataset, source, Outcome.FAILED, null, null, null, error);
    }

    /** "fdc_branded imported FoodData_…zip (+12 new, 340 updated, 3 deactivated)". */
    public String summary() {
        String text = dataset + " " + outcome.dbValue() + " " + source.fileName();
        if (outcome == Outcome.IMPORTED) {
            text += " (+" + rowsNew + " new, " + rowsUpdated + " updated, " + rowsDeactivated + " deactivated)";
        } else if (note != null) {
            text += " (" + note + ")";
        }
        return text;
    }
}
