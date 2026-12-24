package com.nutritrack.bot.appapi.packs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The signature of the pack manifest: who may sign, what is covered, and what happens when the key changes. */
class PackSignerTest {

    private static final Instant NOW = Instant.parse("2026-12-23T03:10:00Z");
    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path dir;

    @Test
    void aSignatureIsValidForItsBytesAndForNothingElse() {
        KeyPair keys = TestPackSigning.newKeyPair();
        PackSigner signer = TestPackSigning.signer(keys);
        byte[] manifest = "{\"packs\":[]}".getBytes(StandardCharsets.UTF_8);

        String signature = signer.sign(manifest);

        assertThat(signer.enabled()).isTrue();
        assertThat(signature).matches("[A-Za-z0-9_-]{86}"); // 64 bytes, base64url, no padding
        assertThat(signer.verifies(manifest, signature)).isTrue();
        assertThat(signer.verifies("{\"packs\":[ ]}".getBytes(StandardCharsets.UTF_8), signature)).isFalse();
        assertThat(signer.verifies(manifest, signature.substring(0, 85) + (signature.endsWith("A") ? "Q" : "A"))).isFalse();
        assertThat(signer.verifies(manifest, "not base64 !")).isFalse();
        assertThat(signer.verifies(manifest, null)).isFalse();
        // another key pair does not verify it
        assertThat(TestPackSigning.signer(TestPackSigning.newKeyPair()).verifies(manifest, signature)).isFalse();
    }

    @Test
    void theSignatureCoversTheContextSoItIsNotASignatureOfTheBareBytes() throws Exception {
        KeyPair keys = TestPackSigning.newKeyPair();
        byte[] manifest = "{}".getBytes(StandardCharsets.UTF_8);
        byte[] signature = Base64.getUrlDecoder().decode(TestPackSigning.signer(keys).sign(manifest));

        java.security.Signature bare = java.security.Signature.getInstance("Ed25519");
        bare.initVerify(keys.getPublic());
        bare.update(manifest);
        assertThat(bare.verify(signature)).isFalse();

        java.security.Signature withContext = java.security.Signature.getInstance("Ed25519");
        withContext.initVerify(keys.getPublic());
        withContext.update("nutritrack-pack-manifest-v1\n".getBytes(StandardCharsets.UTF_8));
        withContext.update(manifest);
        assertThat(withContext.verify(signature)).isTrue();
    }

    @Test
    void theKeyIsReadAsPemAndAsItsBareBase64() {
        KeyPair keys = TestPackSigning.newKeyPair();
        List<byte[]> accepted = List.of(TestPackSigning.rawPublicKey(keys));
        byte[] manifest = "x".getBytes(StandardCharsets.UTF_8);
        String pem = TestPackSigning.pem(keys);
        String bare = Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded());

        String expected = new PackSigner(pem, accepted).sign(manifest);

        assertThat(new PackSigner(bare, accepted).sign(manifest)).isEqualTo(expected);
        assertThat(new PackSigner(pem.replace("\n", "\r\n") + "\r\n", accepted).sign(manifest)).isEqualTo(expected);
    }

    @Test
    void aKeyTheAppDoesNotAcceptSignsNothing() {
        KeyPair mine = TestPackSigning.newKeyPair();
        KeyPair accepted = TestPackSigning.newKeyPair();
        PackSigner signer = new PackSigner(TestPackSigning.pem(mine), List.of(TestPackSigning.rawPublicKey(accepted)));

        assertThatThrownBy(() -> signer.sign("x".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not one of the keys the app accepts");
    }

    @Test
    void aBrokenKeyIsRefusedWithoutBeingRepeatedInTheMessage() {
        assertThatThrownBy(() -> new PackSigner("-----BEGIN PRIVATE KEY-----\nc2VjcmV0LXZhbHVl\n-----END PRIVATE KEY-----", List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_PACKS_SIGNING_KEY")
                .hasMessageNotContaining("c2VjcmV0")
                .hasNoCause();
    }

    @Test
    void withoutAKeyNothingIsSigned() throws IOException {
        PackSigner none = PackSigner.none();
        assertThat(none.enabled()).isFalse();
        assertThatThrownBy(() -> none.sign(new byte[0])).isInstanceOf(IllegalStateException.class);
        assertThat(new PackSigner("  ", List.of()).enabled()).isFalse();

        PackStore store = new PackStore(dir, 2);
        store.publish(List.of(built(store, "2026-12-23.1", "g1")), Map.of(PackName.GENERIC, "a"), NOW);
        assertThat(store.manifest().signed()).isNull();
        assertThat(store.manifest().toPublic("/p").signed()).isNull();
        assertThat(store.signIfNeeded()).isFalse();
    }

    @Test
    void theAcceptedKeysOfTheRepositoryAreTwoDifferentKeys() {
        List<byte[]> keys = PackSigner.acceptedKeys();
        assertThat(keys).hasSize(2).allSatisfy(key -> assertThat(key).hasSize(32));
        assertThat(keys.get(0)).isNotEqualTo(keys.get(1));
    }

    @Test
    void aPublishedManifestCarriesASignedCopyOfItsPacks() throws IOException {
        PackSigner signer = TestPackSigning.signer(TestPackSigning.newKeyPair());
        PackStore store = new PackStore(dir, 2, signer);

        PackManifest returned = store.publish(List.of(built(store, "2026-12-23.1", "g1")), Map.of(PackName.GENERIC, "a"), NOW);

        PackManifest manifest = new PackStore(dir, 2, signer).manifest(); // as the serving process reads it
        assertThat(returned.signed()).isEqualTo(manifest.signed());
        PackManifest.Signed signed = manifest.toPublic("/api/app/v1/packs").signed();
        assertThat(signed).isNotNull();
        byte[] content = TestPackSigning.content(signed);
        assertThat(signer.verifies(content, signed.signature())).isTrue();

        JsonNode json = JSON.readTree(content);
        assertThat(fieldNames(json)).containsExactly("format", "generatedAt", "packs");
        assertThat(json.get("format").asInt()).isEqualTo(1);
        assertThat(json.get("generatedAt").asText()).isEqualTo("2026-12-23T03:10:00Z");
        JsonNode pack = json.get("packs").get(0);
        // No address in it: the same signed manifest is right on every host that hands out the files.
        assertThat(fieldNames(pack)).containsExactly("name", "version", "builtAt", "size", "uncompressedSize", "sha256",
                "rowCounts", "sourceReleases", "licence", "licenceUrl", "licenceNotice", "attribution", "minAppSchemaVersion");
        assertThat(pack.get("name").asText()).isEqualTo("generic");
        assertThat(pack.get("version").asText()).isEqualTo("2026-12-23.1");
        assertThat(pack.get("size").asLong()).isEqualTo(2);
        assertThat(pack.get("sha256").asText()).isEqualTo(PackBuilder.sha256(dir.resolve("generic").resolve("2026-12-23.1.sqlite.gz")));
        // The internal fields stay out of it.
        assertThat(new String(content, StandardCharsets.UTF_8)).doesNotContain("contentSha256", "fingerprint", "retained");
        assertThat(store.signatureIsValid(manifest)).isTrue();
        assertThat(store.signIfNeeded()).isFalse();
    }

    @Test
    void aChangedManifestNeedsANewSignature() throws IOException {
        PackSigner signer = TestPackSigning.signer(TestPackSigning.newKeyPair());
        PackStore store = new PackStore(dir, 2, signer);
        store.publish(List.of(built(store, "2026-12-23.1", "g1")), Map.of(PackName.GENERIC, "a"), NOW);
        PackManifest.Signed first = store.manifest().signed();

        // Somebody edits the file: another checksum for the same version.
        Path file = dir.resolve("manifest.json");
        String sha = store.manifest().packs().get(0).sha256();
        String edited = Files.readString(file).replaceFirst("(\"sha256\" : \")" + sha, "$1" + "0".repeat(64));
        assertThat(edited).isNotEqualTo(Files.readString(file));
        Files.writeString(file, edited);

        assertThat(store.signatureIsValid(store.manifest())).isFalse();
        // What the app gets is still the signed copy from before the edit: the edit changes nothing for it.
        assertThat(JSON.readTree(TestPackSigning.content(store.manifest().signed())).get("packs").get(0).get("sha256").asText())
                .isEqualTo(sha);

        // The next publish signs what is published then.
        store.publish(List.of(built(store, "2026-12-23.2", "g2")), Map.of(PackName.GENERIC, "b"), NOW.plusSeconds(60));
        PackManifest.Signed second = store.manifest().signed();
        assertThat(second).isNotEqualTo(first);
        assertThat(signer.verifies(TestPackSigning.content(second), second.signature())).isTrue();
        assertThat(JSON.readTree(TestPackSigning.content(second)).get("packs").get(0).get("version").asText()).isEqualTo("2026-12-23.2");
    }

    @Test
    void aKeyThatArrivesLaterOrIsReplacedSignsTheManifestThatIsThere() throws IOException {
        new PackStore(dir, 2).publish(List.of(built(new PackStore(dir, 2), "2026-12-23.1", "g1")), Map.of(PackName.GENERIC, "a"), NOW);
        assertThat(new PackStore(dir, 2).manifest().signed()).isNull();

        KeyPair current = TestPackSigning.newKeyPair();
        KeyPair next = TestPackSigning.newKeyPair();
        List<byte[]> accepted = List.of(TestPackSigning.rawPublicKey(current), TestPackSigning.rawPublicKey(next));
        PackSigner withCurrent = new PackSigner(TestPackSigning.pem(current), accepted);
        PackStore store = new PackStore(dir, 2, withCurrent);

        assertThat(store.signIfNeeded()).isTrue();
        PackManifest signed = store.manifest();
        assertThat(signed.generatedAt()).isEqualTo(NOW);
        assertThat(signed.packs().get(0).version()).isEqualTo("2026-12-23.1"); // nothing new for the apps to download
        assertThat(withCurrent.verifies(TestPackSigning.content(signed.signed()), signed.signed().signature())).isTrue();
        assertThat(store.signIfNeeded()).isFalse();

        // Rotation: the app has dropped the leaked key; the next one takes over and signs the same manifest.
        List<byte[]> afterRotation = List.of(TestPackSigning.rawPublicKey(next));
        PackStore rotated = new PackStore(dir, 2, new PackSigner(TestPackSigning.pem(next), afterRotation));
        assertThat(rotated.signatureIsValid(rotated.manifest())).isFalse();
        assertThat(rotated.signIfNeeded()).isTrue();
        PackManifest.Signed after = rotated.manifest().signed();
        assertThat(after.manifest()).isEqualTo(signed.signed().manifest());
        assertThat(after.signature()).isNotEqualTo(signed.signed().signature());
        assertThat(new PackSigner(null, afterRotation).verifies(TestPackSigning.content(after), after.signature())).isTrue();
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new java.util.ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    private static BuiltPack built(PackStore store, String version, String content) throws IOException {
        Path file = store.newTempFile("-generic.sqlite.gz");
        Files.writeString(file, content);
        return new BuiltPack(PackName.GENERIC, version, NOW, file, Files.size(file), 4096, PackBuilder.sha256(file),
                "content-" + content, Map.of("food", 3L, "food_alias", 5L),
                Map.of("fdc_sr_legacy", "FoodData_Central_sr_legacy_food_csv_2018-04.zip"));
    }
}
