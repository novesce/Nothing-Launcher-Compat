#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
cd "$(dirname "$0")/.."
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
gcc -std=gnu23 -Wall -Wextra -Werror -O2 tools/motion/springs.c -lm -o "$tmp/springs"
"$tmp/springs" >"$tmp/Springs.java"
javac --release 11 -proc:none -d "$tmp" "$tmp/Springs.java" tools/motion/LaunchFrame.java tests/TestMotion.java
java -cp "$tmp" local.port.motion.TestMotion
python3 - <<'PY'
from pathlib import Path
for family in ['tools', 'widgets', 'tests']:
    for path in Path(family).rglob('*.py'):
        compile(path.read_bytes(), str(path), 'exec')
PY
truncate -s 35766860 "$tmp/wrong.apkm"
if ./build.sh --check "$tmp/wrong.apkm" >"$tmp/log" 2>&1; then
    echo "Unexpectedly accepted an invalid bundle" >&2
    exit 1
fi
grep -q 'APKM: SHA-256 mismatch' "$tmp/log"
echo "Rejected invalid input before unpacking."
python3 -IB tests/dotlock_input.py
python3 -IB tests/widget_clocks.py
gcc -std=gnu23 -Wall -Wextra -Werror -O2 widgets/src/art.c -lm -o "$tmp/art"
python3 -IB tests/palettes.py "$(realpath "$tmp/art")"
