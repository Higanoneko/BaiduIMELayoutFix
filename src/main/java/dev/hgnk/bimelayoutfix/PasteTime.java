package dev.hgnk.bimelayoutfix;

/** Clipboard timestamps use wall time. The lifetime also has a monotonic upper bound. */
record PasteTime(long wall, long elapsed) {
    static final long LIFETIME_MS = 120_000L; // ImeService.showPaste in the standard IME.

    long remaining(long timestamp) {
        if (timestamp <= 0 || timestamp > wall) return 0;
        return Math.max(0, LIFETIME_MS - (wall - timestamp));
    }
}
