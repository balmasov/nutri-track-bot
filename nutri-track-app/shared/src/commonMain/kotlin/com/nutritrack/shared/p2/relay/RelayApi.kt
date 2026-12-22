package com.nutritrack.shared.p2.relay

import com.nutritrack.shared.net.AppHttp
import com.nutritrack.shared.net.OfflineOnlyException
import com.nutritrack.shared.net.RemoteException
import com.nutritrack.shared.net.UpdateRequiredException
import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.p2.identity.P2Keys
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** A relay call the server refused with a known `error` code (§3.2). */
class RelayRefused(val status: Int, val code: String) : Exception("relay refused: $status $code")

@Serializable
internal data class RegisterRequest(val deviceId: String, val signKey: String, val boxKey: String, val sig: String)

@Serializable
internal data class ChallengeRequest(val deviceId: String)

@Serializable
internal data class ChallengeResponse(val nonce: String, val expiresAt: JsonElement? = null)

@Serializable
internal data class TokenRequest(val deviceId: String, val nonce: String, val installationId: String, val claim: Boolean, val sig: String)

@Serializable
internal data class TokenResponse(val token: String, val expiresAt: JsonElement? = null)

@Serializable
data class DeviceKeys(val deviceId: String, val signKey: String, val boxKey: String)

@Serializable
internal data class OutgoingMessage(val to: String, val body: String)

@Serializable
internal data class SendRequest(val messages: List<OutgoingMessage>)

@Serializable
data class SendResult(val to: String, val id: Long? = null, val error: String? = null)

@Serializable
internal data class SendResponse(val results: List<SendResult>)

@Serializable
data class RelayMessage(val id: Long, val from: String, val body: String, val receivedAt: Long? = null)

@Serializable
data class MessagePage(val messages: List<RelayMessage>, val more: Boolean = false)

@Serializable
internal data class AckRequest(val ids: List<Long>)

@Serializable
internal data class InviteRequest(val inviteId: String, val payload: String)

@Serializable
data class InviteResponse(val payload: String, val expiresAt: JsonElement? = null)

@Serializable
private data class ErrorBody(val error: String = "")

/**
 * The relay endpoints of our server (`/api/app/v1/relay`, `docs/api/app-relay-api.yaml`), through the app's one
 * HTTP client ([AppHttp]): offline-only mode and the one-host rule apply here too. Authenticated calls carry a
 * bearer token, which [RelaySession] gets and caches. Failures: [RemoteException] (no connection, offline-only, bad
 * answer) or [RelayRefused] (an error code of the contract).
 */
class RelayApi(private val http: AppHttp) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    /** `POST /devices`: idempotent; a different key pair for the same id is `409 device_conflict`. */
    suspend fun register(keys: P2Keys) {
        val signKey = B64.encode(keys.signPublic)
        val boxKey = B64.encode(keys.boxPublic)
        val sig = B64.encode(keys.sign("nt-relay-register-v1\n${keys.deviceId}\n$signKey\n$boxKey".encodeToByteArray()))
        call<RegisterRequest, Unit>(RegisterRequest.serializer(), RegisterRequest(keys.deviceId, signKey, boxKey, sig), null) {
            post(http.url("$BASE/devices")) { it() }
        }
    }

    /**
     * Challenge → signature → bearer token (valid 1 hour). The signature covers this installation's id and whether
     * the login [claim]s the identity for it (§3.2); another installation being the active one is
     * `409 superseded` ([RelayRefused]).
     */
    suspend fun token(keys: P2Keys, installationId: ByteArray, claim: Boolean): String {
        val challenge = call(ChallengeRequest.serializer(), ChallengeRequest(keys.deviceId), ChallengeResponse.serializer()) {
            post(http.url("$BASE/auth/challenge")) { it() }
        }
        val installation = B64.encode(installationId)
        val signed = "nt-relay-auth-v2\n${keys.deviceId}\n${challenge.nonce}\n$installation\n${if (claim) "claim" else "login"}"
        val sig = B64.encode(keys.sign(signed.encodeToByteArray()))
        return call(TokenRequest.serializer(), TokenRequest(keys.deviceId, challenge.nonce, installation, claim, sig), TokenResponse.serializer()) {
            post(http.url("$BASE/auth/token")) { it() }
        }.token
    }

    suspend fun deviceKeys(token: String, deviceId: String): DeviceKeys =
        call<Unit, DeviceKeys>(null, null, DeviceKeys.serializer()) { get(http.url("$BASE/devices/$deviceId")) { auth(token); it() } }

    suspend fun deleteMe(token: String) {
        call<Unit, Unit>(null, null, null) { delete(http.url("$BASE/devices/me")) { auth(token); it() } }
    }

    suspend fun send(token: String, messages: List<Pair<String, ByteArray>>): List<SendResult> =
        call(
            SendRequest.serializer(),
            SendRequest(messages.map { (to, wire) -> OutgoingMessage(to, B64.encode(wire)) }),
            SendResponse.serializer(),
        ) { post(http.url("$BASE/messages")) { auth(token); it() } }.results

    suspend fun messages(token: String, after: Long?, limit: Int = PAGE): MessagePage =
        call<Unit, MessagePage>(null, null, MessagePage.serializer()) {
            get(http.url("$BASE/messages")) {
                auth(token)
                if (after != null) parameter("after", after)
                parameter("limit", limit)
                it()
            }
        }

    suspend fun ack(token: String, ids: List<Long>) {
        if (ids.isEmpty()) return
        ids.chunked(MAX_ACK).forEach { chunk ->
            call<AckRequest, Unit>(AckRequest.serializer(), AckRequest(chunk), null) { post(http.url("$BASE/messages/ack")) { auth(token); it() } }
        }
    }

    suspend fun createInvite(token: String, inviteId: String, payload: ByteArray) {
        call<InviteRequest, Unit>(InviteRequest.serializer(), InviteRequest(inviteId, B64.encode(payload)), null) {
            post(http.url("$BASE/invites")) { auth(token); it() }
        }
    }

    /** No token: the student reads an invite before deciding (§2.3); the request carries only the token's hash. */
    suspend fun readInvite(inviteId: String): InviteResponse =
        call<Unit, InviteResponse>(null, null, InviteResponse.serializer()) { get(http.url("$BASE/invites/$inviteId")) { it() } }

    suspend fun useInvite(token: String, inviteId: String) {
        call<Unit, Unit>(null, null, null) { post(http.url("$BASE/invites/$inviteId/use")) { auth(token); it() } }
    }

    suspend fun cancelInvite(token: String, inviteId: String) {
        call<Unit, Unit>(null, null, null) { delete(http.url("$BASE/invites/$inviteId")) { auth(token); it() } }
    }

    private fun HttpRequestBuilder.auth(token: String) = header(HttpHeaders.Authorization, "Bearer $token")

    /**
     * One request: [send] gets a block that sets the JSON body (when [requestSerializer] is not null) and returns
     * the response; a 2xx answer is decoded with [responseSerializer] (null: the body is ignored).
     */
    private suspend fun <Q, R> call(
        requestSerializer: KSerializer<Q>?,
        request: Q?,
        responseSerializer: KSerializer<R>?,
        send: suspend io.ktor.client.HttpClient.(HttpRequestBuilder.() -> Unit) -> HttpResponse,
    ): R {
        val response = try {
            http.client.send {
                if (requestSerializer != null && request != null) {
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(requestSerializer, request))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OfflineOnlyException) {
            throw RemoteException(RemoteException.Reason.OFFLINE_ONLY, "offline-only", e)
        } catch (e: UpdateRequiredException) {
            throw RemoteException(RemoteException.Reason.UPDATE_REQUIRED, "update required", e)
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.UNREACHABLE, "relay unreachable", e)
        }
        val text = try {
            response.bodyAsText()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.UNREACHABLE, "relay answer broken", e)
        }
        val status = response.status
        if (status.value !in 200..299) {
            val code = runCatching { json.decodeFromString(ErrorBody.serializer(), text).error }.getOrDefault("")
            throw RelayRefused(status.value, code.ifEmpty { status.description })
        }
        @Suppress("UNCHECKED_CAST")
        if (responseSerializer == null) return Unit as R
        return try {
            json.decodeFromString(responseSerializer, text)
        } catch (e: Exception) {
            throw RemoteException(RemoteException.Reason.INVALID, "relay answer is not the contract", e)
        }
    }

    companion object {
        const val BASE = "/api/app/v1/relay"
        const val PAGE = 100
        const val MAX_ACK = 500
        const val MAX_BATCH = 50

        /**
         * Raw envelope bytes in one send: base64 makes them about 5.3 MB, below the server's 6 MiB request limit
         * (`RELAY_MAX_REQUEST_SIZE`). One message always goes, whatever its size (at most 256 KiB).
         */
        const val MAX_SEND_BYTES = 4_000_000

        /** The longest head of [items] whose sizes add up to [MAX_SEND_BYTES] at most (at least one item). */
        fun <T> fitting(items: List<T>, size: (T) -> Int): List<T> {
            var total = 0
            val out = ArrayList<T>()
            for (item in items) {
                total += size(item)
                if (out.isNotEmpty() && total > MAX_SEND_BYTES) break
                out += item
            }
            return out
        }

        /** Status of an expired or unknown token. */
        val UNAUTHORIZED = HttpStatusCode.Unauthorized.value

        /** Error code of a login from an installation that is not the active one (§3.2). */
        const val SUPERSEDED = "superseded"
    }
}
