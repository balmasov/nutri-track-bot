package com.nutritrack.bot.appapi.packs;

import com.nutritrack.bot.appapi.AppApiProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Signs the pack manifest with an Ed25519 key (APP_PACKS_SIGNING_KEY), so the app can tell that a manifest, and
 * through its {@code sha256} values every pack file, comes from us, whichever host handed it out: this server or
 * the copy of the packs in a GitHub release ({@code .github/workflows/packs.yml}).
 * <p>
 * The app accepts two public keys, the current one and the next one (rotation: {@code docs/deploy/pack-signing.md}).
 * Both are listed in {@code packs/signing-keys.txt}, which the app's tests compare with the keys pinned in the
 * app. A signature that none of them verifies is useless, so {@link #sign} fails instead of handing it out:
 * a wrong key stops the publishing, it does not reach the phones.
 * <p>
 * Without a key nothing is signed. Apps that check signatures then take no pack from this server.
 */
@Component
public class PackSigner {

    /** Says what is signed: a signature made for something else can never pass as a pack manifest. */
    static final String CONTEXT = "nutritrack-pack-manifest-v1\n";

    static final String ACCEPTED_KEYS_RESOURCE = "/packs/signing-keys.txt";

    private static final int KEY_BYTES = 32;
    /** SEQUENCE { SEQUENCE { OID 1.3.101.112 (Ed25519) }, BIT STRING (33 bytes: 0 unused bits + 32) }, RFC 8410. */
    private static final byte[] ED25519_SPKI_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    private final PrivateKey key;
    private final List<byte[]> acceptedKeys;

    @Autowired
    public PackSigner(AppApiProperties properties) {
        this(properties.packs().signingKey(), acceptedKeys());
    }

    /**
     * @param privateKey   PKCS#8 of an Ed25519 key, as PEM ({@code openssl genpkey -algorithm ed25519}) or as the
     *                     base64 between the PEM lines; empty or null: no signing
     * @param acceptedKeys raw 32-byte public keys the app accepts
     */
    public PackSigner(String privateKey, List<byte[]> acceptedKeys) {
        this.key = privateKey == null || privateKey.isBlank() ? null : parse(privateKey);
        this.acceptedKeys = acceptedKeys.stream().map(byte[]::clone).toList();
    }

    /** A signer that signs nothing. */
    public static PackSigner none() {
        return new PackSigner(null, List.of());
    }

    public boolean enabled() {
        return key != null;
    }

    /**
     * @param manifest the bytes the app will read the manifest from
     * @return the signature as base64url without padding
     * @throws IllegalStateException when there is no key, or the key is not one the app accepts
     */
    public String sign(byte[] manifest) {
        if (key == null) {
            throw new IllegalStateException("APP_PACKS_SIGNING_KEY is not set");
        }
        byte[] message = message(manifest);
        byte[] signature;
        try {
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(key);
            signer.update(message);
            signature = signer.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("The pack manifest could not be signed", e);
        }
        if (acceptedKeys.stream().noneMatch(publicKey -> verify(publicKey, message, signature))) {
            throw new IllegalStateException("APP_PACKS_SIGNING_KEY is not one of the keys the app accepts"
                    + " (src/main/resources" + ACCEPTED_KEYS_RESOURCE + "): no app would take the packs");
        }
        return ENCODER.encodeToString(signature);
    }

    /** True when {@code signature} (base64url) is a signature of {@code manifest} by one of the accepted keys. */
    public boolean verifies(byte[] manifest, String signature) {
        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(signature);
        } catch (IllegalArgumentException | NullPointerException e) {
            return false;
        }
        byte[] message = message(manifest);
        return acceptedKeys.stream().anyMatch(publicKey -> verify(publicKey, message, decoded));
    }

    private static byte[] message(byte[] manifest) {
        byte[] context = CONTEXT.getBytes(StandardCharsets.UTF_8);
        byte[] message = new byte[context.length + manifest.length];
        System.arraycopy(context, 0, message, 0, context.length);
        System.arraycopy(manifest, 0, message, context.length, manifest.length);
        return message;
    }

    private static boolean verify(byte[] publicKey, byte[] message, byte[] signature) {
        if (publicKey.length != KEY_BYTES) {
            return false;
        }
        try {
            byte[] encoded = new byte[ED25519_SPKI_PREFIX.length + KEY_BYTES];
            System.arraycopy(ED25519_SPKI_PREFIX, 0, encoded, 0, ED25519_SPKI_PREFIX.length);
            System.arraycopy(publicKey, 0, encoded, ED25519_SPKI_PREFIX.length, KEY_BYTES);
            PublicKey key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(key);
            verifier.update(message);
            return verifier.verify(signature);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** Never puts the key, or a part of it, into a message: the text ends up in logs. */
    private static PrivateKey parse(String text) {
        String base64 = text.lines()
                .map(String::strip)
                .filter(line -> !line.startsWith("-----"))
                .reduce("", String::concat);
        try {
            byte[] pkcs8 = Base64.getDecoder().decode(base64);
            return KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(pkcs8));
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            throw new IllegalStateException("APP_PACKS_SIGNING_KEY is not an Ed25519 private key in PKCS#8"
                    + " (the output of `openssl genpkey -algorithm ed25519`)");
        }
    }

    /** The public keys of {@code packs/signing-keys.txt}: lines of {@code <label> <base64url key>}; # starts a comment. */
    static List<byte[]> acceptedKeys() {
        List<byte[]> keys = new ArrayList<>();
        try (InputStream in = PackSigner.class.getResourceAsStream(ACCEPTED_KEYS_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(ACCEPTED_KEYS_RESOURCE + " is missing");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                String stripped = line.strip();
                if (stripped.isEmpty() || stripped.startsWith("#")) {
                    continue;
                }
                String[] parts = stripped.split("\\s+");
                byte[] key = parts.length == 2 ? Base64.getUrlDecoder().decode(parts[1]) : new byte[0];
                if (key.length != KEY_BYTES) {
                    throw new IllegalStateException(ACCEPTED_KEYS_RESOURCE + ": not a key line: " + stripped);
                }
                keys.add(key);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return keys;
    }
}
