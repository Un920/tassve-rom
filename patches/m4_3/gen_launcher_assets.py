#!/usr/bin/env python3
"""Generate crisp LDPI Material Symbols Rounded app icons (full-color + monochrome
alpha masks for Material You themed icons) and 3 curated 240x320 dark Material You
abstract wallpapers for TassVELauncher (Milestone 4.3).

Outputs under <out_res_dir>/:
  drawable-ldpi/ic_app_<name>.png   (36x36px full-color Pixel icon)
  drawable-ldpi/ic_mono_<name>.png  (36x36px white alpha glyph for themed mode)
  drawable-ldpi/ic_launcher.png     (36x36px launcher icon)
  drawable-nodpi/wp_pixel_lavender.png (240x320px < 30 KB)
  drawable-nodpi/wp_pixel_blue.png     (240x320px < 30 KB)
  drawable-nodpi/wp_midnight_slate.png (240x320px < 30 KB)
"""
import io
import math
import os
import sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

WHITE = (0xFF, 0xFF, 0xFF, 0xFF)
TRANSPARENT = (0x00, 0x00, 0x00, 0x00)
SIZE = 36
SS = 4  # 4x supersampling (144x144 -> 36x36)


def canvas():
    im = Image.new("RGBA", (SIZE * SS, SIZE * SS), TRANSPARENT)
    return im, ImageDraw.Draw(im), float(SS)


def finish(im, quantize_colors=64):
    out = im.resize((SIZE, SIZE), Image.LANCZOS)
    buf = io.BytesIO()
    out.save(buf, format="PNG", optimize=True, compress_level=9)
    raw = buf.getvalue()
    if quantize_colors > 0:
        q = out.quantize(colors=quantize_colors, method=Image.FASTOCTREE, dither=Image.NONE)
        qb = io.BytesIO()
        q.save(qb, format="PNG", optimize=True, compress_level=9)
        if len(qb.getvalue()) < len(raw):
            return qb.getvalue()
    return raw


def bg_fill(dr, s, c_top, c_bot):
    """Draw a smooth vertical gradient background covering the full square."""
    h = int(SIZE * s)
    w = int(SIZE * s)
    for y in range(h):
        t = y / float(max(1, h - 1))
        r = int(c_top[0] + (c_bot[0] - c_top[0]) * t)
        g = int(c_top[1] + (c_bot[1] - c_top[1]) * t)
        b = int(c_top[2] + (c_bot[2] - c_top[2]) * t)
        dr.line([(0, y), (w, y)], fill=(r, g, b, 255))


# ─── Material Symbols Rounded Glyph Painters (drawn centered in 36x36 space) ───

def glyph_phone(dr, s, fg, bg_inner):
    # Clean Material handset curving cleanly down-left to down-right
    # Draw curve rotated via bottom-left quadrant arc from 90deg (bottom) to 180deg (left)
    im_tmp = Image.new("RGBA", (int(SIZE * s), int(SIZE * s)), TRANSPARENT)
    dt = ImageDraw.Draw(im_tmp)
    # Draw smooth upright phone arc then rotate slightly for iconic Pixel tilt
    cx, cy = 18.0 * s, 18.0 * s
    pts = []
    for i in range(25):
        t = i / 24.0
        ang = math.radians(102 + t * 88)
        r = 8.4 * s
        pts.append((cx + 2.2 * s + math.cos(ang) * r, cy - 2.2 * s + math.sin(ang) * r))
    dt.line(pts, fill=fg, width=int(3.6 * s), joint="curve")
    # Rounded earpiece (top-left) and mouthpiece (bottom-right) aligned with handset
    p0 = pts[-1]
    p1 = pts[0]
    dt.rounded_rectangle([p0[0] - 0.5 * s, p0[1] - 2.5 * s, p0[0] + 4.3 * s, p0[1] + 2.1 * s], radius=1.5 * s, fill=fg)
    dt.rounded_rectangle([p1[0] - 1.8 * s, p1[1] - 4.4 * s, p1[0] + 2.8 * s, p1[1] + 0.5 * s], radius=1.5 * s, fill=fg)
    dr._image.alpha_composite(im_tmp)


def glyph_contacts(dr, s, fg, bg_inner):
    # Head + rounded shoulders
    dr.ellipse([13.2 * s, 8.8 * s, 22.8 * s, 18.4 * s], fill=fg)
    dr.pieslice([8.5 * s, 19.2 * s, 27.5 * s, 36.5 * s], start=180, end=360, fill=fg)
    dr.rounded_rectangle([8.5 * s, 25.0 * s, 27.5 * s, 27.5 * s], radius=1.4 * s, fill=fg)


def glyph_messaging(dr, s, fg, bg_inner):
    # Rounded chat bubble with tail
    dr.rounded_rectangle([8.5 * s, 9.5 * s, 27.5 * s, 22.8 * s], radius=3.5 * s, fill=fg)
    dr.polygon([(11.5 * s, 21.5 * s), (16.5 * s, 21.5 * s), (9.8 * s, 27.2 * s)], fill=fg)
    # 3 subtle message dots
    for cx in (14.0, 18.0, 22.0):
        dr.ellipse([(cx - 1.2) * s, 14.9 * s, (cx + 1.2) * s, 17.3 * s], fill=bg_inner)


def glyph_browser(dr, s, fg, bg_inner):
    # Clean Material globe outline + meridian + equator
    w = int(2.1 * s)
    dr.ellipse([8.5 * s, 8.5 * s, 27.5 * s, 27.5 * s], outline=fg, width=w)
    dr.ellipse([13.2 * s, 8.5 * s, 22.8 * s, 27.5 * s], outline=fg, width=max(1, int(1.6 * s)))
    dr.line([(8.8 * s, 18.0 * s), (27.2 * s, 18.0 * s)], fill=fg, width=max(1, int(1.6 * s)))
    dr.line([(10.5 * s, 13.0 * s), (25.5 * s, 13.0 * s)], fill=fg, width=max(1, int(1.3 * s)))
    dr.line([(10.5 * s, 23.0 * s), (25.5 * s, 23.0 * s)], fill=fg, width=max(1, int(1.3 * s)))


def glyph_camera(dr, s, fg, bg_inner):
    # Camera body + top bump + lens cutout
    dr.rounded_rectangle([13.0 * s, 9.2 * s, 23.0 * s, 13.5 * s], radius=1.5 * s, fill=fg)
    dr.rounded_rectangle([8.0 * s, 11.8 * s, 28.0 * s, 25.8 * s], radius=3.0 * s, fill=fg)
    dr.ellipse([13.5 * s, 14.3 * s, 22.5 * s, 23.3 * s], fill=bg_inner)
    dr.ellipse([15.2 * s, 16.0 * s, 20.8 * s, 21.6 * s], fill=fg)
    dr.ellipse([23.6 * s, 13.8 * s, 25.6 * s, 15.8 * s], fill=bg_inner)


def glyph_gallery(dr, s, fg, bg_inner):
    # Rounded photo card with sun & mountain
    dr.rounded_rectangle([8.5 * s, 9.5 * s, 27.5 * s, 26.5 * s], radius=3.0 * s, fill=fg)
    dr.rounded_rectangle([10.5 * s, 11.5 * s, 25.5 * s, 24.5 * s], radius=1.6 * s, fill=bg_inner)
    # Sun
    dr.ellipse([12.4 * s, 13.2 * s, 16.4 * s, 17.2 * s], fill=fg)
    # Mountains
    dr.polygon([(11.2 * s, 24.2 * s), (16.4 * s, 18.2 * s), (21.2 * s, 24.2 * s)], fill=fg)
    dr.polygon([(16.8 * s, 24.2 * s), (21.5 * s, 16.2 * s), (25.2 * s, 24.2 * s)], fill=fg)


def glyph_clock(dr, s, fg, bg_inner):
    dr.ellipse([8.5 * s, 8.5 * s, 27.5 * s, 27.5 * s], fill=fg)
    dr.ellipse([10.8 * s, 10.8 * s, 25.2 * s, 25.2 * s], fill=bg_inner)
    dr.line([(18.0 * s, 18.0 * s), (18.0 * s, 12.6 * s)], fill=fg, width=int(2.1 * s))
    dr.line([(18.0 * s, 18.0 * s), (22.3 * s, 20.3 * s)], fill=fg, width=int(2.1 * s))
    dr.ellipse([16.8 * s, 16.8 * s, 19.2 * s, 19.2 * s], fill=fg)


def glyph_calculator(dr, s, fg, bg_inner):
    dr.rounded_rectangle([9.0 * s, 8.5 * s, 27.0 * s, 27.5 * s], radius=3.0 * s, fill=fg)
    # 4 mini operator quadrants
    dr.line([(12.2 * s, 13.8 * s), (16.2 * s, 13.8 * s)], fill=bg_inner, width=int(1.8 * s))
    dr.line([(14.2 * s, 11.8 * s), (14.2 * s, 15.8 * s)], fill=bg_inner, width=int(1.8 * s))
    dr.line([(19.8 * s, 13.8 * s), (23.8 * s, 13.8 * s)], fill=bg_inner, width=int(1.8 * s))
    # Multiply X
    dr.line([(12.4 * s, 20.2 * s), (16.0 * s, 23.8 * s)], fill=bg_inner, width=int(1.7 * s))
    dr.line([(16.0 * s, 20.2 * s), (12.4 * s, 23.8 * s)], fill=bg_inner, width=int(1.7 * s))
    # Equals
    dr.line([(19.8 * s, 20.7 * s), (23.8 * s, 20.7 * s)], fill=bg_inner, width=int(1.6 * s))
    dr.line([(19.8 * s, 23.3 * s), (23.8 * s, 23.3 * s)], fill=bg_inner, width=int(1.6 * s))


def glyph_settings(dr, s, fg, bg_inner):
    cx, cy = 18.0 * s, 18.0 * s
    for i in range(8):
        ang = math.radians(i * 45)
        tx = cx + math.cos(ang) * 7.6 * s
        ty = cy + math.sin(ang) * 7.6 * s
        dr.ellipse([tx - 2.3 * s, ty - 2.3 * s, tx + 2.3 * s, ty + 2.3 * s], fill=fg)
    dr.ellipse([cx - 7.3 * s, cy - 7.3 * s, cx + 7.3 * s, cy + 7.3 * s], fill=fg)
    dr.ellipse([cx - 3.6 * s, cy - 3.6 * s, cx + 3.6 * s, cy + 3.6 * s], fill=bg_inner)


def glyph_downloads(dr, s, fg, bg_inner):
    # Down arrow + tray
    dr.rounded_rectangle([16.0 * s, 8.8 * s, 20.0 * s, 17.8 * s], radius=1.2 * s, fill=fg)
    dr.polygon([(11.5 * s, 15.8 * s), (24.5 * s, 15.8 * s), (18.0 * s, 22.8 * s)], fill=fg)
    dr.rounded_rectangle([9.2 * s, 23.6 * s, 26.8 * s, 26.6 * s], radius=1.4 * s, fill=fg)


def glyph_calendar(dr, s, fg, bg_inner):
    dr.rounded_rectangle([9.0 * s, 10.5 * s, 27.0 * s, 27.0 * s], radius=2.6 * s, fill=fg)
    dr.rounded_rectangle([12.6 * s, 8.0 * s, 15.2 * s, 12.6 * s], radius=1.1 * s, fill=fg)
    dr.rounded_rectangle([20.8 * s, 8.0 * s, 23.4 * s, 12.6 * s], radius=1.1 * s, fill=fg)
    dr.rounded_rectangle([11.2 * s, 14.2 * s, 24.8 * s, 24.8 * s], radius=1.3 * s, fill=bg_inner)
    # Minimal date grid dots inside
    for row in (16.5, 20.0, 23.2):
        for col in (13.6, 18.0, 22.4):
            dr.ellipse([(col - 1.0) * s, (row - 1.0) * s, (col + 1.0) * s, (row + 1.0) * s], fill=fg)


def glyph_email(dr, s, fg, bg_inner):
    dr.rounded_rectangle([8.2 * s, 11.2 * s, 27.8 * s, 24.8 * s], radius=2.6 * s, fill=fg)
    dr.line([(9.6 * s, 12.8 * s), (18.0 * s, 19.0 * s), (26.4 * s, 12.8 * s)], fill=bg_inner, width=int(2.1 * s), joint="curve")


def glyph_music(dr, s, fg, bg_inner):
    dr.rounded_rectangle([19.0 * s, 9.2 * s, 21.8 * s, 22.8 * s], radius=0.8 * s, fill=fg)
    dr.rounded_rectangle([19.0 * s, 9.2 * s, 26.2 * s, 12.6 * s], radius=1.2 * s, fill=fg)
    dr.ellipse([11.8 * s, 19.2 * s, 21.6 * s, 26.8 * s], fill=fg)


def glyph_recorder(dr, s, fg, bg_inner):
    dr.rounded_rectangle([14.2 * s, 8.8 * s, 21.8 * s, 19.5 * s], radius=3.8 * s, fill=fg)
    dr.arc([11.2 * s, 12.6 * s, 24.8 * s, 22.8 * s], start=0, end=180, fill=fg, width=int(2.0 * s))
    dr.line([(18.0 * s, 22.8 * s), (18.0 * s, 26.6 * s)], fill=fg, width=int(2.0 * s))
    dr.line([(14.0 * s, 26.6 * s), (22.0 * s, 26.6 * s)], fill=fg, width=int(2.0 * s))


def glyph_launcher(dr, s, fg, bg_inner):
    # Clean 2x2 Material grid dots
    for x in (11.5, 19.5):
        for y in (11.5, 19.5):
            dr.rounded_rectangle([x * s, y * s, (x + 5.2) * s, (y + 5.2) * s], radius=1.6 * s, fill=fg)


APP_ICONS = {
    "phone":      (glyph_phone,      (0x34, 0xA8, 0x53), (0x1B, 0x7A, 0x3A)),
    "contacts":   (glyph_contacts,   (0x42, 0x85, 0xF4), (0x21, 0x5B, 0xC4)),
    "messaging":  (glyph_messaging,  (0x26, 0xC6, 0xDA), (0x0E, 0x87, 0x9C)),
    "browser":    (glyph_browser,    (0x4F, 0xC3, 0xF7), (0x1E, 0x88, 0xE5)),
    "camera":     (glyph_camera,     (0x8E, 0x6F, 0xE8), (0x54, 0x3B, 0x9E)),
    "gallery":    (glyph_gallery,    (0xFF, 0x8A, 0x50), (0xD8, 0x43, 0x15)),
    "clock":      (glyph_clock,      (0xB3, 0x9D, 0xDB), (0x67, 0x3A, 0xB7)),
    "calculator": (glyph_calculator, (0x5C, 0x9E, 0xFF), (0x29, 0x62, 0xFF)),
    "settings":   (glyph_settings,   (0x78, 0x86, 0x96), (0x45, 0x5A, 0x64)),
    "downloads":  (glyph_downloads,  (0x66, 0xBB, 0x6A), (0x2E, 0x7D, 0x32)),
    "calendar":   (glyph_calendar,   (0x64, 0xB5, 0xF6), (0x19, 0x76, 0xD2)),
    "email":      (glyph_email,      (0xEF, 0x53, 0x50), (0xC6, 0x28, 0x28)),
    "music":      (glyph_music,      (0xF0, 0x62, 0x92), (0xC2, 0x18, 0x5B)),
    "recorder":   (glyph_recorder,   (0xFF, 0xCA, 0x28), (0xF5, 0x7F, 0x17)),
}


def make_full_icon(painter, c_top, c_bot):
    im, dr, s = canvas()
    bg_fill(dr, s, c_top, c_bot)
    mid = ((c_top[0] + c_bot[0]) // 2, (c_top[1] + c_bot[1]) // 2, (c_top[2] + c_bot[2]) // 2, 255)
    painter(dr, s, WHITE, mid)
    return finish(im, quantize_colors=0)


def make_mono_icon(painter):
    """Pure white alpha glyph mask; holes cut out cleanly to transparent alpha."""
    im, dr, s = canvas()
    painter(dr, s, WHITE, TRANSPARENT)
    return finish(im, quantize_colors=0)


# ─── Curated 240x320 Dark Material You Abstract Wallpapers ───────────────────

def make_wallpaper(palette_name, base_top, base_bot, glow1, glow2, arc1, arc2, arc3):
    W, H = 240, 320
    im = Image.new("RGBA", (W, H), base_top + (255,))
    dr = ImageDraw.Draw(im)

    # Smooth vertical gradient base
    for y in range(H):
        t = y / float(H - 1)
        r = int(base_top[0] + (base_bot[0] - base_top[0]) * t)
        g = int(base_top[1] + (base_bot[1] - base_top[1]) * t)
        b = int(base_top[2] + (base_bot[2] - base_top[2]) * t)
        dr.line([(0, y), (W, y)], fill=(r, g, b, 255))

    # Soft blurred radial ambient glows
    glow_layer = Image.new("RGBA", (W, H), TRANSPARENT)
    gd = ImageDraw.Draw(glow_layer)
    gd.ellipse([-55, -20, 210, 215], fill=glow1)
    gd.ellipse([60, 125, 315, 360], fill=glow2)
    glow_layer = glow_layer.filter(ImageFilter.GaussianBlur(radius=34))
    im = Image.alpha_composite(im, glow_layer)

    # Clean sweeping Material You abstract organic arcs
    shape_layer = Image.new("RGBA", (W * 2, H * 2), TRANSPARENT)
    sd = ImageDraw.Draw(shape_layer)
    sd.pieslice([-220, 260, 560, 920], start=200, end=355, fill=arc1)
    sd.ellipse([210, -140, 680, 310], fill=arc2)
    sd.ellipse([-130, 170, 290, 560], outline=arc3, width=3)
    sd.arc([95, 110, 520, 520], start=130, end=270, fill=arc3, width=2)
    shape_layer = shape_layer.resize((W, H), Image.LANCZOS)
    im = Image.alpha_composite(im, shape_layer)

    rgb = im.convert("RGB")
    # Save compact PNG (adaptive 96-color palette keeps file < 22 KB with crisp gradients)
    q = rgb.quantize(colors=96, method=Image.MEDIANCUT, dither=Image.FLOYDSTEINBERG)
    buf = io.BytesIO()
    q.save(buf, format="PNG", optimize=True, compress_level=9)
    data = buf.getvalue()
    if len(data) > 29000:
        q = rgb.quantize(colors=64, method=Image.MEDIANCUT, dither=Image.NONE)
        buf = io.BytesIO()
        q.save(buf, format="PNG", optimize=True, compress_level=9)
        data = buf.getvalue()
    return data


def main():
    if len(sys.argv) < 2:
        print("Usage: gen_launcher_assets.py <out_res_dir>")
        sys.exit(1)
    out_res = sys.argv[1]
    ldpi = os.path.join(out_res, "drawable-ldpi")
    nodpi = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(ldpi, exist_ok=True)
    os.makedirs(nodpi, exist_ok=True)

    icon_count = 0
    for name, (painter, c_top, c_bot) in sorted(APP_ICONS.items()):
        with open(os.path.join(ldpi, f"ic_app_{name}.png"), "wb") as f:
            f.write(make_full_icon(painter, c_top, c_bot))
        with open(os.path.join(ldpi, f"ic_mono_{name}.png"), "wb") as f:
            f.write(make_mono_icon(painter))
        icon_count += 1

    # Launcher's own icon
    with open(os.path.join(ldpi, "ic_launcher.png"), "wb") as f:
        f.write(make_full_icon(glyph_launcher, (0xD0, 0xBC, 0xFF), (0x4F, 0x37, 0x8B)))

    # 3 curated dark Material You abstract wallpapers (< 30 KB PNG each)
    wps = {
        "wp_pixel_lavender.png": make_wallpaper(
            "lavender",
            (0x0E, 0x0B, 0x16), (0x1B, 0x14, 0x2B),
            (0x88, 0x62, 0xD8, 0x66), (0xD0, 0xBC, 0xFF, 0x48),
            (0x2F, 0x23, 0x4E, 0x99), (0xD0, 0xBC, 0xFF, 0x22), (0xD0, 0xBC, 0xFF, 0x38),
        ),
        "wp_pixel_blue.png": make_wallpaper(
            "blue",
            (0x08, 0x0F, 0x1C), (0x12, 0x21, 0x3A),
            (0x3B, 0x7A, 0xD6, 0x68), (0x8A, 0xB4, 0xF8, 0x42),
            (0x18, 0x31, 0x57, 0x9C), (0x8A, 0xB4, 0xF8, 0x24), (0x8A, 0xB4, 0xF8, 0x38),
        ),
        "wp_midnight_slate.png": make_wallpaper(
            "slate",
            (0x0A, 0x0C, 0x10), (0x16, 0x1C, 0x22),
            (0x3B, 0x6E, 0x6C, 0x52), (0x7D, 0xD9, 0xB2, 0x28),
            (0x1E, 0x27, 0x2E, 0xA8), (0x9A, 0xB4, 0xC2, 0x1E), (0x7D, 0xD9, 0xB2, 0x32),
        ),
    }

    wp_sizes = []
    for fname, data in wps.items():
        with open(os.path.join(nodpi, fname), "wb") as f:
            f.write(data)
        wp_sizes.append(f"{fname}={len(data)}B")

    print(f"GEN_LAUNCHER_ASSETS_OK icons={icon_count}*2+1 wps=[{', '.join(wp_sizes)}]")


if __name__ == "__main__":
    main()
