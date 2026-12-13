package dev.hgnk.bimelayoutfix

/** Clipboard timestamps use wall time. The lifetime also has a monotonic upper bound. */
internal data class PasteTime(val wall: Long, val elapsed: Long) {
    fun remaining(timestamp: Long): Long = when {
        timestamp <= 0 || timestamp > wall -> 0
        else -> (LIFETIME_MS - (wall - timestamp)).coerceAtLeast(0)
    }

    companion object {
        const val LIFETIME_MS = 120_000L // ImeService.showPaste
    }
}
