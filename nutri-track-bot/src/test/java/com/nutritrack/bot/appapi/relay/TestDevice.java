package com.nutritrack.bot.appapi.relay;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.Signature;
import java.util.Arrays;

/**
 * A phone as the relay sees it, made with the JDK: an Ed25519 key pair (the raw public key is the last 32 bytes
 * of its X.509 encoding), a random box key (opaque to the server) and a random device id of the right shape (the
 * server does not derive ids from keys).
 */
final class TestDevice {

    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final KeyPair keys;
    private final String id;
    private final byte[] boxKey = RelayCrypto.randomBytes(32);
    /** This installation of the app (a restore on another phone is another TestDevice-like installation id). */
    private final String installation = newInstallation();

    TestDevice() {
        this(randomId());
    }

    /** Another key pair under a given id (to squat it). */
    TestDevice(String id) {
        try {
            keys = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
        this.id = id;
    }

    private static String randomId() {
        StringBuilder chars = new StringBuilder();
        for (int i = 0; i < 26; i++) {
            chars.append(BASE32.charAt(RANDOM.nextInt(32)));
        }
        return chars.toString();
    }

    String id() {
        return id;
    }

    byte[] signKey() {
        byte[] encoded = keys.getPublic().getEncoded();
        return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
    }

    String signKeyB64() {
        return RelayCrypto.b64(signKey());
    }

    String boxKeyB64() {
        return RelayCrypto.b64(boxKey);
    }

    byte[] sign(String text) {
        try {
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(keys.getPrivate());
            signer.update(text.getBytes(StandardCharsets.UTF_8));
            return signer.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    String registerSig() {
        return RelayCrypto.b64(sign("nt-relay-register-v1\n" + id + "\n" + signKeyB64() + "\n" + boxKeyB64()));
    }

    static String newInstallation() {
        return RelayCrypto.b64(RelayCrypto.randomBytes(16));
    }

    String installation() {
        return installation;
    }

    /** The first login format, without an installation id. */
    String authSigV1(String nonce) {
        return RelayCrypto.b64(sign("nt-relay-auth-v1\n" + id + "\n" + nonce));
    }

    String authSig(String nonce, String installationId, boolean claim) {
        return RelayCrypto.b64(sign("nt-relay-auth-v2\n" + id + "\n" + nonce + "\n" + installationId + "\n"
                + (claim ? "claim" : "login")));
    }
}
