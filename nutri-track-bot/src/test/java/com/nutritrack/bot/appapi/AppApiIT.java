package com.nutritrack.bot.appapi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nutritrack.bot.appapi.packs.PackBuilder;
import com.nutritrack.bot.appapi.packs.PackService;
import com.nutritrack.bot.appapi.packs.PackSigner;
import com.nutritrack.bot.appapi.packs.TestPackSigning;
import com.nutritrack.bot.food.fdc.FdcImporter;
import com.nutritrack.bot.support.FdcFixtures;
import com.nutritrack.bot.support.TestTelegramConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * App stage 2, S2-01 part A: the public food API over HTTP on real PostgreSQL with the FDC fixtures.
 * Search in English and Russian, food detail, barcode lookup (FDC, Open Food Facts, not found), the rate
 * limit, the pack endpoints, the access log, and the agreement between the responses and the OpenAPI
 * contract ({@code docs/api/app-food-api.yaml}).
 * <p>
 * Every test talks as a client address of its own (the test connects from loopback, so the
 * {@code X-Forwarded-For} it sends is believed, as behind the reverse proxy): each has a full rate budget.
 */
@Testcontainers
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "bot.mode=none", "off.live.enabled=false",
        "app-api.rate-limit.per-minute=6", "app-api.rate-limit.burst=25",
        "app-api.status.min-supported-version-code=2", "app-api.status.latest-version-code=5"})
@Import({TestTelegramConfig.class, TestPackSigning.Config.class})
class AppApiIT {

    private static final String API = "/api/app/v1";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AtomicInteger CLIENTS = new AtomicInteger();
    private static final Path OPENAPI = Path.of("..", "docs", "api", "app-food-api.yaml");

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    private static Path packsDir;

    @DynamicPropertySource
    static void packsDirectory(DynamicPropertyRegistry registry) throws IOException {
        packsDir = Files.createTempDirectory("app-api-it-packs");
        registry.add("app-api.packs.dir", () -> packsDir.toString());
    }

    @LocalServerPort
    private int port;
    @Autowired
    private TestRestTemplate http;
    @Autowired
    private FdcImporter importer;
    @Autowired
    private PackService packs;
    @Autowired
    private JdbcTemplate jdbc;

    private String client;
    private long dryBuckwheat;
    private long cookedBuckwheat;
    private long raisins;
    private long userProduct;

    @BeforeAll
    void importFixtures() throws Exception {
        importer.importAll(FdcFixtures.all());
        dryBuckwheat = foodId("fdc_sr_legacy", "170685");
        cookedBuckwheat = foodId("fdc_sr_legacy", "170686");
        raisins = jdbc.queryForObject("SELECT food_id FROM nutri_bot.food_barcode WHERE gtin = '41143051603'", Long.class);
        jdbc.update("""
                INSERT INTO nutri_bot.off_product (code, product_name, brands, kcal_100g, protein_100g, fat_100g,
                    carbs_100g, serving_size, serving_quantity, countries_tags, last_modified_t, origin)
                VALUES ('70000000031', 'Test oat bites', 'Acme', 400, 10, 15, 60, '1 pouch (30 g)', 30,
                        'en:united-states', 1733000000, 'dump'),
                       ('5449000000996', 'Cola', 'Example', 42, 0, 0, 10.6, NULL, NULL, 'en:france', NULL, 'api')
                ON CONFLICT (code) DO NOTHING""");
        // A product a bot user added from its label: it lives in the same table and must never be served.
        userProduct = jdbc.queryForObject("""
                INSERT INTO nutri_bot.food (source, source_ref, name_en, kcal_100g, confidence, is_generic)
                VALUES ('user', 'app-api-it', 'Private label product', 123, 1, false) RETURNING id""", Long.class);
        packs.rebuild(Set.of(), Map.of());
    }

    @BeforeEach
    void newClient() {
        client = "198.51.100." + CLIENTS.incrementAndGet();
    }

    // ---- search -------------------------------------------------------------------------------------

    @Test
    void searchInRussianFindsBuckwheat() throws Exception {
        JsonNode body = json(get("/foods/search?q=гречка&lang=ru"));

        assertThat(body.get("foods").size()).isPositive();
        for (JsonNode food : body.get("foods")) {
            assertThat(food.get("name_en").asText()).startsWith("Buckwheat");
        }
        JsonNode first = body.get("foods").get(0);
        assertThat(fieldNames(first)).containsExactlyElementsOf(AppTables.FOOD.columnNames());
        assertThat(first.get("search_name").asText()).startsWith("buckwheat groats");
        assertThat(first.get("is_generic").asInt()).isEqualTo(1);
        assertThat(first.get("active").asInt()).isEqualTo(1);
        assertThat(first.get("kcal_100g").isNumber()).isTrue();
        assertThat(first.get("brand").isNull()).isTrue();
        // a typo still finds it (trigram fallback), and "cooked" in Russian ranks the cooked food first
        assertThat(json(get("/foods/search?q=гречкаа&lang=ru")).get("foods").size()).isPositive();
        assertThat(json(get("/foods/search?q=гречка варёная&lang=ru")).get("foods").get(0).get("state").asText())
                .isEqualTo("cooked");
    }

    @Test
    void searchInEnglishUsesTheBotsRanking() throws Exception {
        JsonNode rice = json(get("/foods/search?q=rice cooked&lang=en")).get("foods");
        assertThat(rice.get(0).get("name_en").asText()).contains("Rice").contains("cooked");
        assertThat(rice.get(0).get("state").asText()).isEqualTo("cooked");

        // branded foods only for a brand word (or "packaged")
        for (JsonNode food : json(get("/foods/search?q=raisins")).get("foods")) {
            assertThat(food.get("source").asText()).isNotEqualTo("fdc_branded");
        }
        JsonNode branded = json(get("/foods/search?q=sun-maid raisins&limit=3")).get("foods");
        assertThat(branded.size()).isBetween(1, 3);
        assertThat(branded.get(0).get("source").asText()).isEqualTo("fdc_branded");
        assertThat(branded.get(0).get("id").asLong()).isEqualTo(raisins);

        assertThat(json(get("/foods/search?q=zzzzqqqq")).get("foods").size()).isZero();
        assertThat(json(get("/foods/search?q=rice&limit=1")).get("foods").size()).isEqualTo(1);
    }

    @Test
    void searchNeverReturnsAUsersLabelProduct() throws Exception {
        for (JsonNode food : json(get("/foods/search?q=private label product")).get("foods")) {
            assertThat(food.get("id").asLong()).isNotEqualTo(userProduct);
        }
    }

    @Test
    void searchRejectsBadParameters() {
        assertError(get("/foods/search?q=r"), HttpStatus.BAD_REQUEST, "bad_query");
        assertError(get("/foods/search?q=   a  "), HttpStatus.BAD_REQUEST, "bad_query");
        assertError(get("/foods/search?q=" + "r".repeat(101)), HttpStatus.BAD_REQUEST, "bad_query");
        assertError(get("/foods/search?q=rice&lang=de"), HttpStatus.BAD_REQUEST, "bad_lang");
        assertError(get("/foods/search?q=rice&limit=51"), HttpStatus.BAD_REQUEST, "bad_limit");
        assertError(get("/foods/search?q=rice&limit=0"), HttpStatus.BAD_REQUEST, "bad_limit");
        assertError(get("/foods/search?q=rice&limit=many"), HttpStatus.BAD_REQUEST, "bad_request");
        assertError(get("/foods/search"), HttpStatus.BAD_REQUEST, "bad_request");
        assertThat(get("/foods/search?q=" + "r".repeat(100)).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    // ---- one food -----------------------------------------------------------------------------------

    @Test
    void foodDetailHasPortionsAliasesAndTheRawCookedPair() throws Exception {
        JsonNode detail = json(get("/foods/" + dryBuckwheat));

        assertThat(fieldNames(detail)).containsExactly("food", "food_portion", "branded_serving", "food_alias",
                "food_barcode", "raw_cooked_pair", "pair_foods");
        assertThat(detail.get("food").get("id").asLong()).isEqualTo(dryBuckwheat);
        assertThat(detail.get("food").get("source_ref").asText()).isEqualTo("170685");
        assertThat(detail.get("food").get("state").asText()).isEqualTo("dry");

        JsonNode portion = detail.get("food_portion").get(0);
        assertThat(fieldNames(portion)).containsExactly("food_id", "description", "gram_weight", "is_default", "seq");
        assertThat(portion.get("food_id").asLong()).isEqualTo(dryBuckwheat);
        assertThat(portion.get("gram_weight").asDouble()).isEqualTo(164.0);
        assertThat(portion.get("description").asText()).contains("cup");

        List<String> aliases = new ArrayList<>();
        for (JsonNode alias : detail.get("food_alias")) {
            assertThat(fieldNames(alias)).containsExactly("food_id", "lang", "alias");
            assertThat(alias.get("lang").asText()).isEqualTo("ru");
            aliases.add(alias.get("alias").asText());
        }
        assertThat(aliases).contains("гречка");

        assertThat(detail.get("branded_serving").isNull()).isTrue();
        assertThat(detail.get("food_barcode").size()).isZero();

        JsonNode pair = detail.get("raw_cooked_pair").get(0);
        assertThat(fieldNames(pair)).containsExactly("raw_food_id", "cooked_food_id", "method", "yield_factor", "source");
        assertThat(pair.get("raw_food_id").asLong()).isEqualTo(dryBuckwheat);
        assertThat(pair.get("cooked_food_id").asLong()).isEqualTo(cookedBuckwheat);
        assertThat(pair.get("yield_factor").asDouble()).isGreaterThan(1.0);
        // the other food of the pair comes along, so the pair can be stored right away
        JsonNode other = detail.get("pair_foods").get(0);
        assertThat(other.get("id").asLong()).isEqualTo(cookedBuckwheat);
        assertThat(other.get("state").asText()).isEqualTo("cooked");
        assertThat(fieldNames(other)).containsExactlyElementsOf(AppTables.FOOD.columnNames());

        // seen from the cooked side: the same pair, the raw food comes along
        JsonNode cooked = json(get("/foods/" + cookedBuckwheat));
        assertThat(cooked.get("raw_cooked_pair").get(0).get("raw_food_id").asLong()).isEqualTo(dryBuckwheat);
        assertThat(cooked.get("pair_foods").get(0).get("id").asLong()).isEqualTo(dryBuckwheat);
    }

    @Test
    void brandedFoodDetailHasTheLabelServingAndBarcode() throws Exception {
        JsonNode detail = json(get("/foods/" + raisins));

        assertThat(detail.get("food").get("source").asText()).isEqualTo("fdc_branded");
        assertThat(detail.get("food").get("is_generic").asInt()).isZero();
        assertThat(detail.get("food").get("search_name").asText()).contains("raisins");
        JsonNode serving = detail.get("branded_serving");
        assertThat(fieldNames(serving)).containsExactlyElementsOf(AppTables.BRANDED_SERVING.columnNames());
        assertThat(serving.get("food_id").asLong()).isEqualTo(raisins);
        assertThat(serving.get("serving_size").asDouble()).isEqualTo(40.0);
        assertThat(serving.get("serving_unit").asText()).isEqualTo("g");
        assertThat(detail.get("food_barcode").get(0).get("gtin").asText()).isEqualTo("41143051603");
        assertThat(detail.get("food_barcode").get(0).get("food_id").asLong()).isEqualTo(raisins);
    }

    @Test
    void onlyReferenceFoodsAreServed() {
        assertError(get("/foods/" + userProduct), HttpStatus.NOT_FOUND, "not_found");
        assertError(get("/foods/999999999"), HttpStatus.NOT_FOUND, "not_found");
        assertError(get("/foods/abc"), HttpStatus.BAD_REQUEST, "bad_request");
    }

    // ---- barcodes -----------------------------------------------------------------------------------

    @Test
    void barcodeFoundInFdcBranded() throws Exception {
        JsonNode body = json(get("/barcodes/041143051603"));

        assertThat(fieldNames(body)).containsExactly("gtin", "source", "food", "off_product", "licence", "licenceUrl",
                "attribution");
        assertThat(body.get("gtin").asText()).isEqualTo("41143051603");
        assertThat(body.get("source").asText()).isEqualTo("fdc_branded");
        assertThat(body.get("food").get("food").get("id").asLong()).isEqualTo(raisins);
        assertThat(body.get("food").get("branded_serving").get("serving_size").asDouble()).isEqualTo(40.0);
        assertThat(body.get("off_product").isNull()).isTrue();
        assertThat(body.get("licence").asText()).isEqualTo("CC0-1.0");
        // the same product whatever the leading zeros (UPC-A, EAN-13)
        assertThat(json(get("/barcodes/0041143051603")).get("food").get("food").get("id").asLong()).isEqualTo(raisins);
    }

    @Test
    void barcodeFoundInOpenFoodFactsCarriesTheAttribution() throws Exception {
        JsonNode dump = json(get("/barcodes/0070000000031"));

        assertThat(dump.get("source").asText()).isEqualTo("off_dump");
        assertThat(dump.get("food").isNull()).isTrue();
        JsonNode product = dump.get("off_product");
        assertThat(fieldNames(product)).containsExactlyElementsOf(AppTables.OFF_PRODUCT.columnNames());
        assertThat(product.get("code").asText()).isEqualTo("70000000031");
        assertThat(product.get("kcal_100g").asDouble()).isEqualTo(400.0);
        assertThat(product.get("fiber_100g").isNull()).isTrue(); // unknown stays null, never 0
        assertThat(product.get("origin").asText()).isEqualTo("dump");
        assertThat(product.get("fetched_at").asLong()).isGreaterThan(1_700_000_000_000L); // epoch milliseconds
        assertThat(dump.get("licence").asText()).isEqualTo("ODbL-1.0");
        assertThat(dump.get("licenceUrl").asText()).isEqualTo("https://opendatacommons.org/licenses/odbl/1-0/");
        assertThat(dump.get("attribution").asText()).contains("Open Food Facts");

        // a product the server once fetched from the live API says so
        JsonNode live = json(get("/barcodes/5449000000996"));
        assertThat(live.get("source").asText()).isEqualTo("off_live");
        assertThat(live.get("attribution").asText()).contains("Open Food Facts");
    }

    @Test
    void unknownBarcodeIsNotFoundWithAReason() throws Exception {
        ResponseEntity<String> response = get("/barcodes/012345678905");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode body = JSON.readTree(response.getBody());
        assertThat(body.get("error").asText()).isEqualTo("not_found");
        // the live lookup is switched off in tests, so the server cannot say that nobody knows the product
        assertThat(body.get("reason").asText()).isEqualTo("live_lookup_unavailable");
        assertThat(body.get("gtin").asText()).isEqualTo("12345678905");

        assertError(get("/barcodes/12ab"), HttpStatus.BAD_REQUEST, "bad_barcode");
        assertError(get("/barcodes/123"), HttpStatus.BAD_REQUEST, "bad_barcode");
    }

    // ---- abuse protection and privacy ---------------------------------------------------------------

    @Test
    void tooManyRequestsFromOneAddressGet429WithRetryAfter() {
        for (int i = 0; i < 25; i++) {
            assertThat(get("/foods/search?q=rice").getStatusCode()).as("request " + i).isEqualTo(HttpStatus.OK);
        }
        ResponseEntity<String> limited = get("/foods/search?q=rice");

        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(limited.getBody()).isEqualTo("{\"error\":\"rate_limited\"}");
        // 6 per minute: the next token comes within 10 seconds
        assertThat(Integer.parseInt(limited.getHeaders().getFirst(HttpHeaders.RETRY_AFTER))).isBetween(1, 10);
        assertThat(get("/packs/manifest").getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        // another address is not affected
        newClient();
        assertThat(get("/foods/search?q=rice").getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void requestBodiesAndOverlongQueriesAreRefused() throws Exception {
        // The API only reads: nothing but GET is served ...
        HttpHeaders headers = clientHeaders();
        headers.add(HttpHeaders.CONTENT_TYPE, "application/json");
        ResponseEntity<String> post = http.exchange(API + "/foods/search?q=rice", HttpMethod.POST,
                new HttpEntity<>("{\"user\":1}", headers), String.class);
        assertThat(post.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);

        // ... and a GET that brings a body is refused before anything is done with it
        HttpRequest withBody = HttpRequest.newBuilder(URI.create("http://localhost:" + port + API + "/foods/search?q=rice"))
                .header("X-Forwarded-For", client)
                .method("GET", HttpRequest.BodyPublishers.ofString("{\"user\":1}"))
                .build();
        HttpResponse<String> refused = HttpClient.newHttpClient().send(withBody, HttpResponse.BodyHandlers.ofString());
        assertThat(refused.statusCode()).isEqualTo(413);
        assertThat(refused.body()).isEqualTo("{\"error\":\"body_not_allowed\"}");

        ResponseEntity<String> longQuery = get("/foods/search?q=rice&x=" + "y".repeat(2100));
        assertThat(longQuery.getStatusCode()).isEqualTo(HttpStatus.URI_TOO_LONG);
        assertThat(longQuery.getBody()).isEqualTo("{\"error\":\"uri_too_long\"}");
    }

    @Test
    void accessLogHasThePathTemplateStatusAndLatencyOnly(CapturedOutput output) {
        get("/foods/search?q=гречка&lang=ru");
        get("/foods/search?q=secretquerytext");
        get("/barcodes/041143051603");
        get("/barcodes/012345678905");
        get("/foods/" + dryBuckwheat);

        List<String> access = output.getOut().lines().filter(line -> line.contains("appapi.access")).toList();
        assertThat(access).anyMatch(line -> line.matches(".* - GET /api/app/v1/foods/search 200 \\d+ ms"));
        assertThat(access).anyMatch(line -> line.matches(".* - GET /api/app/v1/barcodes/\\{gtin} 200 \\d+ ms"));
        assertThat(access).anyMatch(line -> line.matches(".* - GET /api/app/v1/barcodes/\\{gtin} 404 \\d+ ms"));
        assertThat(access).anyMatch(line -> line.matches(".* - GET /api/app/v1/foods/\\{id} 200 \\d+ ms"));
        // no query text, no barcode, no id, no client address: on the access lines or anywhere else in the log
        assertThat(output.getAll()).doesNotContain("гречка", "secretquerytext", "%D0%B3", "41143051603", "12345678905",
                client, "198.51.100.");
        assertThat(access).noneMatch(line -> line.contains("?") || line.contains("/foods/" + dryBuckwheat));
    }

    @Test
    void noIdentityIsAskedForOrHandedOut() {
        ResponseEntity<String> response = get("/foods/search?q=rice");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getHeaders().getContentType().toString()).startsWith("application/json");
        assertThat(response.getHeaders()).doesNotContainKeys(HttpHeaders.SET_COOKIE, HttpHeaders.WWW_AUTHENTICATE);
        // no CORS: the client is a native app
        assertThat(response.getHeaders()).doesNotContainKey(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }

    // ---- status -------------------------------------------------------------------------------------

    @Test
    void statusTellsTheSupportedVersionsAndHandsOutNothingElse() throws Exception {
        ResponseEntity<String> response = get("/status");

        assertThat(JSON.readTree(response.getBody())).isEqualTo(JSON.readTree(
                "{\"minSupportedVersionCode\": 2, \"latestVersionCode\": 5, \"noticeKey\": null}"));
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("max-age=300, public");
        assertThat(response.getHeaders()).doesNotContainKeys(HttpHeaders.SET_COOKIE, HttpHeaders.WWW_AUTHENTICATE);
    }

    // ---- packs --------------------------------------------------------------------------------------

    @Test
    void manifestListsThreePacksAndTheFilesDownloadWithRangeAndEtag() throws Exception {
        ResponseEntity<String> response = get("/packs/manifest");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode manifest = JSON.readTree(response.getBody());
        assertThat(fieldNames(manifest)).containsExactly("generatedAt", "packs", "signed");
        List<String> names = new ArrayList<>();
        manifest.get("packs").forEach(pack -> names.add(pack.get("name").asText()));
        assertThat(names).containsExactly("generic", "branded", "off_us");

        JsonNode generic = manifest.get("packs").get(0);
        assertThat(fieldNames(generic)).containsExactly("name", "version", "path", "builtAt", "size", "uncompressedSize",
                "sha256", "rowCounts", "sourceReleases", "licence", "licenceUrl", "licenceNotice", "attribution",
                "minAppSchemaVersion");
        assertThat(generic.get("version").asText()).matches("\\d{4}-\\d{2}-\\d{2}\\.1");
        assertThat(generic.get("minAppSchemaVersion").asInt()).isEqualTo(1);
        assertThat(manifest.get("packs").get(2).get("licence").asText()).isEqualTo("ODbL-1.0");
        assertThat(manifest.get("packs").get(2).get("attribution").asText()).contains("Open Food Facts");

        String path = generic.get("path").asText();
        assertThat(path).isEqualTo(API + "/packs/generic/" + generic.get("version").asText() + ".sqlite.gz");
        ResponseEntity<byte[]> file = http.exchange(path, HttpMethod.GET, new HttpEntity<>(clientHeaders()), byte[].class);
        assertThat(file.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(file.getHeaders().getContentType().toString()).isEqualTo("application/gzip");
        assertThat(file.getHeaders().getFirst(HttpHeaders.ACCEPT_RANGES)).isEqualTo("bytes");
        assertThat(file.getHeaders().getETag()).isEqualTo("\"" + generic.get("sha256").asText() + "\"");
        assertThat(file.getHeaders().getCacheControl()).contains("max-age=31536000").contains("immutable").contains("public");
        assertThat(file.getHeaders().getFirst(HttpHeaders.CONTENT_ENCODING)).isNull();
        assertThat((long) file.getBody().length).isEqualTo(generic.get("size").asLong());
        assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBody())))
                .isEqualTo(generic.get("sha256").asText());
        assertThat(file.getBody()[0]).isEqualTo((byte) 0x1f); // gzip magic
        assertThat(file.getBody()[1]).isEqualTo((byte) 0x8b);

        // resume: a byte range
        HttpHeaders range = clientHeaders();
        range.set(HttpHeaders.RANGE, "bytes=10-109");
        ResponseEntity<byte[]> part = http.exchange(path, HttpMethod.GET, new HttpEntity<>(range), byte[].class);
        assertThat(part.getStatusCode()).isEqualTo(HttpStatus.PARTIAL_CONTENT);
        assertThat(part.getHeaders().getFirst(HttpHeaders.CONTENT_RANGE)).isEqualTo("bytes 10-109/" + generic.get("size").asLong());
        assertThat(part.getBody()).hasSize(100).isEqualTo(java.util.Arrays.copyOfRange(file.getBody(), 10, 110));

        // already there: not sent again
        HttpHeaders conditional = clientHeaders();
        conditional.setIfNoneMatch("\"" + generic.get("sha256").asText() + "\"");
        assertThat(http.exchange(path, HttpMethod.GET, new HttpEntity<>(conditional), byte[].class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_MODIFIED);

        assertError(get("/packs/generic/1999-01-01.1.sqlite.gz"), HttpStatus.NOT_FOUND, "not_found");
        assertError(get("/packs/nosuch/" + generic.get("version").asText() + ".sqlite.gz"), HttpStatus.NOT_FOUND, "not_found");
        // the stored file is the one that was served
        assertThat(PackBuilder.sha256(packsDir.resolve("generic").resolve(generic.get("version").asText() + ".sqlite.gz")))
                .isEqualTo(generic.get("sha256").asText());
    }

    // ---- contract -----------------------------------------------------------------------------------

    /**
     * The OpenAPI file is the contract the app client is written against. Its row schemas must list exactly
     * the fields the server sends (which are the app's columns), and every documented path must be served.
     */
    @Test
    void manifestIsSignedAndTheSignedCopyNamesTheSameFiles() throws Exception {
        JsonNode manifest = json(get("/packs/manifest"));
        JsonNode signed = manifest.get("signed");
        assertThat(fieldNames(signed)).containsExactly("manifest", "signature");

        byte[] content = Base64.getUrlDecoder().decode(signed.get("manifest").asText());
        PackSigner signer = TestPackSigning.signer();
        assertThat(signer.verifies(content, signed.get("signature").asText())).isTrue();
        byte[] changed = content.clone();
        changed[changed.length / 2] ^= 1;
        assertThat(signer.verifies(changed, signed.get("signature").asText())).isFalse();

        JsonNode inside = JSON.readTree(content);
        assertThat(fieldNames(inside)).containsExactly("format", "generatedAt", "packs");
        assertThat(inside.get("generatedAt")).isEqualTo(manifest.get("generatedAt"));
        assertThat(inside.get("packs")).hasSize(3);
        for (int i = 0; i < 3; i++) {
            JsonNode outer = manifest.get("packs").get(i);
            JsonNode pack = inside.get("packs").get(i);
            // Everything of the entry but the address, which belongs to the host and not to the pack.
            List<String> expected = new ArrayList<>(fieldNames(outer));
            expected.remove("path");
            assertThat(fieldNames(pack)).containsExactlyElementsOf(expected);
            for (String field : expected) {
                assertThat(pack.get(field)).as(field).isEqualTo(outer.get(field));
            }
            // The file that is served is the one the signed copy promises.
            ResponseEntity<byte[]> file = http.exchange(outer.get("path").asText(), HttpMethod.GET,
                    new HttpEntity<>(clientHeaders()), byte[].class);
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBody())))
                    .isEqualTo(pack.get("sha256").asText());
            assertThat((long) file.getBody().length).isEqualTo(pack.get("size").asLong());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void openApiContractAgreesWithTheResponses() throws Exception {
        Map<String, Object> openApi;
        try (Reader reader = Files.newBufferedReader(OPENAPI, StandardCharsets.UTF_8)) {
            openApi = new Yaml().load(reader);
        }
        Map<String, Object> schemas = (Map<String, Object>) ((Map<String, Object>) openApi.get("components")).get("schemas");

        assertThat(properties(schemas, "Food")).containsExactlyElementsOf(AppTables.FOOD.columnNames());
        assertThat(properties(schemas, "FoodPortion")).containsExactlyElementsOf(withoutId(AppTables.FOOD_PORTION));
        assertThat(properties(schemas, "BrandedServing")).containsExactlyElementsOf(AppTables.BRANDED_SERVING.columnNames());
        assertThat(properties(schemas, "FoodAlias")).containsExactlyElementsOf(withoutId(AppTables.FOOD_ALIAS));
        assertThat(properties(schemas, "FoodBarcode")).containsExactlyElementsOf(AppTables.FOOD_BARCODE.columnNames());
        assertThat(properties(schemas, "RawCookedPair")).containsExactlyElementsOf(withoutId(AppTables.RAW_COOKED_PAIR));
        assertThat(properties(schemas, "OffProduct")).containsExactlyElementsOf(AppTables.OFF_PRODUCT.columnNames());

        assertThat(properties(schemas, "SearchResponse")).containsExactlyElementsOf(fieldNames(json(get("/foods/search?q=rice"))));
        assertThat(properties(schemas, "FoodDetail")).containsExactlyElementsOf(fieldNames(json(get("/foods/" + dryBuckwheat))));
        assertThat(properties(schemas, "BarcodeResponse")).containsExactlyElementsOf(fieldNames(json(get("/barcodes/041143051603"))));
        JsonNode manifest = json(get("/packs/manifest"));
        assertThat(properties(schemas, "PackManifest")).containsExactlyElementsOf(fieldNames(manifest));
        assertThat(properties(schemas, "PackEntry")).containsExactlyElementsOf(fieldNames(manifest.get("packs").get(0)));
        assertThat(properties(schemas, "SignedPackManifest")).containsExactlyElementsOf(fieldNames(manifest.get("signed")));
        JsonNode signedContent = JSON.readTree(Base64.getUrlDecoder().decode(manifest.get("signed").get("manifest").asText()));
        assertThat(properties(schemas, "SignedPackManifestContent")).containsExactlyElementsOf(fieldNames(signedContent));
        assertThat(properties(schemas, "Error")).containsAll(
                fieldNames(JSON.readTree(get("/barcodes/012345678905").getBody())));

        assertThat(properties(schemas, "Status")).containsExactlyElementsOf(fieldNames(json(get("/status"))));

        String version = manifest.get("packs").get(0).get("version").asText();
        Map<String, Object> paths = (Map<String, Object>) openApi.get("paths");
        assertThat(paths).containsOnlyKeys(API + "/foods/search", API + "/foods/{id}", API + "/barcodes/{gtin}",
                API + "/packs/manifest", API + "/packs/{name}/{version}.sqlite.gz", API + "/status");
        for (String path : paths.keySet()) {
            String concrete = path.substring(API.length())
                    .replace("{id}", String.valueOf(dryBuckwheat)).replace("{gtin}", "041143051603")
                    .replace("{name}", "generic").replace("{version}", version)
                    + (path.endsWith("/search") ? "?q=rice" : "");
            assertThat(get(concrete).getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------

    /** GET of an API path; RestTemplate percent-encodes the query text (UTF-8), as the app's HTTP client does. */
    private ResponseEntity<String> get(String path) {
        return http.exchange(API + path, HttpMethod.GET, new HttpEntity<>(clientHeaders()), String.class);
    }

    private HttpHeaders clientHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", client);
        return headers;
    }

    private static JsonNode json(ResponseEntity<String> response) throws IOException {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(HttpStatus.OK);
        return JSON.readTree(response.getBody());
    }

    private static void assertError(ResponseEntity<String> response, HttpStatus status, String code) {
        assertThat(response.getStatusCode()).as(response.getBody()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo("{\"error\":\"" + code + "\"}");
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    @SuppressWarnings("unchecked")
    private static List<String> properties(Map<String, Object> schemas, String name) {
        Map<String, Object> schema = (Map<String, Object>) schemas.get(name);
        return new ArrayList<>(((Map<String, Object>) schema.get("properties")).keySet());
    }

    private static List<String> withoutId(AppTables.Table table) {
        return table.columnNames().stream().filter(column -> !column.equals("id")).toList();
    }

    private long foodId(String source, String sourceRef) {
        return jdbc.queryForObject("SELECT id FROM nutri_bot.food WHERE source = ? AND source_ref = ?", Long.class,
                source, sourceRef);
    }
}
