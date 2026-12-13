package dev.hgnk.bimelayoutfix;

/** Pure geometry checks. All dimensions are pixels from the current IME window. */
final class LayoutRules {
    private LayoutRules() {}

    static boolean restoreCandidateHeight(int budget, int limit, int measured, int keyHeight) {
        // The assigned fullscreenArea is the remaining space after HyperOS reserved the
        // keymap and bottom bar. Baidu uses a one-pixel sentinel in floating mode.
        if (limit <= 0 || budget != limit || keyHeight <= 1) return false;
        // During a panel switch, Baidu can subtract the new key height before
        // inputArea has remeasured. A negative dimension is invalid in either case.
        return measured < 0 || limit - measured == keyHeight;
    }

    /**
     * HyperOS shrinks fullscreenArea for a taller input view but can leave that
     * fixed height in place when the window grows again. Reclaim only the unused
     * tail after the bar. A pending layout or an intentional margin must survive.
     */
    static int reclaimPanelSpace(int fixedHeight, int laidOutHeight, int panelHeight,
                                 int barBottom, int bottomMargin) {
        if (fixedHeight <= 0 || fixedHeight != laidOutHeight || bottomMargin < 0
                || barBottom <= laidOutHeight || barBottom >= panelHeight) return fixedHeight;
        int gap = panelHeight - barBottom;
        return gap > bottomMargin ? fixedHeight + (gap - bottomMargin) : fixedHeight;
    }

    static boolean removeExtraMargin(int navInset, int margin, int gap) {
        return navInset > 0 && margin > 0 && gap == margin;
    }

    static boolean fitBehindHandle(int navInset, int barHeight, int margin, int reserved) {
        return navInset > 0 && navInset < barHeight && margin == 0 && reserved == navInset;
    }
}
