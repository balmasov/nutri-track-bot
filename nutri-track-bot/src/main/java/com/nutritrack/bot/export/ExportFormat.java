package com.nutritrack.bot.export;

import java.util.Arrays;
import java.util.Optional;

/**
 * File format of an export: {@link #CSV} is a zip with one CSV file per table plus {@code README.txt};
 * {@link #XLSX} is one workbook with one sheet per table plus an {@code about} sheet.
 */
public enum ExportFormat {

    CSV("csv", "zip"),
    XLSX("xlsx", "xlsx");

    private final String code;
    private final String extension;

    ExportFormat(String code, String extension) {
        this.code = code;
        this.extension = extension;
    }

    public String code() {
        return code;
    }

    public String extension() {
        return extension;
    }

    public static Optional<ExportFormat> fromCode(String code) {
        return Arrays.stream(values()).filter(f -> f.code.equals(code)).findFirst();
    }
}
