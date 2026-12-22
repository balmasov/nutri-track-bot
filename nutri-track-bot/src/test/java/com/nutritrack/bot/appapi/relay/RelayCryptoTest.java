package com.nutritrack.bot.appapi.relay;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

class RelayCryptoTest {

    private static final HexFormat HEX = HexFormat.of();

    // RFC 8032 §7.1, TEST 1 (empty message).
    private static final byte[] RFC_SECRET = HEX.parseHex("9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
    private static final byte[] RFC_PUBLIC = HEX.parseHex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
    private static final byte[] RFC_SIGNATURE = HEX.parseHex(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b");

    @Test
    void verifiesTheRfc8032TestVector() {
        assertThat(RelayCrypto.verifyEd25519(RFC_PUBLIC, new byte[0], RFC_SIGNATURE)).isTrue();
    }

    @Test
    void theRfcSecretKeySignsToTheRfcSignatureWithTheJdk() throws Exception {
        // PKCS#8 for a raw Ed25519 seed (RFC 8410): what a client holding the secret would do
        byte[] pkcs8 = HEX.parseHex("302e020100300506032b657004220420" + HEX.formatHex(RFC_SECRET));
        java.security.PrivateKey secret = java.security.KeyFactory.getInstance("Ed25519")
                .generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pkcs8));
        java.security.Signature signer = java.security.Signature.getInstance("Ed25519");
        signer.initSign(secret);

        assertThat(signer.sign()).isEqualTo(RFC_SIGNATURE); // Ed25519 is deterministic
    }

    @Test
    void rejectsAnyChangeToMessageSignatureOrKey() {
        assertThat(RelayCrypto.verifyEd25519(RFC_PUBLIC, new byte[]{0}, RFC_SIGNATURE)).isFalse();

        byte[] signature = RFC_SIGNATURE.clone();
        signature[10] ^= 1;
        assertThat(RelayCrypto.verifyEd25519(RFC_PUBLIC, new byte[0], signature)).isFalse();

        byte[] key = RFC_PUBLIC.clone();
        key[0] ^= 1;
        assertThat(RelayCrypto.verifyEd25519(key, new byte[0], RFC_SIGNATURE)).isFalse();
    }

    @Test
    void malformedInputIsFalseNotAnException() {
        assertThat(RelayCrypto.verifyEd25519(new byte[31], new byte[0], RFC_SIGNATURE)).isFalse();
        assertThat(RelayCrypto.verifyEd25519(RFC_PUBLIC, new byte[0], new byte[63])).isFalse();
        assertThat(RelayCrypto.verifyEd25519(null, new byte[0], RFC_SIGNATURE)).isFalse();
        // y = 2^255 - 1 (all bits set): not a canonical point encoding
        byte[] notAPoint = new byte[32];
        java.util.Arrays.fill(notAPoint, (byte) 0xff);
        assertThat(RelayCrypto.verifyEd25519(notAPoint, new byte[0], RFC_SIGNATURE)).isFalse();
    }

    @Test
    void aJdkKeyPairActsAsAClient() throws Exception {
        TestDevice device = new TestDevice();
        String text = "nt-relay-auth-v1\n" + device.id() + "\nabc";

        byte[] sig = device.sign(text);

        assertThat(device.signKey()).hasSize(32);
        assertThat(sig).hasSize(64);
        assertThat(RelayCrypto.verifyEd25519(device.signKey(), text, sig)).isTrue();
        assertThat(RelayCrypto.verifyEd25519(device.signKey(), text + "x", sig)).isFalse();
        assertThat(RelayCrypto.verifyEd25519(new TestDevice().signKey(), text, sig)).isFalse();
    }

    @Test
    void base64urlWithoutPaddingOnly() {
        byte[] bytes = {(byte) 0xfb, (byte) 0xff, 0x01};
        assertThat(RelayCrypto.b64(bytes)).isEqualTo("-_8B");
        assertThat(RelayCrypto.fromB64("-_8B")).isEqualTo(bytes);
        assertThat(RelayCrypto.b64(new byte[32])).hasSize(43).doesNotContain("=");
        assertThat(RelayCrypto.fromB64("AAE")).isEqualTo(new byte[]{0, 1});

        assertThat(RelayCrypto.fromB64("AAE=")).isNull();      // padding
        assertThat(RelayCrypto.fromB64("+/8B")).isNull();      // standard alphabet
        assertThat(RelayCrypto.fromB64("AAAAA")).isNull();     // impossible length
        assertThat(RelayCrypto.fromB64("AA AA")).isNull();
        assertThat(RelayCrypto.fromB64(null)).isNull();
        assertThat(RelayCrypto.fromB64("")).isEmpty();
    }

    @Test
    void decodedLengthWithoutDecoding() {
        for (int n = 0; n < 70; n++) {
            assertThat(RelayCrypto.decodedLength(RelayCrypto.b64(new byte[n]))).as("n=" + n).isEqualTo(n);
        }
    }

    @Test
    void deviceIds() {
        assertThat(RelayCrypto.isDeviceId("MFRGGZDFMZTWQ2LKNNWG23TPOA")).isTrue();
        assertThat(RelayCrypto.isDeviceId("MFRGGZDFMZTWQ2LKNNWG23TPO")).isFalse();   // 25
        assertThat(RelayCrypto.isDeviceId("mfrggzdfmztwq2lknnwg23tpoa")).isFalse();  // lower case
        assertThat(RelayCrypto.isDeviceId("MFRGGZDFMZTWQ2LKNNWG23TPO1")).isFalse();  // 1 is not base32
        assertThat(RelayCrypto.isDeviceId(null)).isFalse();
    }

    @Test
    void tokensAreStoredAsTheirSha256() {
        // FIPS 180-2 example: SHA-256("abc")
        assertThat(HEX.formatHex(RelayService.tokenHash("abc".getBytes(StandardCharsets.US_ASCII))))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
        byte[] token = RelayCrypto.randomBytes(32);
        assertThat(RelayService.tokenHash(token)).hasSize(32).isNotEqualTo(token).isEqualTo(RelayService.tokenHash(token.clone()));
        assertThat(RelayCrypto.randomBytes(32)).isNotEqualTo(token);
    }
}
