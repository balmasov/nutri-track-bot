package com.nutritrack.shared.packs

import java.io.File
import java.util.zip.GZIPInputStream

internal actual fun gunzip(source: String, target: String) {
    // The file is closed by its own `use`: a file that is not gzip fails in the constructor of GZIPInputStream,
    // before that stream exists to close it, and a file left open cannot be deleted on every system.
    File(source).inputStream().use { file ->
        GZIPInputStream(file.buffered()).use { input ->
            File(target).outputStream().buffered().use { output -> input.copyTo(output) }
        }
    }
}
