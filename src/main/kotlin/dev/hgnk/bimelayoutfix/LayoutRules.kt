package dev.hgnk.bimelayoutfix

/** Pure geometry checks in pixels from the current IME window. */
internal object LayoutRules {
    @JvmStatic
    fun restoreCandidateHeight(budget: Int, limit: Int, measured: Int, keyHeight: Int): Boolean {
        // Floating keyboards use a one-pixel sentinel. A panel change can leave a negative measurement.
        if (limit <= 0 || budget != limit || keyHeight <= 1) return false
        return measured < 0 || limit - measured == keyHeight
    }

    /** Reclaim only the unused tail after the bar. Preserve pending layouts and intentional margins. */
    @JvmStatic
    fun reclaimPanelSpace(fixedHeight: Int, laidOutHeight: Int, panelHeight: Int, barBottom: Int, bottomMargin: Int): Int {
        if (fixedHeight <= 0 || fixedHeight != laidOutHeight || bottomMargin < 0 ||
            barBottom <= laidOutHeight || barBottom >= panelHeight) return fixedHeight
        return fixedHeight + (panelHeight - barBottom - bottomMargin).coerceAtLeast(0)
    }

    @JvmStatic
    fun removeExtraMargin(navInset: Int, margin: Int, gap: Int) = navInset > 0 && margin > 0 && gap == margin

    @JvmStatic
    fun fitBehindHandle(navInset: Int, barHeight: Int, margin: Int, reserved: Int) =
        navInset > 0 && navInset < barHeight && margin == 0 && reserved == navInset
}
