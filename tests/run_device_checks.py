"""Run isolated framework checks on a selected HyperOS device, without installing an app."""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile
import uuid

from release_build import APK, ROOT, compile_probe


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-s", "--serial", required=True, help="adb device serial")
    parser.add_argument("--images", action="store_true",
                        help="test the installed com.miui.phrase plugin with synthetic items")
    args = parser.parse_args()
    adb = ["adb", "-s", args.serial]
    plugin = []
    if args.images:
        packages = subprocess.check_output(
            adb + ["shell", "pm", "list", "packages", "-s", "com.miui.phrase"], text=True
        )
        if "package:com.miui.phrase" not in packages.splitlines():
            parser.error("Image checks require the system version of com.miui.phrase")
        paths = subprocess.check_output(adb + ["shell", "pm", "path", "com.miui.phrase"], text=True)
        apk = paths.splitlines()[0].removeprefix("package:") if paths else ""
        if not re.fullmatch(r"/[a-zA-Z0-9_=/~.+-]+\.apk", apk) or ".." in apk:
            parser.error("No suitable com.miui.phrase plugin on this device")
        plugin.append(apk)

    with tempfile.TemporaryDirectory() as directory:
        target = Path(directory)
        runner, _, _ = compile_probe(parser, target, sorted((ROOT / "tests/device").glob("*.java")))
        remote = "/data/local/tmp/bime-check-" + uuid.uuid4().hex
        apk, jar = remote + ".apk", remote + ".jar"
        try:
            for source, dest in [(APK, apk), (runner, jar)]:
                subprocess.run(adb + ["push", source, dest], check=True)
            subprocess.run(adb + ["shell", "CLASSPATH=" + apk + ":" + jar, "timeout", "30s",
                                  "app_process", "/system/bin",
                                  "dev.hgnk.bimelayoutfix.DeviceChecks", *plugin], check=True)
        finally:
            subprocess.run(adb + ["shell", "rm", "-f", apk, jar], check=True)


if __name__ == "__main__":
    main()
