package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_plan
import com.nutritrack.shared.db.P2_template
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.goals.DailyGoals
import com.nutritrack.shared.goals.GoalSetter
import com.nutritrack.shared.p2.PlanEdits.dayOn
import com.nutritrack.shared.p2.PlanEdits.isEmpty
import com.nutritrack.shared.p2.PlanEdits.lastDate
import com.nutritrack.shared.p2.PlanEdits.meal
import com.nutritrack.shared.p2.PlanEdits.start
import com.nutritrack.shared.p2.envelope.EnvelopeException
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.PlanBody
import com.nutritrack.shared.p2.envelope.PlanDay
import com.nutritrack.shared.p2.envelope.PlanDish
import com.nutritrack.shared.p2.envelope.PlanReceivedBody
import com.nutritrack.shared.p2.envelope.PlanWithdrawBody
import com.nutritrack.shared.p2.identity.P2Keys
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

/**
 * Plans (§4.2, UX 3.10 and 3.1): the coach makes and sends them, the student's diary shows them.
 *
 * Coach side: a plan is a draft until sent; an edit after sending makes a new draft version and the student keeps
 * the sent one until the next send. `plan_received` from the student's phone marks the version as received.
 *
 * Student side: a plan from the coach is kept as it came (cleaned, [PlanEdits.sanitize]); a higher version
 * replaces it. The diary shows the plan day of a date, "Ate as planned" logs a planned meal in one action, and a
 * day's targets are the read-only goals of that date (UX 3.6).
 */
class P2Plans internal constructor(
    private val db: NutriDatabase,
    private val sync: P2Sync,
    private val diary: DiaryService,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries
    private fun now() = clock.now().toEpochMilliseconds()

    // coach --------------------------------------------------------------------------------------------------------

    /** Where a coach's plan stands (UX 3.10 "Draft and sent are separate states"). */
    sealed interface Status {
        /** Never sent. */
        data object Draft : Status

        /**
         * Sent at [sentAt]; [received]: the student's phone confirmed this version (at [receivedAt]); [changes]: a
         * newer draft is waiting to be sent.
         */
        data class Sent(val sentAt: Long, val received: Boolean, val receivedAt: Long?, val changes: Boolean) : Status

        /**
         * Sent, then taken back on [on] (at [at]): the student's phone drops it from that day on. "Send again" sends
         * it as a new version; [changes]: a draft is waiting, and that is what goes.
         */
        data class Withdrawn(val at: Long, val on: LocalDate, val changes: Boolean) : Status

        /** A newer draft is waiting while an earlier version is with the student (or was withdrawn). */
        val hasChanges: Boolean get() = (this as? Sent)?.changes == true || (this as? Withdrawn)?.changes == true

        /** Something here was not sent yet: a new plan, or changes after a send. */
        val unsent: Boolean get() = this == Draft || hasChanges
    }

    data class CoachPlan(val planId: String, val studentId: String, val body: PlanBody, val status: Status)

    /** The student's current plan on this (the coach's) phone: the one made last. History is P3. */
    fun currentPlan(studentId: String): CoachPlan? = q.coachPlans(studentId).executeAsList().firstOrNull()?.let(::coachPlan)

    fun coachPlan(planId: String): CoachPlan? = q.plan(planId).executeAsOneOrNull()?.takeIf { it.role == ContactRole.COACH.wire }?.let(::coachPlan)

    private fun coachPlan(row: P2_plan): CoachPlan? {
        val version = row.draft_version ?: row.sent_version ?: return null
        val body = content(row.plan_id, version) ?: return null
        val withdrawnOn = row.withdrawn_on?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val sent = row.sent_version
        val withdrawnAt = row.withdrawn_at
        val status = when {
            sent == null -> Status.Draft
            withdrawnAt != null && withdrawnOn != null -> Status.Withdrawn(withdrawnAt, withdrawnOn, row.draft_version != null)
            else -> {
                val received = (row.received_version ?: 0) >= sent
                Status.Sent(row.sent_at ?: 0, received, row.received_at.takeIf { received }, row.draft_version != null)
            }
        }
        return CoachPlan(row.plan_id, row.contact_id, body, status)
    }

    /**
     * A new plan for a student, as a draft: empty, or a copy of [from] (a template, UX 3.10 "Start from"). The
     * student's earlier plan stays on both phones for the dates it covers.
     */
    fun newPlan(studentId: String, name: String, startDate: LocalDate, days: Int, from: PlanBody? = null): CoachPlan {
        val id = randomUuid()
        val empty = PlanEdits.empty(id, name, startDate, days)
        val body = from?.let { empty.copy(days = PlanEdits.sanitize(it.copy(planId = id, version = 1, startDate = startDate.toString()))?.days ?: empty.days) } ?: empty
        val now = now()
        db.transaction {
            q.insertPlan(id, studentId, ContactRole.COACH.wire, body.name, 1, null, null, null, null, now, now)
            q.putPlanVersion(id, 1, body.startDate, encode(body), now)
        }
        return coachPlan(id)!!
    }

    /**
     * Changes the plan: the first change after a send starts a new draft version (UX 3.10 "Editing a sent plan edits
     * a new draft"). Returns the changed plan, or null when it is not a plan of this phone.
     */
    fun edit(planId: String, change: (PlanBody) -> PlanBody): CoachPlan? {
        val row = q.plan(planId).executeAsOneOrNull()?.takeIf { it.role == ContactRole.COACH.wire } ?: return null
        val current = coachPlan(row) ?: return null
        val version = row.draft_version ?: ((row.sent_version ?: 0L) + 1)
        val body = change(current.body).copy(planId = planId, version = version.toInt())
        val now = now()
        db.transaction {
            q.putPlanVersion(planId, version, body.startDate, encode(body), now)
            q.setPlanDraft(version, body.name, now, planId)
        }
        return coachPlan(planId)
    }

    /** Drops the unsent changes of a sent plan; a plan never sent is deleted. */
    fun discardDraft(planId: String) {
        val row = q.plan(planId).executeAsOneOrNull()?.takeIf { it.role == ContactRole.COACH.wire } ?: return
        val draft = row.draft_version ?: return
        db.transaction {
            q.deletePlanVersion(planId, draft)
            if (row.sent_version == null) q.deletePlan(planId)
            else q.setPlanDraft(null, content(planId, row.sent_version)?.name ?: row.name, now(), planId)
        }
    }

    enum class SendResult { SENT, NOT_CONNECTED, TOO_BIG, NOTHING_TO_SEND }

    /**
     * Queues the draft for the student (one envelope; the caller polls to send it now). The student's phone keeps
     * the sent version until a newer one arrives. A withdrawn plan without a draft is sent again as a new version.
     */
    suspend fun send(planId: String): SendResult {
        val row = q.plan(planId).executeAsOneOrNull()?.takeIf { it.role == ContactRole.COACH.wire } ?: return SendResult.NOTHING_TO_SEND
        val student = sync.contact(row.contact_id)?.takeIf { it.role == ContactRole.STUDENT && it.reachable }
            ?: return SendResult.NOT_CONNECTED
        val draft = row.draft_version ?: againAfterWithdraw(row) ?: return SendResult.NOTHING_TO_SEND
        val body = content(planId, draft) ?: return SendResult.NOTHING_TO_SEND
        try {
            sync.enqueue(student, MessageType.PLAN, PlanBody.serializer(), body) ?: return SendResult.NOT_CONNECTED
        } catch (e: EnvelopeException) {
            return SendResult.TOO_BIG
        }
        val now = now()
        db.transaction {
            q.setPlanSent(draft, now, now, planId)
            q.deleteOlderPlanVersions(planId, draft)
        }
        return SendResult.SENT
    }

    /** "Send again" of a withdrawn plan: its last sent content as the next version, a draft until it is sent. */
    private fun againAfterWithdraw(row: P2_plan): Long? {
        if (row.withdrawn_at == null) return null
        val sent = row.sent_version ?: return null
        val body = content(row.plan_id, sent) ?: return null
        val next = sent + 1
        val now = now()
        db.transaction {
            q.putPlanVersion(row.plan_id, next, body.startDate, encode(body.copy(version = next.toInt())), now)
            q.setPlanDraft(next, body.name, now, row.plan_id)
        }
        return next
    }

    enum class WithdrawResult { WITHDRAWN, NOT_CONNECTED, NOTHING_TO_WITHDRAW }

    /**
     * Takes a sent plan back (`plan_withdraw`, §4.2): the student's phone drops the planned meals of this plan from
     * its today on that were neither eaten nor skipped; earlier days stay. A draft of changes stays a draft. The
     * caller polls to send it now.
     */
    suspend fun withdraw(planId: String): WithdrawResult {
        val row = q.plan(planId).executeAsOneOrNull()?.takeIf { it.role == ContactRole.COACH.wire } ?: return WithdrawResult.NOTHING_TO_WITHDRAW
        val sent = row.sent_version ?: return WithdrawResult.NOTHING_TO_WITHDRAW
        if (row.withdrawn_at != null) return WithdrawResult.NOTHING_TO_WITHDRAW
        val student = sync.contact(row.contact_id)?.takeIf { it.role == ContactRole.STUDENT && it.reachable }
            ?: return WithdrawResult.NOT_CONNECTED
        sync.enqueue(student, MessageType.PLAN_WITHDRAW, PlanWithdrawBody.serializer(), PlanWithdrawBody(planId, sent.toInt()))
            ?: return WithdrawResult.NOT_CONNECTED
        q.setPlanWithdrawn(at = now(), on = diary.today().toString(), planId = planId)
        return WithdrawResult.WITHDRAWN
    }

    // templates (UX 3.10: snapshots) -------------------------------------------------------------------------------

    data class Template(val id: String, val name: String, val body: PlanBody)

    fun templates(): List<Template> = q.templates().executeAsList().mapNotNull { t ->
        decode(t.content)?.let { Template(t.template_id, t.name, it) }
    }

    /** Saves a copy of [body] as a template: later edits of the plan or the template do not change each other. */
    fun saveTemplate(name: String, body: PlanBody): Template {
        val id = randomUuid()
        val now = now()
        val snapshot = body.copy(planId = "", version = 1, name = name.take(PlanEdits.MAX_NAME))
        q.insertTemplate(id, snapshot.name, encode(snapshot), now, now)
        return Template(id, snapshot.name, snapshot)
    }

    /** Deletes a template at once and returns what "Undo" puts back; null when it is already gone. */
    fun deleteTemplate(id: String): DeletedTemplate? = db.transactionWithResult {
        val row = q.template(id).executeAsOneOrNull()
        q.deleteTemplate(id)
        row?.let(::DeletedTemplate)
    }

    /** The deleted template as it was, with its id and dates. */
    class DeletedTemplate internal constructor(internal val row: P2_template)

    /** "Undo" after [deleteTemplate]. A second call changes nothing. */
    fun restoreTemplate(deleted: DeletedTemplate) = db.transaction {
        val row = deleted.row
        if (q.template(row.template_id).executeAsOneOrNull() == null) {
            q.insertTemplate(row.template_id, row.name, row.content, row.created_at, row.updated_at)
        }
    }

    // student ------------------------------------------------------------------------------------------------------

    /** A planned meal's state in the diary (UX 3.1). */
    enum class MealState { PLANNED, EATEN, SKIPPED }

    data class PlannedMeal(
        val meal: Meal,
        val kind: String,
        val dishes: List<PlanDish>,
        val targets: com.nutritrack.shared.p2.envelope.Macros?,
        val state: MealState,
        /** The coach withdrew the plan on this day (the meal stays because it was eaten or skipped). */
        val withdrawnOn: LocalDate? = null,
    )

    /** The plan for one date in the student's diary. */
    data class StudentDay(
        val planId: String,
        val version: Int,
        val planName: String,
        val coachName: String?,
        val from: LocalDate,
        val to: LocalDate,
        val day: PlanDay,
        val meals: List<PlannedMeal>,
        /** The coach withdrew the plan on this day (this date is on or after it: only the meals done stay). */
        val withdrawnOn: LocalDate? = null,
    ) {
        fun meal(meal: Meal): PlannedMeal? = meals.firstOrNull { it.meal == meal }
    }

    /**
     * The plan day of [date]: of the plans that cover it, the one that starts last (a newer plan from a later date
     * takes over from there), then the one received last.
     */
    fun studentDay(date: LocalDate): StudentDay? {
        val (row, body) = studentPlans()
            .filter { (row, body) -> body.dayOn(date) != null && covers(row, date) }
            .maxWithOrNull(compareBy<Pair<P2_plan, PlanBody>>({ it.second.startDate }, { it.first.received_at ?: 0 }))
            ?: return null
        val planDay = body.dayOn(date) ?: return null
        val states = q.plannedMeals(row.plan_id, date.toString()).executeAsList().associate { it.meal to it.status }
        // Withdrawn from this date on: only what was eaten or skipped stays, and the plan sets no targets.
        val withdrawn = row.withdrawnFrom(date)
        val day = if (withdrawn == null) planDay else planDay.copy(targets = null, meals = planDay.meals.filter { it.meal in states })
        val meals = day.meals.mapNotNull { m ->
            val meal = Meal.entries.firstOrNull { it.dbValue == m.meal } ?: return@mapNotNull null
            val state = when (states[m.meal]) {
                EATEN -> MealState.EATEN
                SKIPPED -> MealState.SKIPPED
                else -> MealState.PLANNED
            }
            PlannedMeal(meal, m.kind, m.dishes, m.targets, state, withdrawn)
        }
        val coach = sync.contact(row.contact_id)?.name
        return StudentDay(row.plan_id, body.version, body.name, coach, body.start(), body.lastDate(), day, meals, withdrawn)
    }

    /** The withdrawal day of this (student's) plan when [date] is on or after it; null otherwise. */
    private fun P2_plan.withdrawnFrom(date: LocalDate): LocalDate? =
        withdrawn_on?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.takeIf { date >= it }

    /** A withdrawn plan still covers a date from its withdrawal on only where a meal was eaten or skipped. */
    private fun covers(row: P2_plan, date: LocalDate): Boolean =
        row.withdrawnFrom(date) == null || q.plannedMeals(row.plan_id, date.toString()).executeAsList().isNotEmpty()

    /** A plan this phone received, and when the coach withdrew it (null: not withdrawn). */
    data class ReceivedPlan(val body: PlanBody, val withdrawnOn: LocalDate?)

    /**
     * The plans this phone received, newest start first. [coachId]: only the plans of that coach (the card of "Coach
     * and sharing"); the plans of a coach the student left stay in the diary, but they are not the new coach's.
     */
    fun studentPlanList(coachId: String? = null): List<ReceivedPlan> = studentPlans()
        .filter { (row, _) -> coachId == null || row.contact_id == coachId }
        .map { (row, body) -> ReceivedPlan(body, row.withdrawn_on?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) }
        .sortedByDescending { it.body.startDate }

    private fun studentPlans(): List<Pair<P2_plan, PlanBody>> = q.studentPlans().executeAsList().mapNotNull { row ->
        content(row.plan_id, row.received_version ?: return@mapNotNull null)?.let { row to it }
    }

    /** The goals of [date] when a plan sets the day's targets: read-only for the student (UX 3.6). */
    fun goalsFor(date: LocalDate): DailyGoals? {
        val t = studentDay(date)?.day?.targets?.takeUnless { it.isEmpty } ?: return null
        return DailyGoals(kcal = t.kcal, typedProtein = t.protein, typedFat = t.fat, typedCarbs = t.carbs, setBy = GoalSetter.COACH)
    }

    /**
     * "Ate as planned" (UX 3.1): logs the planned dishes of a meal as one action (one Undo). [dishes] replaces the
     * planned ones when the student changed amounts first ("Edit").
     */
    fun ateAsPlanned(date: LocalDate, meal: Meal, dishes: List<PlanDish>? = null): DiaryService.Logged? {
        val day = studentDay(date) ?: return null
        val planned = day.meal(meal)?.takeIf { it.kind == PlanBody.DISHES } ?: return null
        val eaten = (dishes ?: planned.dishes).filter { it.grams > 0 }
        if (eaten.isEmpty()) return null
        return db.transactionWithResult {
            val logged = diary.logEntries(
                eaten.map { d ->
                    val n = Nutrients(d.per100g.kcal, d.per100g.protein, d.per100g.fat, d.per100g.carbs).forGrams(d.grams)
                    NewEntry(meal, null, null, null, d.name, d.grams, n, FoodSource.USER.dbValue)
                },
                date,
            )
            q.putPlannedMeal(day.planId, date.toString(), meal.dbValue, day.version.toLong(), EATEN, logged.entries.joinToString(",") { it.id.toString() }, now())
            logged
        }
    }

    /** Skips a planned meal: nothing is logged, the meal shows "Skipped". */
    fun skip(date: LocalDate, meal: Meal) {
        val day = studentDay(date) ?: return
        if (day.meal(meal) == null) return
        q.putPlannedMeal(day.planId, date.toString(), meal.dbValue, day.version.toLong(), SKIPPED, null, now())
    }

    /** Undoes "Ate as planned" (the entries it logged go) or a skip: the meal is planned again. */
    fun undo(date: LocalDate, meal: Meal) {
        val day = studentDay(date) ?: return
        val row = q.plannedMeal(day.planId, date.toString(), meal.dbValue).executeAsOneOrNull() ?: return
        db.transaction {
            val ids = row.entry_ids?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
            if (ids.isNotEmpty()) diary.delete(ids)
            q.deletePlannedMeal(day.planId, date.toString(), meal.dbValue)
        }
    }

    // messages -----------------------------------------------------------------------------------------------------

    internal fun register() {
        sync.register(MessageType.PLAN) { onPlan(it) }
        sync.register(MessageType.PLAN_RECEIVED) { onPlanReceived(it) }
        sync.register(MessageType.PLAN_WITHDRAW) { onPlanWithdraw(it) }
        sync.register(MessageType.PLANS_REQUEST) { onPlansRequest(it) }
    }

    // after a move (P2-DESIGN.md §6, open question 41) --------------------------------------------------------------

    /**
     * Student: this phone claimed the identity or was restored with the phrase, so plans (and withdrawals) the other
     * installation took from the mailbox are not here. Asks every reachable coach for them again (`plans_request`)
     * and confirms the plans this phone holds (`plan_received`), so the coach's "received" is right too.
     */
    internal suspend fun askCoachesAgain() {
        val keys = sync.keys() ?: return
        for (coach in sync.contacts().filter { it.role == ContactRole.COACH && it.reachable }) {
            sync.enqueue(keys, coach, MessageType.PLANS_REQUEST, kotlinx.serialization.json.JsonObject(emptyMap()))
            for (body in held(coach)) {
                sync.enqueue(keys, coach, MessageType.PLAN_RECEIVED, Envelopes.JSON.encodeToJsonElement(PlanReceivedBody.serializer(), body).jsonObject)
            }
        }
    }

    /** Student: the coach moved or restored (`resync_request`): confirms again the plans this phone holds from it. */
    internal fun onResyncRequest(m: Incoming) {
        val coach = m.contact?.takeIf { it.role == ContactRole.COACH && it.reachable } ?: return
        for (body in held(coach)) sync.reply(m, coach, MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), body)
    }

    private fun held(coach: Contact): List<PlanReceivedBody> = q.studentPlans().executeAsList()
        .filter { it.contact_id == coach.deviceId }
        .mapNotNull { row -> row.received_version?.let { PlanReceivedBody(row.plan_id, it.toInt()) } }

    /**
     * Coach: the student's phone asks for its plans again. Answered at most once every [PLANS_ANSWER_EVERY] per
     * student, since every answer re-sends all of that student's plans and counts against this phone's daily quota
     * on the relay: a request within that time waits, and [answerWaitingRequests] answers it when the time is over.
     */
    private fun onPlansRequest(m: Incoming) {
        val student = m.contact?.takeIf { it.role == ContactRole.STUDENT && it.reachable } ?: return
        val now = now()
        val last = q.plansAnswer(student.deviceId).executeAsOneOrNull()
        if (last != null && now < last.answered_at + PLANS_ANSWER_EVERY.inWholeMilliseconds) {
            q.plansRequestWaits(student.deviceId)
            return
        }
        answerPlans(m.keys, student)
        q.plansAnswered(student.deviceId, now)
    }

    /** Coach: the requests that waited (see [onPlansRequest]) and whose time is over; run before each flush. */
    internal suspend fun answerWaitingRequests() {
        val now = now()
        val due = q.plansRequestsDue(now - PLANS_ANSWER_EVERY.inWholeMilliseconds).executeAsList()
        if (due.isEmpty()) return
        val keys = sync.keys() ?: return
        for (row in due) {
            val student = sync.contacts().firstOrNull { it.deviceId == row.device_id }
            db.transaction {
                if (student != null && student.role == ContactRole.STUDENT && student.reachable) answerPlans(keys, student)
                q.plansAnswered(row.device_id, now)
            }
        }
    }

    /**
     * Each plan's last sent version goes again (the student's phone keeps a version it has and confirms it); a
     * withdrawn plan gets its `plan_withdraw` again. Drafts stay.
     */
    private fun answerPlans(keys: P2Keys, student: Contact) {
        for (row in q.coachPlans(student.deviceId).executeAsList()) {
            val sent = row.sent_version ?: continue
            if (row.withdrawn_at != null) {
                sync.enqueue(keys, student, MessageType.PLAN_WITHDRAW, json(PlanWithdrawBody.serializer(), PlanWithdrawBody(row.plan_id, sent.toInt())))
                continue
            }
            val body = content(row.plan_id, sent) ?: continue
            try {
                sync.enqueue(keys, student, MessageType.PLAN, json(PlanBody.serializer(), body))
            } catch (e: EnvelopeException) {
                // It fitted one envelope when it was sent; nothing else to do if it does not now.
            }
        }
    }

    private fun <T> json(serializer: kotlinx.serialization.KSerializer<T>, body: T) =
        Envelopes.JSON.encodeToJsonElement(serializer, body).jsonObject

    private fun onPlan(m: Incoming) {
        val coach = m.contact?.takeIf { it.role == ContactRole.COACH } ?: return
        val body = runCatching { m.body(PlanBody.serializer()) }.getOrNull()?.let(PlanEdits::sanitize) ?: return
        val existing = q.plan(body.planId).executeAsOneOrNull()
        // A plan id this phone uses for something else (its own plan, another coach's) is not overwritten.
        if (existing != null && (existing.role != ContactRole.STUDENT.wire || existing.contact_id != coach.deviceId)) return
        val now = now()
        val newer = existing?.received_version == null || existing.received_version < body.version
        if (newer) {
            db.transaction {
                if (existing == null) {
                    q.insertPlan(body.planId, coach.deviceId, ContactRole.STUDENT.wire, body.name, null, null, null, body.version.toLong(), now, now, now)
                } else {
                    q.setStudentPlan(body.name, body.version.toLong(), now, now, body.planId)
                }
                q.putPlanVersion(body.planId, body.version.toLong(), body.startDate, encode(body), now)
                q.deleteOlderPlanVersions(body.planId, body.version.toLong())
            }
        }
        // Confirmed also for a version already here, so a lost confirmation is answered again.
        // The confirmation is about what this phone holds now (a newer version may be here already).
        val held = q.plan(body.planId).executeAsOneOrNull()?.received_version?.toInt() ?: return
        if (coach.reachable) sync.reply(m, coach, MessageType.PLAN_RECEIVED, PlanReceivedBody.serializer(), PlanReceivedBody(body.planId, held))
    }

    private fun onPlanReceived(m: Incoming) {
        val student = m.contact?.takeIf { it.role == ContactRole.STUDENT } ?: return
        val body = runCatching { m.body(PlanReceivedBody.serializer()) }.getOrNull() ?: return
        q.setPlanReceived(version = body.version.toLong(), at = now(), planId = body.planId, contactId = student.deviceId)
    }

    /**
     * The coach took the plan back: from today on, the planned meals not eaten or skipped go (they are derived from
     * the plan, so marking the plan is enough); a version older than the one here (a withdrawal that crossed a newer
     * send) changes nothing.
     */
    private fun onPlanWithdraw(m: Incoming) {
        val coach = m.contact?.takeIf { it.role == ContactRole.COACH } ?: return
        val body = runCatching { m.body(PlanWithdrawBody.serializer()) }.getOrNull() ?: return
        val row = q.plan(body.planId).executeAsOneOrNull() ?: return
        if (row.role != ContactRole.STUDENT.wire || row.contact_id != coach.deviceId || row.withdrawn_at != null) return
        val received = row.received_version ?: return
        if (body.version < received) return
        q.setPlanWithdrawn(at = now(), on = diary.today().toString(), planId = body.planId)
    }

    private fun content(planId: String, version: Long): PlanBody? =
        q.planVersion(planId, version).executeAsOneOrNull()?.content?.let(::decode)

    companion object {
        /** A student's `plans_request` is answered at most once in this time (each answer re-sends all its plans). */
        val PLANS_ANSWER_EVERY = 6.hours

        private const val EATEN = "eaten"
        private const val SKIPPED = "skipped"

        internal fun encode(body: PlanBody): String = Envelopes.JSON.encodeToString(PlanBody.serializer(), body)

        internal fun decode(content: String): PlanBody? =
            runCatching { Envelopes.JSON.decodeFromString(PlanBody.serializer(), content) }.getOrNull()
    }
}
