# SPDX-License-Identifier: GPL-3.0-only
"""Generate clock rows whose size is controlled entirely by the widget host."""

import xml.etree.ElementTree as ET

ANDROID = "http://schemas.android.com/apk/res/android"
ET.register_namespace("android", ANDROID)


def _row(kind, size, color, gravity, weight, face, **attrs):
    # A weight and a bounded width let TextView fit against the current slot.
    # Never use wrap_content on an auto-sized axis or overlay two full-size clocks.
    attrs.update(layout_height="0dp", layout_weight=weight, layout_width="match_parent",
                 gravity=gravity, includeFontPadding="true", maxLines=1,
                 textSize=f"{size}dp", textColor=color, autoSizeTextType="uniform",
                 autoSizeMinTextSize="4dp", autoSizeMaxTextSize=f"{size}dp",
                 autoSizeStepGranularity="1dp")
    if face:
        attrs.update(fontFamily="@font/" + face, tag=face)
    return ET.Element(kind, {f"{{{ANDROID}}}{k}": str(v) for k, v in attrs.items()})


def clock(fmt12, fmt24, size, color="@color/ink", gravity="center", *,
          weight=1, face="dots", **attrs):
    return _row("TextClock", size, color, gravity, weight, face,
                format12Hour=fmt12, format24Hour=fmt24, **attrs)


def world_rows(zone, city, ink="@color/ink", face="dots", city_face=None):
    # One clock owns the entire time, including the localized AM/PM marker.
    # City names get the full width even when the host changes time format.
    return (clock("hh:mm a", "HH:mm", 30, ink, weight=2, face=face, timeZone=zone),
            _row("TextView", 13, ink, "center", 1, city_face, text=city, textAllCaps="true"))


def date_rows(ink="@color/ink", accent="@color/accent", face="dots", *, month=True):
    # Separate the weekday from the number even during a transient size change.
    # A date without a month has room for a larger figure and an end-aligned weekday.
    weekday = clock("EEE", "EEE", 27 if month else 19, accent, face=face,
                    weight=24 if month else 18,
                    gravity="center" if month else "end|center_vertical",
                    paddingEnd="0dp" if month else "12dp")
    day = "dd" if month else "d"
    number = clock(day, day, 64 if month else 128, ink, weight=52 if month else 82, face=face)
    if not month:
        return weekday, number
    return weekday, number, clock("MMM", "MMM", 27, ink, weight=24, face=face)
