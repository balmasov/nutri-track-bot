package com.nutritrack.bot.appapi.packs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.nutritrack.bot.appapi.AppApiProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The packs directory (APP_PACKS_DIR), shared by the application, the importer container and, in
 * production, the web server that hands out the files:
 * <pre>
 * manifest.json                       what is published (replaced atomically)
 * &lt;name&gt;/&lt;version&gt;.sqlite.gz          a pack version; never changes once it is in the manifest
 * .tmp/                               files being built
 * </pre>
 * A pack becomes visible only when the manifest is switched, after its file is in place.
 */
@Component
public class PackStore {

    private static final Logger logger = LoggerFactory.getLogger(PackStore.class);
    private static final String MANIFEST = "manifest.json";
    private static final String TEMP = ".tmp";
    private static final ObjectMapper SIGNED_JSON = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private final Path dir;
    private final int keepVersions;
    private final PackSigner signer;
    private final ObjectMapper json = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(SerializationFeature.INDENT_OUTPUT)
            .build();

    @Autowired
    public PackStore(AppApiProperties properties, PackSigner signer) {
        this(Path.of(properties.packs().dir()), properties.packs().keepVersions(), signer);
    }

    /** A store that signs nothing. */
    public PackStore(Path dir, int keepVersions) {
        this(dir, keepVersions, PackSigner.none());
    }

    public PackStore(Path dir, int keepVersions, PackSigner signer) {
        this.dir = dir;
        this.keepVersions = Math.max(1, keepVersions);
        this.signer = signer;
    }

    public Path dir() {
        return dir;
    }

    /** The published manifest; empty before the first pack build. */
    public PackManifest manifest() {
        Path file = dir.resolve(MANIFEST);
        try {
            return json.readValue(Files.readAllBytes(file), PackManifest.class);
        } catch (NoSuchFileException e) {
            return PackManifest.EMPTY;
        } catch (IOException e) {
            throw new UncheckedIOException("Pack manifest " + file + " cannot be read", e);
        }
    }

    /** Where the file of a pack version lives. */
    public Path file(String name, String version) {
        return dir.resolve(name).resolve(PackManifest.fileName(version));
    }

    public boolean exists(PackManifest.Entry entry) {
        return Files.isRegularFile(file(entry.name(), entry.version()));
    }

    /** A new file under {@code .tmp}, on the same file system as the packs (so it can be moved atomically). */
    public Path newTempFile(String suffix) {
        try {
            Path temp = dir.resolve(TEMP);
            Files.createDirectories(temp);
            return temp.resolve(UUID.randomUUID() + suffix);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** The version of a build of {@code name} on {@code date} that no file or manifest entry has used yet. */
    public String nextVersion(PackName name, LocalDate date) {
        List<String> used = new ArrayList<>();
        PackManifest manifest = manifest();
        Stream.concat(manifest.packs().stream(), manifest.retained().stream())
                .filter(entry -> entry.name().equals(name.id()))
                .forEach(entry -> used.add(entry.version()));
        used.addAll(versionsOnDisk(name.id()));
        return PackManifest.nextVersion(date, used);
    }

    /**
     * Publishes built packs: moves each file to its final name, then switches the manifest. If anything
     * fails the manifest stays as it was and the moved files are removed again.
     *
     * @param built        verified packs; may be empty when only fingerprints changed
     * @param fingerprints the database summary each pack (built or found unchanged) corresponds to
     * @return the new manifest
     */
    public PackManifest publish(List<BuiltPack> built, Map<PackName, String> fingerprints, Instant now) {
        PackManifest old = manifest();
        List<Path> moved = new ArrayList<>();
        try {
            for (BuiltPack pack : built) {
                Path target = file(pack.name().id(), pack.version());
                Files.createDirectories(target.getParent());
                move(pack.file(), target);
                moved.add(target);
            }
            PackManifest next = next(old, built, fingerprints, now);
            write(next);
            prune(next);
            return manifest();
        } catch (IOException | RuntimeException e) {
            for (Path file : moved) {
                deleteQuietly(file);
            }
            throw e instanceof RuntimeException runtime ? runtime
                    : new UncheckedIOException("Publishing packs failed", (IOException) e);
        }
    }

    /**
     * Signs the published manifest again when its signature is missing or not valid for the keys the app accepts
     * (the signing key was set after the packs were built, or it was replaced). The packs keep their versions:
     * the apps download nothing because of it.
     *
     * @return true when the manifest was written again
     */
    public boolean signIfNeeded() {
        PackManifest manifest = manifest();
        if (!signer.enabled() || manifest.packs().isEmpty() || signatureIsValid(manifest)) {
            return false;
        }
        try {
            write(manifest);
        } catch (IOException e) {
            throw new UncheckedIOException("Signing the pack manifest failed", e);
        }
        logger.info("Pack manifest signed again");
        return true;
    }

    /** True when the manifest carries a signature of exactly its packs that the app accepts. */
    boolean signatureIsValid(PackManifest manifest) {
        PackManifest.Signed signed = manifest.signed();
        if (signed == null || signed.manifest() == null) {
            return false;
        }
        byte[] content;
        try {
            content = Base64.getUrlDecoder().decode(signed.manifest());
            if (!Arrays.equals(content, SIGNED_JSON.writeValueAsBytes(manifest.toSigned()))) {
                return false;
            }
        } catch (IllegalArgumentException | IOException e) {
            return false;
        }
        return signer.verifies(content, signed.signature());
    }

    /** Removes what an interrupted build left in {@code .tmp}. */
    public void clearTemp() {
        Path temp = dir.resolve(TEMP);
        if (!Files.isDirectory(temp)) {
            return;
        }
        try (Stream<Path> files = Files.list(temp)) {
            files.forEach(PackStore::deleteQuietly);
        } catch (IOException e) {
            logger.warn("Could not clean {}: {}", temp, e.getMessage());
        }
    }

    PackManifest next(PackManifest old, List<BuiltPack> built, Map<PackName, String> fingerprints, Instant now) {
        List<PackManifest.Entry> packs = new ArrayList<>();
        List<PackManifest.Entry> retained = new ArrayList<>();
        for (PackName name : PackName.values()) {
            PackManifest.Entry current = old.current(name).orElse(null);
            List<PackManifest.Entry> earlier = new ArrayList<>(old.retained().stream()
                    .filter(entry -> entry.name().equals(name.id())).toList());
            BuiltPack replacement = built.stream().filter(pack -> pack.name() == name).findFirst().orElse(null);
            String fingerprint = fingerprints.get(name);
            if (replacement != null) {
                packs.add(replacement.toEntry(fingerprint));
                if (current != null) {
                    earlier.add(0, current);
                }
            } else if (current != null) {
                packs.add(fingerprint == null ? current : current.withFingerprint(fingerprint));
            }
            retained.addAll(earlier.subList(0, Math.min(earlier.size(), keepVersions - 1)));
        }
        return new PackManifest(now, packs, retained);
    }

    /** Writes the manifest with a signature of its packs, or without one when this process has no key. */
    private void write(PackManifest unsigned) throws IOException {
        PackManifest manifest = unsigned.withSigned(sign(unsigned));
        Files.createDirectories(dir);
        Path temp = dir.resolve(MANIFEST + ".tmp");
        Files.write(temp, json.writeValueAsBytes(manifest));
        try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
        move(temp, dir.resolve(MANIFEST));
    }

    private PackManifest.Signed sign(PackManifest manifest) throws IOException {
        if (!signer.enabled()) {
            if (!manifest.packs().isEmpty()) {
                logger.warn("The pack manifest is not signed (APP_PACKS_SIGNING_KEY is not set):"
                        + " apps that check the signature take no pack from this server");
            }
            return null;
        }
        // Compact and in the order of the record: these exact bytes are what the app verifies and reads.
        byte[] content = SIGNED_JSON.writeValueAsBytes(manifest.toSigned());
        return new PackManifest.Signed(Base64.getUrlEncoder().withoutPadding().encodeToString(content), signer.sign(content));
    }

    /** Deletes pack files that the manifest no longer names (older than the kept versions, or never published). */
    private void prune(PackManifest manifest) {
        for (PackName name : PackName.values()) {
            Set<String> keep = new HashSet<>();
            Stream.concat(manifest.packs().stream(), manifest.retained().stream())
                    .filter(entry -> entry.name().equals(name.id()))
                    .forEach(entry -> keep.add(entry.version()));
            for (String version : versionsOnDisk(name.id())) {
                if (!keep.contains(version)) {
                    deleteQuietly(file(name.id(), version));
                }
            }
        }
        clearTemp();
    }

    private List<String> versionsOnDisk(String name) {
        Path packDir = dir.resolve(name);
        if (!Files.isDirectory(packDir)) {
            return List.of();
        }
        String suffix = PackManifest.fileName("");
        try (Stream<Path> files = Files.list(packDir)) {
            return files.map(path -> path.getFileName().toString())
                    .filter(file -> file.endsWith(suffix))
                    .map(file -> file.substring(0, file.length() - suffix.length()))
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            logger.warn("Could not delete {}: {}", file, e.getMessage());
        }
    }
}
