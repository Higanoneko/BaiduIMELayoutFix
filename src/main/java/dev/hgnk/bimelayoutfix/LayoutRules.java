package dev.hgnk.bimelayoutfix;

/** Pure geometry checks. All dimensions are pixels from the current IME window. */
final class LayoutRules {
    private LayoutRules() {}

    static boolean restoreCandidateHeight(int fixedHeight, int limit, int measured, int keyHeight) {
        // A fixed fullscreenArea is the remaining space after HyperOS reserved the
        // keymap and bottom bar. Baidu uses a one-pixel sentinel in floating mode.
        if (limit <= 0 || fixedHeight != limit || keyHeight <= 1) return false;
        // During a panel switch, Baidu can subtract the new key height before
        // inputArea has remeasured. A negative dimension is invalid in either case.
        return measured < 0 || limit - measured == keyHeight;
    }

    static boolean removeExtraMargin(int navInset, int margin, int gap) {
        return navInset > 0 && margin > 0 && gap == margin;
    }

    static boolean fitBehindHandle(int navInset, int barHeight, int margin, int reserved) {
        return navInset > 0 && navInset < barHeight && margin == 0 && reserved == navInset;
    }
}
