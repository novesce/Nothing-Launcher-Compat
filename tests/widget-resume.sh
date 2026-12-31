#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Run on a disposable, unlocked emulator with the port as Home and Dot Widgets
# already placed. Exercise pending provider changes, including onProviderChanged.
set -euo pipefail
serial=${1:?Pass an emulator serial}
apk=${2:?Pass a signed Dot Widgets APK to update in place}
device() { adb -s "$serial" "$@"; }
[[ $serial == emulator-* && $(device shell getprop ro.kernel.qemu | tr -d '\r') == 1 ]]
[[ $(aapt2 dump badging "$apk" | sed -n '1p') == "package: name='local.port.dotwidgets' "* ]]
home=com.nothing.launcher
[[ $(device shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME) == *"$home/"* ]]
process() { device shell pidof -s "$home" | tr -d '\r'; }
bindings() {
    device shell dumpsys appwidget | awk '
      /\] id=[0-9]+/ { id=$2 }
      /host=HostId/ { ours=($0 ~ /pkg:com.nothing.launcher}/) }
      ours && /provider=ProviderId.*local.port.dotwidgets\// {print id,$0}
    ' | sort
}
panels() {
    device shell dumpsys activity "$home" --all | python3 -c '
import re,sys
# Launcher settings can keep widget previews in separate stopped activities.
active = [part for part in sys.stdin.read().split("  ACTIVITY ")
          if part.startswith("com.nothing.launcher/com.android.searchlauncher.SearchLauncher ")
          and "mResumed=true" in part]
if len(active) != 1 or "mWorkspaceLoading=false" not in active[0]:
    sys.exit(1)
panels=[line for line in active[0].splitlines() if "app:id/panel}" in line]
for line in panels:
    match=re.search(r"\{\w+ V\S+ \S+ (\d+),(\d+)-(\d+),(\d+) ",line)
    if not match:
        sys.exit(1)
    x,y,r,b=map(int,match.groups())
    if r<=x or b<=y:
        sys.exit(1)
print(len(panels))
'
}
wake() {
    device shell input keyevent WAKEUP
    device shell wm dismiss-keyguard
}
pid=$(process)
before=$(bindings)
[[ -n $before && -n $pid ]] || { echo "Place Dot Widgets on Home first" >&2; exit 1; }
expected=$(wc -l <<<"$before")
[[ $(panels) == "$expected" ]] || { echo "Start on Home with all widgets drawn" >&2; exit 1; }
trap wake EXIT
device shell input keyevent SLEEP
paused() {
    device shell dumpsys appwidget | awk '
        /host=HostId/ { ours=($0 ~ /pkg:com.nothing.launcher}/) }
        ours && /provider=ProviderId.*local.port.dotwidgets\// { pending=1 }
        pending && /host.callbacks=/ { if (/host.callbacks=null/) count++; pending=0 }
        END { print count+0 }'
}
for _ in {1..15}; do
    [[ $(paused) == "$expected" ]] && break
    sleep .25
done
[[ $(paused) == "$expected" ]] || { echo "Host did not stop listening" >&2; exit 1; }
device install --no-incremental -r "$apk"
sleep 1
wake
trap - EXIT
sleep 2
[[ $(process) == "$pid" ]] || { echo "Launcher restarted during widget update" >&2; exit 1; }
[[ $(bindings) == "$before" ]] || { echo "Widget IDs or providers changed" >&2; exit 1; }
[[ $(panels) == "$expected" ]] || { echo "Missing or unmeasured widgets on Home" >&2; exit 1; }
echo "All $expected Dot Widgets still have visible, measured content in the same Home process."
