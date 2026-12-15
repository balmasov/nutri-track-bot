package com.nutritrack.shared.food.rawcooked

import com.nutritrack.shared.db.NutriDatabase
import com.nutritrack.shared.food.model.PrepState
import kotlin.time.Clock

/** How the user weighed a food: before cooking (raw or dry) or after. */
enum class WeighedAs {
    RAW, COOKED;

    val dbValue: String get() = name.lowercase()

    /** The state a conversion starts from (RAW stands for the uncooked side, raw or dry). */
    val prepState: PrepState get() = if (this == COOKED) PrepState.COOKED else PrepState.RAW

    companion object {
        fun fromDb(value: String): WeighedAs = valueOf(value.uppercase())
    }
}

/** The "I weighed it: dry / cooked" switch of the amount sheet, remembered per food (UX 8.2 E). */
class WeighPreferences(private val db: NutriDatabase, private val clock: Clock) {
    private val q get() = db.appQueries

    /** The last choice for [foodId], or null when the user never switched it. */
    fun get(foodId: Long): WeighedAs? = q.weighPref(foodId).executeAsOneOrNull()?.let(WeighedAs::fromDb)

    fun remember(foodId: Long, weighedAs: WeighedAs) {
        q.saveWeighPref(foodId, weighedAs.dbValue, clock.now().toEpochMilliseconds())
    }
}
