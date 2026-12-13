"""Run isolated framework checks on a selected HyperOS device, without installing an app."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-s", "--serial", required=True, help="adb device serial")
    parser.add_argument("--images", action="store_true",
                        help="test the installed com.miui.phrase plugin with synthetic items")
    args = parser.parse_args()
    root = Path(__file__).resolve().parents[1]
    sdk = Path(os.environ["ANDROID_HOME"])
    jars = sorted(sdk.glob("platforms/android-37*/android.jar"))
    if not jars:
        parser.error("Install Android SDK platform 37")
    android = jars[-1]
    d8 = next(iter(sorted(sdk.glob("build-tools/*/lib/d8.jar"), reverse=True)), None) or shutil.which("d8")
    if d8 is None:
        parser.error("Install Android SDK Build Tools")
    compiler = (["java", "-cp", d8, "com.android.tools.r8.D8"] if isinstance(d8, Path) else [d8])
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
        dex = target / "checks.jar"
        subprocess.run(["javac", "--release", "17", "-cp", android, "-d", target,
                        "-encoding", "UTF-8", "-sourcepath", root / "src/main/java",
                        "-implicit:class",
                        *sorted((root / "tests/device").glob("*.java"))], check=True)
        subprocess.run(compiler + ["--lib", android, "--min-api", "33", "--output", dex,
                                   *sorted(target.rglob("*.class"))], check=True)
        remote = "/data/local/tmp/bime-check-" + uuid.uuid4().hex + ".jar"
        try:
            subprocess.run(adb + ["push", dex, remote], check=True)
            subprocess.run(adb + ["shell", "CLASSPATH=" + remote, "app_process", "/system/bin",
                                  "dev.hgnk.bimelayoutfix.DeviceChecks", *plugin], check=True)
        finally:
            subprocess.run(adb + ["shell", "rm", "-f", remote], check=True)


if __name__ == "__main__":
    main()
