"""Synthetic view trees for the diagnostic tool. No Android device required."""
import io
import unittest
from contextlib import redirect_stdout

from check_layout import inspect


def layout(full=1429, keys=699, offset=0, strip=146, margin=0):
    bar_top = full + keys
    height = bar_top + 165 + margin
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

    def test_aligned_views_can_still_have_stale_insets(self):
        moved = layout(offset=699)
        self.assertTrue(self.check(moved)[0])
        passed, output = self.check(moved, insets(584, 584))
        self.assertFalse(passed)
        self.assertIn("candidate_to_keys=0px", output)
        self.assertIn("extra_content_top=699px", output)
        self.assertIn("extra_visible_top=699px", output)
        self.assertTrue(self.check(moved, insets(1283, 1283))[0])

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
