#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Regression for cached workspace binds while the public widget host is paused.

Use an unlocked disposable emulator with the Noto Serif/Source font overlay,
multiple populated Home pages and at least one Dot Widget. No storage edits.
"""
import re
import subprocess
import sys
import time

HOME = "com.nothing.launcher"
COMPONENT = HOME + "/com.android.searchlauncher.SearchLauncher"
FONT = "com.android.theme.font.notoserifsource"


def layout(dump):
    # A complete model can coexist with an empty view hierarchy. Compare both.
    active = [part for part in dump.split("  ACTIVITY ")
              if part.startswith(COMPONENT + " ") and "mResumed=true" in part]
    if len(active) != 1 or "mWorkspaceLoading=false" not in active[0]:
        raise ValueError("Home has not finished binding")
    activity = active[0]
    model = activity.partition("---- items id map")[2].partition("---- extra items")[0]
    items = sorted(re.findall(
        r"ItemInfo\(id=(\d+) type=(\w+) container=\((-?\d+), .*?"
        r"targetComponent=(\S+) .*? screen=(-?\d+) cell\((-?\d+),(-?\d+)\) span\((\d+),(\d+)\)",
        model, re.S))
    page = pages = panels = 0
    views = []
    for line in activity.splitlines():
        if "com.android.launcher3.CellLayout{" in line:
            pages += 1
            page = pages
        elif "com.android.launcher3.Hotseat{" in line:
            page = 0
        elif "app:id/panel}" in line:
            size = re.search(r"\{\w+ V\S+ \S+ (\d+),(\d+)-(\d+),(\d+) ", line)
            if not size or int(size[3]) <= int(size[1]) or int(size[4]) <= int(size[2]):
                raise ValueError("Dot Widget content is not visible")
            panels += 1
        else:
            match = re.search(r"\.(DoubleShadowBubbleTextView|ListenableHostView|FolderIcon)"
                              r"\{\w+ (V\S+) \S+ (\d+),(\d+)-(\d+),(\d+) #([0-9a-f]+)\}", line)
            if match:
                x, y, right, bottom = map(int, match.group(3, 4, 5, 6))
                if x >= right or y >= bottom:
                    raise ValueError("Unmeasured Home view")
                views.append((int(match[7], 16), page, match[1], x, y, right, bottom))
    if pages < 2 or not panels or not views or not items:
        raise ValueError("Expected populated pages and Dot Widgets")
    # Folder children only materialize when their folder opens.
    expected = sorted(int(row[0]) for row in items if int(row[2]) in (-100, -101))
    if expected != sorted(view[0] for view in views):
        raise ValueError("Visible items differ from the workspace and dock model")
    return (pages, panels, sorted(views), items), activity.split()[1]


def run(serial):
    def shell(*cmd):
        return subprocess.check_output(["adb", "-s", serial, "shell", *cmd], text=True).strip()

    if not serial.startswith("emulator-") or shell("getprop", "ro.kernel.qemu") != "1":
        sys.exit("Disposable emulator only")
    if COMPONENT not in shell("cmd package resolve-activity --brief -a android.intent.action.MAIN "
                              "-c android.intent.category.HOME"):
        sys.exit("Select the port as Home first")
    status = re.search(r"^\[([ x])\] " + re.escape(FONT) + "$", shell("cmd overlay list"), re.M)
    if not status:
        sys.exit("Use an emulator with the Noto Serif/Source font overlay")
    enabled = status[1] == "x"

    def change_font(on):
        shell("cmd", "overlay", "enable" if on else "disable", "--user", "0", FONT)

    def wake():
        shell("input keyevent WAKEUP; sleep .4; wm dismiss-keyguard; input keyevent HOME")

    def read_home():
        return layout(shell("dumpsys", "activity", HOME, "--all"))

    baseline, token = read_home()
    print(f"Checking {baseline[0]} pages, {baseline[1]} panels and {len(baseline[2])} views")
    try:
        for recreate in (False, True):
            for on in (not enabled, enabled):
                shell("am start -W -a android.settings.DISPLAY_SETTINGS; sleep .8")
                old = shell("cmd overlay lookup android android:string/config_bodyFontFamily")
                shell("input keyevent SLEEP; sleep .8")
                change_font(on)
                time.sleep(1)
                new = shell("cmd overlay lookup android android:string/config_bodyFontFamily")
                if old == new:
                    sys.exit("System font did not change")
                if recreate:
                    # Rebuild the Home activity with a warm model and a stopped host.
                    # NEW_TASK | CLEAR_TASK affects the activity stack only.
                    shell("am start -W -f 0x10008000 -a android.intent.action.MAIN "
                          "-c android.intent.category.HOME -n " + COMPONENT)
                    time.sleep(1.2)
                wake()
                time.sleep(1)
                error = "Home does not match the original layout"
                for _ in range(20):
                    try:
                        current, new_token = read_home()
                        if current == baseline:
                            if recreate and token == new_token:
                                sys.exit("Home activity was not recreated")
                            token = new_token
                            break
                    except ValueError as exc:
                        error = str(exc)
                    time.sleep(.3)
                else:
                    sys.exit(f"FAIL {old} -> {new}, recreate={recreate}: {error}")
                print(f"PASS {old} -> {new}, recreate={recreate}")
    finally:
        try:
            change_font(enabled)
        finally:
            wake()


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("Pass a disposable emulator serial")
    run(sys.argv[1])
