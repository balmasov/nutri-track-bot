package com.nutritrack.shared.data

import com.nutritrack.shared.db.NutriDatabase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Moves a reference food on this phone to another id, with everything that points at it: diary entries, recipe
 * ingredients, saved meals, day templates, the user's yields and weigh preferences, serving weights, the user's
 * barcodes, the entry kept for the undo of a coach's change, and the rows that came with the food.
 *
 * Our server gives a food of a source the same id in every database. A phone can hold a food it took earlier
 * under another id; when a pack or a server answer names that food (the same `source` and `source_ref`) by its id
 * of today, the phone's food moves there and stays the same food for everything the user made with it.
 *
 * Every call belongs inside the caller's transaction: a move that fails half way must be rolled back with the
 * rest. The statements are in `FoodMove.sq`.
 */
internal class FoodIdMover(private val db: NutriDatabase) {
    private val q get() = db.foodMoveQueries

    /**
     * Moves food [from] to the id [to].
     *
     * @throws IllegalArgumentException when there is no food [from], or [to] is taken
     */
    fun move(from: Long, to: Long) {
        if (from == to) return
        val food = db.foodQueries.foodIdentity(from).executeAsOneOrNull()
        require(food != null) { "There is no food $from to move" }
        require(db.foodQueries.foodIdentity(to).executeAsOneOrNull() == null) { "Food id $to is taken" }

        q.copyFoodTo(to = to, marker = MOVING, from = from)

        q.moveDiaryEntries(to, from)
        q.moveSavedMealItems(to, from)
        moveIngredients(from, to)
        q.moveTemplateItems(to, from)
        q.moveUserYields(to, from)
        q.moveWeighPref(to, from)
        q.moveServingWeight(to, from)
        q.moveUserBarcodes(to, from)
        q.moveSyncedWeight(to, from)
        moveCoachUndo(from, to)

        q.moveStub(to, from)
        q.moveSupersededBy(to, from)
        q.movePortions(to, from)
        q.moveBarcodes(to, from)
        q.moveBrandedServing(to, from)
        q.moveAliases(to, from)
        q.movePairsRaw(to, from)
        q.movePairsCooked(to, from)

        q.deleteMovedFood(from)
        q.unmarkMovedFood(sourceRef = food.source_ref, to = to)
    }

    /** See `ingredientsNaming` in `FoodMove.sq`: out and in again under the restore lock, with the same ids. */
    private fun moveIngredients(from: Long, to: Long) {
        val rows = q.ingredientsNaming(from).executeAsList()
        if (rows.isEmpty()) return
        val locked = db.backupQueries.restoreLocked().executeAsOne()
        db.backupQueries.lockRestore()
        try {
            q.deleteIngredientsNaming(from)
            for (row in rows) q.insertIngredientAs(row.id, row.recipe_version_id, to, row.raw_grams)
        } finally {
            if (!locked) db.backupQueries.unlockRestore()
        }
    }

    /** The entry as it was before a coach's change names its food inside JSON (`P2Edits.Before.foodId`). */
    private fun moveCoachUndo(from: Long, to: Long) {
        for (row in q.editsBeforeNaming("%\"$FOOD_ID\":$from%").executeAsList()) {
            val before = runCatching { Json.parseToJsonElement(row.before ?: continue) as? JsonObject }.getOrNull() ?: continue
            if ((before[FOOD_ID] as? JsonPrimitive)?.longOrNull != from) continue
            q.setEditBefore(JsonObject(before + (FOOD_ID to JsonPrimitive(to))).toString(), row.id)
        }
    }

    private companion object {
        /**
         * Put before the `source_ref` of the copy while the old row is still there. No source's own key starts
         * like this (they are numbers, barcodes and UUIDs).
         */
        const val MOVING = "\u0001moving:"
        const val FOOD_ID = "foodId"
    }
}
