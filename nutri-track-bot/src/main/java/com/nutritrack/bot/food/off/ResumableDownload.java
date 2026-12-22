package com.nutritrack.bot.food.off;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;

/**
 * A big HTTP file read as one stream that survives broken connections. The Open Food Facts dump (about 14 GB) is
 * imported while it is downloaded, which takes up to hours; when the connection breaks off, ends early or is silent
 * for too long, this asks for the rest ({@code Range}) and goes on where it stopped.
 * <p>
 * The rest must come from the same file: with {@code If-Range} a server whose file changed meanwhile (the dump is
 * made again every day) sends the new one from the start, and the read fails instead of joining two files.
 */
final class ResumableDownload extends InputStream {

    private static final Logger logger = LoggerFactory.getLogger(ResumableDownload.class);

    /** Attempts in a row that bring no byte; the pauses between them add up to about 8 minutes. */
    static final int ATTEMPTS = 10;
    private static final Duration LONGEST_PAUSE = Duration.ofMinutes(1);

    /** Waits between two attempts (tests do not). */
    interface Pause {
        void sleep(Duration duration) throws InterruptedException;
    }

    private final URI uri;
    private final String userAgent;
    private final Duration silence;
    private final Pause pause;

    private InputStream in;
    private long position;
    /** Length of the whole file, or -1 when the server did not say. */
    private long length = -1;
    private String etag;
    private int failures;

    ResumableDownload(String location, String userAgent) throws IOException {
        this(location, userAgent, Duration.ofMinutes(2), duration -> Thread.sleep(duration.toMillis()));
    }

    /**
     * @param silence a connection that sends nothing for this long counts as broken
     */
    ResumableDownload(String location, String userAgent, Duration silence, Pause pause) throws IOException {
        this.uri = URI.create(location);
        this.userAgent = userAgent;
        this.silence = silence;
        this.pause = pause;
        in = connect();
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
    }

    @Override
    public int read(byte[] buffer, int offset, int count) throws IOException {
        if (count == 0) {
            return 0;
        }
        while (true) {
            IOException broken;
            try {
                if (in == null) {
                    in = connect();
                }
                int read = in.read(buffer, offset, count);
                if (read > 0) {
                    position += read;
                    failures = 0;
                    return read;
                }
                if (length < 0 || position >= length) {
                    return -1;
                }
                broken = new IOException("the connection ended after " + position + " of " + length + " bytes");
            } catch (Unusable e) {
                throw e;
            } catch (IOException e) {
                broken = e;
            }
            retry(broken);
        }
    }

    /**
     * What is left of the file, although it may not have arrived yet. GZIPInputStream asks this at the end of a gzip
     * member: 0 would mean that no other member follows, and the import would take the first part for the whole dump.
     */
    @Override
    public int available() throws IOException {
        if (length >= 0) {
            return (int) Math.min(Integer.MAX_VALUE, length - position);
        }
        return in == null ? 0 : in.available();
    }

    private void retry(IOException broken) throws IOException {
        close();
        if (etag == null || ++failures >= ATTEMPTS) {
            // Without an ETag nothing proves that the rest belongs to the same file.
            throw new IOException("Download of " + uri + " broke off at byte " + position + ": " + broken.getMessage(), broken);
        }
        Duration wait = Duration.ofSeconds(1L << Math.min(failures - 1, 10));
        logger.warn("Download of {} broke off at byte {} ({}); going on from there, attempt {} of {}", uri, position,
                broken.getMessage(), failures, ATTEMPTS - 1);
        try {
            pause.sleep(wait.compareTo(LONGEST_PAUSE) > 0 ? LONGEST_PAUSE : wait);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while downloading " + uri, e);
        }
    }

    /** Opens the file at {@link #position}. HttpURLConnection, because it can give up on a silent connection. */
    private InputStream connect() throws IOException {
        HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setConnectTimeout((int) Duration.ofSeconds(30).toMillis());
        connection.setReadTimeout((int) silence.toMillis());
        connection.setRequestProperty("User-Agent", userAgent);
        connection.setRequestProperty("Accept-Encoding", "identity");
        if (position > 0) {
            connection.setRequestProperty("Range", "bytes=" + position + "-");
            connection.setRequestProperty("If-Range", etag);
        }
        int status = connection.getResponseCode();
        if (position == 0 && status == HttpURLConnection.HTTP_OK) {
            length = connection.getContentLengthLong();
            String tag = connection.getHeaderField("ETag");
            // If-Range needs a strong ETag
            etag = tag == null || tag.isBlank() || tag.startsWith("W/") ? null : tag.strip();
            return connection.getInputStream();
        }
        if (position > 0 && status == HttpURLConnection.HTTP_PARTIAL) {
            return connection.getInputStream();
        }
        connection.disconnect();
        if (status >= 500) {
            throw new IOException("HTTP " + status);
        }
        if (position > 0 && status == HttpURLConnection.HTTP_OK) {
            throw new Unusable("Download of " + uri + " broke off at byte " + position
                    + " and the file has changed since; the next refresh starts again");
        }
        throw new Unusable("Download of " + uri + " failed: HTTP " + status);
    }

    @Override
    public void close() {
        if (in != null) {
            try {
                in.close();
            } catch (IOException e) {
                // it was broken anyway
            }
            in = null;
        }
    }

    /** An answer that another attempt would not change. */
    private static final class Unusable extends IOException {
        Unusable(String message) {
            super(message);
        }
    }
}
