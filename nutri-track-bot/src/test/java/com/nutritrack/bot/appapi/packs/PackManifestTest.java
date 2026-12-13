package com.nutritrack.bot.appapi.packs;

import com.nutritrack.bot.appapi.DataLicences;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Version numbering, manifest building and publishing in the packs directory (no database). */
class PackManifestTest {

    private static final Instant NOW = Instant.parse("2026-12-14T03:10:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @TempDir
    Path dir;

    @Test
    void versionsAreDateAndCounter() {
        assertThat(PackManifest.nextVersion(TODAY, List.of())).isEqualTo("2026-12-14.1");
        assertThat(PackManifest.nextVersion(TODAY, List.of("2026-12-07.3"))).isEqualTo("2026-12-14.1");
        assertThat(PackManifest.nextVersion(TODAY, List.of("2026-12-14.1", "2026-12-14.2", "2026-12-07.9")))
                .isEqualTo("2026-12-14.3");
        assertThat(PackManifest.nextVersion(TODAY, List.of("not-a-version", "2026-12-14.x"))).isEqualTo("2026-12-14.1");

        assertThat(PackManifest.Version.parse("2026-12-14.10").orElseThrow())
                .isGreaterThan(PackManifest.Version.parse("2026-12-14.9").orElseThrow())
                .isLessThan(PackManifest.Version.parse("2026-12-15.1").orElseThrow());
        assertThat(PackManifest.Version.parse("2026-13-40.1")).isEmpty();
        assertThat(PackManifest.Version.parse("../../etc/passwd")).isEmpty();
    }

    @Test
    void emptyDirectoryHasAnEmptyManifest() {
        PackStore store = new PackStore(dir, 2);

        assertThat(store.manifest().packs()).isEmpty();
        assertThat(store.manifest().toPublic("/api/app/v1/packs").packs()).isEmpty();
        assertThat(store.nextVersion(PackName.GENERIC, TODAY)).isEqualTo("2026-12-14.1");
    }

    @Test
    void publishingMovesTheFilesAndWritesEveryManifestField() throws IOException {
        PackStore store = new PackStore(dir, 2);
        BuiltPack generic = built(store, PackName.GENERIC, "2026-12-14.1", "generic-1");
        BuiltPack off = built(store, PackName.OFF_US, "2026-12-14.1", "off-1");

        store.publish(List.of(generic, off), Map.of(PackName.GENERIC, "fp-g1", PackName.OFF_US, "fp-o1"), NOW);

        assertThat(dir.resolve("generic").resolve("2026-12-14.1.sqlite.gz")).hasContent("generic-1");
        assertThat(generic.file()).doesNotExist();
        PackManifest manifest = new PackStore(dir, 2).manifest(); // as another process reads it
        assertThat(manifest.generatedAt()).isEqualTo(NOW);
        assertThat(manifest.packs()).extracting(PackManifest.Entry::name).containsExactly("generic", "off_us");
        assertThat(manifest.retained()).isEmpty();

        PackManifest.PublicEntry entry = manifest.toPublic("/api/app/v1/packs").packs().get(0);
        assertThat(entry.name()).isEqualTo("generic");
        assertThat(entry.version()).isEqualTo("2026-12-14.1");
        assertThat(entry.path()).isEqualTo("/api/app/v1/packs/generic/2026-12-14.1.sqlite.gz");
        assertThat(entry.size()).isEqualTo("generic-1".length());
        assertThat(entry.uncompressedSize()).isEqualTo(4096);
        assertThat(entry.sha256()).isEqualTo(PackBuilder.sha256(dir.resolve("generic").resolve("2026-12-14.1.sqlite.gz")));
        assertThat(entry.rowCounts()).containsEntry("food", 3L);
        assertThat(entry.sourceReleases()).containsEntry("fdc_sr_legacy", "FoodData_Central_sr_legacy_food_csv_2018-04.zip");
        assertThat(entry.licence()).isEqualTo("CC0-1.0");
        assertThat(entry.minAppSchemaVersion()).isEqualTo(PackSchema.MIN_APP_SCHEMA_VERSION);
        assertThat(entry.builtAt()).isEqualTo(NOW);

        // Open Food Facts: the ODbL notice and the attribution travel with the manifest entry
        PackManifest.PublicEntry offEntry = manifest.toPublic("/p").packs().get(1);
        assertThat(offEntry.licence()).isEqualTo("ODbL-1.0");
        assertThat(offEntry.licenceUrl()).isEqualTo(DataLicences.OFF.url());
        assertThat(offEntry.licenceNotice()).contains("Open Database License");
        assertThat(offEntry.attribution()).contains("Open Food Facts");

        // internal fields stay in the file, they are not part of what the app gets
        assertThat(Files.readString(dir.resolve("manifest.json"))).contains("contentSha256", "fp-g1");
        assertThat(PackManifest.PublicEntry.class.getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .doesNotContain("contentSha256", "fingerprint");
    }

    @Test
    void keepsTheLastTwoVersionsOfAPack() throws IOException {
        PackStore store = new PackStore(dir, 2);
        store.publish(List.of(built(store, PackName.GENERIC, "2026-12-07.1", "v1"),
                built(store, PackName.BRANDED, "2026-12-07.1", "b1")), fingerprints("a"), NOW.minusSeconds(7 * 86400));
        store.publish(List.of(built(store, PackName.GENERIC, "2026-12-14.1", "v2")), fingerprints("b"), NOW);

        PackManifest manifest = store.manifest();
        assertThat(manifest.current(PackName.GENERIC).orElseThrow().version()).isEqualTo("2026-12-14.1");
        assertThat(manifest.current(PackName.GENERIC).orElseThrow().fingerprint()).isEqualTo("b");
        assertThat(manifest.retained()).extracting(PackManifest.Entry::version).containsExactly("2026-12-07.1");
        assertThat(manifest.find("generic", "2026-12-07.1")).isPresent();
        // a pack that was not rebuilt keeps its version; only its fingerprint moves on
        assertThat(manifest.current(PackName.BRANDED).orElseThrow().version()).isEqualTo("2026-12-07.1");
        assertThat(dir.resolve("generic").resolve("2026-12-07.1.sqlite.gz")).exists();

        store.publish(List.of(built(store, PackName.GENERIC, "2026-12-14.2", "v3")), fingerprints("c"), NOW);

        manifest = store.manifest();
        assertThat(manifest.current(PackName.GENERIC).orElseThrow().version()).isEqualTo("2026-12-14.2");
        assertThat(manifest.retained()).extracting(PackManifest.Entry::version).containsExactly("2026-12-14.1");
        assertThat(manifest.find("generic", "2026-12-07.1")).isEmpty();
        assertThat(dir.resolve("generic").resolve("2026-12-07.1.sqlite.gz")).doesNotExist();
        assertThat(dir.resolve("generic").resolve("2026-12-14.1.sqlite.gz")).exists();
        assertThat(dir.resolve("branded").resolve("2026-12-07.1.sqlite.gz")).exists();
        assertThat(store.nextVersion(PackName.GENERIC, TODAY)).isEqualTo("2026-12-14.3");
    }

    @Test
    void aFailedPublishLeavesTheManifestAndRemovesTheMovedFiles() throws IOException {
        PackStore store = new PackStore(dir, 2);
        store.publish(List.of(built(store, PackName.GENERIC, "2026-12-07.1", "v1")), fingerprints("a"), NOW);
        String before = Files.readString(dir.resolve("manifest.json"));

        BuiltPack good = built(store, PackName.GENERIC, "2026-12-14.1", "v2");
        BuiltPack lost = new BuiltPack(PackName.BRANDED, "2026-12-14.1", NOW, dir.resolve(".tmp").resolve("gone.sqlite.gz"),
                1, 1, "00", "00", Map.of(), Map.of());
        try {
            store.publish(List.of(good, lost), fingerprints("b"), NOW);
            throw new AssertionError("publishing a missing file must fail");
        } catch (RuntimeException expected) {
            // the temp file of the second pack does not exist
        }

        assertThat(Files.readString(dir.resolve("manifest.json"))).isEqualTo(before);
        assertThat(dir.resolve("generic").resolve("2026-12-14.1.sqlite.gz")).doesNotExist();
        assertThat(dir.resolve("generic").resolve("2026-12-07.1.sqlite.gz")).exists();
    }

    @Test
    void sha256AndGzipOfAFile() throws IOException {
        Path file = Files.writeString(dir.resolve("abc.txt"), "abc");
        // FIPS 180-2 test vector
        assertThat(PackBuilder.sha256(file)).isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");

        Path source = Files.writeString(dir.resolve("data.sqlite"), "pack ".repeat(5000));
        Path gzip = dir.resolve("data.sqlite.gz");
        String reported = PackBuilder.gzip(source, gzip);

        assertThat(reported).isEqualTo(PackBuilder.sha256(gzip)).hasSize(64);
        assertThat(Files.size(gzip)).isLessThan(Files.size(source));
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(Files.readAllBytes(gzip)))) {
            assertThat(new String(in.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("pack ".repeat(5000));
        }
    }

    private static Map<PackName, String> fingerprints(String value) {
        return Map.of(PackName.GENERIC, value, PackName.BRANDED, value, PackName.OFF_US, value);
    }

    /** A "built pack" whose file holds {@code content} (publishing does not look inside). */
    private static BuiltPack built(PackStore store, PackName name, String version, String content) throws IOException {
        Path file = store.newTempFile("-" + name.id() + ".sqlite.gz");
        Files.writeString(file, content);
        return new BuiltPack(name, version, NOW, file, Files.size(file), 4096, PackBuilder.sha256(file),
                "content-" + content, Map.of("food", 3L),
                Map.of("fdc_sr_legacy", "FoodData_Central_sr_legacy_food_csv_2018-04.zip"));
    }
}
