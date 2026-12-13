"""Compare IME view bounds and, optionally, the insets reported to Android."""
import argparse
import re
import subprocess
import sys


def inspect(dump, expected="com.baidu.input", bar_hidden=False, window=None):
    ime = re.search(r"mCurImeId=(com\.baidu\.input(?:_mi)?)/", dump)
    if not ime or ime[1] != expected or "mInputShown=true" not in dump:
        raise ValueError("Open " + expected + " in a normal text field first.")

    def bounds(name):
        for line in dump.splitlines():
            if name in line and re.search(r"\{[0-9a-f]+ V", line):
                match = re.search(r" (-?\d+),(-?\d+)-(-?\d+),(-?\d+)(?: |\})", line)
                if match:
                    return tuple(map(int, match.groups()))
        raise ValueError("Missing visible view: " + name)

    panel = bounds("android:id/parentPanel")
    full = bounds("android:id/fullscreenArea")
    cand = bounds("android:id/candidatesArea")
    keys = bounds("android:id/inputArea")
    height = panel[3] - panel[1]
    gaps = {"candidate_to_keys": keys[1] - (full[1] + cand[3])}
    if bar_hidden:
        if re.search(r"\{[0-9a-f]+ V.*android:id/miui_bottom_area", dump):
            raise ValueError("Expected system bottom bar to be hidden.")
        bar = None
        gaps["keys_to_panel_end"] = height - keys[3]
    else:
        bar = bounds("android:id/miui_bottom_area")
        child = bounds("com.miui.inputmethod.InputMethodBottomView{")
        decor = bounds("com.android.internal.policy.DecorView{")
        if bar[3] <= bar[1] or child[3] <= child[1]:
            raise ValueError("Bottom bar has no height.")
        gaps["keys_to_bar"] = bar[1] - keys[3]
        gaps["bar_to_panel_end"] = height - bar[3]
        gaps["bar_clipping"] = child[3] - (bar[3] - bar[1])
        gaps["panel_to_window_end"] = decor[3] - decor[1] - height
        if window is not None:
            # Standard Baidu 13.3.10.1, docked keyboard. All view bounds are
            # relative to their immediate parent. Insets are window-relative.
            agent = bounds(".CandFrameAgent{")
            content = bounds(".CandParentContainerView{")
            top = panel[1] + full[1] + cand[1] + agent[1] + content[1]
            for field in ("Content", "Visible"):
                values = re.findall(r"mGiven" + field + r"Insets=\[0,(-?\d+)\]", window)
                if len(values) != 1:
                    raise ValueError("Missing or ambiguous IME " + field + " insets.")
                # A positive value means the host may reserve too much space.
                gaps["extra_" + field.lower() + "_top"] = top - int(values[0])
            # A bottom-aligned window can grow upwards between two keystrokes.
            # Compare screen coordinates across those snapshots, not local Y.
            frames = re.findall(r"\bframe=\[-?\d+,(-?\d+)\]\[-?\d+,(-?\d+)\]", window)
            if len(frames) == 1:
                origin, end = map(int, frames[0])
                gaps["window_height_delta"] = end - origin - (decor[3] - decor[1])
                panel_y = origin + panel[1]
                print(f"screen_y content={origin + top} keys={panel_y + keys[1]} "
                      f"bar={panel_y + bar[1]} bottom={panel_y + bar[3]}")
    print(ime[1], "keys", keys, "bar", bar, "panel", panel)
    print(" ".join(f"{k}={v}px" for k, v in gaps.items()))
    return all(abs(v) <= 1 for v in gaps.values()) and keys[3] > keys[1] and cand[3] > cand[1]


def read_device(serial, command):
    adb = ["adb"]
    if serial:
        adb.extend(["-s", serial])
    return subprocess.check_output(adb + ["shell", command], timeout=12).decode(errors="replace")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-s", "--serial", help="ADB serial when multiple devices are connected")
    parser.add_argument("--xiaomi", action="store_true", help="Check the Xiaomi edition as a control")
    parser.add_argument("--bar-hidden", action="store_true", help="Check fallback without a bottom bar")
    parser.add_argument("--check-insets", action="store_true",
                        help="Compare the standard keyboard's visible top with window insets")
    args = parser.parse_args()
    if args.check_insets and (args.xiaomi or args.bar_hidden):
        parser.error("--check-insets requires the standard keyboard with a visible system bar")
    # Filter on the device, including only the IME window, not the editor's DecorView.
    command = (
        "dumpsys input_method | grep -E 'mCurImeId=|mInputShown=|"
        "DecorView.*\\[InputMethod\\]|InputMethodBottomView\\{|"
        "[.]CandFrameAgent\\{|[.]CandParentContainerView\\{|"
        "android:id/(parentPanel|fullscreenArea|candidatesArea|inputArea|miui_bottom_area)'"
    )
    insets_command = (
        "dumpsys window windows | awk '/Window #[0-9]+ Window\\{/ "
        "{ime=($0 ~ / InputMethod\\}/); next} ime && /mGivenContentInsets|mGivenVisibleInsets|Frames:/ "
        "{print}' | grep -Eo 'mGiven(Content|Visible)Insets=\\[0,-?[0-9]+\\]|"
        "frame=\\[-?[0-9]+,-?[0-9]+\\]\\[-?[0-9]+,-?[0-9]+\\]'"
    )
    try:
        data = read_device(args.serial, command)
        window = read_device(args.serial, insets_command) if args.check_insets else None
        expected = "com.baidu.input_mi" if args.xiaomi else "com.baidu.input"
        passed = inspect(data, expected, args.bar_hidden, window)
    except (OSError, subprocess.SubprocessError):
        sys.exit("Cannot read IME geometry. Check ADB, the visible keyboard and the ROM dump format.")
    except ValueError as e:
        sys.exit(str(e))
    print("PASS" if passed else "FAIL")
    sys.exit(0 if passed else 1)
