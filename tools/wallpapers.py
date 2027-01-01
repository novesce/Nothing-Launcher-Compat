# SPDX-License-Identifier: GPL-3.0-only
"""Build the offline picker using a local Nothing Wallpaper 1.9.9 APK."""
import argparse
import io
import os
import re
from pathlib import Path
import shutil
import sys
import tempfile
from zipfile import ZipFile

from stock import catalog
from prepare import BUILD, ROOT, credentials, platform_jar, private, run, sign, verify

DIGEST = "dd1af91af5dfdb465f883612ff97bf4a6b8ac8a307e2686faab2cbc0b277f928"
FILES = {"res/Zy.png": "embrin.png", "res/_q.jpg": "emyl_dark.jpg",
         "res/b1.jpg": "emyl_light.jpg", "res/gz.png": "azuron.png"}
SRC = ROOT / "wallpapers"


def colors(apk):
    """Read the vendor palette in picker order from the verified input."""
    resources = run("aapt2", "dump", "resources", apk, capture=True)
    table = re.search(r"resource \w+ xml/wallpapers\s+\(\) \(file\) (\S+)", resources)
    if not table:
        raise ValueError("Wallpaper catalog not found")
    tree = run("aapt2", "dump", "xmltree", "--file", table[1], apk, capture=True)
    result = []
    for ref, name in re.findall(r'color=@(\w+)\s+A: id="(\w+)_color_wallpaper"', tree):
        color = re.search(r"resource " + ref + r" \S+\s+\(\) #ff([0-9a-fA-F]{6})", resources)
        if not color:
            raise ValueError(f"Missing color: {name}")
        result.append(name.replace("_", " ").title() + "\t" + color[1])
    if len(result) != 20:
        raise ValueError("Unexpected color catalog")
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--stock-dir", type=Path, help="Use a local stock catalog, offline")
    group.add_argument("--fetch-stock", type=Path, help="Download verified stock images into DIR")
    args = parser.parse_args()
    if not args.apk.is_file():
        parser.error("Supply a local wallpaper APK")
    with args.apk.open("rb") as apk:
        data = apk.read(44_336_889 + 1)
    verify("Nothing Wallpaper 1.9.9", data, DIGEST)
    palette = colors(args.apk.resolve())
    folder = args.stock_dir or args.fetch_stock
    stock = catalog(folder.resolve(), bool(args.fetch_stock)) if folder else []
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
        run("bash", ROOT / "tools/wallpaper_native.sh")
        shutil.copytree(SRC / "res", "res")
        Path("assets").mkdir()
        Path("assets/colors.tsv").write_text("\n".join(palette) + "\n")
        with Path("assets/stock.tsv").open("w") as index:
            for i, (path, label) in enumerate(stock):
                name = f"wall{i}{path.suffix}"
                title = path.stem
                if "_" in title:
                    title = title.split("_")[-1].title() if title.startswith("supercontra") else title[:2]
                print(name, label, title, sep="\t", file=index)
        Path("res/raw").mkdir()
        Path("res/font").mkdir()
        Path("classes").mkdir()
        with ZipFile(io.BytesIO(data)) as source:
            for member, dest in FILES.items():
                Path("res/raw", dest).write_bytes(source.read(member))
        run(sys.executable, ROOT / "widgets/src/dots.py")
        run("aapt2", "compile", "--dir", "res", "-o", "res.zip")
        run("aapt2", "link", "-I", jar, "--manifest", SRC / "AndroidManifest.xml",
            "-A", "assets", "--java", ".", "-o", "unsigned.apk", "res.zip")
        run("javac", "--release", "11", "-encoding", "UTF-8", "-proc:none", "-cp", jar,
            "-d", "classes", "local/port/dotwalls/R.java", *sorted(SRC.glob("*.java")))
        run("d8", "--min-api", "31", "--lib", jar, "--output", ".",
            *sorted(Path("classes").rglob("*.class")))
        with ZipFile("unsigned.apk", "a") as apk:
            apk.write("classes.dex")
            for lib in sorted(Path("lib").glob("*/libstudio.so")):
                apk.write(lib)
            for i, (path, _) in enumerate(stock):
                apk.write(path, f"assets/wall{i}{path.suffix}")
        sign(output, store, password)


if __name__ == "__main__":
    os.umask(0o077)
    main()
