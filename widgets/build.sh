#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Build only from these sources, the Android SDK and host tools.
set -euo pipefail
umask 077

usage() {
    echo "Usage: bash build.sh [--unsigned | --dev]"
    echo "Set ANDROID_HOME to the SDK root, or ANDROID_JAR and the Build Tools on PATH."
}
fail() { echo "$*" >&2; exit 1; }

(( $# <= 1 )) || { usage >&2; exit 2; }
mode=${1:---unsigned}
case "$mode" in
    --unsigned|--dev) ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
esac

src=$(cd -- "$(dirname -- "$0")/src" && pwd -P)
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
jar=${ANDROID_JAR:-}
tools=${ANDROID_BUILD_TOOLS:-}
if [[ -n "$sdk" ]]; then
    jar=${jar:-$sdk/platforms/android-35/android.jar}
    if [[ -z "$tools" && -d "$sdk/build-tools/35.0.1" ]]; then
        tools=$sdk/build-tools/35.0.1
    fi
fi
[[ -f "$jar" ]] || fail "Missing Android SDK platform. Set ANDROID_HOME or ANDROID_JAR."
jar=$(realpath -- "$jar")
if [[ -n "$tools" ]]; then
    [[ -d "$tools" ]] || fail "ANDROID_BUILD_TOOLS must be a Build Tools directory."
    export PATH="$(cd -- "$tools" && pwd -P):$PATH"
fi
cc=${CC:-gcc}
required=("$cc" python3 javac aapt2 d8 zipalign)
if [[ "$mode" == --dev ]]; then required+=(keytool apksigner); fi
for program in "${required[@]}"; do
    command -v "$program" >/dev/null || fail "Missing tool: $program"
done

# Never leave intermediates, including development credentials, in the checkout.
output=$(mktemp -d /tmp/dot-widgets.XXXXXXXXXX)
work="$output/work"
cleanup() {
    rm -rf -- "$work"
    rmdir -- "$output" 2>/dev/null || true
}
trap cleanup EXIT
trap 'exit 1' HUP INT TERM
mkdir -p "$work"
cd "$work"
export TMPDIR="$work" PYTHONDONTWRITEBYTECODE=1 PYTHONUTF8=1
export JAVA_TOOL_OPTIONS="${JAVA_TOOL_OPTIONS:-} -Djava.io.tmpdir=$work -Duser.home=$work -XX:-UsePerfData"
mkdir -p classes res/{drawable,layout,xml,font,values,values-night}
"$cc" -std=gnu23 -O2 -Wall -Wextra -Werror "$src/art.c" -lm -o art
./art
python3 "$src/dots.py"
python3 "$src/make.py"
python3 -IB "$src/../../tools/colors.py" --widgets ColorLayouts.java
aapt2 compile --dir res -o resources.zip
aapt2 link -I "$jar" --manifest AndroidManifest.xml --java . -o base.apk resources.zip
javac --release 11 -encoding UTF-8 -proc:none -cp "$jar" -d classes \
    local/port/dotwidgets/R.java Zones.java ColorLayouts.java "$src"/*.java
d8 --min-api 31 --lib "$jar" --output . classes/local/port/dotwidgets/*.class
python3 - <<'PY'
import zipfile
with zipfile.ZipFile("base.apk", "a") as apk:
    apk.write("classes.dex")
PY
zipalign 4 base.apk aligned.apk
zipalign -c 4 aligned.apk

if [[ "$mode" == --dev ]]; then
    python3 -c 'import secrets; print(secrets.token_hex(32))' > password
    keytool -genkeypair -alias dev -keyalg RSA -keysize 2048 -validity 365 \
        -storetype PKCS12 -keystore dev.p12 -storepass:file password \
        -dname "CN=Dot Widgets Local Development" -noprompt
    apksigner sign --ks dev.p12 --ks-pass file:password --v4-signing-enabled false \
        --out signed.apk aligned.apk
    apksigner verify signed.apk
    zipalign -c 4 signed.apk
    filename=Dot-Widgets-dev.apk
    mv signed.apk "$output/$filename"
else
    filename=Dot-Widgets-unsigned.apk
    mv aligned.apk "$output/$filename"
fi
printf '%s\n' "$output/$filename"
