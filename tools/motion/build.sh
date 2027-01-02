#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
src=$(cd "$(dirname "$0")" && pwd)
: "${ANDROID_JAR:?Set ANDROID_JAR to a platform android.jar}"
out=out/motion
mkdir -p "$out/classes"
python3 -IB "$src/../colors.py"
gcc -std=gnu23 -O2 -Wall -Wextra -Werror "$src/springs.c" -lm -o "$out/springs"
"$out/springs" > "$out/Springs.java"
javac --release 11 -proc:none -cp "$ANDROID_JAR" -d "$out/classes" "$out/Springs.java" "$src"/*.java
d8 --min-api 34 --lib "$ANDROID_JAR" --output "$out" "$out"/classes/local/port/motion/*.class
