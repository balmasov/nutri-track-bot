package com.nutritrack.shared.net

import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.http.takeFrom
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/**
 * The second place the packs can be downloaded from ([PackMirror]): the signed pack list and the pack files of the
 * GitHub release. Asked only when our server cannot be reached, and only for a download the user started.
 *
 * This is the one class that may send a request to a host that is not our server, and only these two requests: each
 * is marked for [AppHttp], which lets a marked request go to the mirror's folder and to the file hosts GitHub
 * redirects to, and refuses everything else. A request carries the pack's name and version in its address and
 * `User-Agent: NutriTrack/<version>`; no app key, no cookie, nothing about the user. Offline-only mode refuses
 * these requests like any other.
 *
 * Nothing that comes from here is trusted for what it is: the list is checked against its signature and a file
 * against the SHA-256 in that list (`PackManager`).
 */
class PackMirrorApi(private val http: AppHttp, private val log: RequestLog? = null) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mirror: PackMirror? get() = http.config.packMirror

    /** False: this build has no mirror. */
    val available: Boolean get() = mirror != null

    /** The signed pack list of the release. */
    suspend fun manifest(): SignedPackManifest = logged(RequestLog.Kind.MIRROR_PACK_LIST, MANIFEST) {
        get(MANIFEST, 0) { response ->
            if (response.status != HttpStatusCode.OK) throw rejected(response.status)
            decodeAnswer(json, SignedPackManifest.serializer(), response.text(MANIFEST_MAX_BYTES))
        }
    }

    /**
     * Downloads a pack file from byte [offset] on; the parameters and the result are those of [FoodApi.download].
     *
     * @param file the name of the file in the release ([fileName])
     */
    suspend fun download(
        file: String,
        offset: Long,
        onStart: suspend (Long) -> Unit,
        onBytes: suspend (ByteArray, Int) -> Unit,
    ): Boolean = logged(RequestLog.Kind.MIRROR_PACK_FILE, file) {
        get(file, offset) { it.receiveFile(offset, onStart, onBytes) }
    }

    /**
     * One request for a file of the mirror, and one more when the answer is a redirect: GitHub sends a download on
     * to its file store. The client follows no redirect by itself, so the second address passes [AppHttp] like the
     * first and must be one the mirror allows. A second redirect is an answer the app does not take.
     */
    private suspend fun <T> get(file: String, offset: Long, read: suspend (HttpResponse) -> T): T {
        val folder = mirror?.root ?: throw RemoteException(RemoteException.Reason.UNREACHABLE, "This build has no pack mirror")
        var address = "$folder/$file"
        var result: Result<T>? = null
        for (step in 0..1) {
            val next = http.client.prepareGet {
                url.takeFrom(address)
                attributes.put(AppHttp.PACK_MIRROR, Unit)
                fileRequest(offset)
            }.execute { response ->
                if (response.status in REDIRECTS && step == 0) {
                    val location = response.headers[HttpHeaders.Location]
                        ?: throw RemoteException(RemoteException.Reason.INVALID, "A redirect without an address")
                    // A relative address is one of the host that answered.
                    URLBuilder(address).takeFrom(location).buildString()
                } else {
                    result = Result.success(read(response))
                    null
                }
            }
            address = next ?: break
        }
        return result?.getOrThrow() ?: throw RemoteException(RemoteException.Reason.INVALID, "The mirror redirects more than once")
    }

    /** The body as text, refused when it is longer than [limit] bytes: the list is small, whatever a host sends. */
    private suspend fun HttpResponse.text(limit: Int): String {
        val channel = bodyAsChannel()
        val buffer = ByteArray(limit + 1)
        var size = 0
        while (size <= limit) {
            val read = channel.readAvailable(buffer, size, buffer.size - size)
            if (read < 0) break
            size += read
        }
        if (size > limit) throw RemoteException(RemoteException.Reason.INVALID, "The pack list of the mirror is too long")
        return buffer.decodeToString(0, size)
    }

    private suspend fun <T> logged(kind: RequestLog.Kind, detail: String, block: suspend () -> T): T {
        val result = try {
            guarded(block)
        } catch (e: RemoteException) {
            if (e.sent) log?.record(kind, detail, if (e.status == HttpStatusCode.NotFound.value) RequestLog.Outcome.NOT_FOUND else RequestLog.Outcome.FAILED)
            throw e
        } catch (e: CancellationException) {
            log?.record(kind, detail, RequestLog.Outcome.FAILED)
            throw e
        }
        log?.record(kind, detail, if (result == false) RequestLog.Outcome.NOT_FOUND else RequestLog.Outcome.ANSWERED)
        return result
    }

    companion object {
        const val MANIFEST = "manifest.signed.json"

        /** The asset of a pack, as `deploy/packs-release.sh` names it. */
        fun fileName(pack: String, version: String): String = "$pack-$version.sqlite.gz"

        private const val MANIFEST_MAX_BYTES = 256 * 1024
        private val REDIRECTS = setOf(
            HttpStatusCode.MovedPermanently, HttpStatusCode.Found, HttpStatusCode.SeeOther,
            HttpStatusCode.TemporaryRedirect, HttpStatusCode.PermanentRedirect,
        )
    }
}
