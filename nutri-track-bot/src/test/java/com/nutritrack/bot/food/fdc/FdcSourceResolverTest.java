package com.nutritrack.bot.food.fdc;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Downloads against a local server that answers like a real one, and like a broken one. */
class FdcSourceResolverTest {

    private static final String NAME = "FoodData_Central_foundation_food_csv_2026-10-29.zip";

    @TempDir
    Path cache;

    private HttpServer server;
    private final List<String> acceptEncodings = new ArrayList<>();
    /** What the next GET gets: status line length, headers and body are up to the test. */
    private volatile Responder responder;

    interface Responder {
        void respond(HttpExchange exchange) throws IOException;
    }

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/fdc-datasets/", exchange -> {
            acceptEncodings.add(String.valueOf(exchange.getRequestHeaders().getFirst("Accept-Encoding")));
            try {
                responder.respond(exchange);
            } finally {
                exchange.close();
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private String url() {
        return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort()
                + "/fdc-datasets/" + NAME;
    }

    private FdcSourceResolver resolver() {
        return new FdcSourceResolver(cache);
    }

    @Test
    void theDownloadIsDescribedByTheGetItselfNotByAnEarlierAnnouncement() throws IOException {
        byte[] zip = zip();
        responder = exchange -> {
            exchange.getResponseHeaders().set("ETag", "\"6aff073c-403cd3\"");
            exchange.getResponseHeaders().set("Last-Modified", "Thu, 19 Nov 2026 14:27:08 GMT");
            send(exchange, zip.length, zip);
        };

        FdcSourceResolver.Download download = resolver().fetch(url(), false);

        assertThat(download.downloaded()).isTrue();
        assertThat(download.file()).isEqualTo(cache.resolve(NAME));
        assertThat(Files.readAllBytes(download.file())).isEqualTo(zip);
        assertThat(download.size()).isEqualTo(zip.length);
        assertThat(download.etag()).isEqualTo("\"6aff073c-403cd3\"");
        assertThat(download.lastModified()).isEqualTo(Instant.parse("2026-11-19T14:27:08Z"));
        assertThat(acceptEncodings).containsExactly("identity");
    }

    @Test
    void aBodyEncodedAnywayIsDecodedToTheFile() throws IOException {
        byte[] zip = zip();
        ByteArrayOutputStream gzipped = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(gzipped)) {
            out.write(zip);
        }
        responder = exchange -> {
            // a proxy that compresses anyway: Content-Length counts the compressed bytes, not the file
            exchange.getResponseHeaders().set("Content-Encoding", "gzip");
            send(exchange, gzipped.size(), gzipped.toByteArray());
        };

        FdcSourceResolver.Download download = resolver().fetch(url(), false);

        assertThat(Files.readAllBytes(download.file())).isEqualTo(zip);
        assertThat(download.size()).isEqualTo(zip.length);
    }

    @Test
    void aTransferThatBreaksOffIsRefusedAndLeavesNoFile() {
        byte[] zip = zip();
        responder = exchange -> {
            // announces the whole file, sends half of it and hangs up
            exchange.sendResponseHeaders(200, zip.length);
            OutputStream out = exchange.getResponseBody();
            out.write(zip, 0, zip.length / 2);
            out.flush();
            throw new IOException("connection lost");
        };

        assertThatThrownBy(() -> resolver().fetch(url(), false)).isInstanceOf(IOException.class)
                .hasMessageContaining(NAME);
        assertThat(cache.resolve(NAME)).doesNotExist();
        assertThat(cache.resolve(NAME + ".part")).doesNotExist();
    }

    /** Without a limit the weekly refresh would wait for this connection for ever. */
    @Test
    void aTransferThatFallsSilentIsGivenUp() throws InterruptedException {
        CountDownLatch over = new CountDownLatch(1);
        responder = exchange -> {
            exchange.sendResponseHeaders(200, 100_000);
            exchange.getResponseBody().write(new byte[1000]);
            exchange.getResponseBody().flush();
            try {
                over.await(20, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };
        try {
            assertThatThrownBy(() -> new FdcSourceResolver(cache, Duration.ofMillis(500)).fetch(url(), true))
                    .isInstanceOf(IOException.class).hasMessageContaining("broke off: nothing arrived for");
            assertThat(cache.toFile().list()).isEmpty();
        } finally {
            over.countDown();
        }
    }

    @Test
    void anHttpErrorIsRefused() {
        responder = exchange -> send(exchange, 9, "not found".getBytes(StandardCharsets.UTF_8), 404);

        assertThatThrownBy(() -> resolver().fetch(url(), false)).isInstanceOf(IOException.class)
                .hasMessageContaining("HTTP 404");
        assertThat(cache.resolve(NAME)).doesNotExist();
    }

    @Test
    void aCachedFileIsUsedUnlessADownloadIsForced() throws IOException {
        byte[] zip = zip();
        responder = exchange -> send(exchange, zip.length, zip);
        Files.write(cache.resolve(NAME), new byte[]{1, 2, 3});

        FdcSourceResolver.Download cached = resolver().fetch(url(), false);
        assertThat(cached.downloaded()).isFalse();
        assertThat(cached.size()).isEqualTo(3);
        assertThat(cached.etag()).isNull();
        assertThat(acceptEncodings).isEmpty();

        FdcSourceResolver.Download forced = resolver().fetch(url(), true);
        assertThat(forced.downloaded()).isTrue();
        assertThat(Files.readAllBytes(forced.file())).isEqualTo(zip);
    }

    private static void send(HttpExchange exchange, long length, byte[] body) throws IOException {
        send(exchange, length, body, 200);
    }

    private static void send(HttpExchange exchange, long length, byte[] body, int status) throws IOException {
        exchange.sendResponseHeaders(status, length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(body);
        }
    }

    private static byte[] zip() {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("FoodData_Central_csv/food.csv"));
            zip.write("\"fdc_id\",\"description\"\n\"1\",\"Apple\"\n".repeat(200).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }
}
