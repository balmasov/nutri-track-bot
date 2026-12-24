package com.nutritrack.shared.p2

import com.nutritrack.shared.backup.BrandedServingRow
import com.nutritrack.shared.backup.CookwareRow
import com.nutritrack.shared.backup.DailyGoalRow
import com.nutritrack.shared.backup.DiaryEntryRow
import com.nutritrack.shared.backup.FoodBarcodeUserRow
import com.nutritrack.shared.backup.FoodPortionRow
import com.nutritrack.shared.backup.FoodRow
import com.nutritrack.shared.backup.RecipeIngredientRow
import com.nutritrack.shared.backup.RecipeRow
import com.nutritrack.shared.backup.RecipeVersionRow
import com.nutritrack.shared.backup.DayTemplateItemRow
import com.nutritrack.shared.backup.DayTemplateRow
import com.nutritrack.shared.backup.SavedMealItemRow
import com.nutritrack.shared.backup.TemplateApplyRow
import com.nutritrack.shared.backup.SavedMealRow
import com.nutritrack.shared.backup.ServingWeightRow
import com.nutritrack.shared.backup.UserYieldRow
import com.nutritrack.shared.backup.toDb
import com.nutritrack.shared.backup.toRow
import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.db.Sync_row
import com.nutritrack.shared.p2.envelope.Envelopes
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock

/** What is synced between one person's phones (P2-DESIGN.md §7.1), in the order in which rows point at each other. */
internal enum class RowKind(val wire: String) {
    PRODUCT("product"),
    COOKWARE("cookware"),
    RECIPE("recipe"),
    VERSION("version"),
    MEAL("meal"),
    /** A day template with its items and its history (S5-03 part 2). An app from before skips the kind. */
    TEMPLATE("template"),
    GOAL("goal"),
    FACTOR("factor"),
    WEIGHT("weight"),
    ENTRY("entry"),
    ;

    companion object {
        fun of(wire: String): RowKind? = entries.firstOrNull { it.wire == wire }
    }
}

/** A row in an `own_rows` message; [data] is null for a deleted one. */
@Serializable
internal data class WireRow(
    val kind: String,
    val uid: String,
    val stamp: Long,
    val by: String,
    val deleted: Boolean = false,
    val data: JsonObject? = null,
)

@Serializable
internal data class OwnRowsBody(
    val syncId: String,
    val part: Int,
    val parts: Int,
    /** The server's foods that [rows] point at, so they show and can be logged again offline. */
    val foods: List<FoodRow> = emptyList(),
    val rows: List<WireRow> = emptyList(),
)

// The data of each kind: the backup's row with its local ids set to 0, and the rows it points at by name.
// A food is named "own:<uid>" (the user's product) or "<source>:<source_ref>" (a food of the server).

@Serializable
private data class ProductData(
    val food: FoodRow,
    val serving: BrandedServingRow? = null,
    val portions: List<FoodPortionRow> = emptyList(),
    val barcodes: List<FoodBarcodeUserRow> = emptyList(),
    val weight: ServingWeightRow? = null,
)

@Serializable
private data class IngredientData(val food: String, val raw_grams: Double)

@Serializable
private data class VersionData(
    val recipe: String,
    val row: RecipeVersionRow,
    val cookware: String? = null,
    val ingredients: List<IngredientData> = emptyList(),
)

@Serializable
private data class MealItemData(val row: SavedMealItemRow, val food: String? = null, val version: String? = null)

@Serializable
private data class MealData(val row: SavedMealRow, val items: List<MealItemData> = emptyList())

@Serializable
private data class TemplateItemData(val row: DayTemplateItemRow, val food: String? = null, val version: String? = null)

@Serializable
private data class TemplateData(
    val row: DayTemplateRow,
    val items: List<TemplateItemData> = emptyList(),
    val applies: List<TemplateApplyRow> = emptyList(),
)

@Serializable
private data class FactorData(val row: UserYieldRow, val food: String, val version: String? = null)

@Serializable
private data class WeightData(val row: ServingWeightRow, val food: String)

@Serializable
private data class EntryData(
    val row: DiaryEntryRow,
    val food: String? = null,
    val version: String? = null,
    val meal: String? = null,
)

/**
 * The rows of device sync (P2-DESIGN.md §7.4): gives every row a name that is the same on all of the person's phones,
 * notices what changed here, and merges what changed on another phone (the later change wins, row by row).
 * Everything here runs inside the caller's transaction.
 */
internal class OwnRows(private val db: NutriDatabase, private val clock: Clock) {
    private val b get() = db.backupQueries
    private val d get() = db.devicesQueries
    private val t get() = db.templateQueries

    private data class Key(val kind: RowKind, val uid: String)

    /** A row as it is in the tables now. [seed]: its unchanging fields; [natural]: when it was made or last changed. */
    private class Local(val kind: RowKind, val uid: String, val localId: Long, val natural: Long, val data: JsonObject, val date: String?)

    /** `sync_row` in memory, and the names of the local rows. */
    private inner class Names(private val self: String) {
        val rows = HashMap<Key, Sync_row>()
        private val byLocal = HashMap<Pair<RowKind, Long>, String>()
        private var seq = 0L

        init {
            for (row in d.syncRows().executeAsList()) {
                val kind = RowKind.of(row.kind) ?: continue
                rows[Key(kind, row.uid)] = row
                row.local_id?.let { byLocal[kind to it] = row.uid }
                seq = maxOf(seq, row.seq)
            }
        }

        /** Nothing was ever synced from this phone. */
        val first = rows.isEmpty()

        fun nextSeq(): Long = ++seq

        fun of(kind: RowKind, localId: Long?): String? = localId?.let { byLocal[kind to it] }

        fun local(kind: RowKind, uid: String?): Long? = uid?.let { rows[Key(kind, it)]?.local_id }

        /**
         * The name of a local row. One without a name gets the hash of [seed] (the n-th equal row with n added): on the
         * first look only that, so that two phones restored from one backup agree; later with this phone's id, so that
         * two phones never give two rows one name.
         */
        fun nameOf(kind: RowKind, localId: Long, seed: String): String {
            byLocal[kind to localId]?.let { return it }
            val made = if (first || kind in ONE_EACH) seed else "$self|$seed"
            var n = 1
            while (true) {
                val uid = B64.encode(Sodium.blake2b("${kind.wire}|$made|$n".encodeToByteArray(), 16))
                // A deleted row's name is taken up again by the same row (a goal set anew, a weight typed again).
                if (rows[Key(kind, uid)]?.local_id == null && taken.add(Key(kind, uid))) {
                    byLocal[kind to localId] = uid
                    return uid
                }
                n++
            }
        }

        private val taken = HashSet<Key>()

        fun put(key: Key, row: Sync_row) {
            rows[key]?.local_id?.let { byLocal.remove(key.kind to it) }
            row.local_id?.let { byLocal[key.kind to it] = key.uid }
            rows[key] = row
            d.putSyncRow(row)
        }
    }

    /**
     * Records what changed here since the last look. A change is always later than what it changes, also when the
     * phone that made the earlier one has a clock that is ahead. On the very first look ([RowKind] rows without a history) a row
     * counts as changed when it was made, so an old copy never beats a newer one.
     *
     * @return every row there is now, for [parts]
     */
    private fun scan(names: Names, self: String): Map<Key, Local> {
        val now = clock.now().toEpochMilliseconds()
        val first = names.first
        val known = names.rows.keys.toSet()
        val here = LinkedHashMap<Key, Local>()
        var goalOfCoach = false
        for (row in read(names) { goalOfCoach = true }) {
            val key = Key(row.kind, row.uid)
            here[key] = row
            val digest = digest(row.data)
            val old = names.rows[key]
            if (old != null && old.deleted == 0L && old.digest == digest) continue
            // The goal and the weights know when they were last set: after a time apart the later one wins, not the one
            // of the phone that is looked at first.
            val changed = if (row.kind in ONE_EACH) minOf(row.natural, now) else now
            val stamp = if (first) row.natural else maxOf(changed, (old?.stamp ?: 0) + 1)
            names.put(key, Sync_row(row.kind.wire, row.uid, row.localId, digest, stamp, self, 0, names.nextSeq()))
        }
        for (key in known) {
            val old = names.rows.getValue(key)
            if (old.deleted == 1L || key in here) continue
            // A goal the coach set is not this person's own: it is not sent, and it does not delete the own one.
            if (key.kind == RowKind.GOAL && goalOfCoach) continue
            // Those are archived or hidden, never deleted.
            if (key.kind in KEPT) continue
            names.put(key, old.copy(local_id = null, digest = "", stamp = maxOf(now, old.stamp + 1), by_device = self, deleted = 1, seq = names.nextSeq()))
        }
        return here
    }

    /** What to send to one phone, in parts, and the [Sending.seq] up to which it then has everything. */
    class Sending(val seq: Long, val parts: List<OwnRowsBody>)

    /**
     * Rows changed on this phone after [afterSeq], or every row with [everything]; diary entries before [historyFrom]
     * are left out.
     */
    fun changes(self: String, afterSeq: Long, everything: Boolean, historyFrom: String?): Sending {
        val names = Names(self)
        val here = scan(names, self)
        val due = names.rows.entries
            .filter { (_, row) -> everything || (row.by_device == self && row.seq > afterSeq) }
            .filter { (key, _) -> historyFrom == null || (here[key]?.date ?: historyFrom) >= historyFrom }
            // In the order they have here: foods logged together keep their order on the other phone.
            .sortedWith(compareBy({ it.key.kind }, { it.value.local_id }, { it.key.uid }))
            .mapNotNull { (key, row) ->
                val data = here[key]?.data
                if (row.deleted == 0L && data == null) null
                else WireRow(row.kind, row.uid, row.stamp, row.by_device, row.deleted == 1L, data.takeIf { row.deleted == 0L })
            }
        return Sending(names.rows.values.maxOfOrNull { it.seq } ?: 0, parts(due))
    }

    /** Messages of at most [PART_BYTES] of JSON, each with the server's foods its rows point at. */
    private fun parts(rows: List<WireRow>): List<OwnRowsBody> {
        if (rows.isEmpty()) return emptyList()
        val foods = b.backupFoods().executeAsList().filter { it.source !in OWN_SOURCES }.associateBy { "${it.source}:${it.source_ref}" }
        val parts = ArrayList<Pair<LinkedHashMap<String, FoodRow>, ArrayList<WireRow>>>()
        var size = PART_BYTES + 1
        for (row in rows) {
            val used = row.data?.let(::foodNames).orEmpty().mapNotNull { name -> foods[name]?.let { name to it.toRow().copy(superseded_by = null) } }
            var bytes = json(WireRow.serializer(), row).toString().length
            fun foodBytes(known: Map<String, FoodRow>) =
                used.filter { it.first !in known }.sumOf { json(FoodRow.serializer(), it.second).toString().length }
            if (size + bytes + foodBytes(parts.lastOrNull()?.first.orEmpty()) > PART_BYTES) {
                parts.add(LinkedHashMap<String, FoodRow>() to ArrayList())
                size = 0
            }
            val (partFoods, partRows) = parts.last()
            bytes += foodBytes(partFoods)
            partFoods.putAll(used)
            partRows.add(row)
            size += bytes
        }
        val syncId = randomUuid()
        return parts.mapIndexed { i, (f, r) -> OwnRowsBody(syncId, i + 1, parts.size, f.values.toList(), r) }
    }

    /** Every "food" of a row, whatever its kind. */
    private fun foodNames(data: JsonObject): Set<String> {
        val found = HashSet<String>()
        fun walk(o: JsonObject) {
            for ((name, value) in o) when {
                name == "food" && value is kotlinx.serialization.json.JsonPrimitive -> found.add(value.content)
                value is JsonObject -> walk(value)
                value is kotlinx.serialization.json.JsonArray -> value.forEach { (it as? JsonObject)?.let(::walk) }
            }
        }
        walk(data)
        return found
    }

    /**
     * Merges rows from another phone. A row that this phone cannot store (from a newer version of the app) is left
     * out; the others are kept.
     */
    fun apply(self: String, body: OwnRowsBody) {
        val names = Names(self)
        scan(names, self)
        body.foods.forEach(::addFood)
        val writer = Writer(names)
        val touched = HashSet<Key>()
        for (row in body.rows.sortedBy { RowKind.of(it.kind)?.ordinal ?: Int.MAX_VALUE }) {
            val key = Key(RowKind.of(row.kind) ?: continue, row.uid)
            val old = names.rows[key]
            if (row.deleted && key.kind in KEPT) continue
            if (old != null && (old.stamp > row.stamp || (old.stamp == row.stamp && old.by_device >= row.by))) continue
            val localId = try {
                when {
                    row.deleted -> { old?.local_id?.let { writer.delete(key.kind, it) }; null }
                    row.data == null -> continue
                    else -> writer.write(key.kind, old?.local_id, row.data) ?: continue
                }
            } catch (e: Exception) {
                // A value this version does not know: SQLite undid this one statement, the row stays as it was.
                continue
            }
            names.put(key, Sync_row(row.kind, row.uid, localId, "", row.stamp, row.by, if (row.deleted) 1 else 0, 0))
            if (localId != null) touched.add(key)
        }
        // What was written is what this phone now has: not a change of its own.
        for (row in read(names) {}) {
            val key = Key(row.kind, row.uid)
            if (key in touched) names.put(key, names.rows.getValue(key).copy(digest = digest(row.data)))
        }
    }

    // reading ----------------------------------------------------------------------------------------------------

    private fun <T> json(serializer: KSerializer<T>, value: T): JsonObject =
        Envelopes.JSON.encodeToJsonElement(serializer, value).jsonObject

    private fun digest(data: JsonObject): String = B64.encode(Sodium.blake2b(data.toString().encodeToByteArray(), 16))

    private fun read(names: Names, onCoachGoal: () -> Unit): List<Local> {
        val out = ArrayList<Local>()
        fun <T> add(kind: RowKind, localId: Long, seed: String, natural: Long, serializer: KSerializer<T>, data: T, date: String? = null) {
            out.add(Local(kind, names.nameOf(kind, localId, seed), localId, natural, json(serializer, data), date))
        }

        val foods = b.backupFoods().executeAsList()
        val own = foods.filter { it.source in OWN_SOURCES }
        val ownIds = own.map { it.id }
        val servings = ownIds.chunked(CHUNK).flatMap { b.brandedServingsOf(it).executeAsList() }.associateBy { it.food_id }
        val portions = ownIds.chunked(CHUNK).flatMap { b.portionsOf(it).executeAsList() }.groupBy { it.food_id }
        val barcodes = b.allUserBarcodes().executeAsList().groupBy { it.food_id }
        val weights = b.allServingWeights().executeAsList().associateBy { it.food_id }
        for (f in own) {
            val codes = barcodes[f.id].orEmpty()
            add(
                RowKind.PRODUCT, f.id, "${f.source_ref}|${codes.firstOrNull()?.gtin ?: f.name_en}", codes.minOfOrNull { it.created_at } ?: 0,
                ProductData.serializer(),
                ProductData(
                    f.toRow().copy(id = 0, source_ref = "", superseded_by = null),
                    servings[f.id]?.toRow()?.copy(food_id = 0),
                    portions[f.id].orEmpty().map { it.toRow().copy(id = 0, food_id = 0) },
                    codes.map { it.toRow().copy(food_id = 0) },
                    weights[f.id]?.toRow()?.copy(food_id = 0),
                ),
            )
        }
        val ownSet = ownIds.toSet()
        val serverFoods = foods.filter { it.id !in ownSet }.associate { it.id to "${it.source}:${it.source_ref}" }
        fun food(id: Long?): String? = id?.let { if (it in ownSet) OWN + names.of(RowKind.PRODUCT, it) else serverFoods[it] }

        for (c in b.allCookware().executeAsList()) {
            add(RowKind.COOKWARE, c.id, "${c.created_at}", c.deleted_at ?: c.created_at, CookwareRow.serializer(), c.toRow().copy(id = 0))
        }
        val versions = b.allVersions().executeAsList().filter { it.status == READY }
        val finished = versions.map { it.recipe_id }.toSet()
        for (r in b.allRecipes().executeAsList().filter { it.id in finished }) {
            add(RowKind.RECIPE, r.id, "${r.created_at}", r.archived_at ?: r.created_at, RecipeRow.serializer(), r.toRow().copy(id = 0))
        }
        val ingredients = b.allIngredients().executeAsList().groupBy { it.recipe_version_id }
        for (v in versions) {
            add(
                RowKind.VERSION, v.id, "${v.created_at}|${v.ready_at}", v.ready_at ?: v.created_at, VersionData.serializer(),
                VersionData(
                    names.of(RowKind.RECIPE, v.recipe_id)!!,
                    // The number is this phone's own (§7.4).
                    v.toRow().copy(id = 0, recipe_id = 0, version_no = 0, cookware_id = null),
                    names.of(RowKind.COOKWARE, v.cookware_id),
                    ingredients[v.id].orEmpty().mapNotNull { i -> food(i.food_id)?.let { IngredientData(it, i.raw_grams) } },
                ),
            )
        }
        val items = b.allSavedMealItems().executeAsList().groupBy { it.saved_meal_id }
        for (m in b.allSavedMeals().executeAsList()) {
            add(
                RowKind.MEAL, m.id, "${m.created_at}", m.created_at, MealData.serializer(),
                MealData(
                    m.toRow().copy(id = 0),
                    items[m.id].orEmpty().map {
                        MealItemData(
                            it.toRow().copy(id = 0, saved_meal_id = 0, food_id = null, recipe_version_id = null),
                            food(it.food_id), names.of(RowKind.VERSION, it.recipe_version_id),
                        )
                    },
                ),
            )
        }
        val templateItems = t.allItems().executeAsList().groupBy { it.template_id }
        val applies = t.allApplies().executeAsList().groupBy { it.template_id }
        for (m in t.allTemplates().executeAsList()) {
            add(
                RowKind.TEMPLATE, m.id, m.uid, m.updated_at, TemplateData.serializer(),
                TemplateData(
                    m.toRow().copy(id = 0),
                    templateItems[m.id].orEmpty().map {
                        TemplateItemData(
                            it.toRow().copy(id = 0, template_id = 0, food_id = null, recipe_version_id = null),
                            food(it.food_id), names.of(RowKind.VERSION, it.recipe_version_id),
                        )
                    },
                    applies[m.id].orEmpty().map { it.toRow().copy(id = 0, template_id = 0) },
                ),
            )
        }
        for (g in b.allGoals().executeAsList()) {
            if (g.set_by != "user") onCoachGoal()
            else add(RowKind.GOAL, g.id, "", g.updated_at, DailyGoalRow.serializer(), g.toRow())
        }
        for (y in b.allUserYields().executeAsList()) {
            val name = food(y.food_id) ?: continue
            add(
                RowKind.FACTOR, y.id, "${y.measured_at}|$name", y.measured_at, FactorData.serializer(),
                FactorData(y.toRow().copy(id = 0, food_id = 0, recipe_version_id = null), name, names.of(RowKind.VERSION, y.recipe_version_id)),
            )
        }
        for (w in weights.values) {
            // The weight of an own product is part of the product.
            val name = serverFoods[w.food_id] ?: continue
            add(RowKind.WEIGHT, w.food_id, name, w.created_at, WeightData.serializer(), WeightData(w.toRow().copy(food_id = 0), name))
        }
        for (e in b.allEntries().executeAsList()) {
            val food = food(e.food_id)
            val version = names.of(RowKind.VERSION, e.recipe_version_id)
            add(
                RowKind.ENTRY, e.id, "${e.created_at}|${e.source}|${food ?: version ?: e.off_code ?: ""}", e.deleted_at ?: e.created_at,
                EntryData.serializer(),
                EntryData(
                    e.toRow().copy(id = 0, food_id = null, recipe_version_id = null, saved_meal_id = null), food, version,
                    names.of(RowKind.MEAL, e.saved_meal_id),
                ),
                e.local_date,
            )
        }
        return out
    }

    // writing ----------------------------------------------------------------------------------------------------

    /** A food of the server this phone does not have yet; the server completes it when it is next opened online. */
    private fun addFood(f: FoodRow) {
        if (f.source in OWN_SOURCES || b.foodIdBySourceRef(f.source, f.source_ref).executeAsOneOrNull() != null) return
        if (b.foodIdExists(f.id).executeAsOne()) return
        b.restoreFood(f.copy(superseded_by = null).toDb())
        db.packQueries.addStub(f.id)
    }

    private inner class Writer(private val names: Names) {
        private val batches = HashMap<Long, Long>()

        private fun <T> decode(serializer: KSerializer<T>, data: JsonObject): T = Envelopes.JSON.decodeFromJsonElement(serializer, data)

        private fun food(name: String?): Long? = when {
            name == null -> null
            name.startsWith(OWN) -> names.local(RowKind.PRODUCT, name.removePrefix(OWN))
            else -> b.foodIdBySourceRef(name.substringBefore(':'), name.substringAfter(':')).executeAsOneOrNull()
        }

        /** @return the row's id here, or null when it cannot be kept (what it is about is not here) */
        fun write(kind: RowKind, id: Long?, data: JsonObject): Long? = when (kind) {
            RowKind.PRODUCT -> product(id, decode(ProductData.serializer(), data))
            RowKind.COOKWARE -> decode(CookwareRow.serializer(), data).let { c ->
                if (id != null) id.also { d.updateCookware(c.name, c.tare_g, c.deleted_at, it) }
                else d.nextIds().executeAsOne().cookware.also { b.restoreCookware(c.copy(id = it).toDb()) }
            }
            RowKind.RECIPE -> decode(RecipeRow.serializer(), data).let { r ->
                if (id != null) id.also { d.updateRecipe(r.name, r.archived_at, it) }
                else d.nextIds().executeAsOne().recipe.also { b.restoreRecipe(r.copy(id = it).toDb()) }
            }
            // A finished version never changes.
            RowKind.VERSION -> id ?: version(decode(VersionData.serializer(), data))
            RowKind.MEAL -> meal(id, decode(MealData.serializer(), data))
            RowKind.TEMPLATE -> template(id, decode(TemplateData.serializer(), data))
            RowKind.GOAL -> goal(decode(DailyGoalRow.serializer(), data))
            RowKind.FACTOR -> decode(FactorData.serializer(), data).let { f ->
                val food = food(f.food) ?: return null
                (id ?: d.nextIds().executeAsOne().factor).also {
                    val version = names.local(RowKind.VERSION, f.version).takeIf { f.row.source == "measured" }
                    d.replaceYield(f.row.copy(id = it, food_id = food, recipe_version_id = version).toDb())
                }
            }
            RowKind.WEIGHT -> decode(WeightData.serializer(), data).let { w ->
                food(w.food)?.also { b.restoreServingWeight(w.row.copy(food_id = it).toDb()) }
            }
            RowKind.ENTRY -> entry(id, decode(EntryData.serializer(), data))
        }

        private fun product(id: Long?, p: ProductData): Long? {
            val f = p.food
            if (f.source !in OWN_SOURCES) return null
            val here = id ?: maxOf(b.maxFoodId().executeAsOne() + 1, UserProductService.USER_ID_BASE).also {
                b.restoreFood(f.copy(id = it, source_ref = "user:$it", superseded_by = null).toDb())
            }
            if (id != null) {
                d.updateFood(f.name_en, f.brand, f.search_name, f.state, f.basis_unit, f.kcal_100g, f.protein_100g, f.fat_100g,
                    f.carbs_100g, f.fiber_100g, f.sugars_100g, f.sodium_mg_100g, f.energy_dense, f.active, id)
                d.deleteBarcodesOf(id)
                d.deleteServingOf(id)
                d.deletePortionsOf(id)
                d.deleteServingWeightOf(id)
            }
            p.serving?.let { b.restoreBrandedServing(it.copy(food_id = here).toDb()) }
            p.portions.forEach { b.restorePortion(here, it.description, it.gram_weight, it.is_default, it.seq) }
            p.barcodes.forEach { b.restoreUserBarcode(it.copy(food_id = here).toDb()) }
            p.weight?.let { b.restoreServingWeight(it.copy(food_id = here).toDb()) }
            return here
        }

        private fun version(v: VersionData): Long? {
            val recipe = names.local(RowKind.RECIPE, v.recipe) ?: return null
            if (v.row.status != READY) return null
            val next = d.nextIds().executeAsOne()
            val number = (d.versionNumbers(recipe).executeAsList().maxOrNull() ?: 0) + 1
            b.restoreVersion(
                v.row.copy(id = next.version, recipe_id = recipe, version_no = number, cookware_id = names.local(RowKind.COOKWARE, v.cookware)).toDb(),
            )
            // Ingredients of a finished version may be added only under the restore lock (Recipe.sq).
            b.lockRestore()
            v.ingredients.mapNotNull { i -> food(i.food)?.let { it to i.raw_grams } }.forEachIndexed { n, (food, grams) ->
                b.restoreIngredient(RecipeIngredientRow(next.ingredient + n, next.version, food, grams).toDb())
            }
            b.unlockRestore()
            return next.version
        }

        private fun meal(id: Long?, m: MealData): Long {
            val next = d.nextIds().executeAsOne()
            if (id != null) {
                d.updateSavedMeal(m.row.name, id)
                d.deleteSavedMealItemsOf(id)
            } else {
                b.restoreSavedMeal(m.row.copy(id = next.meal).toDb())
            }
            val here = id ?: next.meal
            m.items.map { it.row.copy(saved_meal_id = here, food_id = food(it.food), recipe_version_id = names.local(RowKind.VERSION, it.version)) }
                .filter { it.food_id != null || it.recipe_version_id != null || it.off_code != null }
                .forEachIndexed { n, item -> b.restoreSavedMealItem(item.copy(id = next.meal_item + n).toDb()) }
            return here
        }

        /** The whole template as the other phone has it: its items and its history replace the ones here. */
        private fun template(id: Long?, m: TemplateData): Long {
            val here = if (id != null) {
                t.syncTemplate(m.row.name, m.row.description, m.row.updated_at, id)
                t.deleteItemsOf(id)
                t.deleteAppliesOf(id)
                id
            } else {
                t.insertTemplate(m.row.uid, m.row.name, m.row.description, m.row.created_at, m.row.updated_at)
                t.lastTemplateRowId().executeAsOne()
            }
            for (item in m.items) {
                val r = item.row
                t.insertItem(
                    here, r.meal, food(item.food), names.local(RowKind.VERSION, item.version), r.off_code, r.description,
                    r.grams, r.servings, r.kcal, r.protein, r.fat, r.carbs, r.source, r.weighed_as, r.other_grams,
                    r.yield_factor, r.yield_source, r.amount_unit, r.edited, r.position,
                )
            }
            for (a in m.applies) {
                t.addApply(here, a.batch_uid, a.applied_at, a.days, a.first_date, a.last_date, a.replaced, a.removed_at)
            }
            return here
        }

        private fun goal(g: DailyGoalRow): Long? {
            if (g.set_by != "user" || b.allGoals().executeAsList().any { it.set_by != "user" }) return null
            d.deleteGoal()
            b.restoreGoal(g.copy(id = 1).toDb())
            return 1
        }

        private fun entry(id: Long?, e: EntryData): Long {
            val next = d.nextIds().executeAsOne()
            val here = id ?: next.entry
            // Entries logged together there stay together here, under a number of this phone.
            val batch = batches.getOrPut(e.row.batch_id) { next.batch }
            // A phone with an older app sends the row without its uid and its batch name: the ones it has here stay.
            val kept = if (id != null && (e.row.uid == null || e.row.batch_uid == null)) d.entryUid(id).executeAsOneOrNull() else null
            val uid = e.row.uid ?: kept?.uid
            d.replaceEntry(
                e.row.copy(
                    id = here, batch_id = batch, food_id = food(e.food), recipe_version_id = names.local(RowKind.VERSION, e.version),
                    saved_meal_id = names.local(RowKind.MEAL, e.meal), uid = uid,
                    batch_uid = e.row.batch_uid ?: kept?.batch_uid,
                ).toDb(),
            )
            return here
        }

        fun delete(kind: RowKind, id: Long) {
            when (kind) {
                RowKind.PRODUCT, RowKind.COOKWARE, RowKind.RECIPE, RowKind.VERSION -> Unit
                RowKind.MEAL -> d.deleteSavedMeal(id)
                RowKind.TEMPLATE -> t.deleteTemplate(id)
                RowKind.GOAL -> if (b.allGoals().executeAsList().all { it.set_by == "user" }) d.deleteGoal()
                RowKind.FACTOR -> d.deleteYield(id)
                RowKind.WEIGHT -> d.deleteServingWeightOf(id)
                RowKind.ENTRY -> d.deleteEntry(id)
            }
        }
    }

    companion object {
        /** An `own_rows` message stays well below the 256 KiB envelope cap. */
        internal const val PART_BYTES = 160 * 1024
        private const val CHUNK = 500
        /** The goal and a food's serving weight: there is one of each, whichever phone it was typed on. */
        private val ONE_EACH = setOf(RowKind.GOAL, RowKind.WEIGHT)
        private val KEPT = setOf(RowKind.PRODUCT, RowKind.COOKWARE, RowKind.RECIPE, RowKind.VERSION)
        private const val OWN = "own:"
        private const val READY = "ready"
        private val OWN_SOURCES = setOf("user", "label_ocr", "ai_estimate")
    }
}
