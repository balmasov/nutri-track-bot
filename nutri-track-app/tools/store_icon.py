#!/usr/bin/env python3
"""Draws the launcher icon as the PNG the store asks for: docs/release/graphics/icon-512.png.

    python3 tools/store_icon.py        # after a change of ic_launcher_foreground.xml or of the background colour

Google Play wants 512 x 512, 32-bit PNG, at most 1 MB, a full square (it rounds the corners itself). The picture is the
part of the adaptive icon a launcher shows, the middle 72 of 108. Needs Pillow. Understands the path commands
M L H V C A Z in absolute coordinates; arcs must be parts of circles.
"""
import math
import re
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageChops, ImageDraw

APP = Path(__file__).resolve().parent.parent
RES = APP / "androidApp/src/main/res"
OUT = APP / "docs/release/graphics/icon-512.png"
A = "{http://schemas.android.com/apk/res/android}"
SIZE, SMOOTH = 512, 4
SHOWN = (18, 90)  # of 108


def arc(x, y, r, large, sweep, x2, y2):
    dx, dy = x2 - x, y2 - y
    half = math.hypot(dx, dy) / 2
    r = max(r, half)
    side = math.sqrt(r * r - half * half) * (1 if large != sweep else -1)
    cx, cy = (x + x2) / 2 - dy / (2 * half) * side, (y + y2) / 2 + dx / (2 * half) * side
    start, end = math.atan2(y - cy, x - cx), math.atan2(y2 - cy, x2 - cx)
    if sweep and end < start:
        end += 2 * math.pi
    if not sweep and end > start:
        end -= 2 * math.pi
    return [(cx + r * math.cos(start + (end - start) * i / 64), cy + r * math.sin(start + (end - start) * i / 64)) for i in range(1, 65)]


def outlines(data):
    """The closed outlines of a path as lists of points."""
    result, points = [], []
    for command, rest in re.findall(r"([MLHVCAZ])([^MLHVCAZ]*)", data):
        n = [float(v) for v in re.findall(r"-?\d*\.?\d+", rest)]
        if command == "Z":
            result.append(points)
            points = []
        elif command in "ML":
            points += zip(n[::2], n[1::2])
        elif command == "H":
            points.append((n[-1], points[-1][1]))
        elif command == "V":
            points.append((points[-1][0], n[-1]))
        elif command == "C":
            for i in range(0, len(n), 6):
                (x, y), (a, b, c, d, e, f) = points[-1], n[i:i + 6]
                for t in (k / 32 for k in range(1, 33)):
                    w = ((1 - t) ** 3, 3 * t * (1 - t) ** 2, 3 * t * t * (1 - t), t ** 3)
                    points.append((w[0] * x + w[1] * a + w[2] * c + w[3] * e, w[0] * y + w[1] * b + w[2] * d + w[3] * f))
        else:
            for i in range(0, len(n), 7):
                points += arc(*points[-1], n[i], bool(n[i + 3]), bool(n[i + 4]), n[i + 5], n[i + 6])
    return result


def main():
    background = ET.parse(RES / "values/colors.xml").find("color[@name='ic_launcher_background']").text
    big = SIZE * SMOOTH
    scale = big / (SHOWN[1] - SHOWN[0])
    picture = Image.new("RGBA", (big, big), background)
    for path in ET.parse(RES / "drawable/ic_launcher_foreground.xml").iter("path"):
        shape = Image.new("1", (big, big))
        for outline in outlines(path.get(A + "pathData")):
            one = Image.new("1", (big, big))
            ImageDraw.Draw(one).polygon([((x - SHOWN[0]) * scale, (y - SHOWN[0]) * scale) for x, y in outline], fill=1)
            shape = ImageChops.logical_xor(shape, one)  # evenOdd
        picture.paste(path.get(A + "fillColor"), (0, 0), shape)
    OUT.parent.mkdir(parents=True, exist_ok=True)
    picture.resize((SIZE, SIZE), Image.LANCZOS).save(OUT, optimize=True)
    print(f"{OUT.relative_to(APP)}: {SIZE} x {SIZE}, {OUT.stat().st_size} bytes")


if __name__ == "__main__":
    main()
