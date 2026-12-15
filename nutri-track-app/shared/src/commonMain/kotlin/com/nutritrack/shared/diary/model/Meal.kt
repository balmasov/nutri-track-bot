package com.nutritrack.shared.diary.model

import kotlinx.datetime.LocalTime

/** Meal of a diary entry, in display order. [code] is a one-letter form for compact encodings. */
enum class Meal(val code: Char) {
    BREAKFAST('b'),
    LUNCH('l'),
    DINNER('d'),
    SNACK('s');

    val dbValue: String get() = name.lowercase()

    companion object {
        private val BREAKFAST_UNTIL = LocalTime(10, 30)
        private val LUNCH_UNTIL = LocalTime(15, 0)
        private val DINNER_UNTIL = LocalTime(21, 0)

        fun fromDb(value: String): Meal = valueOf(value.uppercase())

        fun fromCode(code: String?): Meal? =
            if (code == null || code.length != 1) null else entries.firstOrNull { it.code == code[0] }

        /** Default meal for local time: before 10:30 breakfast, before 15:00 lunch, before 21:00 dinner, else snack. */
        fun forLocalTime(time: LocalTime): Meal = when {
            time < BREAKFAST_UNTIL -> BREAKFAST
            time < LUNCH_UNTIL -> LUNCH
            time < DINNER_UNTIL -> DINNER
            else -> SNACK
        }
    }
}

/** The unit amounts are shown in. Storage is always grams. */
enum class DisplayUnit(val dbValue: String) {
    G("g"),
    OZ("oz");

    companion object {
        fun fromDb(value: String?): DisplayUnit = entries.firstOrNull { it.dbValue == value } ?: G
    }
}

/** Unit conversions. Everything is stored in grams. */
object Units {
    const val GRAMS_PER_OUNCE = 28.3495

    /** The unit of a logged amount: grams, or millilitres for a product measured by volume (its basis unit). */
    const val G = "g"
    const val ML = "ml"
    const val ML_PER_FLUID_OUNCE = 29.5735

    fun ouncesToGrams(ounces: Double): Double = ounces * GRAMS_PER_OUNCE
    fun gramsToOunces(grams: Double): Double = grams / GRAMS_PER_OUNCE
    fun fluidOuncesToMl(fluidOunces: Double): Double = fluidOunces * ML_PER_FLUID_OUNCE

    /** Amount in [unit] expressed in grams. */
    fun toGrams(amount: Double, unit: DisplayUnit): Double = if (unit == DisplayUnit.OZ) ouncesToGrams(amount) else amount

    /** Grams expressed in [unit]. */
    fun fromGrams(grams: Double, unit: DisplayUnit): Double = if (unit == DisplayUnit.OZ) gramsToOunces(grams) else grams
}
