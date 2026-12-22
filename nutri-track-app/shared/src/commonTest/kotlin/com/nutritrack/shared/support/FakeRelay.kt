package com.nutritrack.shared.support

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.p2.B64
import com.nutritrack.shared.p2.Sodium
import com.nutritrack.shared.p2.identity.KeyDerivation
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * The relay of P2-DESIGN.md §3 in memory, for tests of several phones: registration with its signature, challenges,
 * tokens, mailboxes, invites. One instance is the server for every [access] made from it.
 */
class FakeRelay {
    data class Seen(val method: String, val path: String)

    val seen = mutableListOf<Seen>()

    /** True: every request fails before an answer (no connection). */
    var down = false

    class Device(val signKey: ByteArray, val boxKey: ByteArray)

    val devices = mutableMapOf<String, Device>()
    private val challenges = mutableMapOf<String, String>()
    val tokens = mutableMapOf<String, String>()

    /** The active installation per device id (base64url). */
    val installations = mutableMapOf<String, String>()

    class Stored(val id: Long, val to: String, val from: String, val body: String)

    val mailbox = mutableListOf<Stored>()
    private var nextId = 1L

    class Invite(val coach: String, var payload: String?, var used: Boolean = false)

    val invites = mutableMapOf<String, Invite>()

    private val json = Json { ignoreUnknownKeys = true }

    val engine = MockEngine { request ->
        if (down) throw IllegalStateException("connection refused")
        answer(request)
    }

    fun access(closeConnections: () -> Unit = {}) = ServerAccess(
        ServerConfig(FakeServer.BASE_URL, "0.1-test"), engine, "no-packs", { _: String -> error("no packs") as SqlDriver }, closeConnections,
    )

    /** Forgets every token: the next authenticated call gets a 401. */
    fun expireTokens() = tokens.clear()

    private fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        val base = "/api/app/v1/relay"
        val path = request.url.encodedPath
        seen.add(Seen(request.method.value, path))
        if (!path.startsWith(base)) return error(HttpStatusCode.NotFound, "not_found")
        val p = path.removePrefix(base)
        val body = (request.body as? TextContent)?.text?.let { json.parseToJsonElement(it).jsonObject }
        val caller = request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer ")?.let { tokens[it] }
        fun authed(block: (String) -> HttpResponseData): HttpResponseData =
            if (caller == null || caller !in devices) error(HttpStatusCode.Unauthorized, "unauthorized") else block(caller)
        return when {
            request.method == HttpMethod.Post && p == "/devices" -> register(body!!)
            request.method == HttpMethod.Post && p == "/auth/challenge" -> {
                val id = body!!.str("deviceId")
                if (id !in devices) return error(HttpStatusCode.NotFound, "unknown_device")
                val nonce = B64.encode(Sodium.random(32))
                challenges[nonce] = id
                ok(buildJsonObject { put("nonce", JsonPrimitive(nonce)); put("expiresAt", JsonPrimitive(0)) })
            }
            request.method == HttpMethod.Post && p == "/auth/token" -> {
                val id = body!!.str("deviceId")
                val nonce = body.str("nonce")
                if (challenges.remove(nonce) != id) return error(HttpStatusCode.Unauthorized, "bad_challenge")
                // As the server (§3.2): the installation id and the claim are signed; one active installation per device.
                val installation = body.str("installationId")
                val claim = body["claim"]?.jsonPrimitive?.content == "true"
                val message = "nt-relay-auth-v2\n$id\n$nonce\n$installation\n${if (claim) "claim" else "login"}".encodeToByteArray()
                if (!KeyDerivation.verify(B64.decode(body.str("sig")), message, devices.getValue(id).signKey)) {
                    return error(HttpStatusCode.Unauthorized, "bad_signature")
                }
                val active = installations[id]
                if (active != installation) {
                    if (active != null && !claim) return error(HttpStatusCode.Conflict, "superseded")
                    tokens.values.removeAll { it == id }
                    installations[id] = installation
                }
                val token = B64.encode(Sodium.random(32))
                tokens[token] = id
                ok(buildJsonObject { put("token", JsonPrimitive(token)); put("expiresAt", JsonPrimitive(0)) })
            }
            request.method == HttpMethod.Get && p.startsWith("/devices/") -> authed {
                val d = devices[p.removePrefix("/devices/")] ?: return@authed error(HttpStatusCode.NotFound, "unknown_device")
                ok(buildJsonObject {
                    put("deviceId", JsonPrimitive(p.removePrefix("/devices/")))
                    put("signKey", JsonPrimitive(B64.encode(d.signKey)))
                    put("boxKey", JsonPrimitive(B64.encode(d.boxKey)))
                })
            }
            request.method == HttpMethod.Delete && p == "/devices/me" -> authed { me ->
                devices.remove(me)
                mailbox.removeAll { it.to == me }
                tokens.values.removeAll { it == me }
                installations.remove(me)
                invites.values.removeAll { it.coach == me }
                respond("", HttpStatusCode.NoContent)
            }
            request.method == HttpMethod.Post && p == "/messages" -> authed { me ->
                val results = buildJsonArray {
                    for (m in body!!["messages"]!!.jsonArray) {
                        val to = m.jsonObject.str("to")
                        add(buildJsonObject {
                            put("to", JsonPrimitive(to))
                            if (to !in devices) {
                                put("error", JsonPrimitive("unknown_recipient"))
                            } else {
                                val id = nextId++
                                mailbox.add(Stored(id, to, me, m.jsonObject.str("body")))
                                put("id", JsonPrimitive(id))
                            }
                        })
                    }
                }
                ok(buildJsonObject { put("results", results) })
            }
            request.method == HttpMethod.Get && p == "/messages" -> authed { me ->
                val after = request.url.parameters["after"]?.toLong() ?: 0
                val limit = request.url.parameters["limit"]?.toInt() ?: 50
                val mine = mailbox.filter { it.to == me && it.id > after }
                ok(buildJsonObject {
                    put("messages", JsonArray(mine.take(limit).map {
                        buildJsonObject {
                            put("id", JsonPrimitive(it.id)); put("from", JsonPrimitive(it.from)); put("body", JsonPrimitive(it.body))
                            put("receivedAt", JsonPrimitive(0))
                        }
                    }))
                    put("more", JsonPrimitive(mine.size > limit))
                })
            }
            request.method == HttpMethod.Post && p == "/messages/ack" -> authed { me ->
                val ids = body!!["ids"]!!.jsonArray.map { it.jsonPrimitive.long }.toSet()
                val before = mailbox.size
                mailbox.removeAll { it.to == me && it.id in ids }
                ok(buildJsonObject { put("deleted", JsonPrimitive(before - mailbox.size)) })
            }
            request.method == HttpMethod.Post && p == "/invites" -> authed { me ->
                val id = body!!.str("inviteId")
                if (id in invites) return@authed error(HttpStatusCode.Conflict, "invite_exists")
                invites[id] = Invite(me, body.str("payload"))
                respond("""{"expiresAt":0}""", HttpStatusCode.Created, headersOf(HttpHeaders.ContentType, "application/json"))
            }
            request.method == HttpMethod.Get && p.startsWith("/invites/") -> {
                val invite = invites[p.removePrefix("/invites/")] ?: return error(HttpStatusCode.NotFound, "unknown_invite")
                if (invite.used) return error(HttpStatusCode.Gone, "invite_gone")
                ok(buildJsonObject { put("payload", JsonPrimitive(invite.payload)); put("expiresAt", JsonPrimitive(0)) })
            }
            request.method == HttpMethod.Post && p.startsWith("/invites/") && p.endsWith("/use") -> authed {
                val invite = invites[p.removePrefix("/invites/").removeSuffix("/use")] ?: return@authed error(HttpStatusCode.NotFound, "unknown_invite")
                if (invite.used) return@authed error(HttpStatusCode.Gone, "invite_gone")
                invite.used = true
                invite.payload = null
                respond("", HttpStatusCode.NoContent)
            }
            request.method == HttpMethod.Delete && p.startsWith("/invites/") -> authed { me ->
                val id = p.removePrefix("/invites/")
                if (invites[id]?.coach != me) return@authed error(HttpStatusCode.NotFound, "unknown_invite")
                invites.remove(id)
                respond("", HttpStatusCode.NoContent)
            }
            else -> error(HttpStatusCode.NotFound, "not_found")
        }
    }

    private fun MockRequestHandleScope.register(body: JsonObject): HttpResponseData {
        val id = body.str("deviceId")
        val sign = B64.decode(body.str("signKey"))
        val box = B64.decode(body.str("boxKey"))
        val message = "nt-relay-register-v1\n$id\n${body.str("signKey")}\n${body.str("boxKey")}".encodeToByteArray()
        if (!KeyDerivation.verify(B64.decode(body.str("sig")), message, sign)) return error(HttpStatusCode.BadRequest, "bad_signature")
        val existing = devices[id]
        if (existing != null) {
            return if (existing.signKey.contentEquals(sign) && existing.boxKey.contentEquals(box)) respond("{}", HttpStatusCode.OK)
            else error(HttpStatusCode.Conflict, "device_conflict")
        }
        devices[id] = Device(sign, box)
        return respond("{}", HttpStatusCode.Created)
    }

    private fun JsonObject.str(key: String) = this[key]!!.jsonPrimitive.content

    private fun MockRequestHandleScope.ok(body: JsonObject) =
        respond(body.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.error(status: HttpStatusCode, code: String) =
        respond("""{"error":"$code"}""", status, headersOf(HttpHeaders.ContentType, "application/json"))
}
