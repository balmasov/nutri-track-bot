package com.nutritrack.bot.food.off;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** A server that breaks off, goes silent or changes the file in the middle of a download. */
class ResumableDownloadTest {

    private static final int SIZE = 300_000;

    private final byte[] file = new byte[SIZE];
    private final List<String> ranges = new ArrayList<>();
    private final List<Duration> pauses = new ArrayList<>();
    private HttpServer server;

    /** How the n-th request (from 0) is answered. */
    private interface Answer {
        void send(int request, HttpExchange exchange, int from) throws IOException;
    }

    private volatile Answer answer = (request, exchange, from) -> send(exchange, from, SIZE, "\"v1\"");

    @BeforeEach
    void startServer() throws IOException {
        new Random(7).nextBytes(file);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/dump", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            int request;
            synchronized (ranges) {
                request = ranges.size();
                ranges.add(range);
            }
            try {
                answer.send(request, exchange, range == null ? 0
                        : Integer.parseInt(range.substring("bytes=".length(), range.length() - 1)));
            } finally {
                exchange.close();
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    /** Announces everything from {@code from} on and sends it up to {@code until}. */
    private void send(HttpExchange exchange, int from, int until, String etag) throws IOException {
        exchange.getResponseHeaders().set("ETag", etag);
        String ifRange = exchange.getRequestHeaders().getFirst("If-Range");
        boolean partial = from > 0 && etag.equals(ifRange);
        int start = partial ? from : 0;
        exchange.sendResponseHeaders(partial ? 206 : 200, SIZE - start);
        exchange.getResponseBody().write(file, start, Math.max(0, until - start));
        exchange.getResponseBody().flush();
    }

    private ResumableDownload open() throws IOException {
        return new ResumableDownload("http://127.0.0.1:" + server.getAddress().getPort() + "/dump", "test",
                Duration.ofMillis(500), pauses::add);
    }

    private byte[] readAll() throws IOException {
        try (InputStream in = open()) {
            return in.readAllBytes();
        }
    }

    @Test
    void anUnbrokenDownloadIsOneRequest() throws IOException {
        assertThat(readAll()).isEqualTo(file);
        assertThat(ranges).containsExactly((String) null);
    }

    @Test
    void aBrokenConnectionGoesOnWhereItStopped() throws IOException {
        answer = (request, exchange, from) -> send(exchange, from, Math.min(SIZE, from + 100_000), "\"v1\"");

        assertThat(readAll()).isEqualTo(file);
        assertThat(ranges).startsWith(null, "bytes=100000-").hasSizeGreaterThanOrEqualTo(3);
        assertThat(pauses).allMatch(Duration.ofSeconds(1)::equals); // every attempt brought something
    }

    @Test
    void aSilentConnectionCountsAsBroken() throws IOException {
        answer = (request, exchange, from) -> {
            send(exchange, from, request == 0 ? 50_000 : SIZE, "\"v1\"");
            if (request == 0) {
                sleep(1500);
            }
        };

        assertThat(readAll()).isEqualTo(file);
        assertThat(ranges).containsExactly(null, "bytes=50000-");
    }

    @Test
    void aServerErrorIsTriedAgainAndAfterTooManyTheDownloadFails() throws IOException {
        answer = (request, exchange, from) -> {
            if (request == 1 || request == 2) {
                exchange.sendResponseHeaders(503, -1);
            } else {
                send(exchange, from, request == 0 ? 1000 : SIZE, "\"v1\"");
            }
        };
        assertThat(readAll()).isEqualTo(file);
        assertThat(pauses).containsExactly(Duration.ofSeconds(1), Duration.ofSeconds(2), Duration.ofSeconds(4));

        pauses.clear();
        ranges.clear();
        answer = (request, exchange, from) -> {
            if (request == 0) {
                send(exchange, 0, 1000, "\"v1\"");
            } else {
                exchange.sendResponseHeaders(503, -1);
            }
        };
        assertThatThrownBy(this::readAll).isInstanceOf(IOException.class)
                .hasMessageContaining("broke off at byte 1000").hasMessageContaining("HTTP 503");
        assertThat(pauses).hasSize(ResumableDownload.ATTEMPTS - 1);
        assertThat(pauses).last().isEqualTo(Duration.ofMinutes(1));
    }

    @Test
    void everyMemberOfAGzipFileIsRead() throws IOException {
        // Several gzip files in a row are one gzip file; the connection breaks exactly between the two.
        byte[] first = gzip("first ".repeat(1000));
        byte[] second = gzip("second ".repeat(1000));
        byte[] both = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, both, first.length, second.length);
        answer = (request, exchange, from) -> {
            exchange.getResponseHeaders().set("ETag", "\"v1\"");
            exchange.sendResponseHeaders(from > 0 ? 206 : 200, both.length - from);
            exchange.getResponseBody().write(both, from, (request == 0 ? first.length : both.length) - from);
        };

        try (InputStream in = new GZIPInputStream(open())) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.US_ASCII))
                    .isEqualTo("first ".repeat(1000) + "second ".repeat(1000));
        }
        assertThat(ranges).containsExactly(null, "bytes=" + first.length + "-");
    }

    private static byte[] gzip(String text) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(text.getBytes(StandardCharsets.US_ASCII));
        }
        return bytes.toByteArray();
    }

    @Test
    void aFileThatChangedMeanwhileIsNotJoinedWithTheOldOne() {
        answer = (request, exchange, from) -> send(exchange, from, request == 0 ? 1000 : SIZE, request == 0 ? "\"v1\"" : "\"v2\"");

        assertThatThrownBy(this::readAll).isInstanceOf(IOException.class).hasMessageContaining("the file has changed since");
        assertThat(ranges).hasSize(2);
    }

    @Test
    void withoutAnEtagNothingIsJoined() {
        answer = (request, exchange, from) -> send(exchange, from, 1000, "W/\"weak\"");

        assertThatThrownBy(this::readAll).isInstanceOf(IOException.class).hasMessageContaining("broke off at byte 1000");
        assertThat(ranges).hasSize(1);
    }

    @Test
    void aMissingFileFailsAtOnce() {
        answer = (request, exchange, from) -> exchange.sendResponseHeaders(404, -1);

        assertThatThrownBy(this::open).isInstanceOf(IOException.class).hasMessageContaining("HTTP 404");
        assertThat(Arrays.asList(ranges.toArray())).hasSize(1);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
