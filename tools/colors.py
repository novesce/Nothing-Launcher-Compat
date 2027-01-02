# SPDX-License-Identifier: GPL-3.0-only
"""Build app-local color resources for the launcher and stock RemoteViews."""
from pathlib import Path
import os
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET
from zipfile import ZipFile

# Nothing Dynamic Color 1.0 defaults, Android ARGB (light, dark).
# These are values, not screen samples. Preserve alpha for translucent surfaces.
ROLES = {
    "container_primary": ("#FFF9F9F9", "#FF181818"),
    "container_secondary": ("#FFFFFFFF", "#FF000000"),
    "container_tertiary": ("#52FFFFFF", "#3D000000"),
    "container_accent": ("#FF303030", "#FF474747"),
    "container_accent_alert": ("#FFCB2117", "#FFC31D15"),
    "content_on_solid_primary": ("#E6131313", "#FFFFFFFF"),
    "content_on_solid_secondary": ("#80131313", "#99FFFFFF"),
    "content_on_solid_tertiary": ("#4C131313", "#4CFFFFFF"),
    "content_on_translucent_primary": ("#CC070707", "#F5F3F3F3"),
    "content_on_translucent_secondary": ("#66070707", "#99F3F3F3"),
    "content_on_translucent_tertiary": ("#33070707", "#4CF3F3F3"),
    "content_on_accent_primary": ("#F5FFFFFF", "#F5FFFFFF"),
    "content_on_accent_secondary": ("#99FFFFFF", "#99FFFFFF"),
    "content_on_accent_tertiary": ("#4CFFFFFF", "#4CFFFFFF"),
    "content_accent": ("#FF5E5E5E", "#FFC6C6C6"),
    "content_accent_alert": ("#FFC53241", "#FFD12929"),
    "content_accent_1": ("#FFD71921", "#FFD71921"),
    "content_accent_2": ("#FF484848", "#FF484848"),
    "content_accent_3": ("#FF4C94EB", "#FF4C94EB"),
    "content_accent_4": ("#FFFFC700", "#FFFFC700"),
    "container_accent_caution": ("#FFFFC700", "#FFFFC700"),
    "container_frosted_backdrop": ("#66FFFFFF", "#66000000"),
}

# Night-only system_neutral1 tones from the Android 17 Extra Dark overlays.
LAUNCHER = {
    "cl_universal_search_bar_fill_color": 800,
    "config_normal_color": 900,
    "default_color_background_dark": 1000,
    "icon_pack_selector_bg_color": 900,
    "nt_all_apps_scrim_color_nt_mono": 1000,
    "nt_preference_item_bg_color": 900,
    "nt_settings_page_bg_color": 1000,
    "nt_universal_search_bar_fill_color": 800,
    "private_app_card_bg_color": 800,
    "private_app_circle_btn_color": 700,
    "search_result_item_high_light_color": 1000,
}
WIDGETS = {
    "intelligence_panel_background_color": 900,
    "intelligence_round_button_background_color": 800,
    "intelligence_window_background_color": 1000,
    "widget_bg_color_edm": 1000,
    "widget_count_down_setting_dialog_bg_color_edm": 900,
    "widget_count_down_setting_dialog_permission_bg_color_edm": 900,
    "widget_count_down_setting_shape_color_edm": 900,
}

PACKAGE = "com.nothing.launcher"


def write_colors(path, colors):
    path.parent.mkdir(exist_ok=True, parents=True)
    root = ET.Element("resources")
    for name, value in colors.items():
        ET.SubElement(root, "color", name=name).text = value
    ET.ElementTree(root).write(path)


def neutral(tone):
    return "@android:color/system_neutral1_" + str(tone)


def launcher():
    # Match the verified merged APK by name. A loader with different IDs
    # could recolor unrelated resources, so check both input and output.
    def ids(apk):
        table = subprocess.check_output(["aapt2", "dump", "resources", apk], text=True)
        return dict(re.findall(r"^    resource (0x\w+) color/(\w+)", table, re.M))

    base = {name: key for key, name in ids("merged.apk").items()}
    for mode in ("dynamic", "extra"):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            if mode == "dynamic":
                for column, folder in enumerate(("values", "values-night")):
                    colors = {"lucent_fallback_" + key: pair[column] for key, pair in ROLES.items()}
                    write_colors(root / "res" / folder / "roles.xml", colors)
            else:
                colors = {name: neutral(tone) for name, tone in LAUNCHER.items()}
                write_colors(root / "res/values-night/roles.xml", colors)
            expected = {base[name]: name for name in colors}
            (root / "ids").write_text("".join(
                f"{PACKAGE}:color/{name} = {key}\n" for key, name in expected.items()))
            (root / "AndroidManifest.xml").write_text(f'<manifest package="{PACKAGE}"/>')
            subprocess.run(["aapt2", "compile", "--dir", root / "res", "-o", root / "colors.zip"],
                           check=True)
            apk = root / "colors.apk"
            subprocess.run(["aapt2", "link", "--stable-ids", root / "ids",
                            "--manifest", root / "AndroidManifest.xml", "-I", os.environ["ANDROID_JAR"],
                            "--min-sdk-version", "35", "-o", apk, root / "colors.zip"], check=True)
            if ids(apk) != expected:
                raise ValueError(f"Unstable {mode} color IDs")
            with ZipFile(apk) as z:
                Path("out", mode + ".arsc").write_bytes(z.read("resources.arsc"))


def widgets(output):
    # RemoteViews inflate in the host's process. Ship normal qualified
    # resources there, never require the launcher or a process-local loader.
    res = Path("res")
    for column, folder in enumerate(("values", "values-night")):
        colors = {k: pair[column] for k, pair in ROLES.items()}
        colors.update(paper="@color/container_primary", ink="@color/content_on_solid_primary",
                      shade="@color/content_on_solid_tertiary", muted="@color/content_on_solid_secondary",
                      accent="@color/content_accent_1")
        for name, tone in WIDGETS.items():
            light = neutral(100) if name == "widget_count_down_setting_shape_color_edm" else "@color/container_primary"
            colors[name] = neutral(tone) if column else light
        write_colors(res / folder / "colors.xml", colors)

    # Keep all shape geometry, click targets and widget IDs. Only replace
    # the paint for the extra variant. The host handles future day/night flips.
    surfaces = ("orb", "paper", "pill", "disc", "widget_card", "clock_strip",
                "world_card", "counter_shape", "compass_preview_image", "compass_small_preview")
    for name in surfaces:
        path = res / "drawable" / (name + ".xml")
        if not path.exists():
            continue
        tone = ("widget_count_down_setting_shape_color_edm" if name == "counter_shape"
                else "widget_bg_color_edm")
        data = path.read_text()
        extra = re.sub(r"@color/(?:card_paper|paper|counter_base)\b", "@color/" + tone, data)
        if extra == data:
            raise ValueError("Missing surface color in " + name)
        path.with_name("xd_" + path.name).write_text(extra)

    cases = []
    pattern = r"@drawable/(" + "|".join(surfaces) + r")\b"
    for path in sorted((res / "layout").glob("*.xml")):
        if path.stem.startswith("xd_"):
            continue
        data = path.read_text()
        extra = re.sub(pattern, r"@drawable/xd_\1", data)
        if extra == data:
            raise ValueError("Missing widget background in " + path.name)
        path.with_name("xd_" + path.name).write_text(extra)
        cases.append(f"case R.layout.{path.stem}: return R.layout.xd_{path.stem};")
    Path(output).write_text("""package local.port.dotwidgets;
final class ColorLayouts {
    static int extra(int layout) {
        switch (layout) {
            %s
            default: return layout;
        }
    }
}
""" % "\n            ".join(cases))


if __name__ == "__main__":
    if sys.argv[1:] == []:
        launcher()
    elif len(sys.argv) == 3 and sys.argv[1] == "--widgets":
        widgets(sys.argv[2])
    else:
        raise SystemExit("Expected no arguments or --widgets JAVA_OUTPUT")
