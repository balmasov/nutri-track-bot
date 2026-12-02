package com.nutritrack.bot.export;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Streams the tables of one export into files of at most {@code maxFileBytes}: before a row is written, its
 * {@linkplain PartWriter#estimate size bound} is added to the current part; when the part would exceed its budget
 * (the cap minus a reserve for the about lines and the zip/XLSX package), the part is finished and the same table
 * continues, header row included, in a new part. A sheet also never exceeds Excel's row limit.
 * Each part gets its own about lines (with the Open Food Facts attribution when the part contains such rows).
 */
final class ExportFileWriter {

    /** Excel allows 1,048,576 rows per sheet (header included). */
    static final int MAX_ROWS_PER_TABLE = 1_048_575;

    /** What the about lines of a part depend on. */
    record PartInfo(int number, boolean split, boolean containsOff) {
    }

    interface About {
        List<String> lines(PartInfo part);
    }

    private final Supplier<PartWriter> parts;
    private final long budget;
    private final About about;
    private final List<Path> finished = new ArrayList<>();

    private PartWriter part;
    private long partBytes;
    private boolean partHasRows;
    private boolean partContainsOff;
    private ExportTable table;
    private int tableRows;

    ExportFileWriter(Supplier<PartWriter> parts, long maxFileBytes, About about) {
        this.parts = parts;
        this.budget = maxFileBytes - Math.min(64 * 1024, maxFileBytes / 4);
        this.about = about;
    }

    static ExportFileWriter of(ExportFormat format, long maxFileBytes, About about) {
        return new ExportFileWriter(() -> switch (format) {
            case CSV -> {
                try {
                    yield new CsvZipPartWriter();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            case XLSX -> new XlsxPartWriter();
        }, maxFileBytes, about);
    }

    /** Starts the next table (in the current part). */
    void start(ExportTable table) throws IOException {
        this.table = table;
        if (part == null) {
            part = parts.get();
        }
        startTableInPart();
    }

    /** Writes a row of the current table; {@code off}: the row holds Open Food Facts data (attribution). */
    void row(List<?> cells, boolean off) throws IOException {
        long size = part.estimate(cells);
        if (partHasRows && (partBytes + size > budget || tableRows >= MAX_ROWS_PER_TABLE)) {
            finishPart(true);
            part = parts.get();
            startTableInPart();
        }
        part.row(cells);
        partBytes += size;
        partHasRows = true;
        partContainsOff |= off;
        tableRows++;
    }

    /** Finishes the last part; returns every file in order. */
    List<Path> finish() throws IOException {
        if (part != null) {
            finishPart(false);
        }
        return List.copyOf(finished);
    }

    /** Deletes everything written so far. */
    void abort() {
        if (part != null) {
            part.abort();
            part = null;
        }
        for (Path file : finished) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // temp dir
            }
        }
        finished.clear();
    }

    private void startTableInPart() throws IOException {
        part.startTable(table);
        partBytes += part.estimate(table.headers());
        tableRows = 0;
    }

    private void finishPart(boolean rollover) throws IOException {
        int number = finished.size() + 1;
        boolean split = rollover || number > 1;
        PartWriter current = part;
        part = null;
        finished.add(current.finish(about.lines(new PartInfo(number, split, partContainsOff))));
        partBytes = 0;
        partHasRows = false;
        partContainsOff = false;
    }
}
