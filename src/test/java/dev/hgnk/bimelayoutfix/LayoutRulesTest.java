package dev.hgnk.bimelayoutfix;

import static dev.hgnk.bimelayoutfix.LayoutRules.fitBehindHandle;
import static dev.hgnk.bimelayoutfix.LayoutRules.removeExtraMargin;
import static dev.hgnk.bimelayoutfix.LayoutRules.restoreCandidateHeight;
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
