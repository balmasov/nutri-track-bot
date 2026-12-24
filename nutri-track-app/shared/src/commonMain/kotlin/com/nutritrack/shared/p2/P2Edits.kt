package com.nutritrack.shared.p2

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.P2_edit_applied
import com.nutritrack.shared.db.P2_edit_sent
import com.nutritrack.shared.diary.DiaryService
import com.nutritrack.shared.diary.DiaryService.EntryEdit
import com.nutritrack.shared.diary.model.DiaryEntry
import com.nutritrack.shared.diary.model.Meal
import com.nutritrack.shared.diary.model.NewEntry
import com.nutritrack.shared.diary.model.Weighed
import com.nutritrack.shared.food.model.FoodSource
import com.nutritrack.shared.food.model.Nutrients
import com.nutritrack.shared.p2.envelope.DiaryEditBody
import com.nutritrack.shared.p2.envelope.DiaryEditResultBody
import com.nutritrack.shared.p2.envelope.EditOp
import com.nutritrack.shared.p2.envelope.EditOutcome
import com.nutritrack.shared.p2.envelope.Envelopes
import com.nutritrack.shared.p2.envelope.MessageType
import com.nutritrack.shared.p2.envelope.SyncedDay
import com.nutritrack.shared.p2.envelope.SyncedItem
import com.nutritrack.shared.diary.model.Units
import com.nutritrack.shared.util.newUuid
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * A coach changes a student's diary (§4.4, S5-03 part 4): `diary_edit` from the coach, `diary_edit_result` back.
 *
 * **The student decides.** "Can edit my diary" is the student's switch ([Contact.canEdit]); it needs the full diary
 * and is off until the student turns it on. The student's phone checks it when a change arrives, whatever the
 * coach's app believes: without it nothing is applied and every operation is answered `permission_off`.
 *
 * **On the coach's phone** a change is first *staged* ([save], [delete], [write]): it shows on the student's day
 * at once as "sending…", and the Undo of the screen can still take it back ([cancel]) because nothing has left the
 * phone. [send] hands it to the outbox; from then on only the student can undo it. The answer marks each operation
 * applied or skipped with its reason, and the student's next `day_sync` for the day replaces what was shown.
 *
 * **On the student's phone** every operation of a message is applied in the transaction that marks the message
 * processed. What was applied is remembered ([Banner]) so that the day can say "Maria changed 3 entries" and take
 * the changes back ([undo]). The entries themselves are ordinary entries of the diary: the student edits and
 * deletes them like any other, they are in the backup, and they reach the student's other phones.
 */
class P2Edits internal constructor(
    private val db: NutriDatabase,
    private val sync: P2Sync,
    private val days: P2Days,
    private val diary: DiaryService,
    private val clock: Clock,
) {
    private val q get() = db.p2Queries
    private fun now(): Long = clock.now().toEpochMilliseconds()

    // the coach's phone: a student's day with the coach's changes ---------------------------------------------------

    /**
     * One entry of a student's day as the coach sees it now. [entry] is the student's entry as an entry here, for
     * the edit sheet: a snapshot without a food, its [DiaryEntry.uid] the entry's name in the student's diary.
     *
     * @property index its place in the day as the student sent it (what "Copy to my diary" names); null while the
     *   student's phone has not sent it back
     * @property sending the coach added or changed it, and the student's phone has not answered yet
     */
    data class Line(val entry: DiaryEntry, val index: Int?, val sending: Boolean)

    /** An operation the student's phone did not apply, shown on the day with its reason until the coach closes it. */
    data class NotApplied(val id: Long, val kind: String, val name: String?, val reason: String, val date: LocalDate? = null)

    /**
     * A student's day on the coach's phone: what the student sent, with what the coach changed since on top.
     * [day] has the totals of what is shown; [received]: the student's phone sent this day (it has entries there).
     */
    data class EditedDay(val day: SyncedDay, val lines: List<Line>, val notApplied: List<NotApplied>, val received: Boolean)

    /** [studentId]'s [date] for a coach who may edit; null when there is nothing: no day came and nothing was sent. */
    fun day(studentId: String, date: LocalDate): EditedDay? {
        val base = days.day(studentId, date)
        val rows = q.editsSentOfDay(studentId, date.toString()).executeAsList()
        if (base == null && rows.isEmpty()) return null
        val lines = ArrayList<Line>()
        base?.items.orEmpty().forEachIndexed { i, item -> asEntry(date, item, i + 1L)?.let { lines.add(Line(it, i, sending = false)) } }
        val notApplied = ArrayList<NotApplied>()
        var next = lines.size + 1L
        for (row in rows) {
            if (row.state == SKIPPED) {
                notApplied.add(NotApplied(row.id, row.kind, row.name ?: lines.firstOrNull { it.entry.uid == row.entry_uid }?.entry?.description, row.reason ?: EditOutcome.INVALID, date))
                continue
            }
            val sending = row.state != APPLIED
            val at = lines.indexOfFirst { it.entry.uid == row.entry_uid }
            when (row.kind) {
                EditOp.ADD -> if (at < 0) asEntry(date, row.after(), next++)?.let { lines.add(Line(it, null, sending)) }
                EditOp.CHANGE -> if (at >= 0) asEntry(date, row.after(), lines[at].entry.id)?.let { lines[at] = Line(it, lines[at].index, sending) }
                EditOp.DELETE -> if (at >= 0) lines.removeAt(at)
            }
        }
        val changed = rows.any { it.state != SKIPPED }
        val day = if (!changed && base != null) base else totals(date, lines.map { it.entry })
        return EditedDay(day, lines, notApplied, received = base != null)
    }

    /** The days of [studentId] that show something of the coach's that is on its way or was not applied. */
    fun daysWithChanges(studentId: String): Set<LocalDate> =
        q.editDaysOf(studentId).executeAsList().mapNotNull { runCatching { LocalDate.parse(it.local_date) }.getOrNull() }.toSet()

    /**
     * Everything [studentId]'s phone did not apply, on any day, oldest day first. For a coach who may not edit (any
     * more): the day is read-only then and the days ahead cannot be opened, but why a change did not happen is still
     * said, above all when the reason is that the permission is gone.
     */
    fun notApplied(studentId: String): List<NotApplied> = q.editsSkippedOf(studentId).executeAsList().map {
        NotApplied(it.id, it.kind, it.name, it.reason ?: EditOutcome.INVALID, runCatching { LocalDate.parse(it.local_date) }.getOrNull())
    }

    /** Closes a "not applied" line. */
    fun dismiss(notApplied: NotApplied) {
        q.deleteEditSent(notApplied.id)
    }

    /** Closes several "not applied" lines at once. */
    fun dismiss(notApplied: List<NotApplied>) {
        db.transaction { notApplied.forEach { q.deleteEditSent(it.id) } }
    }

    // the coach's phone: making changes -----------------------------------------------------------------------------

    /**
     * Changes that are staged: shown on the student's day, not sent. [cancel] takes them back, [send] sends them.
     *
     * @property students how many students get something
     * @property days how many days of each student are written
     * @property refused students who have not allowed editing (any more): nothing was staged for them
     */
    class Staged internal constructor(
        internal val batches: List<String>,
        val operations: Int,
        val students: Int,
        val days: Int,
        val refused: List<String> = emptyList(),
    )

    /** A new entry for [meal] on [date] that is not anywhere yet: the edit sheet makes a food or calories of it. */
    fun newEntry(date: LocalDate, meal: Meal): DiaryEntry = DiaryEntry(
        id = NEW_ENTRY, localDate = date, meal = meal, foodId = null, recipeVersionId = null, savedMealId = null,
        description = DiaryService.QUICK_ADD_DESCRIPTION, grams = null, kcal = null, protein = null, fat = null,
        carbs = null, source = FoodSource.USER.dbValue, batchId = 0, createdAt = Instant.fromEpochMilliseconds(0),
    )

    /**
     * The edit sheet's Save for an entry of a student's day ([Line.entry], or [newEntry]). The coach's phone works
     * out what [edit] makes of the entry, with its own foods ([DiaryService.planEdit]); the student's phone gets
     * the result as a snapshot. Only a new amount is left to the student's phone, which scales the entry's own
     * values (it knows how the food was weighed). Null: nothing changes, it cannot be saved, or the student has
     * not allowed editing.
     */
    fun save(studentId: String, entry: DiaryEntry, edit: EntryEdit): Staged? {
        val student = editable(studentId) ?: return null
        val planned = diary.planEdit(entry, edit) ?: return null
        val isNew = entry.id == NEW_ENTRY
        // An entry that came without its name (the day was sent before editing was allowed) cannot be told apart
        // there: it is left alone until the day arrives again.
        if (!isNew && entry.uid.isEmpty()) return null
        val date = entry.localDate
        if (isNew) {
            if (planned.nutrients.kcal == null && planned.grams == null) return null
            val op = addOp(newUuid(), date, planned)
            return stage(student, listOf(Pending(op, date, op.after())), group = null, days = 1)
        }
        val set = ArrayList<String>()
        val newFood = edit.newFood || planned.description != entry.description
        if (planned.meal != entry.meal) set.add(EditOp.SET_MEAL)
        if (newFood) {
            set.add(EditOp.SET_FOOD)
        } else {
            if (planned.grams != entry.grams) set.add(EditOp.SET_GRAMS)
            if (edit.values != null && planned.nutrients != entry.nutrients) set.add(EditOp.SET_VALUES)
        }
        if (set.isEmpty()) return null
        val n = planned.nutrients
        val values = newFood || EditOp.SET_VALUES in set
        val op = EditOp(
            op = EditOp.CHANGE, id = entry.uid,
            meal = planned.meal.dbValue.takeIf { EditOp.SET_MEAL in set },
            name = planned.description.take(MAX_NAME).takeIf { newFood },
            grams = planned.grams.takeIf { newFood || EditOp.SET_GRAMS in set },
            unit = Units.ML.takeIf { newFood && planned.grams != null && planned.amountUnit == Units.ML },
            kcal = n.kcal.takeIf { values }, protein = n.protein.takeIf { values }, fat = n.fat.takeIf { values }, carbs = n.carbs.takeIf { values },
            set = set,
        )
        val after = SyncedItem(planned.meal.dbValue, planned.description.take(MAX_NAME), planned.grams, n.kcal, n.protein, n.fat, n.carbs, id = entry.uid)
        return stage(student, listOf(Pending(op, date, after)), group = null, days = 1)
    }

    /** Deletes entries of a student's day (the bin button of a row, "Clear this meal"). Entries without a name there are left out. */
    fun delete(studentId: String, entries: Collection<DiaryEntry>): Staged? {
        val student = editable(studentId) ?: return null
        val ops = entries.filter { it.uid.isNotEmpty() }.map { Pending(EditOp(EditOp.DELETE, it.uid), it.localDate, null, it.description) }
        if (ops.isEmpty()) return null
        return stage(student, ops, group = null, days = ops.map { it.date }.distinct().size)
    }

    /** What of the coach's own diary goes to students. */
    sealed interface Own {
        /** Entries of one day, by their ids here (the ones that were selected). */
        data class Entries(val date: LocalDate, val ids: Set<Long>) : Own

        data class MealOf(val date: LocalDate, val meal: Meal) : Own

        data class Day(val date: LocalDate) : Own

        /** The seven days from [first]. */
        data class Week(val first: LocalDate) : Own
    }

    /** The coach's own entries as a copy: one day of them, or the seven days of a week. Null: nothing is there. */
    fun own(what: Own): P2Copy.Source? {
        fun of(date: LocalDate) = diary.day(date).map { it.asNew() }
        val byDay = when (what) {
            is Own.Entries -> listOf(diary.day(what.date).filter { it.id in what.ids }.map { it.asNew() })
            is Own.MealOf -> listOf(of(what.date).filter { it.meal == what.meal })
            is Own.Day -> listOf(of(what.date))
            is Own.Week -> (0 until P2Copy.DAYS_IN_WEEK).map { of(what.first.plus(DatePeriod(days = it))) }
        }
        return P2Copy.Source(byDay).takeIf { it.entries > 0 }
    }

    /** One day of entries (the items of a day template) as a copy. Null: there are none. */
    fun source(entries: List<NewEntry>): P2Copy.Source? = P2Copy.Source(listOf(entries)).takeIf { it.entries > 0 }

    /** Where [source] lands for [targets]: a day on each date, a week on each week that starts there. */
    fun plan(source: P2Copy.Source, targets: Collection<LocalDate>): Map<LocalDate, List<NewEntry>> = P2Copy.plan(source, targets)

    /** What [write] would do, said before it is done. */
    data class Preview(val days: Int, val entries: Int, val tooMany: Boolean, val busyDays: Int)

    /**
     * [busyDays]: on how many of the days there are entries already. For one student that is the day as the coach
     * sees it, with what is on its way; for several, the days on which at least one of them has entries, by what
     * their phones sent (so "replace" never comes without the line that says it replaces something).
     */
    fun preview(studentIds: Collection<String>, byDay: Map<LocalDate, List<NewEntry>>): Preview {
        val filled = byDay.filterValues { it.isNotEmpty() }
        val tooMany = filled.size > DiaryService.MAX_DAYS
        val ids = studentIds.distinct()
        val only = ids.singleOrNull()
        val busy = when {
            tooMany -> 0
            only != null -> filled.keys.count { date -> day(only, date)?.lines?.isNotEmpty() == true }
            else -> {
                val have = ids.flatMapTo(HashSet()) { id -> days.days(id).filter { it.entries > 0 }.map { it.local_date } }
                filled.keys.count { it.toString() in have }
            }
        }
        return Preview(filled.size, filled.values.sumOf { it.size }, tooMany, busy)
    }

    /**
     * A copy or a template for students: [byDay] is written into the diary of every one of [studentIds] who has
     * allowed editing, one batch for each of them. [replace]: the entries the coach sees on those days are deleted
     * first (what the student logged since and has not sent is not touched). Null when there is nothing to write,
     * it is more than [DiaryService.MAX_DAYS] days, or nobody of them may be written to.
     */
    fun write(studentIds: Collection<String>, byDay: Map<LocalDate, List<NewEntry>>, replace: Boolean): Staged? {
        val filled = byDay.filterValues { it.isNotEmpty() }.toList().sortedBy { it.first }
        if (filled.isEmpty() || filled.size > DiaryService.MAX_DAYS) return null
        val group = newUuid()
        val batches = ArrayList<String>()
        val refused = ArrayList<String>()
        var operations = 0
        db.transaction {
            for (id in studentIds.distinct()) {
                val student = editable(id)
                if (student == null) {
                    sync.contact(id, ContactRole.STUDENT)?.let { refused.add(it.name) }
                    continue
                }
                val ops = ArrayList<Pending>()
                for ((date, entries) in filled) {
                    if (replace) {
                        day(id, date)?.lines.orEmpty().filter { it.entry.uid.isNotEmpty() }
                            .forEach { ops.add(Pending(EditOp(EditOp.DELETE, it.entry.uid), date, null, it.entry.description)) }
                    }
                    entries.forEach { e -> addOp(newUuid(), date, e).let { ops.add(Pending(it, date, it.after())) } }
                }
                stage(student, ops, group, filled.size)?.let {
                    batches.addAll(it.batches)
                    operations += it.operations
                }
            }
        }
        if (batches.isEmpty()) return null
        return Staged(batches, operations, batches.size, filled.size, refused)
    }

    /** The Undo of the coach's screen: what was staged is gone, and nothing was sent. */
    fun cancel(staged: Staged) {
        db.transaction {
            staged.batches.forEach {
                q.deleteEditsSentOfBatch(it)
                q.deleteEditGroupOfBatch(it)
            }
        }
    }

    /** Sends what was staged. In offline-only mode it waits in the outbox, like every message. */
    suspend fun send(staged: Staged) {
        val keys = sync.keys() ?: return
        staged.batches.forEach { release(keys, it) }
        sync.poll()
    }

    /** Before each poll: what was staged and never sent or cancelled (the app closed during the Undo) goes now. */
    internal suspend fun releaseForgotten() {
        val now = now()
        val forgotten = q.stagedBatchesBefore(now - STAGE_GRACE.inWholeMilliseconds).executeAsList()
        if (forgotten.isNotEmpty()) sync.keys()?.let { keys -> forgotten.forEach { release(keys, it) } }
        q.pruneEditsSent(
            skippedBefore = now - SKIPPED_KEPT.inWholeMilliseconds,
            appliedBefore = now - APPLIED_KEPT.inWholeMilliseconds,
            anyBefore = now - P2Sync.PROCESSED_KEPT.inWholeMilliseconds,
        )
        q.pruneEditGroups(now - GROUPS_KEPT.inWholeMilliseconds)
        q.pruneEditsApplied(now - P2Sync.PROCESSED_KEPT.inWholeMilliseconds)
    }

    /** The student of this id, if the coach may write into its diary now. */
    private fun editable(studentId: String): Contact? = sync.contact(studentId, ContactRole.STUDENT)?.takeIf { it.mayEdit }

    /** [after]: the entry as the coach expects it afterwards; [name]: what the entry is called, for a line that says it was not applied. */
    private class Pending(val op: EditOp, val date: LocalDate, val after: SyncedItem?, val name: String? = after?.name)

    private fun stage(student: Contact, ops: List<Pending>, group: String?, days: Int): Staged? {
        if (ops.isEmpty()) return null
        val batch = newUuid()
        val now = now()
        db.transaction {
            ops.forEachIndexed { seq, p ->
                val a = p.after
                q.insertEditSent(
                    student.deviceId, batch, seq.toLong(), p.op.op, p.op.id, p.date.toString(),
                    Envelopes.JSON.encodeToString(EditOp.serializer(), p.op), a?.meal, p.name?.take(MAX_NAME), a?.grams, a?.kcal, a?.protein,
                    a?.fat, a?.carbs, now, now, group,
                )
            }
            if (group != null) q.insertEditGroup(group, student.deviceId, batch, student.name, ops.size.toLong(), days.toLong(), now)
        }
        return Staged(listOf(batch), ops.size, 1, days)
    }

    /**
     * Hands a staged batch to the outbox: in messages of at most [PART_OPS] operations, in order, each with the
     * place of its operations (part, index) so that the answer finds them. A student who may not be written to any
     * more gets nothing; the operations then say so themselves.
     */
    private fun release(keys: com.nutritrack.shared.p2.identity.P2Keys, batch: String) {
        val rows = q.editsSentOfBatch(batch).executeAsList().filter { it.state == STAGED }
        if (rows.isEmpty()) return
        val now = now()
        val student = editable(rows.first().student_id)
        db.transaction {
            if (student == null) {
                rows.forEach {
                    q.setEditSentPlace(0, 0, now, it.id)
                    q.setEditSentResult(SKIPPED, EditOutcome.PERMISSION_OFF, now, it.student_id, batch, 0, 0)
                }
                q.releaseEditGroup(now, batch)
                q.addEditGroupAnswer(rows.size.toLong(), rows.size.toLong(), rows.first().student_id, batch)
                return@transaction
            }
            val parts = rows.chunked(PART_OPS)
            parts.forEachIndexed { p, part ->
                val ops = part.map { Envelopes.JSON.decodeFromString(EditOp.serializer(), it.op) }
                val body = DiaryEditBody(batch, part = p + 1, parts = parts.size, ops = ops)
                sync.enqueue(keys, student, MessageType.DIARY_EDIT, Envelopes.JSON.encodeToJsonElement(DiaryEditBody.serializer(), body).jsonObject)
                part.forEachIndexed { i, row -> q.setEditSentPlace(p + 1L, i.toLong(), now, row.id) }
            }
            q.releaseEditGroup(now, batch)
        }
    }

    // the coach's phone: what became of a copy to students ------------------------------------------------------

    /**
     * A copy or a template sent to students, for "Copied to 3 students · 1 waiting for Anna's phone".
     *
     * @property done students whose phone answered everything
     * @property waiting the names of those whose phone has not answered everything yet
     * @property refused the names of those whose phone did not apply some of it (editing was turned off meanwhile)
     */
    data class Sent(val groupId: String, val sentAt: Long, val days: Int, val done: Int, val waiting: List<String>, val refused: List<String>)

    /** What was sent to students and not closed yet, newest first. */
    fun sent(): List<Sent> = q.editGroups().executeAsList().groupBy { it.group_id }.map { (id, rows) ->
        val answered = rows.filter { it.answered >= it.ops }
        Sent(
            groupId = id,
            sentAt = rows.maxOf { it.created_at },
            days = rows.maxOf { it.days }.toInt(),
            done = answered.count { it.skipped == 0L },
            waiting = rows.filter { it.answered < it.ops }.map { it.name },
            refused = answered.filter { it.skipped > 0L }.map { it.name },
        )
    }.sortedByDescending { it.sentAt }

    fun dismiss(sent: Sent) {
        q.dismissEditGroup(now(), sent.groupId)
    }

    // handlers --------------------------------------------------------------------------------------------------

    internal fun register() {
        sync.register(MessageType.DIARY_EDIT) { onEdit(it) }
        sync.register(MessageType.DIARY_EDIT_RESULT) { onResult(it) }
    }

    /** The coach's phone: the student's phone answered one message of a batch. */
    private fun onResult(m: Incoming) {
        val student = m.contact?.takeIf { it.role == ContactRole.STUDENT } ?: return
        val body = m.body(DiaryEditResultBody.serializer())
        val now = now()
        var skipped = 0L
        val results = body.results.take(DiaryEditBody.MAX_OPS)
        for (r in results) {
            if (r.skip != null) skipped++
            q.setEditSentResult(
                if (r.skip == null) APPLIED else SKIPPED, r.skip?.take(MAX_REASON), now, student.deviceId, body.batchId,
                body.part.toLong(), r.i.toLong(),
            )
        }
        q.addEditGroupAnswer(results.size.toLong(), skipped, student.deviceId, body.batchId)
        // The day came before its answer (the two changed places on the way): it shows the change already.
        q.deleteEditsAppliedShown(student.deviceId, body.batchId, m.plain.sent)
    }

    /**
     * The student's phone: a coach's changes arrive. The permission is checked here and now; then every operation
     * is applied or skipped on its own, and the answer says which. The days that changed go back to the coach in
     * this same poll, after the answer.
     */
    private fun onEdit(m: Incoming) {
        val coach = m.contact?.takeIf { it.role == ContactRole.COACH } ?: return
        val body = m.body(DiaryEditBody.serializer())
        require(body.ops.isNotEmpty() && body.ops.size <= DiaryEditBody.MAX_OPS) { "diary_edit: the number of operations" }
        require(isUuid(body.batchId)) { "diary_edit: the batch id" }
        val allowed = coach.mayEdit
        val today = diary.today()
        val touched = LinkedHashSet<String>()
        val outcomes = body.ops.mapIndexed { i, op ->
            EditOutcome(i, if (!allowed) EditOutcome.PERMISSION_OFF else apply(coach, body.batchId, op, today, touched))
        }
        sync.reply(m, coach, MessageType.DIARY_EDIT_RESULT, DiaryEditResultBody.serializer(), DiaryEditResultBody(body.batchId, body.part, outcomes))
        if (touched.isNotEmpty()) {
            days.sendAgain(coach, touched)
            days.queueChangedIn(m)
        }
    }

    /** Applies one operation; returns why it was skipped, or null when it was applied. */
    private fun apply(coach: Contact, batch: String, op: EditOp, today: LocalDate, touched: MutableSet<String>): String? {
        if (!isUuid(op.id)) return EditOutcome.INVALID
        val from = today.minus(DatePeriod(days = SharedDays.DAYS_BACK))
        val to = today.plus(DatePeriod(days = DiaryService.MAX_DAYS))
        fun applied(kind: String, date: LocalDate, before: DiaryEntry?): String? {
            val json = before?.let { Envelopes.JSON.encodeToString(Before.serializer(), Before.of(it)) }
            q.insertEditApplied(coach.deviceId, batch, kind, op.id, date.toString(), json, now())
            touched.add(date.toString())
            return null
        }
        when (op.op) {
            EditOp.ADD -> {
                val date = op.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return EditOutcome.INVALID
                if (date < from || date > to) return EditOutcome.DATE_TOO_FAR
                val meal = Meal.entries.firstOrNull { it.dbValue == op.meal } ?: return EditOutcome.INVALID
                if (diary.byUid(op.id) != null) return EditOutcome.INVALID
                val entry = snapshot(op, meal) ?: return EditOutcome.INVALID
                diary.logEntry(entry.copy(uid = op.id, author = coach.deviceId, addedBy = coach.deviceId), date)
                return applied(EditOp.ADD, date, null)
            }
            EditOp.CHANGE -> {
                val (e, deleted) = diary.byUid(op.id) ?: return EditOutcome.ENTRY_GONE
                if (deleted) return EditOutcome.ENTRY_GONE
                if (e.localDate < from || e.localDate > to) return EditOutcome.DATE_TOO_FAR
                val meal = if (EditOp.SET_MEAL in op.set) Meal.entries.firstOrNull { it.dbValue == op.meal } ?: return EditOutcome.INVALID else null
                val planned = if (EditOp.SET_FOOD in op.set) {
                    // Another food in its place: a snapshot, as a copy is. When it was logged and its name here stay.
                    (snapshot(op, meal ?: e.meal) ?: return EditOutcome.INVALID).copy(savedMealId = e.savedMealId, uid = e.uid, addedBy = e.addedBy)
                } else {
                    val grams = if (EditOp.SET_GRAMS in op.set) number(op.grams, MAX_GRAMS)?.takeIf { it > 0 } ?: return EditOutcome.INVALID else null
                    val values = if (EditOp.SET_VALUES in op.set) values(op) ?: return EditOutcome.INVALID else null
                    if (meal == null && grams == null && values == null) return EditOutcome.INVALID
                    diary.planEdit(e, EntryEdit(meal = meal, amount = grams?.let { EntryEdit.Amount(it) }, values = values)) ?: return EditOutcome.INVALID
                }
                // Applied also when it changes nothing (the entry already is what the coach wants).
                if (planned.copy(author = e.author) == e.asNew()) return null
                diary.replace(e.id, planned.copy(author = coach.deviceId))
                return applied(EditOp.CHANGE, e.localDate, e)
            }
            EditOp.DELETE -> {
                val (e, deleted) = diary.byUid(op.id) ?: return EditOutcome.ENTRY_GONE
                if (deleted) return EditOutcome.ENTRY_GONE
                if (e.localDate < from || e.localDate > to) return EditOutcome.DATE_TOO_FAR
                diary.delete(e.id)
                return applied(EditOp.DELETE, e.localDate, e)
            }
            else -> return EditOutcome.INVALID
        }
    }

    // the student's phone: what a coach changed, and taking it back -------------------------------------------------

    /**
     * What one coach changed on a day and the student has neither taken back nor closed: "Maria changed 3 entries",
     * with "Undo Maria's changes".
     *
     * @property coachName null when that coach is no longer a contact
     * @property entries how many entries of this day were added, changed or deleted
     * @property allEntries how many entries Undo takes back: every change the coach made in the same goes as the
     *   ones on this day, on [allDays] days
     */
    data class Banner(val coachId: String, val coachName: String?, val entries: Int, val allEntries: Int, val allDays: Int)

    fun banners(date: LocalDate): List<Banner> {
        val rows = q.editsAppliedOfDay(date.toString()).executeAsList()
        if (rows.isEmpty()) return emptyList()
        return rows.groupBy { it.coach_id }.map { (coach, ofDay) ->
            val all = ofDay.map { it.batch_id }.distinct().flatMap { q.editsAppliedOfBatch(coach, it).executeAsList() }
            Banner(
                coachId = coach,
                coachName = sync.contact(coach, ContactRole.COACH)?.name,
                entries = ofDay.map { it.entry_uid }.distinct().size,
                allEntries = all.map { it.entry_uid }.distinct().size,
                allDays = all.map { it.local_date }.distinct().size,
            )
        }
    }

    /** The names of the coaches whose changes entries may carry ([DiaryEntry.author]), by device id. */
    fun authors(): Map<String, String> = sync.contacts().filter { it.role == ContactRole.COACH }.associate { it.deviceId to it.name }

    /** What [undo] took back. */
    data class Undone(val entries: Int, val days: Int)

    /**
     * "Undo Maria's changes" on [date]: every batch of that coach on the day's banner is taken back whole, also on
     * its other days. What the coach added goes, what it changed is as before, what it deleted is back. An entry
     * the student has changed since is the student's: it stays as it is. The coach's phone gets the days again.
     */
    suspend fun undo(coachId: String, date: LocalDate): Undone {
        val touched = LinkedHashSet<String>()
        val entries = LinkedHashSet<String>()
        db.transaction {
            val batches = q.editsAppliedOfDay(date.toString()).executeAsList().filter { it.coach_id == coachId }.map { it.batch_id }.distinct()
            val now = now()
            for (batch in batches) {
                // Newest first: an entry changed twice goes back step by step.
                for (row in q.editsAppliedOfBatch(coachId, batch).executeAsList()) {
                    if (takeBack(row)) {
                        entries.add(row.entry_uid)
                        touched.add(row.local_date)
                    }
                }
                q.setEditsUndone(now, coachId, batch)
            }
            sync.contact(coachId, ContactRole.COACH)?.takeIf { it.mayEdit }?.let { days.sendAgain(it, touched) }
        }
        sync.poll()
        return Undone(entries.size, touched.size)
    }

    private fun takeBack(row: P2_edit_applied): Boolean {
        val (e, deleted) = diary.byUid(row.entry_uid) ?: return false
        val before = row.before?.let { runCatching { Envelopes.JSON.decodeFromString(Before.serializer(), it) }.getOrNull() }
        return when (row.kind) {
            EditOp.ADD -> if (!deleted && e.author == row.coach_id) diary.delete(e.id) != null else false
            EditOp.CHANGE -> if (!deleted && e.author == row.coach_id && before != null) diary.revert(before.onto(e)) != null else false
            EditOp.DELETE -> if (deleted && before != null) diary.revert(before.onto(e)) != null else false
            else -> false
        }
    }

    /** Closes the banner of [coachId] on [date]; the changes stay. */
    fun dismissBanner(coachId: String, date: LocalDate) {
        db.transaction {
            val now = now()
            q.editsAppliedOfDay(date.toString()).executeAsList().filter { it.coach_id == coachId }.map { it.batch_id }.distinct()
                .forEach { q.setEditsSeen(now, coachId, it) }
        }
    }

    /** An entry as it was before a coach's change, kept for [undo] (the ids are this phone's). */
    @Serializable
    internal data class Before(
        val date: String,
        val meal: String,
        val foodId: Long? = null,
        val recipeVersionId: Long? = null,
        val savedMealId: Long? = null,
        val description: String,
        val grams: Double? = null,
        val kcal: Double? = null,
        val protein: Double? = null,
        val fat: Double? = null,
        val carbs: Double? = null,
        val source: String,
        val offCode: String? = null,
        val servings: Double? = null,
        val weighedAs: String? = null,
        val otherGrams: Double? = null,
        val yieldFactor: Double? = null,
        val yieldSource: String? = null,
        val amountUnit: String = Units.G,
        val edited: Boolean = false,
        val author: String? = null,
    ) {
        /** [current] (the row that is there now) as it was. */
        fun onto(current: DiaryEntry): DiaryEntry = current.copy(
            localDate = runCatching { LocalDate.parse(date) }.getOrDefault(current.localDate),
            meal = Meal.entries.firstOrNull { it.dbValue == meal } ?: current.meal,
            foodId = foodId, recipeVersionId = recipeVersionId, savedMealId = savedMealId, description = description,
            grams = grams, kcal = kcal, protein = protein, fat = fat, carbs = carbs, source = source, offCode = offCode,
            servings = servings, weighed = Weighed.fromDb(weighedAs, otherGrams, yieldFactor, yieldSource),
            amountUnit = amountUnit, edited = edited, author = author,
        )

        companion object {
            fun of(e: DiaryEntry) = Before(
                e.localDate.toString(), e.meal.dbValue, e.foodId, e.recipeVersionId, e.savedMealId, e.description, e.grams,
                e.kcal, e.protein, e.fat, e.carbs, e.source, e.offCode, e.servings, e.weighed?.state?.dbValue,
                e.weighed?.otherGrams, e.weighed?.factor, e.weighed?.source?.let(Weighed::sourceDbValue), e.amountUnit,
                e.edited, e.author,
            )
        }
    }

    private fun P2_edit_sent.after() = SyncedItem(meal.orEmpty(), name.orEmpty(), grams, kcal, protein, fat, carbs, id = entry_uid)

    private fun EditOp.after() = SyncedItem(meal.orEmpty(), name.orEmpty(), grams, kcal, protein, fat, carbs, id = id)

    companion object {
        /** [DiaryEntry.id] of an entry of a student's day that is not anywhere yet ([newEntry]). */
        const val NEW_ENTRY = 0L

        /** Operations in one `diary_edit` message: a bigger batch goes in several. */
        const val PART_OPS = 100

        /** A staged change that nobody sent or cancelled goes by itself after this long. */
        val STAGE_GRACE = 60.seconds

        /** A "not applied" line the coach did not close goes after this long. */
        val SKIPPED_KEPT = 7.days

        /** An applied change whose day never came back (a message was lost on the way) stops being shown. */
        val APPLIED_KEPT = 1.days

        /** "Copied to 3 students" stays this long when nobody closes it. */
        val GROUPS_KEPT = 30.days

        private const val STAGED = "staged"
        private const val APPLIED = "applied"
        private const val SKIPPED = "skipped"
        private const val MAX_NAME = 200
        private const val MAX_REASON = 40
        private const val MAX_GRAMS = 100_000.0
        private const val MAX_VALUE = 1_000_000.0
        private const val UUID_LENGTH = 36
        private val UUID_DASHES = setOf(8, 13, 18, 23)

        /** A UUID as text: 36 characters, hex digits and four dashes in their places. */
        fun isUuid(text: String): Boolean = text.length == UUID_LENGTH && text.withIndex().all { (i, c) ->
            if (i in UUID_DASHES) c == '-' else c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
        }

        /** A number a diary can hold: finite, not negative and not absurd; null: it is not one. */
        private fun number(value: Double?, max: Double): Double? = value?.takeIf { it.isFinite() && it >= 0.0 && it <= max }

        /** The four values of an operation, each absent or a number; null when one of them is not a number. */
        private fun values(op: EditOp): Nutrients? {
            val all = listOf(op.kcal, op.protein, op.fat, op.carbs)
            if (all.any { it != null && number(it, MAX_VALUE) == null }) return null
            return Nutrients(op.kcal, op.protein, op.fat, op.carbs)
        }

        /** The entry an `add` (or a change of food) describes; null when it does not describe one. */
        private fun snapshot(op: EditOp, meal: Meal): NewEntry? {
            val name = op.name?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: return null
            val grams = if (op.grams == null) null else number(op.grams, MAX_GRAMS)?.takeIf { it > 0 } ?: return null
            val values = values(op) ?: return null
            return NewEntry(
                meal = meal, foodId = null, recipeVersionId = null, savedMealId = null, description = name, grams = grams,
                nutrients = values, source = FoodSource.USER.dbValue,
                amountUnit = if (grams != null && op.unit == Units.ML) Units.ML else Units.G,
            )
        }

        /** What goes to the student for a new entry: its name, its amount and its values, nothing of the coach's foods. */
        private fun addOp(id: String, date: LocalDate, e: NewEntry): EditOp = EditOp(
            op = EditOp.ADD, id = id, date = date.toString(), meal = e.meal.dbValue, name = e.description.trim().take(MAX_NAME),
            grams = e.grams, unit = Units.ML.takeIf { e.grams != null && e.amountUnit == Units.ML },
            kcal = e.nutrients.kcal, protein = e.nutrients.protein, fat = e.nutrients.fat, carbs = e.nutrients.carbs,
        )

        /** A shared item as an entry of this phone, for the edit sheet; null for a meal this app does not know. */
        internal fun asEntry(date: LocalDate, item: SyncedItem, id: Long): DiaryEntry? {
            val meal = Meal.entries.firstOrNull { it.dbValue == item.meal } ?: return null
            return DiaryEntry(
                id = id, localDate = date, meal = meal, foodId = null, recipeVersionId = null, savedMealId = null,
                description = item.name, grams = item.grams, kcal = item.kcal, protein = item.protein, fat = item.fat,
                carbs = item.carbs, source = FoodSource.USER.dbValue, batchId = 0,
                createdAt = Instant.fromEpochMilliseconds(item.loggedAt ?: 0), uid = item.id.orEmpty(),
            )
        }

        /** The day's totals of what is shown, as a day the student sent would have them. */
        internal fun totals(date: LocalDate, entries: List<DiaryEntry>): SyncedDay {
            fun sum(value: (DiaryEntry) -> Double?): Double? = entries.mapNotNull(value).takeIf { it.isNotEmpty() }?.sum()
            val incomplete = entries.any { it.kcal == null || it.protein == null || it.fat == null || it.carbs == null }
            return SyncedDay(
                date.toString(), sum { it.kcal }, sum { it.protein }, sum { it.fat }, sum { it.carbs }, incomplete, entries.size,
                entries.map { SyncedItem(it.meal.dbValue, it.description, it.grams, it.kcal, it.protein, it.fat, it.carbs, id = it.uid.ifEmpty { null }) },
            )
        }
    }
}
