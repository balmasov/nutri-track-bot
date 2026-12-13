package com.nutritrack.shared.net

import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The real engine (OkHttp, the one Android uses too) against a socket on this machine: a connection that is kept
 * alive after a request is closed the moment the app goes offline-only, not later by a timeout or by the server.
 */
class PlatformHttpTest {
    @Test
    fun goingOfflineClosesAConnectionThatIsKeptAlive() = runBlocking {
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { listener ->
            val closedByTheApp = CountDownLatch(1)
            thread(isDaemon = true) {
                listener.accept().use { socket ->
                    val head = socket.getInputStream().bufferedReader()
                    while (true) if (head.readLine().isNullOrEmpty()) break
                    socket.getOutputStream().run {
                        write(RESPONSE.toByteArray())
                        flush()
                    }
                    // Open for the next request. The read ends when the other side closes the connection.
                    if (runCatching { socket.getInputStream().read() }.getOrDefault(-1) == -1) closedByTheApp.countDown()
                }
            }
            val platform = platformHttp()
            val config = ServerConfig("http://127.0.0.1:${listener.localPort}", "test")
            val http = AppHttp(config, platform.engine, platform.closeConnections) { false }
            try {
                assertEquals(200, http.client.get(http.url(FoodApi.BASE + "/packs/manifest")).status.value)
                assertFalse(closedByTheApp.await(300, TimeUnit.MILLISECONDS), "The connection is kept for the next request")

                http.disconnect()

                assertTrue(closedByTheApp.await(5, TimeUnit.SECONDS), "The idle connection is closed at once")
            } finally {
                http.client.close()
            }
        }
    }

    private companion object {
        const val RESPONSE = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: 2\r\nConnection: keep-alive\r\n\r\n{}"
    }
}
