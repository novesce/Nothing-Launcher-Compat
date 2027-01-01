#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Inspect a local build, including the optional offline stock catalog."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
import io
import re
import sys

from PIL import Image

root = Path(__file__).resolve().parent.parent
stock = (root / "wallpapers/stock.tsv").read_text().splitlines()
assert len(stock) == len(set(line.split("\t")[0] for line in stock))
with ZipFile(sys.argv[1]) as apk:
    colors = apk.read("assets/colors.tsv").decode().splitlines()
    assert len(colors) == 20 and all(re.fullmatch(r"[^\t]+\t[0-9a-fA-F]{6}", row) for row in colors)
    entries = apk.read("assets/stock.tsv").decode().splitlines()
    assert not entries or len(entries) == len(stock)
    files = [name for name in apk.namelist() if name.startswith("res/raw/")]
    assert len(files) == 4
    for packed, spec in zip(entries, stock):
        name, label, title = packed.split("\t")
        expected, _, group = spec.split("\t")
        assert label == group and title
        files.append("assets/" + name)
        assert sha256(apk.read(files[-1])).hexdigest() == expected
    assert len(files) == len(set(files))
    for name in files:
        with Image.open(io.BytesIO(apk.read(name))) as image:
            assert image.width >= 900 and image.height >= 1900
            image.verify()
    for target in ("arm64-v8a", "armeabi-v7a", "x86_64", "x86"):
        assert apk.read(f"lib/{target}/libstudio.so").startswith(b"\x7fELF")
    print(f"Verified {len(files)} images, {len(colors)} colors and four native libraries.")
