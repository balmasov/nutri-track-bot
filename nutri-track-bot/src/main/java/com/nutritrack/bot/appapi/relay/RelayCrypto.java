package com.nutritrack.bot.appapi.relay;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The only cryptography the relay does (P2-DESIGN.md §2): Ed25519 signature checks with the JDK's own EdDSA,
 * SHA-256 and {@link SecureRandom}. Nothing home-made: an Ed25519 public key arrives as its raw 32 bytes and is
 * handed to the JDK wrapped in the fixed X.509 SubjectPublicKeyInfo prefix of RFC 8410.
 * <p>
 * Binary values travel as base64url <b>without padding</b> (RFC 4648 §5); the decoder here accepts exactly that.
 */
public final class RelayCrypto {

    public static final int KEY_BYTES = 32;
    public static final int SIGNATURE_BYTES = 64;
    public static final Pattern DEVICE_ID = Pattern.compile("^[A-Z2-7]{26}$");

    /** SEQUENCE { SEQUENCE { OID 1.3.101.112 (Ed25519) }, BIT STRING (33 bytes: 0 unused bits + 32) }. */
    private static final byte[] ED25519_SPKI_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");
    private static final Pattern BASE64URL = Pattern.compile("^[A-Za-z0-9_-]*$");
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final SecureRandom RANDOM = new SecureRandom();

    private RelayCrypto() {
    }

    /**
     * @param publicKey raw 32-byte Ed25519 public key
     * @return true only for a valid signature of {@code message} by that key; false for anything malformed
     */
    public static boolean verifyEd25519(byte[] publicKey, byte[] message, byte[] signature) {
        if (publicKey == null || publicKey.length != KEY_BYTES || signature == null
                || signature.length != SIGNATURE_BYTES || message == null) {
            return false;
        }
        try {
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(ed25519PublicKey(publicKey));
            verifier.update(message);
            return verifier.verify(signature);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false; // not a point on the curve, non-canonical encoding, ...
        }
    }

    /** UTF-8 of a signed text; the convenience form of {@link #verifyEd25519(byte[], byte[], byte[])}. */
    public static boolean verifyEd25519(byte[] publicKey, String message, byte[] signature) {
        return verifyEd25519(publicKey, message.getBytes(StandardCharsets.UTF_8), signature);
    }

    static PublicKey ed25519PublicKey(byte[] raw) throws GeneralSecurityException {
        byte[] encoded = new byte[ED25519_SPKI_PREFIX.length + KEY_BYTES];
        System.arraycopy(ED25519_SPKI_PREFIX, 0, encoded, 0, ED25519_SPKI_PREFIX.length);
        System.arraycopy(raw, 0, encoded, ED25519_SPKI_PREFIX.length, KEY_BYTES);
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
    }

    public static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is part of every JDK", e);
        }
    }

    public static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /** base64url without padding. */
    public static String b64(byte[] bytes) {
        return ENCODER.encodeToString(bytes);
    }

    /**
     * Decodes base64url without padding.
     *
     * @return the bytes, or null when the text is not exactly that encoding (padding, other alphabet, bad length)
     */
    public static byte[] fromB64(String text) {
        if (text == null || text.length() % 4 == 1 || !BASE64URL.matcher(text).matches()) {
            return null;
        }
        try {
            return DECODER.decode(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Length in bytes of base64url text without padding, without decoding it (text assumed well-formed). */
    public static long decodedLength(String text) {
        long length = text.length();
        return length / 4 * 3 + Math.max(0, length % 4 - 1);
    }

    public static boolean isDeviceId(String value) {
        return value != null && DEVICE_ID.matcher(value).matches();
    }
}
