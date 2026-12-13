package dev.hgnk.bimelayoutfix;

import static dev.hgnk.bimelayoutfix.LayoutRules.fitBehindHandle;
import static dev.hgnk.bimelayoutfix.LayoutRules.reclaimPanelSpace;
import static dev.hgnk.bimelayoutfix.LayoutRules.removeExtraMargin;
import static dev.hgnk.bimelayoutfix.LayoutRules.restoreCandidateHeight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LayoutRulesTest {
    @Test public void keyboardAlreadyExcludedByHyperOs() {
        assertTrue(restoreCandidateHeight(1429, 1429, 730, 699));
        assertTrue(restoreCandidateHeight(1616, 1616, 917, 699));
        assertTrue(restoreCandidateHeight(880, 880, 310, 570));
    }

    @Test public void changingKeyboardHeightCanUnderflow() {
        // Read the signed height and state. The size alone would be 16,776,888.
        assertTrue(restoreCandidateHeight(911, 911, -328, 1239));
        assertTrue(restoreCandidateHeight(1121, 1121, -118, 1194));
        assertTrue(restoreCandidateHeight(699, 699, 0, 699));
    }

    @Test public void tallCorpusPanelCanExceedRemainingSpace() {
        assertTrue(restoreCandidateHeight(1076, 1076, -163, 1239));
        assertFalse(restoreCandidateHeight(1076, 1076, 1076, 1239));
    }

    @Test public void positiveMeasurementsNeedMatchingKeyHeight() {
        // The previous height can still be visible while the key panel is changing.
        assertFalse(restoreCandidateHeight(1616, 1616, 1046, 699));
        assertTrue(restoreCandidateHeight(1616, 1616, 1046, 570));
        assertFalse(restoreCandidateHeight(1429, 1429, 549, 699));
        assertTrue(restoreCandidateHeight(1429, 1429, 549, 880));
    }

    @Test public void panelExpandsWhenTypingAfterLeavingTallCorpusPanel() {
        // The host grows from 1959 to 2480 while fullscreenArea is still fixed at 1076.
        assertEquals(1076, reclaimPanelSpace(1076, 1076, 1959, 1959, 0));
        int corrected = reclaimPanelSpace(1076, 1076, 2480, 1959, 0);
        assertEquals(1597, corrected);
        assertEquals(2480, corrected + 718 + 165);
        assertEquals(corrected, reclaimPanelSpace(1339, 1339, 2480, 2222, 0));
        assertTrue(restoreCandidateHeight(corrected, corrected, 879, 718));
        assertEquals(corrected, reclaimPanelSpace(corrected, corrected, 2480, 2480, 0));
    }

    @Test public void reclaimOnlyUnallocatedSpaceOutsideTheBarMargin() {
        assertEquals(1470, reclaimPanelSpace(1076, 1076, 2480, 1959, 127));
        assertEquals(1429, reclaimPanelSpace(1429, 1429, 2420, 2293, 127));
        assertEquals(1429, reclaimPanelSpace(1429, 1429, 2420, 2300, 127));
        assertEquals(1429, reclaimPanelSpace(1429, 1429, 2420, 2293, -39));
    }

    @Test public void coldStartAndCorpusReturnKeepTheSameScreenPosition() {
        int windowHeight = 2480;
        int keys = 718;
        int bar = 165;
        // Short windows observed after cold start, after the corpus panel and
        // before the original 258 px jump. Each window is anchored at the bottom.
        for (int previousWindow : new int[]{2293, 2315, 2222}) {
            int fixed = previousWindow - keys - bar;
            int target = reclaimPanelSpace(fixed, fixed, windowHeight, previousWindow, 0);
            assertEquals(fixed + windowHeight - previousWindow, target);
            assertEquals(windowHeight, target + keys + bar);
            // Neither a pending resize nor an already resized stack should grow again.
            assertEquals(target, reclaimPanelSpace(target, fixed, windowHeight, previousWindow, 0));
            assertEquals(target, reclaimPanelSpace(target, target, windowHeight, windowHeight, 0));
        }
    }

    @Test public void noGrowthForPendingOrUnreservedLayouts() {
        assertEquals(-2, reclaimPanelSpace(-2, 1076, 2480, 1959, 0));
        assertEquals(0, reclaimPanelSpace(0, 0, 2480, 1959, 0));
        assertEquals(1597, reclaimPanelSpace(1597, 1076, 2480, 1959, 0));
        assertEquals(1597, reclaimPanelSpace(1597, 1597, 2480, 2580, 0));
        assertEquals(1597, reclaimPanelSpace(1597, 1597, 2480, 0, 0));
    }

    @Test public void unboundedOrUnreservedLayoutIsLeftAlone() {
        assertFalse(restoreCandidateHeight(-2, 2420, 1721, 699));
        assertFalse(restoreCandidateHeight(1429, 2480, 1781, 699));
        assertFalse(restoreCandidateHeight(0, 0, -699, 699));
    }

    @Test public void preserveAlreadyCorrectAndFloatingSizes() {
        assertFalse(restoreCandidateHeight(1616, 1616, 1616, 699));
        assertFalse(restoreCandidateHeight(1429, 1429, 820, 699));
        assertFalse(restoreCandidateHeight(911, 911, 910, 1));
        assertFalse(restoreCandidateHeight(911, 911, 911, 0));
    }

    @Test public void removeOnlyConfirmedDuplicateNavigationSpace() {
        assertTrue(removeExtraMargin(60, 127, 127));
        assertTrue(removeExtraMargin(42, 86, 86));
        assertFalse(removeExtraMargin(0, 127, 127));
        assertFalse(removeExtraMargin(60, -39, -39));
        assertFalse(removeExtraMargin(60, 127, 105));
        assertFalse(removeExtraMargin(60, 0, 0));
    }

    @Test public void restoredBarCanHaveZeroMarginButStillReserveNavigationSpace() {
        assertTrue(fitBehindHandle(60, 165, 0, 60));
        assertFalse(fitBehindHandle(60, 165, 0, 0));
        assertFalse(fitBehindHandle(60, 165, -39, 60));
        assertFalse(fitBehindHandle(60, 38, 0, 60));
        assertFalse(fitBehindHandle(0, 165, 0, 0));
    }
}
