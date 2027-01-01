#!/usr/bin/env python3
"""
Milestone 4.7B Authentic Pixel Icon & Wallpaper Generator
  - Rasterizes real Lawnicons SVGs (from ../artifacts/m4_assets/pixel_icons_svg/)
    plus clean Google Material Design SVG fallbacks into crisp 48x48 full-color
    Pixel badges AND true transparent monochrome glyph masks.
  - Generates 5 sleek 240x320 Material You dark/abstract wallpapers for the
    built-in M3 Wallpaper Picker (optimized PNGs, lean APK budget).
"""
import io
import math
import os
import re
import sys
import resvg_py
from PIL import Image, ImageFilter

OUT_RES = sys.argv[1] if len(sys.argv) > 1 else "."
SVG_DIR = sys.argv[2] if len(sys.argv) > 2 else os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", "artifacts", "m4_assets", "pixel_icons_svg"
)

ICON_SIZE = 48

# Authentic Google/Pixel full-color icon badge palettes: (bg_hex, fg_hex, stroke_based_lawnicon)
PIXEL_PALETTE = {
    "phone": ("#1A73E8", "#FFFFFF"),
    "messaging": ("#1A73E8", "#FFFFFF"),
    "contacts": ("#3B78E7", "#FFFFFF"),
    "camera": ("#3C4043", "#FFFFFF"),
    "gallery": ("#FFFFFF", "#1F1F1F"),
    "clock": ("#2B5CC4", "#FFFFFF"),
    "calculator": ("#2E7D6F", "#FFFFFF"),
    "calendar": ("#FFFFFF", "#1A73E8"),
    "settings": ("#5F6368", "#FFFFFF"),
    "files": ("#FFFFFF", "#1A73E8"),
    "browser": ("#FFFFFF", "#1A73E8"),
    "music": ("#D93025", "#FFFFFF"),
    "email": ("#FFFFFF", "#EA4335"),
    "recorder": ("#1E1E24", "#F28B82"),
    "downloads": ("#188038", "#FFFFFF"),
    "style": ("#6750A4", "#FFFFFF"),
}

# Authentic Google Material Design 24x24 fill paths for the 5 icons not in Lawnicons exact list
FALLBACK_PATHS = {
    "camera": "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4zM9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9zm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z",
    "calculator": "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zm-6 4h5v1.5h-5V7zm-5.5 8H6v-1.5h1.5V12H9v1.5h1.5V15H9v1.5H7.5V15zM18 16.25h-5v-1.5h5v1.5zm0-2.5h-5v-1.5h5v1.5zM9.8 10.6L8.4 9.2 7 10.6 5.9 9.5l1.4-1.4-1.4-1.4L7 5.6l1.4 1.4 1.4-1.4 1.1 1.1-1.4 1.4 1.4 1.4-1.1 1.1z",
    "settings": "M19.14 12.94c.04-.3.06-.61.06-.94 0-.32-.02-.64-.07-.94l2.03-1.58a.49.49 0 0 0 .12-.61l-1.92-3.32a.49.49 0 0 0-.59-.22l-2.39.96a7.03 7.03 0 0 0-1.62-.94l-.36-2.54A.484.484 0 0 0 14 2h-4a.484.484 0 0 0-.48.41l-.36 2.54c-.59.24-1.13.57-1.62.94l-2.39-.96a.49.49 0 0 0-.59.22L2.74 8.87a.48.48 0 0 0 .12.61l2.03 1.58c-.05.3-.09.63-.09.94s.02.64.07.94l-2.03 1.58a.49.49 0 0 0-.12.61l1.92 3.32c.12.22.37.29.59.22l2.39-.96c.5.38 1.03.7 1.62.94l.36 2.54c.05.24.24.41.48.41h4c.24 0 .44-.17.47-.41l.36-2.54c.59-.24 1.13-.56 1.62-.94l2.39.96c.22.08.47 0 .59-.22l1.92-3.32a.47.47 0 0 0-.12-.61l-2.01-1.58zM12 15.6c-1.98 0-3.6-1.62-3.6-3.6s1.62-3.6 3.6-3.6 3.6 1.62 3.6 3.6-1.62 3.6-3.6 3.6z",
    "recorder": "M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5.3-3c0 3-2.54 5.1-5.3 5.1S6.7 14 6.7 11H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c3.28-.48 6-3.3 6-6.72h-1.7z",
    "downloads": "M19 9h-4V3H9v6H5l7 7 7-7zM5 18v2h14v-2H5z",
}

def render_svg_bytes(svg_str, size):
    raw = resvg_py.svg_to_bytes(svg_string=svg_str, width=size, height=size)
    return Image.open(io.BytesIO(raw)).convert("RGBA")

def recolor_lawnicon_svg(svg_text, color_hex):
    # Replace black/currentColor strokes & fills cleanly while preserving stroke="none"/fill="none"
    s = re.sub(r'stroke="(?!none)[^"]*"', f'stroke="{color_hex}"', svg_text)
    s = re.sub(r'fill="(?!none)[^"]*"', f'fill="{color_hex}"', s)
    # Bump ultra-thin strokes so they stay crisp at 36-48px LDPI
    s = re.sub(r'stroke-width="([0-9.]+)"', lambda m: f'stroke-width="{max(12.0, float(m.group(1)))}"', s)
    return s

def render_glyph(name, color_hex, size=32):
    li_path = os.path.join(SVG_DIR, f"li_{name}.svg")
    if os.path.exists(li_path) and os.path.getsize(li_path) > 50:
        svg = open(li_path, "r", encoding="utf-8", errors="ignore").read()
        svg = recolor_lawnicon_svg(svg, color_hex)
        return render_svg_bytes(svg, size)
    # Fallback to clean Google Material Design 24x24 vector path
    d = FALLBACK_PATHS[name]
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="{size}" height="{size}"><path d="{d}" fill="{color_hex}"/></svg>'
    return render_svg_bytes(svg, size)

def build_icons(out_res):
    nodpi = os.path.join(out_res, "drawable-nodpi")
    ldpi = os.path.join(out_res, "drawable-ldpi")
    os.makedirs(nodpi, exist_ok=True)
    os.makedirs(ldpi, exist_ok=True)

    for name, (bg_hex, fg_hex) in PIXEL_PALETTE.items():
        # Full-color Pixel icon (full-bleed square; IconPackManager masks to circle/squircle/etc.)
        full = Image.new("RGBA", (ICON_SIZE, ICON_SIZE), bg_hex)
        glyph_sz = 30 if os.path.exists(os.path.join(SVG_DIR, f"li_{name}.svg")) else 28
        g_col = render_glyph(name, fg_hex, glyph_sz)
        off = (ICON_SIZE - glyph_sz) // 2
        full.alpha_composite(g_col, (off, off))
        full.save(os.path.join(nodpi, f"ic_app_{name}.png"), "PNG", optimize=True)
        full.save(os.path.join(ldpi, f"ic_app_{name}.png"), "PNG", optimize=True)

        # True transparent monochrome alpha glyph mask for themed mode
        mono = Image.new("RGBA", (ICON_SIZE, ICON_SIZE), (0, 0, 0, 0))
        g_mono = render_glyph(name, "#FFFFFF", 28)
        moff = (ICON_SIZE - 28) // 2
        mono.alpha_composite(g_mono, (moff, moff))
        mono.save(os.path.join(nodpi, f"ic_mono_{name}.png"), "PNG", optimize=True)
        mono.save(os.path.join(ldpi, f"ic_mono_{name}.png"), "PNG", optimize=True)

    # Crisp launcher icon
    ic = Image.new("RGBA", (ICON_SIZE, ICON_SIZE), "#1D1B24")
    g = render_glyph("style", "#D0BCFF", 30)
    ic.alpha_composite(g, (9, 9))
    ic.save(os.path.join(ldpi, "ic_launcher.png"), "PNG", optimize=True)

    # Wallpaper target sheet Material Symbols 24px white icons
    wp_paths = {
        "ic_wp_home": "M10 20v-6h4v6h5v-8h3L12 3 2 12h3v8z",
        "ic_wp_lock": "M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zM9 6c0-1.66 1.34-3 3-3s3 1.34 3 3v2H9V6zm9 14H6V10h12v10zm-6-3c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2z",
        "ic_wp_both": "M17 1.01L7 1c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-1.99-2-1.99zM17 19H7V5h10v14z",
    }
    for name, path_d in wp_paths.items():
        svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="24" height="24"><path d="{path_d}" fill="#FFFFFF"/></svg>'
        img = render_svg_bytes(svg, 24)
        img.save(os.path.join(nodpi, f"{name}.png"), "PNG", optimize=True)
        img.save(os.path.join(ldpi, f"{name}.png"), "PNG", optimize=True)
    print(f"ICONS_OK count={len(PIXEL_PALETTE)}")

def make_wallpaper(base_rgb, blobs, w=240, h=320):
    """Smooth Material You dark abstract radial mesh wallpaper."""
    # Render at half res then upscale smoothly with slight blur for silky gradients
    sw, sh = 120, 160
    img = Image.new("RGB", (sw, sh), base_rgb)
    px = img.load()
    for y in range(sh):
        ny = y / float(sh - 1)
        for x in range(sw):
            nx = x / float(sw - 1)
            r, g, b = float(base_rgb[0]), float(base_rgb[1]), float(base_rgb[2])
            for (cx, cy, rad, col, weight) in blobs:
                dx = (nx - cx) * 0.9
                dy = (ny - cy) * 1.15
                d2 = dx * dx + dy * dy
                f = math.exp(-d2 / (rad * rad)) * weight
                r += (col[0] - r) * f
                g += (col[1] - g) * f
                b += (col[2] - b) * f
            px[x, y] = (
                max(0, min(255, int(r))),
                max(0, min(255, int(g))),
                max(0, min(255, int(b))),
            )
    img = img.filter(ImageFilter.GaussianBlur(radius=3)).resize((w, h), Image.BICUBIC)
    return img.quantize(colors=96, method=Image.FASTOCTREE, dither=Image.NONE)

def build_wallpapers(out_res):
    nodpi = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(nodpi, exist_ok=True)
    specs = {
        "wp_pixel_lavender": (
            (18, 16, 26),
            [
                (0.22, 0.18, 0.50, (130, 102, 210), 0.72),
                (0.82, 0.42, 0.48, (76, 56, 148), 0.75),
                (0.32, 0.80, 0.55, (208, 188, 255), 0.52),
                (0.86, 0.88, 0.45, (148, 92, 168), 0.48),
            ],
        ),
        "wp_pixel_blue": (
            (12, 18, 28),
            [
                (0.75, 0.20, 0.52, (66, 133, 244), 0.68),
                (0.20, 0.52, 0.46, (30, 86, 160), 0.72),
                (0.55, 0.86, 0.58, (138, 180, 248), 0.50),
            ],
        ),
        "wp_midnight_slate": (
            (14, 15, 20),
            [
                (0.25, 0.22, 0.55, (64, 72, 92), 0.68),
                (0.78, 0.60, 0.50, (92, 98, 128), 0.62),
                (0.38, 0.88, 0.48, (164, 174, 202), 0.42),
            ],
        ),
        "wp_aurora_mint": (
            (10, 20, 20),
            [
                (0.72, 0.24, 0.50, (52, 168, 138), 0.66),
                (0.18, 0.60, 0.54, (28, 108, 112), 0.72),
                (0.62, 0.86, 0.46, (125, 217, 178), 0.54),
            ],
        ),
        "wp_obsidian_rose": (
            (22, 14, 20),
            [
                (0.26, 0.24, 0.48, (186, 98, 140), 0.66),
                (0.80, 0.48, 0.52, (128, 58, 98), 0.70),
                (0.42, 0.84, 0.50, (242, 184, 212), 0.46),
            ],
        ),
    }
    for name, (base, blobs) in specs.items():
        wp = make_wallpaper(base, blobs)
        p = os.path.join(nodpi, f"{name}.png")
        wp.save(p, "PNG", optimize=True, compress_level=9)
        print(f"WP_OK {name}: {os.path.getsize(p)}B")

if __name__ == "__main__":
    build_icons(OUT_RES)
    build_wallpapers(OUT_RES)
