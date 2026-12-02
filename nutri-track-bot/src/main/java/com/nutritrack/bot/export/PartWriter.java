package com.nutritrack.bot.export;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Writes one export file (a "part") to a temporary file, table by table, row by row. Cells are {@code null}
 * (empty), {@link String}, {@link Number} or {@link java.time.LocalDate}.
 */
interface PartWriter {

    /** Starts a table (CSV file in the zip / sheet) and writes its header row. */
    void startTable(ExportTable table) throws IOException;

    void row(List<?> cells) throws IOException;

    /**
     * An upper bound of the bytes one row adds to the file: the uncompressed size of its CSV text / sheet XML.
     * Both formats are deflate-compressed, so the file grows by at most this much (plus a few bytes).
     */
    long estimate(List<?> cells);

    /** Writes the about lines (README.txt / about sheet), closes the file and returns it. */
    Path finish(List<String> about) throws IOException;

    /** Discards the part (deletes the temporary files); safe after {@link #finish}. */
    void abort();
}
