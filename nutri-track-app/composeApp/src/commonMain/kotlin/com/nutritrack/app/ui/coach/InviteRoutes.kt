package com.nutritrack.app.ui.coach

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.nutritrack.app.core.AppCore
import com.nutritrack.app.core.LocalAppCore
import com.nutritrack.app.resources.Res
import com.nutritrack.app.resources.accept_done
import com.nutritrack.app.resources.change_done
import com.nutritrack.app.resources.coach_leave_offline
import com.nutritrack.app.resources.coach_left_snack
import com.nutritrack.app.resources.coach_stopped_snack
import com.nutritrack.app.resources.coach_turn_off_unreachable
import com.nutritrack.app.resources.invite_cancel_accepted
import com.nutritrack.app.resources.invite_cancel_failed
import com.nutritrack.app.resources.invite_cancelled
import com.nutritrack.app.resources.invite_copied
import com.nutritrack.app.resources.invite_failed
import com.nutritrack.app.resources.invite_share_text
import com.nutritrack.app.resources.invite_title
import com.nutritrack.app.resources.plan_dates
import com.nutritrack.app.resources.plan_withdrawn_by_coach
import com.nutritrack.app.resources.sharing_plan
import com.nutritrack.app.ui.components.LocalSnackbarHostState
import com.nutritrack.app.ui.export.rememberTextCopier
import com.nutritrack.app.ui.export.rememberTextSharer
import com.nutritrack.app.ui.format.Formatters
import com.nutritrack.app.ui.format.LocalFormatters
import com.nutritrack.app.ui.text.getString
import com.nutritrack.app.ui.text.stringResource
import com.nutritrack.shared.p2.ContactState
import com.nutritrack.shared.p2.P2Invites
import com.nutritrack.shared.p2.P2Service
import com.nutritrack.shared.p2.PlanEdits.lastDate
import com.nutritrack.shared.p2.PlanEdits.start
import com.nutritrack.shared.p2.RelayProblem
import com.nutritrack.shared.p2.SharedDays
import com.nutritrack.shared.p2.envelope.AccessLevel
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import com.nutritrack.app.resources.edit_perm_on_snack
import com.nutritrack.app.resources.edit_perm_off_snack

/** An invite of the coach: [inviteId] shows an open one again; null makes a new one ([replaces]: "Invite again"). */
@Serializable
data class Invite(val inviteId: String? = null, val replaces: String? = null)

/** The student's accept screen for an invite link (opened from the link, or after scanning the QR code). */
@Serializable
data class AcceptInvite(val link: String)

/** Scanning an invite QR code inside the app. */
@Serializable
data object ScanInvite

/** While the invite is shown, the coach's phone asks the relay this often, so the student appears right away. */
private val INVITE_POLL = 5.seconds

internal fun Formatters.dateOf(ms: Long): String =
    dates.shortDate(Instant.fromEpochMilliseconds(ms).toLocalDateTime(TimeZone.currentSystemDefault()).date)

@Composable
fun InviteRoute(inviteId: String?, replaces: String?, onBack: () -> Unit, onFoodDatabases: () -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val format = LocalFormatters.current
    val scope = rememberCoroutineScope()
    val copier = rememberTextCopier()
    val sharer = rememberTextSharer()
    var id by rememberSaveable { mutableStateOf(inviteId) }
    var ui by remember { mutableStateOf<InviteUi>(InviteUi.Making) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(attempt) {
        val existing = id?.let { open -> withContext(Dispatchers.Default) { app.core.p2.invites.pending(open) } }
        if (existing != null) {
            ui = InviteUi.Ready(existing.token.link, format.dateOf(existing.expiresAt))
            return@LaunchedEffect
        }
        ui = InviteUi.Making
        when (val made = withContext(Dispatchers.Default) { app.core.p2.invites.create(replaces) }) {
            is P2Invites.Created.Done -> {
                id = made.invite.inviteId
                ui = InviteUi.Ready(made.invite.token.link, format.dateOf(made.invite.expiresAt))
                app.changed()
            }
            is P2Invites.Created.Failed -> ui = InviteUi.Failed(made.problem)
            P2Invites.Created.NotCoach -> onBack()
        }
    }
    // The student appears as soon as the accept arrives.
    val open = id
    LaunchedEffect(open, ui is InviteUi.Ready) {
        if (open == null || ui !is InviteUi.Ready) return@LaunchedEffect
        while (true) {
            delay(INVITE_POLL)
            withContext(Dispatchers.Default) { app.core.p2.sync.poll() }
            val student = withContext(Dispatchers.Default) { app.core.p2.invites.acceptedBy(open) }
            if (student != null) {
                app.changed()
                onBack()
                host.showSnackbar(getString(Res.string.accept_done, student.name))
                return@LaunchedEffect
            }
        }
    }
    val label = stringResource(Res.string.invite_title)
    InviteScreen(
        state = ui,
        onBack = onBack,
        onCopy = {
            val ready = ui as? InviteUi.Ready ?: return@InviteScreen
            copier.copy(label, ready.link)
            scope.launch { host.showSnackbar(getString(Res.string.invite_copied)) }
        },
        onShare = {
            val ready = ui as? InviteUi.Ready ?: return@InviteScreen
            scope.launch { sharer.share(getString(Res.string.invite_share_text, ready.link)) }
        },
        onCancel = {
            val ready = ui as? InviteUi.Ready ?: return@InviteScreen
            val cancelling = id ?: return@InviteScreen
            ui = ready.copy(busy = true)
            app.scope.launch {
                val result = withContext(Dispatchers.Default) { app.core.p2.invites.cancel(cancelling) }
                app.changed()
                when (result) {
                    P2Invites.Cancelled.DONE -> {
                        onBack()
                        host.showSnackbar(getString(Res.string.invite_cancelled))
                    }
                    P2Invites.Cancelled.ALREADY_ACCEPTED -> {
                        ui = ready
                        host.showSnackbar(getString(Res.string.invite_cancel_accepted))
                    }
                    else -> {
                        ui = ready
                        host.showSnackbar(getString(Res.string.invite_cancel_failed))
                    }
                }
            }
        },
        onRetry = { attempt++ },
        onFoodDatabases = onFoodDatabases,
    )
}

@Composable
fun AcceptInviteRoute(link: String, onClose: () -> Unit, onFoodDatabases: () -> Unit) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val status by app.p2.collectAsState()
    var attempt by remember { mutableIntStateOf(0) }
    var read by remember { mutableStateOf<P2Invites.Read?>(null) }
    LaunchedEffect(link, attempt) {
        read = null
        read = withContext(Dispatchers.Default) { app.core.p2.invites.read(link) }
    }
    var name by rememberSaveable { mutableStateOf(status.identity?.displayName.orEmpty()) }
    var level by rememberSaveable { mutableStateOf(AccessLevel.PLANS_ONLY) }
    var recipes by rememberSaveable { mutableStateOf(false) }
    // "Can edit my diary": the student's own tick, and gone again with a level below the full diary.
    var edit by rememberSaveable { mutableStateOf(false) }
    var nameMissing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf(false) }
    val state = when (val r = read) {
        null -> AcceptUi.Loading
        is P2Invites.Read.Ok ->
            AcceptUi.Consent(
                r.coachName, name, level, recipes, nameMissing, busy,
                replacesCoach = r.replacesCoach, alsoStudent = r.alsoStudent, edit = edit && level == AccessLevel.FULL,
            )
        P2Invites.Read.Gone -> AcceptUi.Problem(AcceptUi.Problem.Kind.GONE)
        P2Invites.Read.Own -> AcceptUi.Problem(AcceptUi.Problem.Kind.OWN)
        P2Invites.Read.NotALink -> AcceptUi.Problem(AcceptUi.Problem.Kind.NOT_A_LINK)
        is P2Invites.Read.OtherCoach -> AcceptUi.Problem(AcceptUi.Problem.Kind.OTHER_COACH, r.name)
        is P2Invites.Read.Failed -> AcceptUi.Problem(
            when (r.problem) {
                RelayProblem.OFFLINE_ONLY -> AcceptUi.Problem.Kind.OFFLINE_ONLY
                RelayProblem.UPDATE_REQUIRED -> AcceptUi.Problem.Kind.UPDATE_REQUIRED
                RelayProblem.UNREACHABLE, RelayProblem.REFUSED -> AcceptUi.Problem.Kind.UNREACHABLE
            },
        )
    }
    AcceptInviteScreen(
        state = state,
        onBack = onClose,
        onName = {
            name = it
            if (it.isNotBlank()) nameMissing = false
        },
        onLevel = {
            level = it
            if (it != AccessLevel.FULL) edit = false
        },
        onRecipes = { recipes = it },
        onEdit = { edit = it },
        onPreview = { preview = true },
        onServerDetails = { details = true },
        onStart = {
            val ok = read as? P2Invites.Read.Ok ?: return@AcceptInviteScreen
            if (name.isBlank()) {
                nameMissing = true
                return@AcceptInviteScreen
            }
            busy = true
            app.scope.launch {
                val result = withContext(Dispatchers.Default) { app.core.p2.invites.accept(ok, name, level, recipes, edit = edit && level == AccessLevel.FULL) }
                app.changed()
                busy = false
                when (result) {
                    P2Invites.Accepted.Done -> {
                        onClose()
                        host.showSnackbar(getString(Res.string.accept_done, ok.coachName))
                    }
                    P2Invites.Accepted.Gone -> read = P2Invites.Read.Gone
                    is P2Invites.Accepted.Failed ->
                        if (result.problem == RelayProblem.OFFLINE_ONLY || result.problem == RelayProblem.UPDATE_REQUIRED) {
                            read = P2Invites.Read.Failed(result.problem)
                        } else {
                            host.showSnackbar(getString(Res.string.invite_failed))
                        }
                }
            }
        },
        onRetry = { attempt++ },
        onFoodDatabases = onFoodDatabases,
    )
    val ok = read as? P2Invites.Read.Ok
    if (preview && ok != null) {
        val days by produceState(emptyList<com.nutritrack.shared.p2.envelope.SyncedDay>(), level) {
            value = withContext(Dispatchers.Default) { SharedDays.preview(app.core.diary, level, app.core.diary.today()) }
        }
        SharePreviewDialog(ok.coachName, level, days, onDismiss = { preview = false })
    }
    if (details) ServerDetailsDialog(onDismiss = { details = false })
}

/** The student's part of Coach and sharing, with its actions. */
@Composable
fun StudentPartRoute(onScan: () -> Unit, onFoodDatabases: () -> Unit, onOpenCoachDiary: () -> Unit = {}) {
    val app = LocalAppCore.current
    val host = LocalSnackbarHostState.current
    val format = LocalFormatters.current
    val status by app.p2.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val changes by app.changes.collectAsState()
    val coach = status.coach
    // This coach's plan that runs today, or the next one; one withdrawn today or earlier only says so.
    val plan by produceState<com.nutritrack.shared.p2.P2Plans.ReceivedPlan?>(null, changes, coach?.deviceId) {
        val coachId = coach?.deviceId
        value = if (coachId == null) null else withContext(Dispatchers.Default) {
            val today = app.core.diary.today()
            app.core.p2.plans.studentPlanList(coachId).filter { it.body.lastDate() >= today }.minByOrNull { it.body.startDate }
        }
    }
    if (coach == null) {
        if (status.hasServer) HaveCoachPart(onScan)
        return
    }
    fun act(block: suspend AppCore.() -> Unit) {
        busy = true
        app.scope.launch {
            app.block()
            app.changed()
            busy = false
        }
    }
    StudentPart(
        state = StudentPartState(
            coachName = coach.name,
            since = format.dateOf(coach.since),
            level = coach.level,
            recipes = coach.recipes,
            stoppedOn = if (coach.state == ContactState.STOPPED) format.dateOf(coach.stateAt) else null,
            goneOn = if (!coach.reachable) format.dateOf(coach.stateAt) else null,
            broken = coach.state == ContactState.BROKEN,
            lastSent = coach.lastSentAt?.let { format.dateOf(it) },
            offlineOnly = status.offlineOnly,
            busy = busy,
            plan = plan?.let { received ->
                val it = received.body
                val withdrawn = received.withdrawnOn?.let { on -> stringResource(Res.string.plan_withdrawn_by_coach, format.dates.shortDate(on)) }
                listOfNotNull(
                    it.name,
                    stringResource(Res.string.plan_dates, format.dates.shortDate(it.start()), format.dates.shortDate(it.lastDate())),
                    withdrawn,
                ).joinToString(" · ")
            },
            coachShares = coach.coachLevel,
            canEdit = coach.mayEdit,
        ),
        onOpenCoachDiary = onOpenCoachDiary,
        onChange = { level ->
            act {
                // The permission to edit stays with the full diary and goes with anything less.
                withContext(Dispatchers.Default) { core.p2.sharing.changeAccess(level, coach.recipes, edit = coach.canEdit) }
                host.showSnackbar(getString(Res.string.change_done))
            }
        },
        onEdit = { allow ->
            act {
                val done = withContext(Dispatchers.Default) { core.p2.sharing.changeAccess(coach.level, coach.recipes, edit = allow) }
                if (done) host.showSnackbar(getString(if (allow) Res.string.edit_perm_on_snack else Res.string.edit_perm_off_snack, coach.name))
            }
        },
        onStop = {
            act {
                withContext(Dispatchers.Default) { core.p2.sharing.stopSharing() }
                host.showSnackbar(getString(Res.string.coach_stopped_snack))
            }
        },
        onLeave = {
            act {
                val result = withContext(Dispatchers.Default) { core.p2.leaveCoach() }
                host.showSnackbar(
                    getString(
                        when (result) {
                            P2Service.TurnOffResult.DONE -> Res.string.coach_left_snack
                            P2Service.TurnOffResult.OFFLINE_ONLY -> Res.string.coach_leave_offline
                            P2Service.TurnOffResult.UNREACHABLE -> Res.string.coach_turn_off_unreachable
                        },
                    ),
                )
            }
        },
        onFoodDatabases = onFoodDatabases,
    )
}
