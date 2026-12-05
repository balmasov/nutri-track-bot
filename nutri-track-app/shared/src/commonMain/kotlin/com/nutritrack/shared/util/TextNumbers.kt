package com.nutritrack.shared.util

import kotlin.math.floor

/** Numbers as people type them: a decimal comma is a decimal point. */
internal object TextNumbers {
    fun parse(text: String): Double = text.replace(',', '.').toDouble()
}

/** Half-up rounding to a whole number, like `java.lang.Math.round` (Kotlin's `round` rounds half to even). */
fun roundHalfUp(value: Double): Double = floor(value + 0.5)

/** Rounds to one decimal (grams of an entry). */
fun round1(value: Double): Double = roundHalfUp(value * 10) / 10.0

/** Rounds to 1/[scale] (e.g. 100.0 = two decimals); null stays null. */
fun roundTo(value: Double?, scale: Double): Double? = value?.let { roundHalfUp(it * scale) / scale }
