# SPDX-License-Identifier: GPL-3.0-only
"""Build Dot Lock offline from a local Nothing Widgets APK or APKM."""

import argparse
import io
import os
from pathlib import Path
import shlex
import shutil
import subprocess
import sys
import tempfile
from zipfile import BadZipFile, ZipFile

from prepare import BUILD, ROOT, credentials, platform_jar, private, run, sign, verify

SRC = ROOT / "dotlock"
BASE_SIZE = 43_240_275
BASE_SHA256 = "1978f024845d39f9d0386a930129e719d30db0df8536e7aef3acbe1a1f6cfb98"
FONT = "res/font/ndot.otf"
WALK = "res/drawable/ic_human_walking_1.xml"


def read_widgets(path):
    """Verify the same bounded snapshot that will be passed to aapt2."""
    if not path.is_file():
        raise ValueError("Supply a local Nothing Widgets APK or APKM")
    if path.suffix.lower() == ".apkm":
        with ZipFile(path) as bundle:
            bases = [info for info in bundle.infolist() if info.filename == "base.apk"]
            if len(bases) != 1 or bases[0].file_size != BASE_SIZE:
                raise ValueError("Expected one Nothing Widgets 3.5.4 base.apk of the correct size")
            data = bundle.read(bases[0])
    elif path.suffix.lower() == ".apk":
        with path.open("rb") as apk:
            data = apk.read(BASE_SIZE + 1)
    else:
        raise ValueError("Expected an .apk or .apkm file")
    verify("Nothing Widgets 3.5.4 base.apk", data, BASE_SHA256)
    return data


def generate(data):
    shutil.copytree(SRC / "res", "res")
    Path("res/raw").mkdir()
    Path("build").mkdir()
    with ZipFile(io.BytesIO(data)) as source:
        Path("ndot.otf").write_bytes(source.read(FONT))
    Path("base.apk").write_bytes(data)
    tree = run("aapt2", "dump", "xmltree", "--file", WALK, "base.apk", capture=True)
    Path("walk.txt").write_text(tree, encoding="utf-8")

    cc = ["gcc", "-std=gnu23", "-O2", "-Wall", "-Wextra", "-Werror"]
    cairo = run("pkg-config", "--cflags", "--libs", "cairo-ft", capture=True)
    run(*cc, SRC / "clock.c", *shlex.split(cairo), "-o", "build/clock")
    run(*cc, SRC / "panel.c", "-o", "build/panel")
    for mode in ("12", "24"):
        with Path(f"res/raw/time{mode}.bin").open("wb") as out:
            subprocess.run(["build/clock", "ndot.otf", mode], stdin=subprocess.DEVNULL,
                           stdout=out, check=True)
    run("build/panel", "walk.txt")
    run(sys.executable, "-IB", ROOT / "tests/dotlock_payload.py")


def build(data):
    jar = platform_jar()
    for path in (BUILD, BUILD / "out"):
        path.mkdir(mode=0o700, exist_ok=True)
        private(path, directory=True)
    output = BUILD / "out/Dot-Lock.apk"
    if output.exists() or output.is_symlink():
        private(output)
    with tempfile.TemporaryDirectory(prefix="dotlock-", dir=BUILD) as tmp:
        os.chdir(tmp)
        generate(data)
        Path("classes").mkdir()
        run("aapt2", "compile", "--dir", "res", "-o", "res.zip")
        run("aapt2", "link", "-I", jar, "--manifest", SRC / "AndroidManifest.xml",
            "--java", ".", "-o", "unsigned.apk", "res.zip")
        run("javac", "--release", "11", "-encoding", "UTF-8", "-proc:none", "-cp", jar,
            "-d", "classes", "local/port/dotlock/R.java", *sorted(SRC.glob("*.java")))
        run("d8", "--min-api", "34", "--lib", jar, "--output", ".",
            *sorted(Path("classes").rglob("*.class")))
        with ZipFile("unsigned.apk", "a") as apk:
            apk.write("classes.dex")
        sign(output, *credentials())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="Nothing Widgets 3.5.4 base APK or APKM")
    parser.add_argument("--check", action="store_true", help="Only verify the input")
    args = parser.parse_args()
    os.environ["PATH"] = os.pathsep.join(p for p in os.get_exec_path() if os.path.isabs(p))
    try:
        data = read_widgets(args.apk)
        print("Verified Nothing Widgets 3.5.4 base APK.", flush=True)
        if not args.check:
            build(data)
    except (ValueError, OSError, BadZipFile, RuntimeError, subprocess.CalledProcessError) as exc:
        sys.exit(f"Dot Lock: {exc}")


if __name__ == "__main__":
    os.umask(0o077)
    main()
