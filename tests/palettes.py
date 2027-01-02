# SPDX-License-Identifier: GPL-3.0-only
"""Check the widget variants and palette without a vendor APK or Android SDK."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(ROOT / "tools"), str(ROOT / "widgets/src")]
import colors
import make


def palette(folder):
    return {item.attrib["name"]: item.text
            for item in ET.parse(Path("res", folder, "colors.xml")).getroot()}


def check():
    for kind in ("drawable", "layout", "xml", "values", "values-night"):
        Path("res", kind).mkdir(parents=True)
    subprocess.run([sys.argv[1]], check=True)
    make.palette()
    make.clocks()
    make.interactive()
    make.weather()
    make.manifest()
    colors.widgets("ColorLayouts.java")

    light, night = palette("values"), palette("values-night")
    assert len(colors.ROLES) == 22 and len(colors.LAUNCHER) == 11 and len(colors.WIDGETS) == 7
    for name, pair in colors.ROLES.items():
        assert (light[name], night[name]) == pair
        assert all(re.fullmatch("#[0-9A-F]{8}", value) for value in pair)
    assert light["container_primary"] == "#FFF9F9F9"
    assert night["container_primary"] == "#FF181818"
    assert light["widget_bg_color_edm"] == light["paper"]
    assert night["widget_bg_color_edm"] == "@android:color/system_neutral1_1000"
    assert light["widget_count_down_setting_shape_color_edm"] == colors.neutral(100)
    assert all(night[key] == colors.neutral(tone) for key, tone in colors.WIDGETS.items())

    # The layout ID changes to force RemoteViews reinflation. No other
    # changes to text, IDs, geometry, accessibility or click targets.
    selector = Path("ColorLayouts.java").read_text()
    for path in Path("res/layout").glob("*.xml"):
        if path.stem.startswith("xd_"):
            continue
        alt = path.with_name("xd_" + path.name).read_text()
        assert "@drawable/xd_" in alt
        assert alt.replace("@drawable/xd_", "@drawable/") == path.read_text()
        assert f"case R.layout.{path.stem}: return R.layout.xd_{path.stem};" in selector
        for drawable in re.findall(r"@drawable/(xd_\w+)", alt):
            data = Path("res/drawable", drawable + ".xml").read_text()
            assert "@color/widget_bg_color_edm" in data

    for name, *_ in make.CARDS:
        attrs = ET.parse(Path("res/xml", name + ".xml")).getroot().attrib
        assert "configuration_optional" in attrs[f"{{{make.ANDROID}}}widgetFeatures"]
        assert attrs[f"{{{make.ANDROID}}}configure"] == make.PACKAGE + ".ColorSettings"


with tempfile.TemporaryDirectory() as tmp:
    here = Path.cwd()
    try:
        os.chdir(tmp)
        check()
    finally:
        os.chdir(here)
print("Dynamic Color, Extra Dark and widget layout parity passed.")
