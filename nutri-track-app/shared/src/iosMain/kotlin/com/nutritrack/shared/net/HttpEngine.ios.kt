package com.nutritrack.shared.net

import io.ktor.client.engine.darwin.Darwin

// Not written yet for iOS: the Darwin engine gives no handle on its open connections, so a connection that is idle
// when the app goes offline-only is closed by the system later. No request is sent in that mode all the same.
actual fun platformHttp(): PlatformHttp = PlatformHttp(Darwin.create())
