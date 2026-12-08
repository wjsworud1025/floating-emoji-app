"""Build the device-test APK with the Android SDK and a JDK, without Gradle."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile, ZIP_DEFLATED


ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / "android"
CACHE = ROOT / ".build"
DIST = ROOT / "dist"


def run(*args):
    # Windows aapt2 accepts relative paths even when the project name is non-ASCII.
    command = [str(arg.relative_to(ROOT)) if isinstance(arg, Path) and arg.is_relative_to(ROOT)
               else str(arg) for arg in args]
    subprocess.run(command, cwd=ROOT, check=True)


def build_play_bundle(java, bundletool, aapt, apk, work, version):
    proto = work / "proto.apk"
    run(aapt, "convert", "--output-format", "proto", "-o", proto, apk)
    module = work / "base.zip"
    with ZipFile(proto) as source, ZipFile(module, "w", ZIP_DEFLATED) as base:
        for name in source.namelist():
            if name == "AndroidManifest.xml":
                path = "manifest/" + name
            elif name == "classes.dex":
                path = "dex/" + name
            else:
                path = name
            base.writestr(path, source.read(name))
    bundle = work / "unsigned.aab"
    run(java, "-jar", bundletool, "build-bundle", f"--modules={module}", f"--output={bundle}")
    run(java, "-jar", bundletool, "validate", f"--bundle={bundle}")
    destination = DIST / f"floating-emoji-{version}-unsigned.aab"
    bundle.replace(destination)
    print(destination)


def build(jdk, platform, tools, bundletool=None):
    suffix = ".exe" if os.name == "nt" else ""
    java = jdk / "bin" / ("java" + suffix)
    android_jar = platform / "android.jar"
    aapt = tools / ("aapt2" + suffix)
    align = tools / ("zipalign" + suffix)
    signer = tools / "lib/apksigner.jar"
    CACHE.mkdir(exist_ok=True)
    DIST.mkdir(exist_ok=True)
    manifest = ET.parse(APP / "AndroidManifest.xml").getroot()
    version = manifest.attrib["{http://schemas.android.com/apk/res/android}versionName"]
    destination = DIST / f"floating-emoji-{version}-test.apk"
    key = CACHE / "device-test.p12"
    if not key.exists():
        run(jdk / "bin" / ("keytool" + suffix), "-genkeypair", "-keystore", key,
            "-storetype", "PKCS12", "-storepass", "android", "-keypass", "android",
            "-alias", "device-test", "-dname", "CN=Floating Emoji Device Test",
            "-keyalg", "RSA", "-keysize", "3072", "-validity", "3650")

    with tempfile.TemporaryDirectory(dir=CACHE) as work:
        work = Path(work)
        classes, generated, dex = (work / n for n in ("classes", "generated", "dex"))
        for directory in (classes, generated, dex):
            directory.mkdir()
        resources = work / "resources.zip"
        unsigned = work / "unsigned.apk"
        run(aapt, "compile", "--dir", APP / "res", "-o", resources)
        run(aapt, "link", "-o", unsigned, "-I", android_jar, "--manifest", APP / "AndroidManifest.xml",
            "--java", generated, "-A", ROOT / "fixtures", resources)
        sources = sorted((APP / "src").rglob("*.java")) + sorted(generated.rglob("*.java"))
        run(jdk / "bin" / ("javac" + suffix), "-encoding", "UTF-8", "-source", "8", "-target", "8",
            "-bootclasspath", os.pathsep.join(map(str, (tools / "core-lambda-stubs.jar", android_jar))),
            "-d", classes, *sources)
        jar = work / "app.jar"
        with ZipFile(jar, "w", ZIP_DEFLATED) as archive:
            for entry in sorted(classes.rglob("*.class")):
                archive.write(entry, entry.relative_to(classes).as_posix())
        run(java, "-cp", tools / "lib/d8.jar", "com.android.tools.r8.D8",
            "--min-api", "33", "--lib", android_jar, "--output", dex, jar)
        with ZipFile(unsigned, "a", ZIP_DEFLATED) as archive:
            archive.write(dex / "classes.dex", "classes.dex")
        if bundletool:
            build_play_bundle(java, bundletool, aapt, unsigned, work, version)
        aligned = work / "aligned.apk"
        signed = work / "signed.apk"
        run(align, "-f", "4", unsigned, aligned)
        run(java, "-jar", signer, "sign", "--ks", key, "--ks-key-alias", "device-test",
            "--ks-pass", "pass:android", "--v4-signing-enabled", "false", "--out", signed, aligned)
        run(java, "-jar", signer, "verify", "--verbose", "--print-certs", signed)
        run(align, "-c", "4", signed)
        run(aapt, "dump", "badging", signed)
        with ZipFile(signed) as archive:
            assert archive.testzip() is None
            for fixture in (ROOT / "fixtures").iterdir():
                assert archive.read("assets/" + fixture.name) == fixture.read_bytes()
        signed.replace(destination)
    print(destination)
    print("SHA-256:", hashlib.sha256(destination.read_bytes()).hexdigest())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    for name in ("jdk", "platform", "tools"):
        parser.add_argument("--" + name, type=Path, required=True)
    parser.add_argument("--bundletool", type=Path, help="Also build and validate an unsigned Google Play bundle.")
    build(**vars(parser.parse_args()))
