package com.nutritrack.shared.packs

/**
 * The Ed25519 public keys this app accepts for the signature of a pack list: the key in use and the one that
 * replaces it when it has to go. Raw 32 bytes, base64url without padding.
 *
 * The same two keys are in the server's `nutri-track-bot/src/main/resources/packs/signing-keys.txt`
 * (`PackSigningKeysTest` compares them), and the server refuses to sign with any other key. A rotation changes both
 * places together (`docs/deploy/pack-signing.md`): the app that is released accepts the next key before anything is
 * signed with it.
 */
object PackSigningKeys {
    const val CURRENT = "Rc6CZhuVFj3zP_alZJjQFTELWRkfXd3mLWauDwEAV_I"
    const val NEXT = "i368x95REr_D4E8syQUKuvEVc2usbUV5p3BPKpErtmQ"

    val PINNED: List<String> = listOf(CURRENT, NEXT)
}
