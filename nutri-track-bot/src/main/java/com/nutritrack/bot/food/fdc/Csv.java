package com.nutritrack.bot.food.fdc;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/** Small helpers for the FDC CSV files (RFC 4180, header row, every field quoted). */
final class Csv {

    private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder()
            .setHeader()
            .setSkipHeaderRecord(true)
            .setIgnoreSurroundingSpaces(false)
            .get();

    private Csv() {
    }

    static CSVParser parse(Reader reader) throws IOException {
        return CSVParser.parse(reader, FORMAT);
    }

    /** The field, or null when the column does not exist or the value is blank. */
    static String text(CSVRecord record, String column) {
        if (!record.isMapped(column) || !record.isSet(column)) {
            return null;
        }
        String value = record.get(column);
        return value == null || value.isBlank() ? null : value.strip();
    }

    static Long longValue(CSVRecord record, String column) {
        String value = text(record, column);
        if (value == null) {
            return null;
        }
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static Integer intValue(CSVRecord record, String column) {
        Long value = longValue(record, column);
        return value == null ? null : Math.toIntExact(value);
    }

    /** Decimal as written in the file (keeps the source precision), null if blank or not a number. */
    static BigDecimal decimal(CSVRecord record, String column) {
        String value = text(record, column);
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static LocalDate date(CSVRecord record, String column) {
        String value = text(record, column);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value.length() > 10 ? value.substring(0, 10) : value);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
