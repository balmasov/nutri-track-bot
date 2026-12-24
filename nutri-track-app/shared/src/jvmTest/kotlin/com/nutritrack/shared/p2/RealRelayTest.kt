package com.nutritrack.shared.p2

import app.cash.sqldelight.db.SqlDriver
import com.nutritrack.shared.NutriCore
import com.nutritrack.shared.data.createDatabase
import com.nutritrack.shared.net.ServerAccess
import com.nutritrack.shared.net.ServerConfig
import com.nutritrack.shared.net.platformHttp
import com.nutritrack.shared.p2.envelope.InviteAcceptBody
import com.nutritrack.shared.p2.envelope.InvitePayload
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanReceivedBody
import com.nutritrack.shared.p2.envelope.PlanWithdrawBody
import com.nutritrack.shared.p2.identity.MemorySeedVault
import com.nutritrack.shared.p2.identity.PublicKeys
import com.nutritrack.shared.p2.invite.InviteToken
import com.nutritrack.shared.p2.relay.RelayRefused
import com.nutritrack.shared.support.inMemoryDriver
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.TimeZone
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.Network
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.images.builder.ImageFromDockerfile
import java.io.File
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Two phones against the **real** relay server (`nutri-track-bot`, built from this checkout) and Postgres, in
 * Docker: registration, auth, an invite from upload to single use, `invite_accept` with the proof, messages both
 * ways, and "Turn off". The FakeRelay tests cover the edge cases; this one proves the two sides agree on the wire.
 * Never skipped: without Docker or the server sources it fails.
 */
class RealRelayTest {
    private fun phone(): NutriCore {
        val http = platformHttp()
        val access = ServerAccess(
            ServerConfig(RealServer.url, "0.1-test"),
            http.engine,
            "no-packs",
            { _: String -> error("no packs") as SqlDriver },
            http.closeConnections,
        )
        return NutriCore(createDatabase(inMemoryDriver()), access, Clock.System, { TimeZone.UTC }, seedVault = MemorySeedVault())
    }

    @Test
    fun inviteAcceptMessagesAndTurnOffAgainstTheRealServer() = runBlocking {
        val coach = phone()
        val student = phone()
        val coachKeys = coach.p2.identity.create("Maria", coachMode = true)
        val studentKeys = student.p2.identity.create(null, coachMode = false)

        // The coach registers (the first poll) and uploads an invite; the server gets only its hash and ciphertext.
        assertEquals(null, coach.p2.sync.poll().failure)
        val token = InviteToken.random()
        val now = Clock.System.now().toEpochMilliseconds()
        coach.database.p2Queries.insertInvite(token.inviteId, token.text, now, now + 7.days.inWholeMilliseconds, null)
        val sealed = token.sealPayload(InvitePayload(coach = coachKeys.deviceId, signKey = B64.encode(coachKeys.signPublic),
            boxKey = B64.encode(coachKeys.boxPublic), name = "Maria", created = now))
        coach.p2.sync.authed { api, t -> api.createInvite(t, token.inviteId, sealed) }

        // The student reads it without an account, opens it with the token from the link, and uses it once.
        val read = student.p2.sync.anonymous().readInvite(token.inviteId)
        val payload = assertNotNull(token.openPayload(B64.decode(read.payload)))
        assertEquals("Maria", payload.name)
        val pinned = PublicKeys(B64.decode(payload.signKey), B64.decode(payload.boxKey))
        assertEquals(payload.coach, pinned.deviceId)
        student.database.p2Queries.upsertContact(payload.coach, "coach", payload.name, pinned.signKey, pinned.boxKey,
            "totals", 0, "active", now, now, 0, null, null, token.inviteId)
        student.p2.sync.authed { api, t -> api.useInvite(t, token.inviteId) }
        try {
            student.p2.sync.authed { api, t -> api.useInvite(t, token.inviteId) }
            fail("an invite is single use")
        } catch (e: RelayRefused) {
            assertEquals(410, e.status)
        }

        // invite_accept: the coach does not know the student yet; it fetches the keys and checks the proof.
        val accepted = mutableListOf<Incoming>()
        coach.p2.sync.register(MessageType.INVITE_ACCEPT) { accepted += it }
        val studentPublic = PublicKeys(studentKeys.signPublic, studentKeys.boxPublic)
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.INVITE_ACCEPT, InviteAcceptBody.serializer(),
            InviteAcceptBody(token.inviteId, token.proof(studentPublic), "Anna", B64.encode(studentKeys.signPublic),
                B64.encode(studentKeys.boxPublic), "totals"))
        assertEquals(1, student.p2.sync.poll().sent)
        assertEquals(1, coach.p2.sync.poll().received)
        val accept = accepted.single()
        assertEquals(studentKeys.deviceId, accept.plain.from)
        assertEquals(token.proof(accept.senderKeys), accept.body(InviteAcceptBody.serializer()).proof)

        // Messages the other way, once the coach has the student as a contact; acked messages are gone.
        coach.database.p2Queries.upsertContact(studentKeys.deviceId, "student", "Anna", studentKeys.signPublic,
            studentKeys.boxPublic, "totals", 0, "active", now, now, 0, null, null, token.inviteId)
        val got = mutableListOf<Incoming>()
        student.p2.sync.register(MessageType.PLAN_WITHDRAW) { got += it }
        coach.p2.sync.enqueue(coach.p2.sync.contacts().single(), MessageType.PLAN_WITHDRAW, PlanWithdrawBody.serializer(), PlanWithdrawBody("p1", 1))
        assertEquals(1, coach.p2.sync.poll().sent)
        assertEquals(1, student.p2.sync.poll().received)
        assertEquals(PlanWithdrawBody("p1", 1), got.single().body(PlanWithdrawBody.serializer()))
        assertEquals(0, student.p2.sync.poll().received)

        // Turn off: the server forgets the coach; the student's next message finds no one and the contact is gone.
        assertEquals(P2Service.TurnOffResult.DONE, coach.p2.turnOff())
        assertNull(coach.p2.identity.state())
        student.p2.sync.enqueue(student.p2.sync.contacts().single(), MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody("p1", 1))
        student.p2.sync.poll()
        val after = student.p2.sync.contacts().single()
        // The coach's remove_student (sent on turning off) or the unknown recipient: either way not reachable.
        assertTrue(!after.reachable, "state ${after.state}")
    }

    /** One identity on two installations (P2-DESIGN.md §3.2): the claim moves it, the other one is superseded. */
    @Test
    fun aClaimFromAnotherInstallationSupersedesTheFirst() = runBlocking {
        val a = phone()
        val keys = a.p2.identity.create("Maria", coachMode = true)
        assertEquals(null, a.p2.sync.poll().failure)

        // The same phrase on another installation, as after a restore with the phrase.
        val b = phone()
        assertEquals(P2Identity.PhraseResult.RESTORED, b.p2.identity.restore(keys.phrase.joinToString(" ")))
        b.p2.identity.setCoachMode(true)
        assertEquals("409 superseded", b.p2.sync.poll().failure, "without a claim the second installation is refused")
        assertNotNull(b.p2.movedAt())
        assertEquals(null, b.p2.useOnThisPhone().failure)
        assertNull(b.p2.movedAt())

        assertEquals("409 superseded", a.p2.sync.poll().failure, "the first installation's token was deleted")
        assertNotNull(a.p2.movedAt())
        assertTrue(a.p2.sync.poll().skipped)

        assertEquals(null, a.p2.useOnThisPhone().failure)
        assertEquals("409 superseded", b.p2.sync.poll().failure)
        assertEquals(P2Service.TurnOffResult.DONE, a.p2.turnOff())
    }
}

/** The relay server and its database, started once for the test run. */
private object RealServer {
    private val network = Network.newNetwork()

    private val db = PostgreSQLContainer("postgres:16-alpine")
        .withNetwork(network)
        .withNetworkAliases("db")
        .withDatabaseName("nutri_bot")

    private val server: GenericContainer<*> by lazy {
        val checkout = File(System.getProperty("nutritrack.server.checkout") ?: "../..").absoluteFile
        val bot = File(checkout, "nutri-track-bot")
        check(File(bot, "pom.xml").isFile) { "the relay server sources are not in this checkout: $bot" }
        // The repository's Dockerfile needs BuildKit (cache mounts); Testcontainers builds with the classic builder.
        val image = ImageFromDockerfile("nutritrack-relay-test", false)
            .withFileFromFile("pom.xml", File(bot, "pom.xml"))
            .withFileFromFile("src/main", File(bot, "src/main"))
            .withFileFromString(
                "Dockerfile",
                """
                FROM maven:3.9-eclipse-temurin-21 AS build
                WORKDIR /build
                COPY pom.xml .
                RUN mvn -B -q dependency:go-offline
                COPY src ./src
                RUN mvn -B -q package -Dmaven.test.skip=true
                FROM eclipse-temurin:21-jre
                COPY --from=build /build/target/nutri-track-bot.jar /app/app.jar
                ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]
                """.trimIndent(),
            )
        db.start()
        GenericContainer(image)
            .withNetwork(network)
            .withExposedPorts(8080)
            .withEnv(
                mapOf(
                    "DB_URL" to "jdbc:postgresql://db:5432/nutri_bot",
                    "DB_USER" to db.username,
                    "DB_PASSWORD" to db.password,
                    "BOT_MODE" to "none",
                    "DATA_REFRESH_ENABLED" to "false",
                    // Both phones come from one address.
                    "RELAY_RATE_LIMIT_PUBLIC_PER_MINUTE" to "6000",
                    "RELAY_RATE_LIMIT_PUBLIC_BURST" to "1000",
                ),
            )
            .waitingFor(Wait.forHttp("/actuator/health").forStatusCode(200).withStartupTimeout(Duration.ofMinutes(3)))
            .also { it.start() }
    }

    val url: String by lazy { "http://${server.host}:${server.getMappedPort(8080)}" }
}
