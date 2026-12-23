package com.nutritrack.shared.util

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/** A random UUID (version 4) as text, from the platform's secure random numbers: `123e4567-e89b-42d3-a456-426614174000`. */
@OptIn(ExperimentalUuidApi::class)
fun newUuid(): String = Uuid.random().toString()
