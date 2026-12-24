package com.nutritrack.shared.backup

import com.nutritrack.shared.barcode.UserProductService
import com.nutritrack.shared.db.NutriDatabase
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * The backup file: the whole user database as JSON (UX 8.2 D, 6.5). Versioned by [BackupFormat.VERSION]; a reader
 * accepts every version up to its own and refuses newer ones. Unknown fields are ignored, so an added nullable
 * column does not need a new version.
 *
 * What is in it: profile, goal, app state, diary (soft-deleted entries too), saved meals, recipes with every
 * version and ingredient, cookware, yields, the unfinished recipe, per-food weigh preferences, the user's own
 * products (with label servings and barcodes), and copies of the reference foods and Open Food Facts products
 * that user data points at, so a restore works on a fresh install whatever food database it has.
 * Coach and student (format 3): the identity's public half, contacts, invites, plans, templates and planned meals.
 * Not in it: the reference food database itself, the offline packs and what is installed of them, caches
 * (barcode request log), and of coach and student the seed (keys come back only from the recovery phrase), the
 * days students shared, the outbox and the processed message ids. A restored phone downloads its packs again; the online/offline mode does come back.
 */
object BackupFormat {
    const val MAGIC = "nutritrack-backup"

    /**
     * 1: first version (Dec 2026).
     * 2: `app_states.food_mode` (online or offline-only) replaces `off_lookup_enabled`. Format 1 files restore.
     * 3: `p2`: coach and student (identity public keys, contacts, invites, plans, templates, planned meals). Older
     *    files restore without it (and clear what this phone had of it).
     * 4: day templates (`day_templates`, `day_template_items`, `template_applies`). Older files restore without
     *    them. A new version because an older app would restore such a file and silently drop the templates.
     * 5: a phone can be this phone's coach and its student (two `p2.contacts` rows with one `device_id`), and a
     *    contact has `coach_level` (what the coach shares of its own diary). Older files restore as before. A new
     *    version because an older app knows one contact per phone and cannot hold both rows.
     * 6: a contact has `can_edit` ("Can edit my diary", S5-03 part 4) and an entry `added_by` (the coach who made
     *    it). Older files restore with the permission off. A new version because an older app would restore such
     *    a file and silently drop both.
     */
    const val VERSION = 6

    /** Suggested file name for a backup made at [at] (UTC date). */
    fun fileName(at: Instant): String = "nutritrack-backup-${at.toString().take(10)}.json"
}

/** What a backup holds, for "Restore with a preview of date and entry count" before the user confirms. */
data class BackupPreview(
    val createdAt: Instant,
    val formatVersion: Int,
    /** Diary entries that are not deleted. */
    val entries: Int,
    val daysWithEntries: Int,
    val firstDate: LocalDate?,
    val lastDate: LocalDate?,
    /** Recipes that are not archived. */
    val recipes: Int,
    val cookware: Int,
    val hasGoal: Boolean,
)

/** Why a file cannot be restored. */
class BackupException(val reason: Reason, message: String, cause: Throwable? = null) : Exception(message, cause) {
    enum class Reason {
        /** Not a backup of this app, or damaged. */
        NOT_A_BACKUP,

        /** Made by a newer app version: update the app first. */
        TOO_NEW,
    }
}

/** A parsed and checked backup, ready to show ([preview]) and, after the user confirms, to [BackupService.restore]. */
class BackupFile internal constructor(internal val content: BackupContent) {
    val preview: BackupPreview = content.preview()
}

/**
 * Makes and restores backups of the user database. Writing the file, keeping snapshots, the folder copy and Auto
 * Backup are the platform's job; this class only turns the database into a [String] and back.
 */
class BackupService(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.backupQueries
    private val t get() = db.templateQueries

    /** The whole user database as a backup file (JSON, UTF-8). */
    fun exportJson(): String = JSON.encodeToString(BackupContent.serializer(), snapshot())

    /** The preview of the current database, as a backup made now would show it. */
    fun currentPreview(): BackupPreview = snapshot().preview()

    /**
     * A fingerprint of the user data (not of the time it was taken): equal fingerprints mean nothing changed, so a
     * scheduled copy can be skipped.
     */
    fun fingerprint(): String = fnv1a(JSON.encodeToString(BackupData.serializer(), snapshot().data))

    /**
     * Parses and checks a backup without changing anything.
     *
     * @throws BackupException when [json] is not a backup or is from a newer format
     */
    fun read(json: String): BackupFile {
        val header = try {
            JSON.decodeFromString(BackupHeader.serializer(), json)
        } catch (e: SerializationException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Not a backup file", e)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Not a backup file", e)
        }
        if (header.format != BackupFormat.MAGIC) throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Not a backup file")
        if (header.formatVersion > BackupFormat.VERSION) {
            throw BackupException(BackupException.Reason.TOO_NEW, "Backup format ${header.formatVersion} is newer than ${BackupFormat.VERSION}")
        }
        val content = try {
            JSON.decodeFromString(BackupContent.serializer(), json)
        } catch (e: SerializationException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Damaged backup file", e)
        } catch (e: IllegalArgumentException) {
            throw BackupException(BackupException.Reason.NOT_A_BACKUP, "Damaged backup file", e)
        }
        return BackupFile(content)
    }

    /**
     * Replaces all user data with the backup's, in one transaction: on any error nothing changes. Call only after
     * the user confirmed the preview. Reference foods the backup points at are matched by their source id
     * (`source`, `source_ref`) and added when the food database lacks them.
     *
     * @return the preview of what was restored
     */
    fun restore(file: BackupFile): BackupPreview {
        val d = file.content.data
        db.transaction {
            q.lockRestore()
            wipe()
            val foodIds = restoreFoods(d)
            fun food(id: Long?): Long? = id?.let { foodIds[it] }
            fun foodRequired(id: Long): Long = foodIds[id] ?: throw BackupException(
                BackupException.Reason.NOT_A_BACKUP, "Backup points at food $id that it does not contain",
            )

            d.userBarcodes.forEach { q.restoreUserBarcode(it.copy(food_id = foodRequired(it.food_id)).toDb()) }
            d.offProducts.forEach { q.restoreOffProduct(it.toDb()) }
            d.profiles.forEach { q.restoreProfile(it.toDb()) }
            d.goals.forEach { q.restoreGoal(it.toDb()) }
            d.appStates.forEach { q.restoreAppState(it.toDb()) }
            d.cookware.forEach { q.restoreCookware(it.toDb()) }
            d.recipes.forEach { q.restoreRecipe(it.toDb()) }
            d.versions.forEach { q.restoreVersion(it.toDb()) }
            d.ingredients.forEach { q.restoreIngredient(it.copy(food_id = foodRequired(it.food_id)).toDb()) }
            d.userYields.forEach { q.restoreUserYield(it.copy(food_id = foodRequired(it.food_id)).toDb()) }
            d.pending.forEach { q.restorePending(it.toDb()) }
            d.savedMeals.forEach { q.restoreSavedMeal(it.toDb()) }
            d.savedMealItems.forEach { q.restoreSavedMealItem(it.copy(food_id = food(it.food_id)).toDb()) }
            d.dayTemplates.forEach { t.restoreTemplate(it.toDb()) }
            d.dayTemplateItems.forEach { t.restoreItem(it.copy(food_id = food(it.food_id)).toDb()) }
            d.templateApplies.forEach { t.restoreApply(it.toDb()) }
            d.entries.forEach { q.restoreEntry(it.copy(food_id = food(it.food_id)).toDb()) }
            d.weighPrefs.forEach { q.restoreWeighPref(it.copy(food_id = foodRequired(it.food_id)).toDb()) }
            d.servingWeights.forEach { row -> food(row.food_id)?.let { q.restoreServingWeight(row.copy(food_id = it).toDb()) } }
            q.fillAmountUnits()
            P2Backup.restore(db, d.p2 ?: P2BackupData(), ::food)
            q.unlockRestore()
        }
        return file.preview
    }

    private fun wipe() {
        q.wipePending()
        q.wipeWeighPrefs()
        q.wipeServingWeights()
        q.wipeUserYields()
        q.wipeEntries()
        q.wipeSavedMealItems()
        q.wipeSavedMeals()
        t.wipeItems()
        t.wipeApplies()
        t.wipeTemplates()
        q.wipeIngredients()
        q.wipeVersions()
        q.wipeRecipes()
        q.wipeCookware()
        q.wipeUserBarcodes()
        q.wipeUserFoods()
        q.wipeProfile()
        q.wipeGoal()
        q.wipeAppState()
        P2Backup.wipe(db)
    }

    /** Maps every food id of the backup to an id in this database, adding the foods it lacks. */
    private fun restoreFoods(d: BackupData): Map<Long, Long> {
        val ids = HashMap<Long, Long>()
        val servings = d.brandedServings.associateBy { it.food_id }
        val portions = d.portions.groupBy { it.food_id }
        var nextUserId = maxOf(q.maxFoodId().executeAsOne() + 1, UserProductService.USER_ID_BASE)
        var nextRefId = q.maxFoodId().executeAsOne() + 1
        for (f in d.foods) {
            val existing = q.foodIdBySourceRef(f.source, f.source_ref).executeAsOneOrNull()
            if (existing != null) {
                ids[f.id] = existing
                continue
            }
            val userFood = f.source in USER_FOOD_SOURCES
            val id = when {
                !q.foodIdExists(f.id).executeAsOne() -> f.id
                userFood -> nextUserId++
                else -> nextRefId++
            }
            nextUserId = maxOf(nextUserId, id + 1)
            nextRefId = maxOf(nextRefId, id + 1)
            q.restoreFood(f.copy(id = id, superseded_by = null).toDb())
            servings[f.id]?.let { q.restoreBrandedServing(it.copy(food_id = id).toDb()) }
            portions[f.id]?.forEach { q.restorePortion(id, it.description, it.gram_weight, it.is_default, it.seq) }
            // A reference food comes back without its aliases and raw/cooked pairs: the server completes it when
            // it is next opened online (ServerFoodStore).
            if (!userFood) db.packQueries.addStub(id)
            ids[f.id] = id
        }
        return ids
    }

    private fun snapshot(): BackupContent {
        val foods = q.backupFoods().executeAsList()
        val foodIds = foods.map { it.id }
        val data = BackupData(
            profiles = q.allProfiles().executeAsList().map { it.toRow() },
            goals = q.allGoals().executeAsList().map { it.toRow() },
            appStates = q.allAppStates().executeAsList().map { it.toRow() },
            weighPrefs = q.allWeighPrefs().executeAsList().map { it.toRow() },
            entries = q.allEntries().executeAsList().map { it.toRow() },
            servingWeights = q.allServingWeights().executeAsList().map { it.toRow() },
            savedMeals = q.allSavedMeals().executeAsList().map { it.toRow() },
            savedMealItems = q.allSavedMealItems().executeAsList().map { it.toRow() },
            dayTemplates = t.allTemplates().executeAsList().map { it.toRow() },
            dayTemplateItems = t.allItems().executeAsList().map { it.toRow() },
            templateApplies = t.allApplies().executeAsList().map { it.toRow() },
            cookware = q.allCookware().executeAsList().map { it.toRow() },
            recipes = q.allRecipes().executeAsList().map { it.toRow() },
            versions = q.allVersions().executeAsList().map { it.toRow() },
            ingredients = q.allIngredients().executeAsList().map { it.toRow() },
            userYields = q.allUserYields().executeAsList().map { it.toRow() },
            pending = q.allPending().executeAsList().map { it.toRow() },
            userBarcodes = q.allUserBarcodes().executeAsList().map { it.toRow() },
            foods = foods.map { it.toRow() },
            brandedServings = foodIds.chunked(CHUNK).flatMap { q.brandedServingsOf(it).executeAsList() }.map { it.toRow() },
            portions = foodIds.chunked(CHUNK).flatMap { q.portionsOf(it).executeAsList() }.map { it.toRow() },
            offProducts = q.backupOffProducts().executeAsList().map { it.toRow() },
            p2 = P2Backup.snapshot(db).takeUnless { it.isEmpty },
        )
        return BackupContent(BackupFormat.MAGIC, BackupFormat.VERSION, clock.now().toEpochMilliseconds(), data)
    }

    companion object {
        private val USER_FOOD_SOURCES = setOf("user", "label_ocr", "ai_estimate")
        private const val CHUNK = 500

        internal val JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

        private fun fnv1a(text: String): String {
            var hash = 0xcbf29ce484222325uL
            for (b in text.encodeToByteArray()) {
                hash = hash xor (b.toUByte().toULong())
                hash *= 0x100000001b3uL
            }
            return hash.toString(16).padStart(16, '0')
        }
    }
}

@Serializable
internal class BackupHeader(
    val format: String = "",
    @SerialName("format_version") val formatVersion: Int = 0,
)

@Serializable
internal class BackupContent(
    val format: String,
    @SerialName("format_version") val formatVersion: Int,
    @SerialName("created_at") val createdAt: Long,
    val data: BackupData,
) {
    fun preview(): BackupPreview {
        val live = data.entries.filter { it.deleted_at == null }
        val dates = live.map { it.local_date }.distinct().sorted()
        return BackupPreview(
            createdAt = Instant.fromEpochMilliseconds(createdAt),
            formatVersion = formatVersion,
            entries = live.size,
            daysWithEntries = dates.size,
            firstDate = dates.firstOrNull()?.let(LocalDate::parse),
            lastDate = dates.lastOrNull()?.let(LocalDate::parse),
            recipes = data.recipes.count { it.archived_at == null },
            cookware = data.cookware.count { it.deleted_at == null },
            hasGoal = data.goals.isNotEmpty(),
        )
    }
}

@Serializable
internal class BackupData(
    val profiles: List<UserProfileRow> = emptyList(),
    val goals: List<DailyGoalRow> = emptyList(),
    @SerialName("app_states") val appStates: List<AppStateRow> = emptyList(),
    @SerialName("weigh_prefs") val weighPrefs: List<FoodWeighPrefRow> = emptyList(),
    val entries: List<DiaryEntryRow> = emptyList(),
    @SerialName("serving_weights") val servingWeights: List<ServingWeightRow> = emptyList(),
    @SerialName("saved_meals") val savedMeals: List<SavedMealRow> = emptyList(),
    @SerialName("saved_meal_items") val savedMealItems: List<SavedMealItemRow> = emptyList(),
    /** Format 4. */
    @SerialName("day_templates") val dayTemplates: List<DayTemplateRow> = emptyList(),
    @SerialName("day_template_items") val dayTemplateItems: List<DayTemplateItemRow> = emptyList(),
    @SerialName("template_applies") val templateApplies: List<TemplateApplyRow> = emptyList(),
    val cookware: List<CookwareRow> = emptyList(),
    val recipes: List<RecipeRow> = emptyList(),
    val versions: List<RecipeVersionRow> = emptyList(),
    val ingredients: List<RecipeIngredientRow> = emptyList(),
    @SerialName("user_yields") val userYields: List<UserYieldRow> = emptyList(),
    val pending: List<RecipePendingRow> = emptyList(),
    @SerialName("user_barcodes") val userBarcodes: List<FoodBarcodeUserRow> = emptyList(),
    val foods: List<FoodRow> = emptyList(),
    @SerialName("branded_servings") val brandedServings: List<BrandedServingRow> = emptyList(),
    val portions: List<FoodPortionRow> = emptyList(),
    @SerialName("off_products") val offProducts: List<OffProductRow> = emptyList(),
    /** Format 3; null when this phone never used coach features (so older apps' files and fingerprints stay equal). */
    val p2: P2BackupData? = null,
)
