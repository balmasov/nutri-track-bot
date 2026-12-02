package com.nutritrack.bot.export;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.io.output.CloseShieldOutputStream;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A zip with one {@code <table>.csv} per table (UTF-8 with BOM so Excel shows Cyrillic correctly, comma-separated,
 * CRLF, header row) and {@code README.txt} with the about lines. Rows go straight into the deflater.
 */
final class CsvZipPartWriter implements PartWriter {

    private static final CSVFormat FORMAT = CSVFormat.DEFAULT;
    static final String README = "README.txt";

    private final Path file;
    private final ZipOutputStream zip;
    private CSVPrinter printer;

    CsvZipPartWriter() throws IOException {
        file = Files.createTempFile("nutritrack-export-", ".zip");
        zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(file)), StandardCharsets.UTF_8);
    }

    @Override
    public void startTable(ExportTable table) throws IOException {
        closeEntry();
        zip.putNextEntry(new ZipEntry(table.name() + ".csv"));
        Writer writer = new OutputStreamWriter(CloseShieldOutputStream.wrap(zip), StandardCharsets.UTF_8);
        writer.write('﻿');
        printer = new CSVPrinter(writer, FORMAT);
        printer.printRecord(table.headers());
    }

    @Override
    public void row(List<?> cells) throws IOException {
        printer.printRecord(cells.stream().map(Cells::text).toList());
    }

    @Override
    public long estimate(List<?> cells) {
        long bytes = 2; // CRLF
        for (Object cell : cells) {
            String text = Cells.text(cell);
            long quotes = text.chars().filter(c -> c == '"').count();
            bytes += Cells.utf8Length(text) + quotes + 3; // enclosing quotes and the comma
        }
        return bytes;
    }

    @Override
    public Path finish(List<String> about) throws IOException {
        closeEntry();
        zip.putNextEntry(new ZipEntry(README));
        zip.write(String.join("\r\n", about).concat("\r\n").getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        zip.close();
        return file;
    }

    private void closeEntry() throws IOException {
        if (printer != null) {
            printer.close(); // flushes; the shield keeps the zip open
            printer = null;
            zip.closeEntry();
        }
    }

    @Override
    public void abort() {
        try {
            zip.close();
        } catch (IOException ignored) {
            // the file is deleted anyway
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // temp dir
        }
    }
}
