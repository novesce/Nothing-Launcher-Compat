#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
set -euo pipefail
serial=${1:?Pass an emulator serial}
app=${2:?Pass the package of a visible Home shortcut}
device() { adb -s "$serial" "$@"; }
[[ $serial == emulator-* && $(device shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $app =~ ^[a-zA-Z0-9_.]+$ ]]
component=$(device shell cmd package resolve-activity --brief "$app" | tail -1 | tr -d '\r')
[[ $component == "$app/"* ]]
testpkg=local.port.returnprobe
[[ -z $(device shell pm path "$testpkg") ]] || { echo "Probe already installed" >&2; exit 1; }
platform=$(realpath "${ANDROID_JAR:?Set ANDROID_JAR to android.jar}")
src=$(realpath "$(dirname "$0")/ReturnProbe.java")
tmp=$(mktemp -d)
installed=no
cleanup() {
    if [[ $installed == yes ]]; then device uninstall "$testpkg" >/dev/null || true; fi
    rm -rf -- "$tmp"
}
trap cleanup EXIT
cd "$tmp"
cat > AndroidManifest.xml <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$testpkg">
    <uses-sdk android:minSdkVersion="34" android:targetSdkVersion="35"/>
    <application>
        <activity android:name=".ReturnProbe" android:exported="true"/>
    </application>
</manifest>
EOF
mkdir obj
javac --release 11 -proc:none -cp "$platform" -d obj "$src"
d8 --lib "$platform" --min-api 34 --output obj obj/local/port/returnprobe/*.class
aapt2 link -o temp.apk -I "$platform" --manifest AndroidManifest.xml
jar uf temp.apk -C obj classes.dex
zipalign -f 4 temp.apk aligned.apk
keytool -genkeypair -storetype PKCS12 -keystore test.p12 -storepass testonly \
    -keyalg RSA -keysize 2048 -dname CN=TestOnly -alias test -validity 1
apksigner sign --ks test.p12 --ks-pass pass:testonly --out test.apk aligned.apk
device install --no-incremental test.apk
installed=yes
device shell am start -W -n "$testpkg/.ReturnProbe" --es app "'$component'"
pid=$(device shell pidof "$testpkg" | tr -d '\r')
sleep 2
result=$(device logcat -d --pid="$pid" -s HomeReturnProbe:I)
echo "$result"
[[ $result == *"bounds=RectF("* && $result != *"RectF(0.0, 0.0, 0.0, 0.0)"* && $result != *"layer=true"* ]]
views=$(device shell dumpsys activity com.nothing.launcher)
[[ $views == *"SearchLauncher"* && $views != *"views.FloatingSurfaceView{"* ]]
