package com.nutritrack.shared.net

import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.OkHttpClient

actual fun platformHttp(): PlatformHttp {
    val okHttp = OkHttpClient()
    return PlatformHttp(
        engine = OkHttp.create { preconfigured = okHttp },
        closeConnections = {
            // On OkHttp's own threads: closing a TLS connection writes to it, which the caller's thread (it may be
            // the main one) must not do.
            okHttp.dispatcher.executorService.execute {
                okHttp.dispatcher.cancelAll()
                okHttp.connectionPool.evictAll()
            }
        },
    )
}
