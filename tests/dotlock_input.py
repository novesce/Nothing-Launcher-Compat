# SPDX-License-Identifier: GPL-3.0-only
"""Exercise both input paths with synthetic bytes. No SDK or private files needed."""
import hashlib
from pathlib import Path
import sys
import tempfile
import warnings
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import dotlock


def reject(path):
    try:
        dotlock.read_widgets(path)
    except ValueError:
        return
    raise AssertionError(f"Accepted incorrect input {path}")


with tempfile.TemporaryDirectory() as tmp:
    folder = Path(tmp)
    data = b"fixture"
    apk = folder / "base.apk"
    bundle = folder / "split.apkm"
    apk.write_bytes(data)
    reject(apk)  # The real digest must reject the fixture.
    dotlock.BASE_SIZE = len(data)
    dotlock.BASE_SHA256 = hashlib.sha256(data).hexdigest()
    assert dotlock.read_widgets(apk) == data
    apk.write_bytes(data + b"!")
    reject(apk)

    with ZipFile(bundle, "w") as z:
        z.writestr("split_config.en.apk", b"ignored")
        z.writestr("../base.apk", data)
    reject(bundle)
    with ZipFile(bundle, "a") as z:
        z.writestr("base.apk", data)
    assert dotlock.read_widgets(bundle) == data
    with warnings.catch_warnings(), ZipFile(bundle, "a") as z:
        warnings.filterwarnings("ignore", message="Duplicate name")
        z.writestr("base.apk", data)
    reject(bundle)
    for bad in (data[::-1], data[:-1]):
        with ZipFile(bundle, "w") as z:
            z.writestr("base.apk", bad)
        reject(bundle)
    print("Dot Lock verified APK and APKM selection and rejection of invalid inputs.")
