#!/usr/bin/env python3
"""
fix_lockscreen_remaster patcher (idempotent):
  Rasterize official Material Symbols Rounded 24px SVGs via resvg-py
  into Keyguard.apk res/drawable-mdpi-v4/ (adds mp_kg_arrow_down.png).
"""
import io
import os
import sys
import resvg_py
from PIL import Image

DEC_KG = sys.argv[1]

KG_SVG_PATHS = {
    "mp_kg_arrow_down": "M7.41 8.59L12 13.17l4.59-4.58L18 10l-6 6-6-6 1.41-1.41z",
    "mp_kg_backspace": "M22 3H7c-.69 0-1.23.35-1.59.88L0 12l5.41 8.11c.36.53.9.89 1.59.89h15c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-3 12.59L17.59 17 14 13.41 10.41 17 9 15.59 12.59 12 9 8.41 10.41 7 14 10.59 17.59 7 19 8.41 15.41 12 19 15.59z",
    "mp_kg_check": "M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z",
    "mp_kg_visibility": "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z",
    "mp_kg_visibility_off": "M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.43-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z",
}


def render_icon(path_d, size=24, color="#FFFFFF", pad_frac=0.08):
    inner = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" '
        f'width="{inner}" height="{inner}">'
        f'<path d="{path_d}" fill="{color}"/></svg>'
    )
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg, width=inner, height=inner)
    img = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
    if inner == size:
        return img
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((size - inner) // 2, (size - inner) // 2))
    return canvas


def main():
    d = os.path.join(DEC_KG, "res", "drawable-mdpi-v4")
    if not os.path.isdir(d):
        d = os.path.join(DEC_KG, "res", "drawable-mdpi")
    os.makedirs(d, exist_ok=True)
    for name, path_d in KG_SVG_PATHS.items():
        out = os.path.join(d, f"{name}.png")
        render_icon(path_d, 24, "#FFFFFF", 0.08).save(out, "PNG", optimize=True)
    print(f"PATCH_LOCKSCREEN_REMASTER_OK ({len(KG_SVG_PATHS)} PNGs in {d})")


if __name__ == "__main__":
    main()
