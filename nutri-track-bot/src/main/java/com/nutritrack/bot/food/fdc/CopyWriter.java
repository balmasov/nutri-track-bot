package com.nutritrack.bot.food.fdc;

import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Streams rows into a table with PostgreSQL {@code COPY ... FROM STDIN (FORMAT csv)}.
 * {@code null} values are written as an unquoted empty field, i.e. SQL NULL.
 */
final class CopyWriter implements AutoCloseable {

    private static final int FLUSH_BYTES = 1 << 20;

    private final CopyIn copyIn;
    private final StringBuilder buffer = new StringBuilder(FLUSH_BYTES + 4096);
    private long rows;
    private boolean finished;

    CopyWriter(Connection connection, String table, String columns) throws SQLException {
        this.copyIn = connection.unwrap(PGConnection.class).getCopyAPI()
                .copyIn("COPY " + table + " (" + columns + ") FROM STDIN WITH (FORMAT csv)");
    }

    void row(Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                buffer.append(',');
            }
            Object value = values[i];
            if (value != null) {
                buffer.append('"').append(value.toString().replace("\"", "\"\"")).append('"');
            }
        }
        buffer.append('\n');
        rows++;
        if (buffer.length() >= FLUSH_BYTES) {
            flush();
        }
    }

    long rows() {
        return rows;
    }

    private void flush() throws SQLException {
        if (!buffer.isEmpty()) {
            byte[] bytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
            copyIn.writeToCopy(bytes, 0, bytes.length);
            buffer.setLength(0);
        }
    }

    /** Sends the remaining rows and ends the COPY. */
    long finish() throws SQLException {
        flush();
        copyIn.endCopy();
        finished = true;
        return rows;
    }

    @Override
    public void close() throws SQLException {
        if (!finished && copyIn.isActive()) {
            copyIn.cancelCopy();
        }
    }
}
