# SPDX-License-Identifier: GPL-3.0-only
"""Build a small display typeface for TextClock. Android supplies other scripts."""

from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen


# Seven rows, most significant bit on the left. Letters use small-display caps.
ROWS = {
    "0": [14, 17, 19, 21, 25, 17, 14],
    "1": [4, 12, 4, 4, 4, 4, 14],
    "2": [14, 17, 1, 2, 4, 8, 31],
    "3": [30, 1, 1, 14, 1, 1, 30],
    "4": [2, 6, 10, 18, 31, 2, 2],
    "5": [31, 16, 16, 30, 1, 17, 14],
    "6": [6, 8, 16, 30, 17, 17, 14],
    "7": [31, 1, 2, 4, 8, 8, 8],
    "8": [14, 17, 17, 14, 17, 17, 14],
    "9": [14, 17, 17, 15, 1, 2, 12],
    "A": [14, 17, 17, 31, 17, 17, 17],
    "B": [30, 17, 17, 30, 17, 17, 30],
    "C": [14, 17, 16, 16, 16, 17, 14],
    "D": [28, 18, 17, 17, 17, 18, 28],
    "E": [31, 16, 16, 30, 16, 16, 31],
    "F": [31, 16, 16, 30, 16, 16, 16],
    "G": [14, 17, 16, 23, 17, 17, 14],
    "H": [17, 17, 17, 31, 17, 17, 17],
    "I": [14, 4, 4, 4, 4, 4, 14],
    "J": [7, 2, 2, 2, 2, 18, 12],
    "K": [17, 18, 20, 24, 20, 18, 17],
    "L": [16, 16, 16, 16, 16, 16, 31],
    "M": [17, 27, 21, 21, 17, 17, 17],
    "N": [17, 25, 25, 21, 19, 19, 17],
    "O": [14, 17, 17, 17, 17, 17, 14],
    "P": [30, 17, 17, 30, 16, 16, 16],
    "Q": [14, 17, 17, 17, 21, 18, 13],
    "R": [30, 17, 17, 30, 20, 18, 17],
    "S": [15, 16, 16, 14, 1, 1, 30],
    "T": [31, 4, 4, 4, 4, 4, 4],
    "U": [17, 17, 17, 17, 17, 17, 14],
    "V": [17, 17, 17, 17, 17, 10, 4],
    "W": [17, 17, 17, 21, 21, 21, 10],
    "X": [17, 17, 10, 4, 10, 17, 17],
    "Y": [17, 17, 10, 4, 4, 4, 4],
    "Z": [31, 1, 2, 4, 8, 16, 31],
    ":": [0, 1, 1, 0, 1, 1, 0],
    ".": [0, 0, 0, 0, 0, 0, 1],
    ",": [0, 0, 0, 0, 0, 1, 1, 2],
    "-": [0, 0, 0, 7, 0, 0, 0],
    "°": [2, 5, 2, 0, 0, 0, 0],
    " ": [],
}


def build():
    glyphs = {".notdef": TTGlyphPen(None).glyph()}
    advances = {".notdef": 720, "dot": 120}
    dot = TTGlyphPen(None)
    dot.moveTo((0, 48))
    dot.qCurveTo((20, 48), (48, 20), (48, 0))
    dot.qCurveTo((48, -20), (20, -48), (0, -48))
    dot.qCurveTo((-20, -48), (-48, -20), (-48, 0))
    dot.qCurveTo((-48, 20), (-20, 48), (0, 48))
    dot.closePath()
    glyphs["dot"] = dot.glyph()
    cmap = {}
    for char, rows in ROWS.items():
        name = f"uni{ord(char):04X}"
        cmap[ord(char)] = cmap[ord(char.lower())] = name
        columns = 5 if char.isalnum() else max(rows, default=2).bit_length()
        pen = TTGlyphPen(glyphs)
        for row, mask in enumerate(rows):
            for col in range(columns):
                if mask & (1 << (columns - col - 1)):
                    pen.addComponent("dot", (1, 0, 0, 1, 120 * (col + 1), 780 - 120 * row))
        glyphs[name] = pen.glyph()
        advances[name] = 120 * (columns + 1)

    font = FontBuilder(1000, isTTF=True)
    font.setupGlyphOrder(list(glyphs))
    font.setupCharacterMap(cmap)
    font.setupGlyf(glyphs)
    font.setupHorizontalMetrics({
        name: (advances[name], getattr(glyph, "xMin", 0)) for name, glyph in glyphs.items()
    })
    font.setupHorizontalHeader(ascent=890, descent=-110)
    font.setupNameTable({
        "familyName": "Dot Widgets Matrix", "styleName": "Regular",
        "fullName": "Dot Widgets Matrix Regular", "psName": "DotWidgetsMatrix-Regular",
    })
    font.setupOS2(sTypoAscender=890, sTypoDescender=-110, usWinAscent=890, usWinDescent=110)
    font.setupPost()
    font.save("res/font/dots.ttf")


if __name__ == "__main__":
    build()
