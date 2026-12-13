"""Synthetic view trees for the diagnostic tool. No Android device required."""
import io
import unittest
from contextlib import redirect_stdout

from check_layout import inspect


def layout(full=1429, keys=699, offset=0, strip=146, margin=0, panel_height=None):
    bar_top = full + keys
    height = panel_height or bar_top + 165 + margin
    agent = full - offset
    return f"""mCurImeId=com.baidu.input/.ImeService
mInputShown=true
com.android.internal.policy.DecorView{{a V.. ... 0,0-1208,{height} [InputMethod]}}
LinearLayout{{b V.. ... 0,0-1208,{height} android:id/parentPanel}}
LinearLayout{{c V.. ... 0,0-1208,{full} android:id/fullscreenArea}}
FrameLayout{{d V.. ... 0,{offset}-1208,{full} android:id/candidatesArea}}
ime.CandFrameAgent{{e V.. ... 0,0-1208,{agent}}}
ime.CandParentContainerView{{f V.. ... 0,{agent - strip}-1208,{agent}}}
FrameLayout{{1 V.. ... 0,{full}-1208,{bar_top} android:id/inputArea}}
FrameLayout{{2 V.. ... 0,{bar_top}-1208,{bar_top + 165} android:id/miui_bottom_area}}
com.miui.inputmethod.InputMethodBottomView{{3 V.. ... 0,0-1208,165}}"""


def insets(content, visible):
    return f"mGivenContentInsets=[0,{content}][0,0] mGivenVisibleInsets=[0,{visible}][0,0]"


class GeometryTests(unittest.TestCase):
    def check(self, dump, window=None):
        with redirect_stdout(io.StringIO()) as output:
            passed = inspect(dump, window=window)
        return passed, output.getvalue()

    def test_normal_and_tall_panels(self):
        self.assertTrue(self.check(layout(), insets(1283, 1283))[0])
        corpus = layout(full=1076, keys=1239, strip=1)
        self.assertTrue(self.check(corpus, insets(1075, 1075))[0])

    def test_whole_keyboard_can_move_up_while_insets_still_match(self):
        # All child boundaries align, but the host is 521 px taller than their sum.
        before = layout(full=1076, keys=718, strip=193, panel_height=2480)
        passed, output = self.check(before, insets(883, 883))
        self.assertFalse(passed)
        self.assertIn("extra_visible_top=0px", output)
        self.assertIn("bar_to_panel_end=521px", output)
        after = layout(full=1597, keys=718, strip=193, panel_height=2480)
        self.assertTrue(self.check(after, insets(1404, 1404))[0])

    def test_aligned_views_can_still_have_stale_insets(self):
        moved = layout(offset=699)
        self.assertTrue(self.check(moved)[0])
        passed, output = self.check(moved, insets(584, 584))
        self.assertFalse(passed)
        self.assertIn("candidate_to_keys=0px", output)
        self.assertIn("extra_content_top=699px", output)
        self.assertIn("extra_visible_top=699px", output)
        self.assertTrue(self.check(moved, insets(1283, 1283))[0])

    def test_window_expansion_keeps_the_keyboard_at_the_same_screen_position(self):
        for origin, full in [(402, 1339), (331, 1410), (309, 1432), (144, 1597)]:
            with self.subTest(origin=origin):
                window = insets(full - 193, full - 193) + f" frame=[0,{origin}][1208,2624]"
                passed, output = self.check(layout(full=full, keys=718, strip=193), window)
                self.assertTrue(passed)
                self.assertIn("screen_y content=1548 keys=1741 bar=2459 bottom=2624", output)

    def test_stale_height_moves_all_screen_coordinates(self):
        window = insets(1146, 1146) + " frame=[0,144][1208,2624]"
        stale = layout(full=1339, keys=718, strip=193, panel_height=2480)
        passed, output = self.check(stale, window)
        self.assertFalse(passed)
        self.assertIn("screen_y content=1290 keys=1483 bar=2201 bottom=2366", output)
        self.assertIn("bar_to_panel_end=258px", output)
        # Don't accept a view dump and window dump from different layout passes.
        mixed = layout(full=1339, keys=718, strip=193)
        passed, output = self.check(mixed, window)
        self.assertFalse(passed)
        self.assertIn("window_height_delta=258px", output)

    def test_mismatched_visible_top_and_bottom_gap(self):
        self.assertFalse(self.check(layout(), insets(1283, 584))[0])
        self.assertFalse(self.check(layout(margin=127))[0])

    def test_missing_or_ambiguous_window_cannot_pass(self):
        with self.assertRaises(ValueError):
            self.check(layout(), "")
        with self.assertRaises(ValueError):
            self.check(layout(), insets(1283, 1283) * 2)


if __name__ == "__main__":
    unittest.main()
