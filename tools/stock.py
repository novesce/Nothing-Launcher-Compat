# SPDX-License-Identifier: GPL-3.0-only
"""Optional personal stock catalog. Repository stores metadata only."""
from concurrent.futures import ThreadPoolExecutor
from hashlib import sha256
from pathlib import Path
import subprocess
from urllib.parse import quote

BASE = "https://archive.org/download/nothing-archive/spike0en/walls/"
INDEX = Path(__file__).resolve().parent.parent / "wallpapers/stock.tsv"


def catalog(directory, fetch=False):
    entries = [line.split("\t") for line in INDEX.read_text().splitlines()]

    def check(entry):
        digest, name, label = entry
        path = directory / name
        if path.is_symlink() or directory.resolve() not in path.resolve().parents:
            raise ValueError(f"Invalid stock path: {name}")
        if not path.exists() and fetch:
            # Fetch only pinned images, with explicit permission at build time.
            data = subprocess.check_output([
                "curl", "--proto", "=https", "--fail", "--silent", "--show-error",
                "--location", "--max-filesize", "16777216", "--retry", "3",
                "--max-time", "120", BASE + quote(name)])
            if sha256(data).hexdigest() != digest:
                raise ValueError(f"Download did not match: {name}")
            path.parent.mkdir(exist_ok=True, parents=True)
            with path.open("xb") as output:
                output.write(data)
        if not path.is_file() or path.stat().st_size > 16777216:
            raise ValueError(f"Missing or oversized stock wallpaper: {name}")
        if sha256(path.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Stock wallpaper did not match: {name}")
        return path, label

    with ThreadPoolExecutor(max_workers=4) as pool:
        return list(pool.map(check, entries))
