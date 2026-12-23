package com.nutritrack.bot.appapi.packs;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * A signing key made for one test run. The real keys are not in the repository, and the signer refuses a key the app
 * does not accept, so tests bring a pair of their own and say that it is the accepted one.
 */
public final class TestPackSigning {

    private static final KeyPair KEYS = newKeyPair();

    private TestPackSigning() {
    }

    public static KeyPair newKeyPair() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** PKCS#8 as PEM, the form `openssl genpkey -algorithm ed25519` writes. */
    public static String pem(KeyPair keys) {
        return "-----BEGIN PRIVATE KEY-----\n" + Base64.getEncoder().encodeToString(keys.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
    }

    /** The raw 32 bytes of the public key (the end of its X.509 form). */
    public static byte[] rawPublicKey(KeyPair keys) {
        byte[] encoded = keys.getPublic().getEncoded();
        return Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length);
    }

    public static PackSigner signer(KeyPair keys) {
        return new PackSigner(pem(keys), List.of(rawPublicKey(keys)));
    }

    /** The signer of {@link Config}: what a test verifies the served manifest with. */
    public static PackSigner signer() {
        return signer(KEYS);
    }

    /** The bytes a signature of {@code manifest} (base64url of the JSON) covers. */
    public static byte[] content(PackManifest.Signed signed) {
        return Base64.getUrlDecoder().decode(signed.manifest().getBytes(StandardCharsets.US_ASCII));
    }

    /** Import it into a Spring test: the application then signs its manifest with the test key. */
    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        PackSigner testPackSigner() {
            return signer();
        }
    }
}
