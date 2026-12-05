package com.nutritrack.shared.support

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** A clock the test moves by hand. */
class MutableClock(var instant: Instant = Instant.parse("2026-12-02T17:00:00Z")) : Clock {
    override fun now(): Instant = instant

    fun advance(duration: Duration) {
        instant += duration
    }
}
