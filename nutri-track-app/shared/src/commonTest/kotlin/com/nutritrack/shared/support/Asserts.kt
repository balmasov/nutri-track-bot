package com.nutritrack.shared.support

import kotlin.math.abs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** [actual] is within [tolerance] of [expected] (and not null). */
fun assertClose(expected: Double, actual: Double?, tolerance: Double = 1e-9, message: String? = null) {
    val value = assertNotNull(actual, message ?: "expected $expected, was null")
    assertTrue(abs(value - expected) <= tolerance, message ?: "expected $expected ± $tolerance, was $value")
}
