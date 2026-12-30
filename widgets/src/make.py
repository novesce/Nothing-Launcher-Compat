# SPDX-License-Identifier: GPL-3.0-only
"""Generate the RemoteViews layouts, widget descriptors and manifest."""

import json
from pathlib import Path
import xml.etree.ElementTree as ET

ANDROID = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID)
PACKAGE = "local.port.dotwidgets"
MATCH, WRAP = "match_parent", "wrap_content"
INK = "@color/ink"
ACCENT = "@color/accent"


def element(tag, *children, **attrs):
    node = ET.Element(tag, {f"{{{ANDROID}}}{k}": str(v) for k, v in attrs.items()})
    node.extend(children)
    return node


def view(tag, *children, w=MATCH, h=MATCH, **attrs):
    return element(tag, *children, layout_width=w, layout_height=h, **attrs)


def write(path, root):
    ET.indent(root)
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)


def layout(name, *children, bg="paper", pad=0, frame=False, horizontal=False, **attrs):
    if not frame:
        attrs.setdefault("gravity", "center")
        attrs["orientation"] = "horizontal" if horizontal else "vertical"
    if pad:
        attrs["padding"] = f"{pad}dp"
    root = view("FrameLayout" if frame else "LinearLayout", *children,
                id="@+id/panel", background="@drawable/" + bg, **attrs)
    write(f"res/layout/{name}.xml", root)


def label(text, size, w=WRAP, h=WRAP, **attrs):
    return view("TextView", w=w, h=h, text=text, textSize=f"{size}sp", textColor=INK,
                includeFontPadding="false", maxLines=1, ellipsize="end", **attrs)


def image(name, description, **attrs):
    attrs.setdefault("scaleType", "fitCenter")
    return view("ImageView", src="@drawable/" + name, contentDescription=description, **attrs)


def shape(color, radius):
    return element("shape", element("solid", color=color), element("corners", radius=radius))


def palette():
    for folder, colors in [
        ("values", ["#F2F2F2", "#171719", "#DADADD", "#737379", "#C1212D"]),
        ("values-night", ["#1B1B1D", "#F6F6F6", "#38383C", "#A1A1A8", "#FF726B"]),
    ]:
        root = ET.Element("resources")
        for name, value in zip(("paper", "ink", "shade", "muted", "accent"), colors):
            ET.SubElement(root, "color", name=name).text = value
        write(f"res/{folder}/colors.xml", root)

    write("res/drawable/paper.xml", shape("@color/paper", "20dp"))
    write("res/drawable/pill.xml", shape("@color/paper", "999dp"))
    write("res/drawable/orb.xml", element("shape", element("solid", color="@color/paper"),
                                         shape="oval"))


def clock(fmt12, fmt24, size, color=INK, gravity="center", **attrs):
    return view("TextClock", h="0dp", layout_weight=1, gravity=gravity,
                includeFontPadding="false", maxLines=1, fontFamily="@font/dots",
                format12Hour=fmt12, format24Hour=fmt24, textColor=color,
                textSize=f"{size}dp", autoSizeTextType="uniform", autoSizeMinTextSize="10dp",
                autoSizeMaxTextSize=f"{size}dp", autoSizeStepGranularity="1dp", **attrs)


def clocks():
    write("res/layout/dial.xml", view("AnalogClock", id="@+id/panel", dial="@drawable/disc",
                                      hand_hour="@drawable/hour", hand_minute="@drawable/minute"))
    layout("digits", clock("hh", "HH", 65), clock("mm", "mm", 65), pad=9)
    layout("date", clock("EEE", "EEE", 27, ACCENT), clock("dd", "dd", 56),
           clock("MMM", "MMM", 27), pad=9)
    layout("wide", clock("h:mm a", "HH:mm", 40), pad=8)
    layout("pill", clock("hh:mm", "HH:mm", 32), pad=7, bg="pill")
    start = "start|center_vertical"
    layout("look", clock("EEE", "EEE", 42, ACCENT, start),
           clock("d MMM", "d MMM", 31, INK, start), pad=15)
    layout("today", clock("EEE, d MMM", "EEE, d MMM", 27), pad=6, bg="pill")
    layout("countdown", label("Countdown", 13, id="@+id/event"),
           label("…", 48, MATCH, "0dp", layout_weight=1, gravity="center", id="@+id/number",
                 autoSizeTextType="uniform", autoSizeMinTextSize="12dp", autoSizeMaxTextSize="64dp"),
           label("Tap to set date", 12, id="@+id/unit"), pad=14)

    # TextClock runs in the widget host and handles time changes and DST.
    # UTC is also the unconfigured preview. Keep indices stable across updates.
    zones = [
        "UTC", "Pacific/Honolulu", "America/Los_Angeles", "America/Chicago",
        "America/New_York", "America/Sao_Paulo", "Europe/London", "Europe/Paris",
        "Europe/Berlin", "Africa/Cairo", "Africa/Nairobi", "Asia/Dubai",
        "Asia/Kolkata", "Asia/Singapore", "Asia/Shanghai", "Asia/Hong_Kong",
        "Asia/Taipei", "Asia/Manila", "Asia/Seoul", "Asia/Tokyo",
        "Australia/Sydney", "Pacific/Auckland",
    ]
    names, layouts = [], []
    for i, zone in enumerate(zones):
        name = zone.split("/")[-1].replace("_", " ")
        resource = "world" if i == 0 else f"zone_{i}"
        layout(resource, clock("h:mm a", "HH:mm", 30, timeZone=zone),
               label(name, 12, textAllCaps="true"), pad=6)
        names.append(json.dumps(name))
        layouts.append("R.layout." + resource)
    Path("Zones.java").write_text(
        f"package {PACKAGE};\nfinal class Zones {{\n"
        f"    static final int[] LAYOUTS = {{{', '.join(layouts)}}};\n"
        f"    static final String[] NAMES = {{{', '.join(names)}}};\n}}\n", encoding="utf-8")


def interactive():
    for name in ("calm", "relax", "focus"):
        layout(name, label(name.title(), 12, layout_gravity="top|start"),
               image("breath_" + name, "Start " + name, paddingTop="19dp", paddingBottom="4dp"),
               pad=13, frame=True)
    layout("compass", image("compass_face", "Open live compass"), bg="orb")
    layout("pocket", image("compass_small", "Open live compass"), bg="orb")
    for name, bg in (("photo", "orb"), ("panorama", "paper")):
        layout(name, image("choose_photo", "Choose photo", id="@+id/photo",
                           background="@drawable/" + bg, clipToOutline="true", scaleType="centerCrop"),
               bg=bg, frame=True)

    bar = element("layer-list",
                  element("item", shape("@color/shade", "3dp"), id="@android:id/background"),
                  element("item", element("clip", shape(INK, "3dp"), clipOrientation="vertical",
                                          gravity="bottom"), id="@android:id/progress"))
    write("res/drawable/charge_fill.xml", bar)
    gauge = view("ProgressBar", id="@+id/level", w="16dp", h="27dp", minHeight="27dp", maxHeight="27dp",
                 max=100, progress=0, indeterminate="false", progressDrawable="@drawable/charge_fill",
                 progressTint=INK, progressBackgroundTint="@color/shade")
    gauge.set("style", "?android:attr/progressBarStyleHorizontal")
    layout("battery", gauge, label("—", 11, id="@+id/percent", layout_marginTop="3dp"), bg="orb")

    def controls(height):
        buttons = [
            image(icon, title, id="@+id/" + name, w="0dp", layout_weight=1,
                  scaleType="centerInside", padding="10dp")
            for name, icon, title in [
                ("previous", "previous", "Previous track"), ("toggle", "play", "Play or pause"),
                ("next", "next", "Next track"),
            ]
        ]
        return view("LinearLayout", *buttons, h=height, orientation="horizontal")

    layout("media", image("music", "Play or pause", id="@+id/music", h="0dp",
                          layout_weight=1, padding="8dp"), controls("47dp"), pad=3)
    layout("transport", controls(MATCH), pad=4, bg="pill")


def weather():
    sky = view("LinearLayout",
               label("Weather", 13, MATCH, id="@+id/sky"),
               label("Tap to set up", 10, MATCH, id="@+id/range", alpha=".85"),
               w="0dp", layout_weight=1, orientation="vertical", gravity="center_vertical")
    city = view("LinearLayout",
                label("Set city", 13, id="@+id/place"),
                label("Open-Meteo", 10, alpha=".85"),
                id="@+id/location", w="87dp", orientation="vertical", gravity="center_vertical|end")
    layout("weather", image("ic_partly_sunny", "Weather", id="@+id/condition", w="40dp", h="40dp"),
           label("—", 28, id="@+id/temp", fontFamily="sans-serif-light", layout_marginHorizontal="7dp"),
           sky, city, horizontal=True, gravity="center_vertical", paddingHorizontal="13dp")


# Layout, picker label and default cell size. Provider names match Widget.java.
CARDS = [
    ("dial", "Analog clock", 2, 2), ("digits", "Digital clock", 2, 2),
    ("date", "Date", 2, 2), ("wide", "Wide clock", 3, 1), ("battery", "Battery", 1, 1),
    ("calm", "Calm", 2, 2), ("focus", "Focus", 2, 2), ("relax", "Relax", 2, 2),
    ("world", "World clock", 2, 1), ("pill", "Compact clock", 2, 1),
    ("look", "Quick Look", 2, 2), ("today", "Today", 2, 1), ("compass", "Compass", 2, 2),
    ("pocket", "Pocket compass", 1, 1), ("photo", "Photo", 2, 2), ("panorama", "Panorama", 4, 2),
    ("weather", "Weather strip", 4, 1), ("countdown", "Countdown", 2, 2),
    ("media", "Media player", 2, 2), ("transport", "Playback", 4, 1), ("mini", "Mini dial", 1, 1),
]


def manifest():
    root = element("manifest", versionCode=5, versionName="2.3")
    root.set("package", PACKAGE)
    root.append(element("uses-sdk", minSdkVersion=31, targetSdkVersion=35))
    root.append(element("uses-permission", name="android.permission.INTERNET"))
    root.append(element("queries",
                        element("package", name="com.nothing.weather"),
                        element("intent", element("action", name="android.intent.action.SHOW_ALARMS")),
                        element("intent", element("action", name="android.intent.action.MAIN"),
                                element("category", name="android.intent.category.APP_CALENDAR"))))
    app = element("application", usesCleartextTraffic="false", allowBackup="false",
                  label="Dot Widgets", icon="@drawable/icon")
    root.append(app)
    for name, theme in [(".WeatherCity", "Dialog.Alert"), (".Detail", "NoActionBar")]:
        app.append(element("activity", name=name, exported="false", excludeFromRecents="true",
                           theme="@android:style/Theme.Material." + theme))

    for name, title, w, h in CARDS:
        content = "@layout/" + ("dial" if name == "mini" else name)
        interval = {"weather": 3600000, "battery": 1800000, "countdown": 21600000}.get(name, 0)
        resize = "horizontal|vertical" if name in ("dial", "digits", "date", "wide") else "none"
        write(f"res/xml/{name}.xml", element(
            "appwidget-provider", minWidth=f"{70*w-30}dp", minHeight=f"{70*h-30}dp",
            targetCellWidth=w, targetCellHeight=h, initialLayout=content, previewLayout=content,
            resizeMode=resize, minResizeWidth="60dp", minResizeHeight="56dp",
            widgetCategory="home_screen", updatePeriodMillis=interval))
        actions = {
            "battery": ["BATTERY_LOW", "BATTERY_OKAY", "ACTION_POWER_CONNECTED", "ACTION_POWER_DISCONNECTED"],
            "countdown": ["DATE_CHANGED", "TIME_SET", "TIMEZONE_CHANGED"],
        }.get(name, [])
        events = element("intent-filter", element("action", name="android.appwidget.action.APPWIDGET_UPDATE"))
        for action in actions:
            events.append(element("action", name="android.intent.action." + action))
        app.append(element("receiver", events, element("meta-data", name="android.appwidget.provider",
                                                      resource="@xml/" + name),
                           name=".Widget$" + name.title(), label=title, exported="false"))
    write("AndroidManifest.xml", root)


if __name__ == "__main__":
    palette()
    clocks()
    interactive()
    weather()
    manifest()
