#!/usr/bin/env python3
"""Generate crisp 120 dpi Material Symbols Rounded style PNG & compiled .9.png assets
for SystemUI.apk and Keyguard.apk (Milestone 4.2 — Mini Pixel).

Reuses M4.1's verified big-endian binary `npTc` 9-patch chunk encoder.
All tintable QS icons are pure white alpha masks so MiniPixelController can
recolor them dynamically via ImageView.setColorFilter() on theme broadcasts.
"""
import io
import math
import os
import struct
import sys
import zipfile
import zlib
from PIL import Image, ImageDraw, ImageFont

# Palette (docs/m4_design_system.md)
OLED_BLACK    = (0x00, 0x00, 0x00, 0xFF)
SURFACE_CARD  = (0x1D, 0x1B, 0x24, 0xFF)
SURFACE_PRESS = (0x2B, 0x29, 0x33, 0xFF)
OUTLINE       = (0x3A, 0x37, 0x46, 0xFF)
HANDLE_GRAY   = (0x6E, 0x69, 0x7A, 0xFF)
ACCENT        = (0xD0, 0xBC, 0xFF, 0xFF)
ACCENT_ON     = (0x38, 0x1E, 0x72, 0xFF)
WHITE         = (0xFF, 0xFF, 0xFF, 0xFF)
WHITE_DIM     = (0xFF, 0xFF, 0xFF, 0x55)
TRANSPARENT   = (0x00, 0x00, 0x00, 0x00)
NO_COLOR      = 0x00000001
TRANS_COLOR   = 0x00000000


def rgba_u32(c):
    r, g, b, a = c
    return (a << 24) | (r << 16) | (g << 8) | b


def make_nptc(xdivs, ydivs, pad, colors):
    nx, ny, nc = len(xdivs), len(ydivs), len(colors)
    b = struct.pack('<BBBB', 0, nx, ny, nc) + struct.pack('>II', 0, 0)
    b += struct.pack('>IIII', *pad) + struct.pack('>I', 0)
    b += struct.pack(f'>{nx}I', *xdivs) + struct.pack(f'>{ny}I', *ydivs) + struct.pack(f'>{nc}I', *colors)
    return b


def png_bytes(img, nptc=None, quantize=True):
    buf = io.BytesIO()
    img.save(buf, format='PNG', optimize=True, compress_level=9)
    raw = buf.getvalue()
    if quantize and img.mode == 'RGBA':
        q = img.quantize(colors=48, method=Image.FASTOCTREE, dither=Image.NONE)
        qb = io.BytesIO()
        q.save(qb, format='PNG', optimize=True, compress_level=9)
        if len(qb.getvalue()) < len(raw):
            raw = qb.getvalue()
    if nptc is None:
        return raw
    out = bytearray(raw[:8])
    pos = 8
    done = False
    while pos < len(raw):
        clen = struct.unpack_from('>I', raw, pos)[0]
        ctype = raw[pos + 4:pos + 8]
        end = pos + 12 + clen
        if not done and ctype == b'IDAT':
            crc = zlib.crc32(b'npTc' + nptc) & 0xFFFFFFFF
            out += struct.pack('>I', len(nptc)) + b'npTc' + nptc + struct.pack('>I', crc)
            done = True
        out += raw[pos:end]
        pos = end
    return bytes(out)


def ss(w, h, s=4):
    im = Image.new('RGBA', (w * s, h * s), TRANSPARENT)
    return im, ImageDraw.Draw(im), s


def done(im, w, h):
    return im.resize((w, h), Image.LANCZOS)


def rounded_9p(w, h, fill, border=None, border_px=1, radius=10, inset=(0, 0, 0, 0), pad=(6, 6, 6, 6), xdivs=None, ydivs=None):
    im, dr, s = ss(w, h)
    l, t, r, b = [v * s for v in inset]
    dr.rounded_rectangle([l, t, w * s - r - 1, h * s - b - 1], radius=radius * s, fill=fill, outline=border, width=border_px * s if border else 0)
    out = done(im, w, h)
    if xdivs is None:
        xdivs = [min(w // 2 - 1, radius + inset[0] + 1), max(w // 2 + 1, w - radius - inset[2] - 1)]
    if ydivs is None:
        ydivs = [min(h // 2 - 1, radius + inset[1] + 1), max(h // 2 + 1, h - radius - inset[3] - 1)]
    colors = [NO_COLOR] * 9
    colors[4] = rgba_u32(fill)
    return png_bytes(out, make_nptc(xdivs, ydivs, pad, colors))


# ─── Status Bar Icons (Pixel / Material Symbols Rounded) ───────────────────

def draw_signal_triangle(level, w=19, h=18, null_icon=False):
    im, dr, s = ss(w, h)
    x0, y0, x1, y1 = 2 * s, 3 * s, (w - 2) * s, (h - 2) * s
    tri = [(x0, y1), (x1, y0), (x1, y1)]
    if null_icon:
        dr.polygon(tri, outline=WHITE_DIM, width=int(1.4 * s))
        dr.line([(x0 + 2 * s, y0 + 2 * s), (x1 - 2 * s, y1 - 2 * s)], fill=WHITE_DIM, width=int(1.5 * s))
        return png_bytes(done(im, w, h))
    # Full faint triangle base
    dr.polygon(tri, fill=WHITE_DIM)
    if level > 0:
        frac = min(1.0, level / 4.0)
        clip_x = x0 + (x1 - x0) * frac
        # Build filled sub-polygon clipped at clip_x
        top_y = y1 - (y1 - y0) * frac
        fill_poly = [(x0, y1), (clip_x, top_y), (clip_x, y1)]
        dr.polygon(fill_poly, fill=WHITE)
    return png_bytes(done(im, w, h))


def draw_wifi_wedge(level, w=20, h=18, null_icon=False):
    im, dr, s = ss(w, h)
    cx, cy = w * s / 2.0, (h - 2.5) * s
    def fan(r, col):
        dr.pieslice([cx - r, cy - r, cx + r, cy + r], start=226, end=314, fill=col)
    fan(12.8 * s, WHITE_DIM)
    if level > 0:
        radii = [0, 4.2, 7.2, 10.0, 12.8]
        fan(radii[min(4, level)] * s, WHITE)
    if null_icon:
        dr.line([((w - 5) * s, 3 * s), ((w - 2) * s, 6 * s)], fill=WHITE, width=int(1.5 * s))
        dr.line([((w - 2) * s, 3 * s), ((w - 5) * s, 6 * s)], fill=WHITE, width=int(1.5 * s))
    return png_bytes(done(im, w, h))


def draw_badge_text(txt, w=20, h=18):
    im, dr, s = ss(w, h)
    font_path = r'C:\Users\Un9\Desktop\GT-S5570I\artifacts\m4_assets\fonts\pjs\PlusJakartaSans-Bold.ttf'
    try:
        fnt = ImageFont.truetype(font_path, int(8.2 * s))
    except Exception:
        fnt = ImageFont.load_default()
    # Place crisp small badge at top-left like Pixel status bar
    dr.text((1 * s, 1 * s), txt, font=fnt, fill=WHITE)
    return png_bytes(done(im, w, h))


def draw_airplane(w=19, h=18, col=WHITE):
    im, dr, s = ss(w, h)
    cx, cy = w * s / 2.0, h * s / 2.0
    u = min(w, h) * s / 18.0
    # Sleek simplified Material airplane pointing up-right
    dr.line([(cx - 5*u, cy + 5*u), (cx + 5*u, cy - 5*u)], fill=col, width=int(2.1*u))
    dr.polygon([(cx - 5.5*u, cy - 1.5*u), (cx + 2*u, cy - 1*u), (cx - 1*u, cy + 2*u)], fill=col)
    dr.polygon([(cx + 1.5*u, cy + 5.5*u), (cx + 1*u, cy - 2*u), (cx - 2*u, cy + 1*u)], fill=col)
    dr.line([(cx - 5.5*u, cy + 3*u), (cx - 3*u, cy + 5.5*u)], fill=col, width=int(1.5*u))
    return png_bytes(done(im, w, h))


# ─── Material Symbols Rounded White-Mask Icons (24x24, tintable live!) ─────

def sym_wifi(on=True, w=24, h=24):
    im, dr, s = ss(w, h)
    cx, cy = 12 * s, 18.5 * s
    col = WHITE
    for r in (13.5, 9.2, 5.0):
        dr.arc([cx - r*s, cy - r*s, cx + r*s, cy + r*s], start=224, end=316, fill=col, width=int(2.0*s))
    dr.ellipse([cx - 1.6*s, cy - 2.2*s, cx + 1.6*s, cy + 1.0*s], fill=col)
    if not on:
        dr.line([(4*s, 4*s), (20*s, 20*s)], fill=col, width=int(2.0*s))
    return png_bytes(done(im, w, h))


def sym_data(on=True, w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    # Clean Material swap_vert / mobile data arrows
    dr.line([(8.5*s, 6*s), (8.5*s, 17*s)], fill=col, width=int(2.0*s))
    dr.line([(5.5*s, 9*s), (8.5*s, 6*s), (11.5*s, 9*s)], fill=col, width=int(2.0*s), joint='curve')
    dr.line([(15.5*s, 18*s), (15.5*s, 7*s)], fill=col, width=int(2.0*s))
    dr.line([(12.5*s, 15*s), (15.5*s, 18*s), (18.5*s, 15*s)], fill=col, width=int(2.0*s), joint='curve')
    if not on:
        dr.line([(4*s, 4*s), (20*s, 20*s)], fill=col, width=int(2.0*s))
    return png_bytes(done(im, w, h))


def sym_sound(mode='on', w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    # Speaker body
    dr.polygon([(5*s, 9.5*s), (9*s, 9.5*s), (13.5*s, 5.5*s), (13.5*s, 18.5*s), (9*s, 14.5*s), (5*s, 14.5*s)], fill=col)
    if mode == 'on':
        dr.arc([11.5*s, 8.5*s, 17.5*s, 15.5*s], start=300, end=60, fill=col, width=int(1.8*s))
        dr.arc([10.0*s, 6.0*s, 20.5*s, 18.0*s], start=305, end=55, fill=col, width=int(1.8*s))
    elif mode == 'vibrate':
        dr.line([(17*s, 8*s), (18.8*s, 10*s), (17*s, 12*s), (18.8*s, 14*s), (17*s, 16*s)], fill=col, width=int(1.7*s), joint='curve')
    else:
        dr.line([(16*s, 9*s), (20.5*s, 15*s)], fill=col, width=int(1.9*s))
        dr.line([(20.5*s, 9*s), (16*s, 15*s)], fill=col, width=int(1.9*s))
    return png_bytes(done(im, w, h))


def sym_rotate(w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    dr.arc([5*s, 5*s, 19*s, 19*s], start=45, end=315, fill=col, width=int(2.0*s))
    # Arrowhead at ~315deg
    dr.polygon([(14.5*s, 4.2*s), (19.5*s, 6.8*s), (15.0*s, 9.2*s)], fill=col)
    return png_bytes(done(im, w, h))


def sym_bt(on=True, w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    pts = [(7.5*s, 8*s), (16.5*s, 16*s), (12*s, 20*s), (12*s, 4*s), (16.5*s, 8*s), (7.5*s, 16*s)]
    dr.line(pts, fill=col, width=int(1.9*s), joint='curve')
    if not on:
        dr.line([(4*s, 4*s), (20*s, 20*s)], fill=col, width=int(2.0*s))
    return png_bytes(done(im, w, h))


def sym_airplane(w=24, h=24):
    return draw_airplane(w, h, WHITE)


def sym_battery(w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    dr.rounded_rectangle([7.5*s, 5.5*s, 16.5*s, 20.5*s], radius=2.0*s, outline=col, width=int(1.8*s))
    dr.rounded_rectangle([10*s, 3.2*s, 14*s, 5.8*s], radius=1.0*s, fill=col)
    dr.rounded_rectangle([9.8*s, 11.5*s, 14.2*s, 18.2*s], radius=0.8*s, fill=col)
    return png_bytes(done(im, w, h))


def sym_settings(w=24, h=24):
    im, dr, s = ss(w, h)
    cx, cy = w * s / 2.0, h * s / 2.0
    u = min(w, h) * s / 24.0
    col = WHITE
    for i in range(8):
        ang = math.radians(i * 45)
        x = cx + math.cos(ang) * 7.2 * u
        y = cy + math.sin(ang) * 7.2 * u
        dr.ellipse([x - 2.1*u, y - 2.1*u, x + 2.1*u, y + 2.1*u], fill=col)
    dr.ellipse([cx - 6.8*u, cy - 6.8*u, cx + 6.8*u, cy + 6.8*u], fill=col)
    dr.ellipse([cx - 3.3*u, cy - 3.3*u, cx + 3.3*u, cy + 3.3*u], fill=TRANSPARENT)
    return png_bytes(done(im, w, h))


def sym_power(w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    dr.arc([5.2*s, 5.8*s, 18.8*s, 19.4*s], start=310, end=230, fill=col, width=int(2.1*s))
    dr.line([(12*s, 3.8*s), (12*s, 11.8*s)], fill=col, width=int(2.1*s))
    return png_bytes(done(im, w, h))


def sym_sun(w=24, h=24):
    im, dr, s = ss(w, h)
    cx, cy = 12*s, 12*s
    col = WHITE
    dr.ellipse([cx - 4.2*s, cy - 4.2*s, cx + 4.2*s, cy + 4.2*s], fill=col)
    for i in range(8):
        ang = math.radians(i * 45)
        x0, y0 = cx + math.cos(ang) * 6.5 * s, cy + math.sin(ang) * 6.5 * s
        x1, y1 = cx + math.cos(ang) * 9.3 * s, cy + math.sin(ang) * 9.3 * s
        dr.line([(x0, y0), (x1, y1)], fill=col, width=int(1.9*s))
    return png_bytes(done(im, w, h))


def sym_clear(w=24, h=24):
    im, dr, s = ss(w, h)
    col = WHITE
    for i, y in enumerate((8, 12, 16)):
        dr.line([(5*s + i*2*s, y*s), (15*s + i*2*s, y*s)], fill=col, width=int(2.0*s))
    return png_bytes(done(im, w, h))


def sym_alarm(w=18, h=18):
    im, dr, s = ss(w, h)
    col = WHITE
    dr.ellipse([3*s, 4*s, 15*s, 16*s], outline=col, width=int(1.6*s))
    dr.line([(9*s, 7*s), (9*s, 10.5*s), (11.5*s, 12*s)], fill=col, width=int(1.5*s), joint='curve')
    dr.line([(3*s, 3.5*s), (5.5*s, 2*s)], fill=col, width=int(1.5*s))
    dr.line([(15*s, 3.5*s), (12.5*s, 2*s)], fill=col, width=int(1.5*s))
    return png_bytes(done(im, w, h))


def sym_lock_circle(unlocked=False, pressed=False, size=108):
    im, dr, s = ss(size, size, 2)
    cx, cy = size * s / 2.0, size * s / 2.0
    if pressed:
        dr.ellipse([10*s, 10*s, 98*s, 98*s], fill=(0xD0, 0xBC, 0xFF, 0x44))
        dr.ellipse([24*s, 24*s, 84*s, 84*s], fill=ACCENT, outline=(0xE8, 0xDD, 0xFF, 0xFF), width=2*s)
        fg = ACCENT_ON
    else:
        dr.ellipse([24*s, 24*s, 84*s, 84*s], fill=(0x1D, 0x1B, 0x24, 0xCC), outline=(0xF4, 0xEF, 0xF4, 0xB8), width=2*s)
        fg = WHITE
    # Minimalist Material Rounded padlock
    sh_y = 38*s if not unlocked else 34*s
    if not unlocked:
        dr.arc([44*s, sh_y, 64*s, sh_y + 20*s], start=180, end=0, fill=fg, width=int(3.2*s))
        dr.line([(44*s, sh_y + 10*s), (44*s, 54*s)], fill=fg, width=int(3.2*s))
        dr.line([(64*s, sh_y + 10*s), (64*s, 54*s)], fill=fg, width=int(3.2*s))
    else:
        dr.arc([48*s, sh_y, 68*s, sh_y + 20*s], start=180, end=330, fill=fg, width=int(3.2*s))
        dr.line([(48*s, sh_y + 10*s), (48*s, 54*s)], fill=fg, width=int(3.2*s))
    dr.rounded_rectangle([40*s, 51*s, 68*s, 72*s], radius=5*s, fill=fg)
    dr.ellipse([51.5*s, 58*s, 56.5*s, 63*s], fill=ACCENT if pressed else SURFACE_CARD)
    return png_bytes(done(im, size, size))


def make_handle_bar_9p(w=32, h=36, bar_col=HANDLE_GRAY):
    im, dr, s = ss(w, h)
    # OLED black bottom handle with tiny centered pill bar
    dr.rectangle([0, 0, w*s - 1, h*s - 1], fill=OLED_BLACK)
    dr.rounded_rectangle([4*s, 15*s, (w - 4)*s, 20*s], radius=2.5*s, fill=bar_col)
    out = done(im, w, h)
    return png_bytes(out, make_nptc([14, 18], [10, 26], (0, 0, 0, 0), [rgba_u32(OLED_BLACK)] * 9))


def make_solid_9p(w, h, col):
    im = Image.new('RGBA', (w, h), col)
    return png_bytes(im, make_nptc([w // 2, w // 2 + 1] if w > 2 else [0, w], [0, h], (0, 0, 0, 0), [rgba_u32(col)] * (3 if w > 2 else 1)))


def main():
    out_sysui = sys.argv[1]
    out_kg = sys.argv[2]
    os.makedirs(out_sysui, exist_ok=True)
    os.makedirs(out_kg, exist_ok=True)

    sysui = {}
    # Status bar signal bars (Pixel solid triangle)
    for lvl in range(5):
        if lvl == 0:
            sysui['res/drawable-mdpi/stat_sys_signal_0.png'] = draw_signal_triangle(0)
        sysui[f'res/drawable-mdpi/stat_sys_signal_{lvl}_fully.png'] = draw_signal_triangle(lvl)
    sysui['res/drawable-mdpi/stat_sys_signal_null.png'] = draw_signal_triangle(0, null_icon=True)
    sysui['res/drawable-mdpi/stat_sys_signal_flightmode.png'] = draw_airplane(19, 18)

    # Status bar Wi-Fi (Pixel solid rounded wedge)
    sysui['res/drawable-mdpi/stat_sys_wifi_signal_0.png'] = draw_wifi_wedge(0)
    for lvl in range(1, 5):
        sysui[f'res/drawable-mdpi/stat_sys_wifi_signal_{lvl}_fully.png'] = draw_wifi_wedge(lvl)
    sysui['res/drawable-mdpi/stat_sys_wifi_signal_null.png'] = draw_wifi_wedge(0, null_icon=True)

    # Data badges (preserve 3G routing; crisp Plus Jakarta Sans glyphs)
    for tag, txt in [('3g', '3G'), ('h', 'H'), ('e', 'E'), ('g', 'G'), ('1x', '1x'), ('roam', 'R'), ('4g', '3G'), ('lte', '3G')]:
        sysui[f'res/drawable-mdpi/stat_sys_data_fully_connected_{tag}.png'] = draw_badge_text(txt, 19 if tag in ('4g', 'lte') else 20, 18)

    # Misc status bar icons
    sysui['res/drawable-mdpi/stat_sys_alarm.png'] = sym_alarm(18, 18)
    sysui['res/drawable-mdpi/stat_sys_ringer_silent.png'] = sym_sound('silent', 20, 18)
    sysui['res/drawable-mdpi/stat_sys_ringer_vibrate.png'] = sym_sound('vibrate', 18, 18)
    sysui['res/drawable-mdpi/stat_sys_sync.png'] = sym_rotate(18, 18)
    sysui['res/drawable-mdpi/stat_sys_data_bluetooth.png'] = sym_bt(True, 12, 18)
    sysui['res/drawable-mdpi/stat_sys_data_bluetooth_connected.png'] = sym_bt(True, 12, 18)

    # Shade header legacy icons refreshed
    sysui['res/drawable-mdpi/ic_notify_clear_normal.png'] = sym_clear(32, 32)
    sysui['res/drawable-mdpi/ic_notify_settings_normal.png'] = sym_settings(32, 32)
    sysui['res/drawable-mdpi/ic_notify_quicksettings_normal.png'] = sym_settings(32, 32)
    sysui['res/drawable-mdpi/ic_notify_open_normal.png'] = sym_clear(33, 32)

    # New tintable Material Symbols Rounded icons for Mini Pixel 2-stage QS & footer (mp_ic_*)
    sysui['res/drawable-mdpi/mp_ic_wifi.png']          = sym_wifi(True)
    sysui['res/drawable-mdpi/mp_ic_wifi_off.png']      = sym_wifi(False)
    sysui['res/drawable-mdpi/mp_ic_data.png']          = sym_data(True)
    sysui['res/drawable-mdpi/mp_ic_data_off.png']      = sym_data(False)
    sysui['res/drawable-mdpi/mp_ic_sound_on.png']      = sym_sound('on')
    sysui['res/drawable-mdpi/mp_ic_sound_vibrate.png'] = sym_sound('vibrate')
    sysui['res/drawable-mdpi/mp_ic_sound_silent.png']  = sym_sound('silent')
    sysui['res/drawable-mdpi/mp_ic_rotate.png']        = sym_rotate()
    sysui['res/drawable-mdpi/mp_ic_bt.png']            = sym_bt(True)
    sysui['res/drawable-mdpi/mp_ic_bt_off.png']        = sym_bt(False)
    sysui['res/drawable-mdpi/mp_ic_airplane.png']      = sym_airplane()
    sysui['res/drawable-mdpi/mp_ic_battery.png']       = sym_battery()
    sysui['res/drawable-mdpi/mp_ic_settings.png']      = sym_settings()
    sysui['res/drawable-mdpi/mp_ic_power.png']         = sym_power()
    sysui['res/drawable-mdpi/mp_ic_sun.png']           = sym_sun()
    sysui['res/drawable-mdpi/mp_ic_clear.png']         = sym_clear()

    # Shade, notification card, handle & Recents 9-patches
    sysui['res/drawable-mdpi/notification_panel_bg.9.png'] = make_solid_9p(20, 2, OLED_BLACK)
    sysui['res/drawable-mdpi/status_bar_close_off.9.png']  = make_handle_bar_9p(32, 36, HANDLE_GRAY)
    sysui['res/drawable-mdpi/status_bar_close_on.9.png']   = make_handle_bar_9p(32, 36, ACCENT)
    sysui['res/drawable-mdpi/recents_thumbnail_bg.9.png']        = rounded_9p(14, 14, SURFACE_CARD, OUTLINE, 1, radius=5, pad=(2, 2, 2, 2))
    sysui['res/drawable-mdpi/recents_thumbnail_bg_normal.9.png'] = rounded_9p(14, 14, SURFACE_CARD, OUTLINE, 1, radius=5, pad=(2, 2, 2, 2))
    sysui['res/drawable-mdpi/recents_thumbnail_bg_press.9.png']  = rounded_9p(14, 14, (0xD0, 0xBC, 0xFF, 0x26), ACCENT, 1, radius=5, pad=(2, 2, 2, 2))
    sysui['res/drawable-mdpi/mp_notif_card.9.png']               = rounded_9p(28, 28, SURFACE_CARD, OUTLINE, 1, radius=11, inset=(6, 2, 6, 2), pad=(10, 6, 10, 6))
    sysui['res/drawable-mdpi/mp_notif_card_pressed.9.png']       = rounded_9p(28, 28, SURFACE_PRESS, ACCENT, 1, radius=11, inset=(6, 2, 6, 2), pad=(10, 6, 10, 6))

    # Write SystemUI assets
    for rel, data in sorted(sysui.items()):
        dst = os.path.join(out_sysui, rel.replace('/', os.sep))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        with open(dst, 'wb') as f:
            f.write(data)

    # Keyguard minimalist Pixel Lockscreen assets
    kg = {}
    kg['res/drawable-mdpi/ic_lockscreen_handle_normal.png']   = sym_lock_circle(unlocked=False, pressed=False)
    kg['res/drawable-mdpi/ic_lockscreen_handle_pressed.png']  = sym_lock_circle(unlocked=True, pressed=True)
    kg['res/drawable-mdpi/ic_lockscreen_unlock_normal.png']   = sym_lock_circle(unlocked=True, pressed=False)
    kg['res/drawable-mdpi/ic_lockscreen_unlock_activated.png']= sym_lock_circle(unlocked=True, pressed=True)
    dot_im, dot_dr, s = ss(8, 8)
    dot_dr.ellipse([1*s, 1*s, 7*s, 7*s], fill=(0xD0, 0xBC, 0xFF, 0xAA))
    kg['res/drawable-mdpi/ic_lockscreen_glowdot.png'] = png_bytes(done(dot_im, 8, 8))
    kg['res/drawable-mdpi/kg_bouncer_bg_white.9.png'] = rounded_9p(24, 24, (0x12, 0x11, 0x16, 0xE6), OUTLINE, 1, radius=8, pad=(4, 4, 4, 4))

    for rel, data in sorted(kg.items()):
        dst = os.path.join(out_kg, rel.replace('/', os.sep))
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        with open(dst, 'wb') as f:
            f.write(data)

    print(f'GEN_M42_ASSETS_OK sysui={len(sysui)} kg={len(kg)}')


if __name__ == '__main__':
    main()
