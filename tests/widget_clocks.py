# SPDX-License-Identifier: GPL-3.0-only
"""Check both date arrangements and every generated clock without an Android SDK."""
import os
from pathlib import Path
import sys
import tempfile
import xml.etree.ElementTree as ET

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "widgets/src"))
from clock_views import date_rows
import make

ANDROID = "{http://schemas.android.com/apk/res/android}"


def attr(node, key):
    return node.attrib[ANDROID + key]


def check_rows(rows):
    for row in rows:
        assert row.tag in ("TextClock", "TextView")
        assert attr(row, "layout_width") == "match_parent"
        assert attr(row, "layout_height") == "0dp" and int(attr(row, "layout_weight")) > 0
        assert attr(row, "autoSizeTextType") == "uniform" and attr(row, "maxLines") == "1"
        assert attr(row, "includeFontPadding") == "true"
        if row.tag == "TextClock":
            assert attr(row, "format12Hour") and attr(row, "format24Hour")


for month, expected in [(False, ["EEE", "d"]), (True, ["EEE", "dd", "MMM"])]:
    rows = date_rows(month=month)
    check_rows(rows)
    assert [attr(row, "format12Hour") for row in rows] == expected
    assert sum(int(attr(row, "layout_weight")) for row in rows) == 100
    assert int(attr(rows[1], "layout_weight")) > int(attr(rows[0], "layout_weight"))

with tempfile.TemporaryDirectory() as tmp:
    here = Path.cwd()
    try:
        os.chdir(tmp)
        layouts = Path("res/layout")
        layouts.mkdir(parents=True)
        make.clocks()
        dial = ET.parse(layouts / "dial.xml").getroot()
        assert dial.tag == "AnalogClock"
        for hand in ("hour", "minute", "second"):
            assert attr(dial, "hand_" + hand) == "@drawable/" + hand
        for path in layouts.glob("*.xml"):
            if path.stem in ("dial", "countdown"):
                continue
            root = ET.parse(path).getroot()
            assert root.tag == "LinearLayout" and attr(root, "orientation") == "vertical"
            check_rows(root)
            if path.stem == "world" or path.stem.startswith("zone_"):
                assert len(root) == 2 and root[1].tag == "TextView"
                assert attr(root[0], "timeZone") and attr(root[1], "text")
            if path.stem in ("wide", "pill", "world") or path.stem.startswith("zone_"):
                assert attr(root[0], "format12Hour").startswith("hh:mm")
                assert attr(root[0], "format24Hour") == "HH:mm"
    finally:
        os.chdir(here)
print("Clock, date and world clock layouts passed.")
