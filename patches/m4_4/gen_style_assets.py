#!/usr/bin/env python3
"""Generate crisp LDPI Material Symbols palette icon for TassVEStyle.apk (M4.4)."""
import os
import sys
from PIL import Image, ImageDraw

OUT = sys.argv[1]
SIZE = 36
SS = 4

def make_palette_icon(path):
    im = Image.new("RGBA", (SIZE * SS, SIZE * SS), (0, 0, 0, 0))
    dr = ImageDraw.Draw(im)
    s = float(SS)
    # Squircle badge
    dr.rounded_rectangle([2 * s, 2 * s, 34 * s, 34 * s], radius=10 * s, fill=(0x4F, 0x37, 0x8B, 255))
    # Palette outer circle
    dr.ellipse([8 * s, 8 * s, 28 * s, 28 * s], fill=(0xD0, 0xBC, 0xFF, 255))
    # Bottom-right notch cutout for thumb
    dr.ellipse([19 * s, 19 * s, 30 * s, 30 * s], fill=(0x4F, 0x37, 0x8B, 255))
    # Paint dots
    dots = [
        (14.5, 13.5, (0x8A, 0xB4, 0xF8, 255)),
        (20.5, 12.8, (0xF2, 0xB8, 0xD4, 255)),
        (12.8, 19.5, (0x7D, 0xD9, 0xB2, 255)),
        (16.5, 23.0, (0xF5, 0xC3, 0x6B, 255)),
    ]
    for dx, dy, col in dots:
        dr.ellipse([(dx - 2.0) * s, (dy - 2.0) * s, (dx + 2.0) * s, (dy + 2.0) * s], fill=col)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.resize((SIZE, SIZE), Image.LANCZOS).save(path, format="PNG", optimize=True, compress_level=9)

make_palette_icon(os.path.join(OUT, "drawable-ldpi", "ic_launcher.png"))
print("GEN_STYLE_ASSETS_OK")
