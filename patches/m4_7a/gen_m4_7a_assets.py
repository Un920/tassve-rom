#!/usr/bin/env python3
"""
Milestone 4.7A Asset Generator (resvg-py + Official Google Material Symbols Rounded 24px SVGs).
Rasterizes authentic Material Symbols Rounded SVGs cached in artifacts/m4_assets/icons_ms_rounded/
into crisp pixel-snapped assets across ALL density buckets in SystemUI.apk:
  - Status bar icons (drawable-mdpi, hdpi, xhdpi, ldrtl-mdpi, ldrtl-hdpi, ldrtl-xhdpi)
  - Quick Settings / footer / M3 dialog icons (drawable-mdpi, hdpi, xhdpi)
"""
import io
import os
import sys
import resvg_py
from PIL import Image

SVG_DIR = sys.argv[1]
OUT_DIR = sys.argv[2]


def load_svg_colored(name, style, color_hex):
    path = os.path.join(SVG_DIR, f"{name}_{style}.svg")
    if not os.path.exists(path):
        raise FileNotFoundError(f"Missing official SVG: {path}")
    raw = open(path, "r", encoding="utf-8").read()
    # Inject fill color cleanly on <svg ...> so resvg renders exact requested ink
    raw = raw.replace("<path ", f'<path fill="{color_hex}" ')
    return raw


def render_svg_icon(name, style, size, color="#FFFFFF", pad_frac=0.06):
    inner = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    svg = load_svg_colored(name, style, color)
    png_bytes = resvg_py.svg_to_bytes(svg_string=svg, width=inner, height=inner)
    img = Image.open(io.BytesIO(png_bytes)).convert("RGBA")
    if inner == size:
        return img
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    ox = (size - inner) // 2
    oy = (size - inner) // 2
    canvas.alpha_composite(img, (ox, oy))
    return canvas


def tint_alpha(img, alpha_mult):
    out = img.copy()
    px = out.load()
    w, h = out.size
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a:
                px[x, y] = (r, g, b, int(a * alpha_mult))
    return out


def render_signal_level(level, size):
    """Official Material Symbols Rounded cellular signal with dim full track."""
    full = render_svg_icon("signal_cellular_4_bar", "default", size, "#FFFFFF", pad_frac=0.08)
    out = tint_alpha(full, 0.34)
    if level >= 4:
        return full
    if level > 0:
        # Use official stepped signal SVG for levels 1..3
        fg = render_svg_icon(f"signal_cellular_{level}_bar", "default", size, "#FFFFFF", pad_frac=0.08)
        out.alpha_composite(fg)
    return out


def render_wifi_level(level, size):
    """Official Material Symbols Rounded Wi-Fi fan with dim full track."""
    full = render_svg_icon("wifi", "default", size, "#FFFFFF", pad_frac=0.06)
    if level >= 4:
        return full
    out = tint_alpha(full, 0.34)
    if level == 3:
        fg = render_svg_icon("network_wifi_3_bar", "default", size, "#FFFFFF", pad_frac=0.06)
        out.alpha_composite(fg)
    elif level == 2:
        fg = render_svg_icon("network_wifi_2_bar", "default", size, "#FFFFFF", pad_frac=0.06)
        out.alpha_composite(fg)
    elif level == 1:
        fg = render_svg_icon("network_wifi_1_bar", "default", size, "#FFFFFF", pad_frac=0.06)
        out.alpha_composite(fg)
    return out


def save_png(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)


def main():
    # Status bar icons across ALL buckets present in SystemUI.apk
    # 120 dpi = 0.75x of mdpi (160 dpi), so 16px mdpi -> 12px exact on screen!
    sb_buckets = [
        ("drawable-mdpi", 16),
        ("drawable-hdpi", 24),
        ("drawable-xhdpi", 32),
        ("drawable-ldrtl-mdpi", 16),
        ("drawable-ldrtl-hdpi", 24),
        ("drawable-ldrtl-xhdpi", 32),
    ]
    wifi_buckets = [
        ("drawable-mdpi", 16),
        ("drawable-hdpi", 24),
        ("drawable-xhdpi", 32),
    ]

    count = 0
    for bucket, sz in sb_buckets:
        d = os.path.join(OUT_DIR, "res", bucket)
        for lvl in range(5):
            img = render_signal_level(lvl, sz)
            save_png(img, os.path.join(d, f"stat_sys_signal_{lvl}.png"))
            save_png(img, os.path.join(d, f"stat_sys_signal_{lvl}_fully.png"))
            count += 2
        save_png(render_svg_icon("signal_cellular_off", "default", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_signal_null.png"))
        save_png(render_svg_icon("airplanemode_active", "default", sz, "#FFFFFF", 0.06),
                 os.path.join(d, "stat_sys_signal_flightmode.png"))
        save_png(render_svg_icon("volume_off", "fill1", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_ringer_silent.png"))
        save_png(render_svg_icon("vibration", "fill1", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_ringer_vibrate.png"))
        count += 4

    for bucket, sz in wifi_buckets:
        d = os.path.join(OUT_DIR, "res", bucket)
        for lvl in range(5):
            img = render_wifi_level(lvl, sz)
            save_png(img, os.path.join(d, f"stat_sys_wifi_signal_{lvl}.png"))
            save_png(img, os.path.join(d, f"stat_sys_wifi_signal_{lvl}_fully.png"))
            count += 2
        save_png(render_svg_icon("wifi_off", "default", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_wifi_signal_null.png"))
        save_png(render_svg_icon("alarm", "fill1", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_alarm.png"))
        save_png(render_svg_icon("bluetooth", "default", sz, "#FFFFFF", 0.08),
                 os.path.join(d, "stat_sys_data_bluetooth.png"))
        save_png(render_svg_icon("bluetooth_connected", "default", sz, "#D0BCFF", 0.08),
                 os.path.join(d, "stat_sys_data_bluetooth_connected.png"))
        count += 4

    # Quick Settings, Footer, Brightness Sun, and M3 Dialog icons (pure white alpha masks)
    qs_icons = {
        "mp_ic_wifi": ("wifi", "default"),
        "mp_ic_wifi_off": ("wifi_off", "default"),
        "mp_ic_data": ("swap_vert", "default"),
        "mp_ic_data_off": ("signal_cellular_off", "default"),
        "mp_ic_sound_on": ("volume_up", "fill1"),
        "mp_ic_sound_vibrate": ("vibration", "fill1"),
        "mp_ic_sound_silent": ("volume_off", "fill1"),
        "mp_ic_rotate": ("screen_rotation", "default"),
        "mp_ic_rotate_off": ("screen_lock_rotation", "default"),
        "mp_ic_bt": ("bluetooth", "default"),
        "mp_ic_bt_off": ("bluetooth_disabled", "default"),
        "mp_ic_airplane": ("airplanemode_active", "default"),
        "mp_ic_battery": ("battery_saver", "default"),
        "mp_ic_battery_chg": ("battery_charging_full", "fill1"),
        "mp_ic_settings": ("settings", "fill1"),
        "mp_ic_power": ("power_settings_new", "default"),
        "mp_ic_sun": ("light_mode", "fill1"),
        "mp_ic_dark": ("dark_mode", "fill1"),
        "mp_ic_edit": ("edit", "fill1"),
        "mp_ic_close": ("close", "default"),
        "mp_ic_clear": ("delete", "default"),
        "mp_ic_lock": ("lock", "fill1"),
        "mp_ic_up": ("keyboard_arrow_up", "default"),
        "mp_ic_down": ("keyboard_arrow_down", "default"),
    }
    for bucket, sz in [("drawable-mdpi", 24), ("drawable-hdpi", 36), ("drawable-xhdpi", 48)]:
        d = os.path.join(OUT_DIR, "res", bucket)
        for fname, (svg_name, style) in qs_icons.items():
            img = render_svg_icon(svg_name, style, sz, "#FFFFFF", pad_frac=0.04)
            save_png(img, os.path.join(d, f"{fname}.png"))
            count += 1

    print(f"M4_7A_ASSETS_OK count={count}")


if __name__ == "__main__":
    main()
