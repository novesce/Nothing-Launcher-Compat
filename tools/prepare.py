# SPDX-License-Identifier: GPL-3.0-only
"""Build a local ARM64 APK or a portable preview from the supported split bundle."""

import argparse
import hashlib
import io
import os
from pathlib import Path
import secrets
import shutil
import stat
import subprocess
import sys
import tempfile
from zipfile import BadZipFile, ZipFile, ZipInfo

TOOLS = Path(__file__).resolve().parent
ROOT = TOOLS.parent
BUILD = ROOT / "build"
BUNDLE = "cb9e5238b145762819fde58cabfb8a4c85f9b5df2c1703c4eb1ebc7c73693cc0"
BUNDLE_SIZE = 35_766_860
APKS = {
    "base.apk": "de8e352d85f8df3bd70008f3be7b3cb4cbc833ac0da406d627988d719e92b89d",
    "split_config.arm64_v8a.apk": "383145e95c727193530024d11a4cb7d76538ab57df08a344eada600f31decc5b",
    "split_config.en.apk": "4eb494b79a89502ad3390045b1219ba4ab8bcc22290e9a44f5934ece91c4f7cc",
    "split_config.fr.apk": "a46eaad862cc1b597c0c472f31aaefe6f7ae4f3fc9a5e85f2ecb47045f7f0fa1",
    "split_config.xxhdpi.apk": "303daa090bb6b5db6e6217157a7bd0cae7ef4e41b12406dee2180e09d93f92a7",
}
JARS = {
    "APKEDITOR_JAR": "a9cd40df818845456be6d696de6110c89edf4b0a0580cb83438ed6b25a366e67",
    "JADX_JAR": "64d790f74a8528b38f622942fabeebb97fe4925057229260907b2f8abc3d7a24",
}
DEX = ("classes.dex", "classes2.dex", "classes3.dex", "classes4.dex", "classes5.dex")


def verify(label, data, expected):
    actual = hashlib.sha256(data).hexdigest()
    if actual != expected:
        raise ValueError(f"{label}: SHA-256 mismatch (got {actual}, expected {expected})")


def read_bundle(path):
    if not path.is_file() or path.suffix.lower() != ".apkm":
        raise ValueError("Supply a local .apkm file")
    # Verify the same bounded snapshot we parse. Never extract by archive path.
    with path.open("rb") as source:
        data = source.read(BUNDLE_SIZE + 1)
    if len(data) != BUNDLE_SIZE:
        raise ValueError(f"Wrong APKM size. Expected {BUNDLE_SIZE} bytes for version 50011514")
    verify("APKM", data, BUNDLE)
    with ZipFile(io.BytesIO(data)) as bundle:
        names = [n for n in bundle.namelist() if n.lower().endswith(".apk")]
        if sorted(names) != sorted(APKS):
            raise ValueError("Unexpected, missing or duplicate APKs")
        splits = {}
        for name, expected in APKS.items():
            splits[name] = bundle.read(name)
            verify(name, splits[name], expected)
    print("Verified Nothing Launcher 5.0.11 (50011514) and all five APKs.", flush=True)
    return splits


def private(path, directory=False):
    info = path.lstat()
    correct_type = stat.S_ISDIR(info.st_mode) if directory else (
        stat.S_ISREG(info.st_mode) and info.st_nlink == 1
    )
    if not correct_type or info.st_uid != os.getuid() or info.st_mode & 0o077:
        kind = "directory (0700)" if directory else "regular file (0600)"
        raise ValueError(f"Expected a private, user-owned {kind}: {path}")


def credentials():
    if any(name in os.environ for name in ("KEYSTORE", "KEY_PASS_FILE", "KEY_ALIAS")):
        store, password = config_path("KEYSTORE"), config_path("KEY_PASS_FILE")
    else:
        directory = Path.home() / ".nothing-launcher-compat"
        store, password = directory / "signing.p12", directory / "keypass"
        if not directory.is_absolute() or directory.resolve().is_relative_to(ROOT):
            raise ValueError("Set HOME to a private directory outside the checkout")
        if directory.parent.stat().st_mode & 0o022:
            raise ValueError("HOME must not be writable by other users")
        if not directory.exists():
            # Only initialize a new directory. Never rotate a partially missing key.
            directory.mkdir(mode=0o700)
            with password.open("x") as f:
                f.write(secrets.token_hex(32) + "\n")
            run("keytool", "-genkeypair", "-keystore", store, "-storetype", "PKCS12",
                "-storepass:file", password, "-alias", "compat", "-keyalg", "RSA",
                "-keysize", "3072", "-validity", "10000", "-dname", "CN=Local Compat")
            print(f"Created local signing credentials in {directory}. Back up both files.", flush=True)
        private(directory, directory=True)

    for path in (store, password):
        if path.resolve().is_relative_to(ROOT):
            raise ValueError("Keep signing credentials outside the checkout")
        if path.parent.stat().st_mode & 0o022:
            raise ValueError("Signing files require a directory only you can write to")
        private(path)
    return store, password


def config_path(name):
    value = os.environ.get(name)
    if not value or not Path(value).is_absolute():
        raise ValueError(f"Set {name} to an absolute path (see BUILD.md)")
    return Path(value)


def run(*command, capture=False):
    return subprocess.run(command, check=True, text=True, stdin=subprocess.DEVNULL,
                          stdout=subprocess.PIPE if capture else None).stdout


def platform_jar():
    if "ANDROID_JAR" in os.environ:
        jar = config_path("ANDROID_JAR")
    elif "ANDROID_HOME" in os.environ:
        jar = config_path("ANDROID_HOME") / "platforms/android-35/android.jar"
    else:
        raise ValueError("Set ANDROID_JAR or ANDROID_HOME (see BUILD.md)")
    if not jar.is_file() or os.pathsep in str(jar):
        raise ValueError("ANDROID_JAR must specify a single platform android.jar")
    with ZipFile(jar) as sdk:
        if "android/app/Activity.class" not in sdk.namelist():
            raise ValueError("Missing Android framework classes in ANDROID_JAR")
    return str(jar)


def prepare_tools():
    # A relative PATH component would resolve inside the generated work tree.
    os.environ["PATH"] = os.pathsep.join(p for p in os.get_exec_path() if os.path.isabs(p))
    for name in ("bash", "java", "javac", "keytool", "gcc", "rg", "aapt2", "d8", "zipalign", "apksigner"):
        if not shutil.which(name):
            raise ValueError(f"Missing {name} on PATH (see BUILD.md)")
    os.environ["ANDROID_JAR"] = platform_jar()
    # Use only the verified bytes, with fixed classpath components.
    for name, expected in JARS.items():
        source = config_path(name)
        if not source.is_file():
            raise ValueError(f"{name} must name a regular file")
        target = Path(name.removesuffix("_JAR").lower() + ".jar")
        shutil.copyfile(source, target)
        verify(name, target.read_bytes(), expected)


def patch(splits, portable, firefox):
    for folder in ("orig", "dex", "sm", "out", "helper"):
        Path(folder).mkdir()
    for name, data in splits.items():
        Path("orig", name).write_bytes(data)

    run("java", "-Xmx2g", "-jar", "apkeditor.jar", "m", "-validate-modules",
        "-i", "orig", "-o", "merged.apk")
    with ZipFile("merged.apk") as merged:
        if sorted(n for n in merged.namelist() if n.endswith(".dex")) != list(DEX):
            raise ValueError("Unexpected merged DEX layout")
        for name in DEX:
            Path("dex", name).write_bytes(merged.read(name))

    print("Disassembling and patching launcher classes...", flush=True)
    run("javac", "-proc:none", "-cp", "jadx.jar", "-d", "helper", TOOLS / "Dex.java")
    dex = ("java", "-Xmx4g", "-cp", "helper:jadx.jar", "Dex")
    run(*dex, "unpack", *DEX)
    python = (sys.executable, "-IB")
    flags = [] if portable else ["--arm"]
    if firefox:
        flags.append("--firefox")
    changed = run(*python, TOOLS / "port.py", *flags, capture=True).split()
    if not changed or not set(changed).issubset(DEX) or len(set(changed)) != len(changed):
        raise ValueError("Expected a nonempty list of unique DEX names from port.py")
    run(*dex, "merge", *changed)
    run("bash", TOOLS / "motion/build.sh")
    run(*python, TOOLS / "repack.py", *flags)
    normalize(changed, portable)


def normalize(changed, portable):
    # The repacker may supply wall-clock timestamps. Rebuild the stored ZIP
    # in a stable order with the DOS epoch before alignment and signing.
    expected = {name: Path("out" if name in changed else "dex", name) for name in DEX}
    expected["classes6.dex"] = Path("out/motion/classes.dex")
    tables = {"assets/" + name: Path("out", name) for name in ("dynamic.arsc", "extra.arsc")}
    with ZipFile("orig/split_config.arm64_v8a.apk") as arm:
        libs = {} if portable else {
            n: arm.read(n) for n in arm.namelist() if n.startswith("lib/")
        }
    with ZipFile("out/draft.apk") as draft, ZipFile("unsigned.apk", "x") as result:
        names = draft.namelist()
        dex_names = {n for n in names if n.endswith(".dex")}
        if len(names) != len(set(names)) or dex_names != expected.keys():
            raise ValueError("Duplicate ZIP entries or unexpected DEX layout in draft APK")
        if {n for n in names if n.startswith("lib/")} != libs.keys():
            raise ValueError("Unexpected native libraries for the selected build")
        if not tables.keys() <= set(names):
            raise ValueError("Missing launcher color table")
        expected.update(tables)
        for name in sorted(names):
            data = draft.read(name)
            if name in libs and data != libs[name]:
                raise ValueError(f"Repacked {name} differs from the ARM64 split")
            if name in expected and data != expected[name].read_bytes():
                raise ValueError(f"Repacked {name} does not match the build")
            result.writestr(ZipInfo(name), data)


def sign(output, store, password):
    run("zipalign", "-P", "16", "4", "unsigned.apk", "aligned.apk")
    alias = os.environ.get("KEY_ALIAS")
    run("apksigner", "sign", "--ks", store, "--ks-type", "PKCS12",
        "--ks-pass", f"file:{password}",
        *(["--ks-key-alias", alias] if alias else []),
        "--v4-signing-enabled", "false", "--out", "signed.apk", "aligned.apk")
    run("zipalign", "-c", "-P", "16", "4", "signed.apk")
    run("apksigner", "verify", "--verbose", "signed.apk")
    signed = Path("signed.apk")
    digest = hashlib.sha256(signed.read_bytes()).hexdigest()
    signed.replace(output)
    print(f"{digest}  {output}")


def main():
    parser = argparse.ArgumentParser(prog="build.sh", description=__doc__)
    parser.add_argument("bundle", type=Path, help="Nothing Launcher 5.0.11 (50011514) .apkm")
    parser.add_argument("--check", action="store_true", help="only verify the APKM and its APKs")
    parser.add_argument("--portable", action="store_true", help="preview without ARM64 native libraries")
    parser.add_argument("--firefox", action="store_true", help="prefer the Firefox widget in the dock")
    args = parser.parse_args()
    splits = read_bundle(args.bundle)
    if args.check:
        return
    for path in (BUILD, BUILD / "out"):
        path.mkdir(mode=0o700, exist_ok=True)
        private(path, directory=True)
    name = "port" + ("-portable" if args.portable else "") + ("-firefox" if args.firefox else "")
    output = BUILD / "out" / (name + ".apk")
    if output.exists() or output.is_symlink():
        private(output)

    # Never reuse disassembly, patch caches or partial results from an earlier build.
    with tempfile.TemporaryDirectory(prefix="work-", dir=BUILD) as work:
        os.chdir(work)
        os.environ["TMPDIR"] = work
        os.environ["JAVA_TOOL_OPTIONS"] = "-XX:-UsePerfData -Djava.io.tmpdir=."
        prepare_tools()
        store, password = credentials()
        patch(splits, args.portable, args.firefox)
        sign(output, store, password)


if __name__ == "__main__":
    os.umask(0o077)
    try:
        main()
    except (BadZipFile, ValueError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(f"Build failed: {error}")
