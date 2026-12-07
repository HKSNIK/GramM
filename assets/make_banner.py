#!/usr/bin/env python3
"""Render assets/banner.png in white-grey monochrome for GramM."""

import pathlib

from PIL import Image, ImageDraw, ImageFont

HERE = pathlib.Path(__file__).parent
ROOT = HERE.parent

W, H = 900, 260
BG = (0xF2, 0xF2, 0xF7)
CARD = (0xE5, 0xE5, 0xEA)
BORDER = (0xD1, 0xD1, 0xD6)
INK = (0x1C, 0x1C, 0x1E)
INK_SOFT = (0x63, 0x63, 0x66)

BOLD_CANDIDATES = [
    "/usr/share/fonts/truetype/noto/NotoSans-Bold.ttf",
    "/usr/share/fonts/noto/NotoSans-Bold.ttf",
    str(HERE / "fonts" / "nunito.ttf"),
]
REGULAR_CANDIDATES = [
    "/usr/share/fonts/truetype/noto/NotoSans-Regular.ttf",
    "/usr/share/fonts/noto/NotoSans-Regular.ttf",
    str(HERE / "fonts" / "nunito.ttf"),
]

WORDMARK = "GramM"
SUBTITLE = "a TikTok mod for Android"


def pick_font(candidates, size):
    for path in candidates:
        p = pathlib.Path(path)
        if p.is_file():
            return ImageFont.truetype(str(p), size)
    return ImageFont.load_default()


def main():
    im = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(im)

    d.rounded_rectangle(
        [65, 32, 250, 217], radius=58, fill=CARD, outline=BORDER, width=2
    )

    glyph_path = ROOT / "icon_out" / "gramm-1024-glyph.png"
    if glyph_path.is_file():
        glyph = Image.open(glyph_path).convert("RGBA")
        glyph_resized = glyph.resize((168, 168), Image.Resampling.LANCZOS)
        im.paste(glyph_resized, (65 + (185 - 168) // 2, 32 + (185 - 168) // 2), glyph_resized)

    wordmark = pick_font(BOLD_CANDIDATES, 82)
    subtitle = pick_font(REGULAR_CANDIDATES, 30)

    d.text((285, 58), WORDMARK, font=wordmark, fill=INK)
    d.text((288, 174), SUBTITLE, font=subtitle, fill=INK_SOFT)

    out = HERE / "banner.png"
    im.save(out)
    print("wrote", out, im.size)


if __name__ == "__main__":
    main()
