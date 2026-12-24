package com.nutritrack.shared.packs

import java.io.File

internal actual fun freeBytesAt(directory: String): Long? =
    generateSequence(File(directory).absoluteFile) { it.parentFile }.firstOrNull { it.exists() }?.usableSpace
