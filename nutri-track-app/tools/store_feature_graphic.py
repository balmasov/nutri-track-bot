#!/usr/bin/env python3
"""Draws the feature graphics for Google Play: docs/release/graphics/feature-<lang>.png, 1024 x 500, no transparency.

    python3 tools/store_icon.py && python3 tools/store_feature_graphic.py

The icon on its own background colour, the app's name and the line from docs/release/store-listing.md ("Feature graphic
text"), in the app's font. Needs Pillow.
"""
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

APP = Path(__file__).resolve().parent.parent
GRAPHICS = APP / "docs/release/graphics"
FONT = APP / "composeApp/src/commonMain/composeResources/font/inter_variable.ttf"
SIZE, SMOOTH = (1024, 500), 2
HEADINGS = {"en": "Feature graphic text", "ru": "Текст на баннере"}


def line(lang):
    listing = (APP / "docs/release/store-listing.md").read_text(encoding="utf-8")
    return re.search(re.escape(HEADINGS[lang]) + r".*?```\n(.*?)\n```", listing, re.S).group(1)


def font(size, weight):
    result = ImageFont.truetype(str(FONT), size * SMOOTH)
    axes = result.get_variation_axes()
    result.set_variation_by_axes([weight if a["maximum"] > 100 else a["default"] for a in axes])
    return result


def main():
    icon = Image.open(GRAPHICS / "icon-512.png").convert("RGB")
    background = icon.getpixel((4, 4))
    for lang in HEADINGS:
        picture = Image.new("RGB", (SIZE[0] * SMOOTH, SIZE[1] * SMOOTH), background)
        side = 340 * SMOOTH
        picture.paste(icon.resize((side, side), Image.Resampling.LANCZOS), (40 * SMOOTH, 80 * SMOOTH))
        draw = ImageDraw.Draw(picture)
        # One short sentence per line: "Cook it." / "Weigh it." / "Log it."
        sentences = re.findall(r"[^.]+\.", line(lang))
        draw.text((430 * SMOOTH, 112 * SMOOTH), "NutriTrack", font=font(34, 600), fill="#9CF1E8")
        for i, sentence in enumerate(sentences):
            draw.text((430 * SMOOTH, (164 + i * 72) * SMOOTH), sentence.strip(), font=font(56, 700), fill="white")
        out = GRAPHICS / f"feature-{lang}.png"
        picture.resize(SIZE, Image.Resampling.LANCZOS).save(out, optimize=True)
        print(out.relative_to(APP), out.stat().st_size // 1024, "KB")


if __name__ == "__main__":
    main()
