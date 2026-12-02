package com.nutritrack.bot.export;

import java.util.List;

/**
 * One table of an export: a CSV file ({@code <name>.csv}) or an XLSX sheet ({@code <name>}). Column names are
 * stable English identifiers (machine-readable, the same for every language); widths are XLSX hints in characters.
 */
public record ExportTable(String name, List<Column> columns) {

    public record Column(String name, int width) {
    }

    public List<String> headers() {
        return columns.stream().map(Column::name).toList();
    }

    public static Column col(String name) {
        return new Column(name, Math.max(10, name.length() + 2));
    }

    public static Column col(String name, int width) {
        return new Column(name, width);
    }
}
