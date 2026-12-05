package com.nutritrack.bot.export;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * One XLSX workbook written with POI's streaming SXSSF (only a window of rows in memory, the rest in compressed
 * temporary files; inline strings, no shared-strings table): one sheet per table with a bold, frozen header row,
 * dates as date cells ({@code yyyy-mm-dd}), numbers as numeric cells, and an {@code about} sheet at the end.
 */
final class XlsxPartWriter implements PartWriter {

    static final String ABOUT_SHEET = "about";
    private static final int ROW_WINDOW = 200;

    private final SXSSFWorkbook workbook;
    private final CellStyle dateStyle;
    private final CellStyle headerStyle;
    private SXSSFSheet sheet;
    private int rowIndex;
    private Path file;

    XlsxPartWriter() {
        workbook = new SXSSFWorkbook(null, ROW_WINDOW, true, false);
        dateStyle = workbook.createCellStyle();
        dateStyle.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
        Font bold = workbook.createFont();
        bold.setBold(true);
        headerStyle = workbook.createCellStyle();
        headerStyle.setFont(bold);
    }

    @Override
    public void startTable(ExportTable table) {
        sheet = workbook.createSheet(table.name());
        Row header = sheet.createRow(0);
        for (int i = 0; i < table.columns().size(); i++) {
            ExportTable.Column column = table.columns().get(i);
            Cell cell = header.createCell(i);
            cell.setCellValue(column.name());
            cell.setCellStyle(headerStyle);
            sheet.setColumnWidth(i, Math.min(255, column.width()) * 256);
        }
        sheet.createFreezePane(0, 1);
        rowIndex = 1;
    }

    @Override
    public void row(List<?> cells) {
        Row row = sheet.createRow(rowIndex++);
        for (int i = 0; i < cells.size(); i++) {
            Object value = cells.get(i);
            if (value == null) {
                continue;
            }
            Cell cell = row.createCell(i);
            switch (value) {
                case Number n -> cell.setCellValue(n.doubleValue());
                case LocalDate d -> {
                    cell.setCellValue(d);
                    cell.setCellStyle(dateStyle);
                }
                default -> {
                    String text = value.toString();
                    cell.setCellValue(text.length() > Cells.XLSX_MAX_TEXT ? text.substring(0, Cells.XLSX_MAX_TEXT) : text);
                }
            }
        }
    }

    @Override
    public long estimate(List<?> cells) {
        long bytes = 40; // <row r="1048576">…</row>
        for (Object cell : cells) {
            if (cell == null) {
                continue;
            }
            // <c r="XFD1048576" s="1" t="inlineStr"><is><t>…</t></is></c>
            bytes += 64 + (cell instanceof String s ? Cells.xmlLength(s) : Cells.text(cell).length());
        }
        return bytes;
    }

    @Override
    public Path finish(List<String> about) throws IOException {
        SXSSFSheet aboutSheet = workbook.createSheet(ABOUT_SHEET);
        aboutSheet.setColumnWidth(0, 120 * 256);
        for (int i = 0; i < about.size(); i++) {
            aboutSheet.createRow(i).createCell(0).setCellValue(about.get(i));
        }
        file = Files.createTempFile("nutritrack-export-", ".xlsx");
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(file))) {
            workbook.write(out);
        } finally {
            workbook.dispose();
            workbook.close();
        }
        return file;
    }

    @Override
    public void abort() {
        workbook.dispose();
        try {
            workbook.close();
        } catch (IOException ignored) {
            // nothing to keep
        }
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // temp dir
            }
        }
    }
}
