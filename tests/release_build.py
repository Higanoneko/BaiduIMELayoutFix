"""Compile a Java probe against the classes packaged by AGP's built-in Kotlin compiler."""
import os
from pathlib import Path
import subprocess


ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "build/outputs/apk/release/BaiduIMELayoutFix-release-unsigned.apk"
CLASSES = ROOT / "build/intermediates/built_in_kotlinc/release/compileReleaseKotlin/classes"


def compile_probe(parser, out, sources):
    sdk = Path(os.environ["ANDROID_HOME"])
    android = sorted(sdk.glob("platforms/android-37*/android.jar"))
    d8 = sorted(sdk.glob("build-tools/*/lib/d8.jar"))
    if not (android and d8):
        parser.error("Install Android SDK platform 37 and Build Tools")
    if not (APK.is_file() and (CLASSES / "dev/hgnk/bimelayoutfix/BaiduLayout.class").is_file()):
        parser.error("Run gradlew assembleRelease first")
    subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8",
                    "-cp", os.pathsep.join(map(str, (android[-1], CLASSES))),
                    "-d", out, *sources], check=True)
    runner = out / "runner.jar"
    subprocess.run(["java", "-cp", d8[-1], "com.android.tools.r8.D8",
                    "--lib", android[-1], "--min-api", "33", "--output", runner,
                    *sorted(out.rglob("*.class"))], check=True)
    return runner, android[-1], d8[-1]
