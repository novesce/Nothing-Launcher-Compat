# SPDX-License-Identifier: GPL-3.0-only
"""Build the optional static picker using a local Nothing Wallpaper 1.9.9 APK."""
import argparse
import io
import os
from pathlib import Path
import shutil
import sys
import tempfile
from zipfile import ZipFile

from prepare import BUILD, ROOT, credentials, platform_jar, private, run, sign, verify

DIGEST = "dd1af91af5dfdb465f883612ff97bf4a6b8ac8a307e2686faab2cbc0b277f928"
FILES = {"res/Zy.png": "embrin.png", "res/_q.jpg": "emyl_dark.jpg",
         "res/b1.jpg": "emyl_light.jpg", "res/gz.png": "azuron.png"}
SRC = ROOT / "wallpapers"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    args = parser.parse_args()
    if not args.apk.is_file():
        parser.error("Supply a local wallpaper APK")
    with args.apk.open("rb") as apk:
        data = apk.read(44_336_889 + 1)
    verify("Nothing Wallpaper 1.9.9", data, DIGEST)
    jar = platform_jar()
    for path in (BUILD, BUILD / "out"):
        path.mkdir(mode=0o700, exist_ok=True)
        private(path, directory=True)
    output = BUILD / "out/Dot-Wallpapers.apk"
    if output.exists() or output.is_symlink():
        private(output)
    store, password = credentials()
    with tempfile.TemporaryDirectory(dir=BUILD) as tmp:
        os.chdir(tmp)
        shutil.copytree(SRC / "res", "res")
        Path("res/raw").mkdir()
        Path("res/font").mkdir()
        Path("classes").mkdir()
        with ZipFile(io.BytesIO(data)) as source:
            for member, dest in FILES.items():
                Path("res/raw", dest).write_bytes(source.read(member))
        run(sys.executable, ROOT / "widgets/src/dots.py")
        run("aapt2", "compile", "--dir", "res", "-o", "res.zip")
        run("aapt2", "link", "-I", jar, "--manifest", SRC / "AndroidManifest.xml",
            "--java", ".", "-o", "unsigned.apk", "res.zip")
        run("javac", "--release", "11", "-encoding", "UTF-8", "-proc:none", "-cp", jar,
            "-d", "classes", "local/port/dotwalls/R.java", SRC / "Picker.java")
        run("d8", "--min-api", "31", "--lib", jar, "--output", ".",
            *sorted(Path("classes").rglob("*.class")))
        with ZipFile("unsigned.apk", "a") as apk:
            apk.write("classes.dex")
        sign(output, store, password)


if __name__ == "__main__":
    os.umask(0o077)
    main()
