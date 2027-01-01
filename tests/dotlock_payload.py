# SPDX-License-Identifier: GPL-3.0-only
"""Validate the generated RemoteViews data and walking frames before packaging."""

from io import BytesIO
import math
import operator
from pathlib import Path
import re
from struct import unpack
import xml.etree.ElementTree as ET


def parse(mode):
    stream = BytesIO(Path(f"res/raw/time{mode}.bin").read_bytes())

    def byte():
        return stream.read(1)[0]

    def word():
        return unpack(">I", stream.read(4))[0]

    def number():
        bits = word()
        if bits & 0xff800000 == 0xff800000:
            return bits & 0x7fffff  # Variable or operation ID
        return unpack(">f", bits.to_bytes(4, "big"))[0]

    assert byte() == 0 and [word() for _ in range(7)] == [1, 0, 0, 832, 256, 0, 0]
    assert byte() == 65 and [word() for _ in range(4)] == [0, 34, 2, 4]
    assert byte() == 101 and [word() for _ in range(3)] == [50, 2304, 256]
    atlas = stream.read(word())
    assert atlas.startswith(b"\x89PNG\r\n\x1a\n") and unpack(">II", atlas[16:24]) == (2304, 256)
    assert byte() == 40 and word() == 1 and word() == 0x10011
    commands = []
    while True:
        opcode = byte()
        if opcode == 81:  # Postfix expression
            name = word()
            commands.append((name, [number() for _ in range(word())]))
        elif opcode == 149:  # Draw a cell from the atlas
            assert word() == 50
            commands.append((None, [number() for _ in range(8)]))
            assert word() == 6 and number() == 1 and word() == 0
        else:
            assert opcode == 135 and word() == 120
            break

    # The host must be able to read out the same hour and minute as "h:mm" or "HH:mm".
    hour = number()
    assert word() == 2 << 16 and word() == (5 if mode == 12 else 13)
    assert byte() == 102 and word() == 121 and word() == 1 and byte() == ord(":")
    assert byte() == 135 and word() == 122
    minute = number()
    assert word() == 2 << 16 and word() == 13
    assert byte() == 136 and [word(), word(), word()] == [123, 120, 121]
    assert byte() == 136 and [word(), word(), word()] == [124, 123, 122]
    assert byte() == 103 and word() == 124 and not stream.read()
    return commands, hour, minute


BINARY = {1: operator.add, 2: operator.sub, 3: operator.mul,
          4: operator.truediv, 5: operator.mod, 7: max}


def evaluate(payload, minute):
    commands, hour_ref, minute_ref = payload
    variables = {3: minute}
    digits, extents = [], []
    for name, words in commands:
        stack = []
        for token in words:
            if isinstance(token, float):
                stack.append(token)
            elif token < 0x310000:
                stack.append(variables[token])
            elif token == 0x31000a:
                stack[-1] = abs(stack[-1])
            elif token == 0x31000e:
                stack[-1] = math.floor(stack[-1])
            else:
                right = stack.pop()
                stack.append(BINARY[token - 0x310000](stack.pop(), right))
        if name is not None:
            assert len(stack) == 1
            variables[name] = stack[0]
            continue
        left, top, right, bottom, x, y, end, height = stack
        assert top == y == 0 and bottom == height == 256
        assert left >= 0 and left % 192 == 0 and right == left + 192 and right <= 2304
        assert abs(end - x - 192) < 0.01
        digit = int(left / 192)
        if digit == 11:  # Blank leading hour digit
            continue
        digits.append(str(digit))
        advance = {1: 96, 4: 160}.get(digit, 192)
        extents.append((x + 8, x + advance - 8))
    assert all(0 <= left < right <= 832 for left, right in extents)
    assert abs(extents[0][0] + extents[-1][1] - 832) < 0.01
    assert all(34 < b[0] - a[1] < 36 for a, b in zip(extents, extents[1:]))
    return "".join(digits), variables[hour_ref], variables[minute_ref]


def check_trails():
    android = "{http://schemas.android.com/apk/res/android}"
    outlines = set()
    for level in range(18):
        root = ET.parse(f"res/drawable/trail_{level:02}.xml").getroot()
        assert root.tag == "vector" and len(root) >= 30
        points = []
        for path in root:
            match = re.match(r"M(\d+),(\d+)m-2,0", path.get(android + "pathData"))
            x, y = map(int, match.groups())
            assert 2 <= x <= 178 and 2 <= y <= 178
            points.append((x, y, path.get(android + "fillColor")))
        left = 78 if level == 17 else 9 + 9 * level
        outlines.add(tuple((x - left, y) for x, y, _ in points[-18:]))
        assert all(color == "#FFFFFF" for _, _, color in points[-18:])
        for x, y, color in points[:-18]:
            assert y == 90 and not left - 3 <= x <= left + 27
            assert color == ("#656565" if level == 17 else "#FFFFFF" if x < left else "#858585")
    assert len(outlines) == 1 and len(set(outlines.pop())) == 18
    print("All 18 walking states passed.")


for mode in (12, 24):
    payload = parse(mode)
    for t in range(1440):
        hour, minute = divmod(t, 60)
        if mode == 12:
            hour = hour % 12 or 12
        display = (str(hour) if mode == 12 else f"{hour:02}") + f"{minute:02}"
        assert evaluate(payload, t) == (display, hour, minute), (mode, t, display)
    print(f"{mode}-hour time, description, alignment and spacing passed for all 1,440 minutes.")
check_trails()
