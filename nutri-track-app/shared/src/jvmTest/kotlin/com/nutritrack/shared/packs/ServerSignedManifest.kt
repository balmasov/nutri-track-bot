package com.nutritrack.shared.packs

import com.nutritrack.shared.net.SignedPackManifest

/**
 * A pack list as the server's own code signed it (`PackSigner`, JDK Ed25519) with the key the app pins as
 * [PackSigningKeys.CURRENT]: the `signed` field of `GET /api/app/v1/packs/manifest` of a local server, 2026-12-23,
 * after a refresh from the USDA releases. Public data, as every phone receives it; the private key is not in the
 * repository. With it [PackSignatureTest] proves that what the server signs is what the app accepts: the two sides
 * use different libraries (the JDK and libsodium) and must agree on the bytes.
 */
internal object ServerSignedManifest {
    val SIGNED = SignedPackManifest(
        manifest =
        "eyJmb3JtYXQiOjEsImdlbmVyYXRlZEF0IjoiMjAyNi0xMi0yM1QxOToyMDozMS4xNjQ0MDU5MDBaIiwicGFja3MiOlt7Im5hbWUi" +
        "OiJnZW5lcmljIiwidmVyc2lvbiI6IjIwMjYtMTItMjMuMSIsImJ1aWx0QXQiOiIyMDI2LTEyLTIzVDE5OjIwOjMxLjE2NDQwNTkw" +
        "MFoiLCJzaXplIjoyMTk4MTg2LCJ1bmNvbXByZXNzZWRTaXplIjo2NTAwMzUyLCJzaGEyNTYiOiIxZDU3ZjdkY2IwZDlmMmUzMzY2" +
        "ZWE2NTU5MDdkNWY1MWE4ZDg2MjI3YzQyMGE4ZTI3ZDA5MmZkMTI2NmE3ZTJmIiwicm93Q291bnRzIjp7ImZvb2QiOjEzNjUzLCJm" +
        "b29kX3BvcnRpb24iOjM2NjczLCJmb29kX2FsaWFzIjoxOTM2LCJyYXdfY29va2VkX3BhaXIiOjkxMSwiYnJhbmRfd29yZCI6NDYx" +
        "ODN9LCJzb3VyY2VSZWxlYXNlcyI6eyJmZGNfZm5kZHMiOiJGb29kRGF0YV9DZW50cmFsX3N1cnZleV9mb29kX2Nzdl8yMDI0LTEw" +
        "LTMxLnppcCIsImZkY19mb3VuZGF0aW9uIjoiRm9vZERhdGFfQ2VudHJhbF9mb3VuZGF0aW9uX2Zvb2RfY3N2XzIwMjYtMTAtMjku" +
        "emlwIiwiZmRjX3NyX2xlZ2FjeSI6IkZvb2REYXRhX0NlbnRyYWxfc3JfbGVnYWN5X2Zvb2RfY3N2XzIwMTgtMDQuemlwIn0sImxp" +
        "Y2VuY2UiOiJDQzAtMS4wIiwibGljZW5jZVVybCI6Imh0dHBzOi8vY3JlYXRpdmVjb21tb25zLm9yZy9wdWJsaWNkb21haW4vemVy" +
        "by8xLjAvIiwibGljZW5jZU5vdGljZSI6IlVTREEgRm9vZERhdGEgQ2VudHJhbCBkYXRhIGFyZSBpbiB0aGUgcHVibGljIGRvbWFp" +
        "biBhbmQgcHVibGlzaGVkIHVuZGVyIENDMCAxLjAgVW5pdmVyc2FsIChodHRwczovL2NyZWF0aXZlY29tbW9ucy5vcmcvcHVibGlj" +
        "ZG9tYWluL3plcm8vMS4wLykuIE5vIHBlcm1pc3Npb24gaXMgbmVlZGVkIHRvIHVzZSB0aGVtLiIsImF0dHJpYnV0aW9uIjoiVS5T" +
        "LiBEZXBhcnRtZW50IG9mIEFncmljdWx0dXJlLCBBZ3JpY3VsdHVyYWwgUmVzZWFyY2ggU2VydmljZS4gRm9vZERhdGEgQ2VudHJh" +
        "bC4gaHR0cHM6Ly9mZGMubmFsLnVzZGEuZ292IiwibWluQXBwU2NoZW1hVmVyc2lvbiI6MX0seyJuYW1lIjoiYnJhbmRlZCIsInZl" +
        "cnNpb24iOiIyMDI2LTEyLTIzLjEiLCJidWlsdEF0IjoiMjAyNi0xMi0yM1QxOToyMDozMS4xNjQ0MDU5MDBaIiwic2l6ZSI6NjEy" +
        "MzQ5ODgsInVuY29tcHJlc3NlZFNpemUiOjE1MzA0NzA0MCwic2hhMjU2IjoiM2ZkNmY5ZWFhYTdiMzg3YzU1OTY4ODUzNzZmNDZl" +
        "N2IzYWQyMjdiYzhmMjU1NzM0N2YwNjFlN2VkMmRlOTY0OSIsInJvd0NvdW50cyI6eyJmb29kIjo0MzI4NTYsImZvb2RfcG9ydGlv" +
        "biI6MzcwNzY5LCJmb29kX2JhcmNvZGUiOjQzMjg1NiwiYnJhbmRlZF9zZXJ2aW5nIjo0MzI4NTYsImZvb2RfYWxpYXMiOjB9LCJz" +
        "b3VyY2VSZWxlYXNlcyI6eyJmZGNfYnJhbmRlZCI6IkZvb2REYXRhX0NlbnRyYWxfYnJhbmRlZF9mb29kX2Nzdl8yMDI2LTEwLTI5" +
        "LnppcCJ9LCJsaWNlbmNlIjoiQ0MwLTEuMCIsImxpY2VuY2VVcmwiOiJodHRwczovL2NyZWF0aXZlY29tbW9ucy5vcmcvcHVibGlj" +
        "ZG9tYWluL3plcm8vMS4wLyIsImxpY2VuY2VOb3RpY2UiOiJVU0RBIEZvb2REYXRhIENlbnRyYWwgZGF0YSBhcmUgaW4gdGhlIHB1" +
        "YmxpYyBkb21haW4gYW5kIHB1Ymxpc2hlZCB1bmRlciBDQzAgMS4wIFVuaXZlcnNhbCAoaHR0cHM6Ly9jcmVhdGl2ZWNvbW1vbnMu" +
        "b3JnL3B1YmxpY2RvbWFpbi96ZXJvLzEuMC8pLiBObyBwZXJtaXNzaW9uIGlzIG5lZWRlZCB0byB1c2UgdGhlbS4iLCJhdHRyaWJ1" +
        "dGlvbiI6IlUuUy4gRGVwYXJ0bWVudCBvZiBBZ3JpY3VsdHVyZSwgQWdyaWN1bHR1cmFsIFJlc2VhcmNoIFNlcnZpY2UuIEZvb2RE" +
        "YXRhIENlbnRyYWwuIGh0dHBzOi8vZmRjLm5hbC51c2RhLmdvdiIsIm1pbkFwcFNjaGVtYVZlcnNpb24iOjF9XX0",
        signature =
        "pbyAmBNpZ-1ReaIvD2UVuUggFK1TT_Dkd5qSdgdpuA4Mffkaw4fFr7a20xMCKMmglt0QIoE00DQOPHezO_QhAA",
    )

    const val GENERATED_AT = "2026-12-23T19:20:31.164405900Z"
    const val GENERIC_VERSION = "2026-12-23.1"
    const val GENERIC_SHA256 = "1d57f7dcb0d9f2e3366ea655907d5f51a8d86227c420a8e27d092fd1266a7e2f"
}
