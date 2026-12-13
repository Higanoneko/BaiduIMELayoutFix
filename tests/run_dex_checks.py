"""Run the module's real DexKit selectors on the two installed APKs in isolation."""
import argparse
from pathlib import Path
import re
import subprocess
import tempfile
import uuid

from release_build import APK, ROOT, compile_probe
from renamed_dex import write_fixture


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("-s", "--serial", required=True)
    parser.add_argument("--expect-dispatch", help="assert the known dispatch on a reference APK")
    args = parser.parse_args()
    expected = []
    if args.expect_dispatch is not None:
        if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_]*", args.expect_dispatch):
            parser.error("Expected a method identifier")
        expected.append(args.expect_dispatch)
    adb = ["adb", "-s", args.serial]

    def shell(*argv):
        return subprocess.check_output(adb + ["shell", *argv], text=True).strip()

    def installed(package):
        lines = shell("pm", "path", package).splitlines()
        path = next((n.removeprefix("package:") for n in lines if n.endswith("/base.apk")), "")
        if not re.fullmatch(r"/[a-zA-Z0-9_=/~.+-]+/base\.apk", path) or ".." in path:
            parser.error("No suitable APK for " + package)
        return path

    host = installed("com.baidu.input")
    plugin = installed("com.miui.phrase")
    abi = shell("getprop", "ro.product.cpu.abi")
    if abi not in {"arm64-v8a", "armeabi-v7a", "x86", "x86_64"}:
        parser.error("Unrecognized CPU ABI")
    with tempfile.TemporaryDirectory() as temp:
        out = Path(temp)
        runner, android, compiler = compile_probe(parser, out, [ROOT / "tests/dex/ScanCheck.java"])
        fixture = out / "renamed"
        write_fixture(fixture)
        subprocess.run(["javac", "--release", "17", "-encoding", "UTF-8", "-cp", android,
                        "-d", fixture, *fixture.rglob("*.java")], check=True)
        sample = out / "sample.jar"
        subprocess.run(["java", "-cp", compiler, "com.android.tools.r8.D8",
                        "--lib", android, "--min-api", "33", "--output", sample,
                        *fixture.rglob("*.class")], check=True)
        stage = "/data/local/tmp/bime-dex-" + uuid.uuid4().hex
        cache = stage + "/code_cache"
        package = stage + "/module.apk"
        jar = stage + "/runner.jar"
        renamed = stage + "/sample.jar"
        shell("mkdir", stage)
        try:
            shell("mkdir", cache)
            for path, remote in [(runner, jar), (APK, package), (sample, renamed)]:
                subprocess.run(adb + ["push", path, remote], check=True)
            subprocess.run(adb + ["shell", "CLASSPATH=" + package + ":" + jar, "timeout", "30s",
                                  "app_process", "-Djava.library.path=" + package + "!/lib/" + abi,
                                  "/system/bin", "dev.hgnk.bimelayoutfix.ScanCheck",
                                  host, plugin, stage, renamed, *expected], check=True)
        finally:
            artifacts = [cache + "/dev.hgnk.bimelayoutfix-" + key + suffix
                         for key in ("frame", "paste", "plugin") for suffix in ("", ".bak", ".new")]
            shell("rm", "-f", jar, package, renamed, *artifacts)
            shell("rmdir", cache, stage)


if __name__ == "__main__":
    main()
