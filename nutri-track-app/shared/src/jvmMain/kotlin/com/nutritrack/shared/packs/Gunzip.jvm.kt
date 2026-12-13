package com.nutritrack.shared.packs

import java.io.File
import java.util.zip.GZIPInputStream

internal actual fun gunzip(source: String, target: String) {
    GZIPInputStream(File(source).inputStream().buffered()).use { input ->
        File(target).outputStream().buffered().use { output -> input.copyTo(output) }
    }
}
