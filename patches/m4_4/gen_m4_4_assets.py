#!/usr/bin/env python3
"""Deterministic Mini Pixel (Material You Dark) asset & binary npTc 9-patch generator
for Milestone 4.4: Settings.apk, LatinIME.apk, Dialer.apk, and Contacts.apk.

Reuses M4.1's verified big-endian Res_png_9patch npTc encoder (zero raw black-border
9-patch artifacts!). All assets are 4x supersampled (LANCZOS) for crisp LDPI edges.
"""
import io
import math
import os
import struct
import sys
import zipfile
import zlib
from PIL import Image, ImageDraw

# Mini Pixel palette (docs/m4_design_system.md)
SURFACE_WINDOW   = (0x12, 0x11, 0x16, 0xFF)  # #121116
SURFACE_STRIP    = (0x18, 0x16, 0x20, 0xFF)  # #181620
SURFACE_CARD     = (0x1D, 0x1B, 0x24, 0xFF)  # #1D1B24
SURFACE_KEY      = (0x26, 0x24, 0x30, 0xFF)  # #262430
SURFACE_KEY_PRS  = (0x3A, 0x36, 0x4A, 0xFF)  # #3A364A
SURFACE_FUNC_PRS = (0x32, 0x2E, 0x40, 0xFF)  # #322E40
SURFACE_POPUP    = (0x2E, 0x2B, 0x3A, 0xFF)  # #2E2B3A
SURFACE_PILL     = (0x2B, 0x29, 0x33, 0xFF)  # #2B2933
OUTLINE          = (0x3A, 0x37, 0x46, 0xFF)  # #3A3746
OUTLINE_SOFT     = (0x2A, 0x27, 0x36, 0xFF)  # #2A2736
OUTLINE_POPUP    = (0x4A, 0x45, 0x5C, 0xFF)  # #4A455C
ACCENT           = (0xD0, 0xBC, 0xFF, 0xFF)  # #D0BCFF
ACCENT_ON        = (0x38, 0x1E, 0x72, 0xFF)  # #381E72
ACCENT_CONTAINER = (0x4F, 0x37, 0x8B, 0xFF)  # #4F378B
ACCENT_CONT_HI   = (0x62, 0x46, 0xAD, 0xFF)  # #6246AD
CALL_GREEN       = (0x34, 0xA8, 0x53, 0xFF)  # #34A853
CALL_GREEN_PRS   = (0x2A, 0x8A, 0x43, 0xFF)  # #2A8A43
INK_PRIMARY      = (0xF4, 0xEF, 0xF4, 0xFF)  # #F4EFF4
INK_SECONDARY    = (0xB5, 0xB0, 0xC0, 0xFF)  # #B5B0C0
TRANSPARENT      = (0x00, 0x00, 0x00, 0x00)
NO_COLOR         = 0x00000001


def make_nptc_chunk(xdivs, ydivs, pad, colors):
    nx, ny, nc = len(xdivs), len(ydivs), len(colors)
    header = struct.pack('<BBBB', 0, nx, ny, nc) + struct.pack('>II', 0, 0)
    header += struct.pack('>IIII', pad[0], pad[1], pad[2], pad[3])
    header += struct.pack('>I', 0)
    body = header
    body += struct.pack(f'>{nx}I', *xdivs)
    body += struct.pack(f'>{ny}I', *ydivs)
    body += struct.pack(f'>{nc}I', *colors)
    return body


def encode_png(img, nptc_body=None, quantize=True):
    buf = io.BytesIO()
    img.save(buf, format='PNG', optimize=True, compress_level=9)
    raw = buf.getvalue()
    if quantize and img.mode == 'RGBA':
        q = img.quantize(colors=64, method=Image.FASTOCTREE, dither=Image.NONE)
        qb = io.BytesIO()
        q.save(qb, format='PNG', optimize=True, compress_level=9)
        if len(qb.getvalue()) < len(raw):
            raw = qb.getvalue()
    if nptc_body is None:
        return raw
    assert raw[:8] == b'\x89PNG\r\n\x1a\n'
    out = bytearray(raw[:8])
    pos = 8
    inserted = False
    while pos < len(raw):
        clen = struct.unpack_from('>I', raw, pos)[0]
        ctype = raw[pos + 4:pos + 8]
        chunk_end = pos + 12 + clen
        if not inserted and ctype == b'IDAT':
            tag = b'npTc'
            crc = zlib.crc32(tag + nptc_body) & 0xFFFFFFFF
            out += struct.pack('>I', len(nptc_body)) + tag + nptc_body + struct.pack('>I', crc)
            inserted = True
        out += raw[pos:chunk_end]
        pos = chunk_end
    assert inserted, 'No IDAT found'
    return bytes(out)


def verify_nptc(data, expect_w, expect_h):
    w, h = struct.unpack_from('>II', data, 16)
    assert (w, h) == (expect_w, expect_h), f'Size {w}x{h} != {expect_w}x{expect_h}'
    idx = data.find(b'npTc')
    assert idx >= 4, 'Missing npTc'
    clen = struct.unpack_from('>I', data, idx - 4)[0]
    payload = data[idx + 4:idx + 4 + clen]
    stored_crc = struct.unpack_from('>I', data, idx + 4 + clen)[0]
    assert stored_crc == (zlib.crc32(b'npTc' + payload) & 0xFFFFFFFF), 'npTc CRC mismatch'
    _, nx, ny, nc = struct.unpack_from('<BBBB', payload, 0)
    assert clen == 32 + 4 * nx + 4 * ny + 4 * nc, 'Bad npTc len'


def read_stock_nptc(z, entry_name):
    d = z.read(entry_name)
    w, h = struct.unpack_from('>II', d, 16)
    idx = d.find(b'npTc')
    if idx < 0:
        return w, h, None
    clen = struct.unpack_from('>I', d, idx - 4)[0]
    p = d[idx + 4:idx + 4 + clen]
    _, nx, ny, nc = struct.unpack_from('<BBBB', p, 0)
    pad = struct.unpack_from('>IIII', p, 12)
    xdivs = struct.unpack_from(f'>{nx}I', p, 32)
    ydivs = struct.unpack_from(f'>{ny}I', p, 32 + 4 * nx)
    colors = [NO_COLOR] * nc
    return w, h, (xdivs, ydivs, pad, colors)


def ss_canvas(w, h, scale=4):
    im = Image.new('RGBA', (w * scale, h * scale), TRANSPARENT)
    return im, ImageDraw.Draw(im), float(scale)


def write_file(root, rel, data):
    p = os.path.join(root, rel.replace('/', os.sep))
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'wb') as f:
        f.write(data)


# ─── Rounded keycap & surface builders (LatinIME) ─────────────────────────────

def draw_rounded_9p(w, h, fill, nptc_meta, border=None, inset_x=1, inset_y=1, radius=4, accent_bar=None, scale=4):
    xdivs, ydivs, pad, colors = nptc_meta
    im, dr, s = ss_canvas(w, h, scale)
    x0 = inset_x * s
    y0 = inset_y * s
    x1 = (w - inset_x) * s - 1
    y1 = (h - inset_y) * s - 1
    if border is not None:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=radius * s, fill=fill, outline=border, width=max(1, int(0.8 * s)))
    else:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=radius * s, fill=fill)
    if accent_bar is not None:
        # Small sleek bottom indicator pill (e.g. Shift-locked / active state)
        bx0 = w * 0.30 * s
        bx1 = w * 0.70 * s
        by0 = (h - inset_y - 3.0) * s
        by1 = (h - inset_y - 1.2) * s
        dr.rounded_rectangle([bx0, by0, bx1, by1], radius=0.9 * s, fill=accent_bar)
    out = im.resize((w, h), Image.LANCZOS)
    data = encode_png(out, make_nptc_chunk(xdivs, ydivs, pad, colors))
    verify_nptc(data, w, h)
    return data


def draw_solid_9p(w, h, fill, nptc_meta, bottom_line=None):
    xdivs, ydivs, pad, colors = nptc_meta
    im = Image.new('RGBA', (w, h), fill)
    if bottom_line is not None and h >= 2:
        dr = ImageDraw.Draw(im)
        dr.line([(0, h - 1), (w - 1, h - 1)], fill=bottom_line, width=1)
    data = encode_png(im, make_nptc_chunk(xdivs, ydivs, pad, colors))
    verify_nptc(data, w, h)
    return data


def generate_latinime(orig_apk, out_dir):
    count = 0
    with zipfile.ZipFile(orig_apk, 'r') as z:
        names = set(z.namelist())

        def emit_9p(rel, fn):
            nonlocal count
            if rel not in names:
                return
            w, h, meta = read_stock_nptc(z, rel)
            if meta is None:
                return
            data = fn(w, h, meta)
            write_file(out_dir, rel, data)
            count += 1

        # 1. Flat OLED dark tray
        for fn in ('keyboard_background_holo.9.png', 'keyboard_background_gb.9.png'):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_solid_9p(w, h, SURFACE_WINDOW, m))

        # 2. Suggestion strip (#181620 with subtle hairline)
        for fn in ('keyboard_suggest_strip_holo.9.png', 'keyboard_suggest_strip_gb.9.png'):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_solid_9p(w, h, SURFACE_STRIP, m, bottom_line=OUTLINE_SOFT))

        # 3. Letter keys (flat rounded #262430 normal, #3A364A pressed)
        for fn in ('btn_keyboard_key_light_normal_holo.9.png', 'btn_keyboard_key_light_normal.9.png'):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_KEY, m, border=None, inset_x=1, inset_y=1, radius=4))
        for fn in ('btn_keyboard_key_light_pressed_klp.9.png', 'btn_keyboard_key_light_pressed_ics.9.png', 'btn_keyboard_key_light_pressed.9.png'):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_KEY_PRS, m, border=None, inset_x=1, inset_y=1, radius=4))

        # 4. Functional keys (deeper tonal #1D1B24 with subtle #2A2736 outline)
        for fn in (
            'btn_keyboard_key_dark_normal_holo.9.png',
            'btn_keyboard_key_dark_normal.9.png',
            'btn_keyboard_key_dark_normal_off_holo.9.png',
            'btn_keyboard_key_dark_normal_off.9.png',
            'btn_keyboard_key_normal.9.png',
            'btn_keyboard_key_normal_off.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_CARD, m, border=OUTLINE_SOFT, inset_x=1, inset_y=1, radius=4))

        for fn in (
            'btn_keyboard_key_dark_pressed_klp.9.png',
            'btn_keyboard_key_dark_pressed_ics.9.png',
            'btn_keyboard_key_dark_pressed.9.png',
            'btn_keyboard_key_dark_pressed_off_klp.9.png',
            'btn_keyboard_key_dark_pressed_off_ics.9.png',
            'btn_keyboard_key_dark_pressed_off.9.png',
            'btn_keyboard_key_pressed.9.png',
            'btn_keyboard_key_pressed_off.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_FUNC_PRS, m, border=OUTLINE, inset_x=1, inset_y=1, radius=4))

        # 5. Functional key ON (Shift / CapsLock) -> tonal container + lavender indicator bar
        for fn in (
            'btn_keyboard_key_dark_normal_on_klp.9.png',
            'btn_keyboard_key_dark_normal_on_ics.9.png',
            'btn_keyboard_key_dark_normal_on.9.png',
            'btn_keyboard_key_normal_on.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, ACCENT_CONTAINER, m, border=None, inset_x=1, inset_y=1, radius=4, accent_bar=ACCENT))

        for fn in (
            'btn_keyboard_key_dark_pressed_on_klp.9.png',
            'btn_keyboard_key_dark_pressed_on_ics.9.png',
            'btn_keyboard_key_dark_pressed_on.9.png',
            'btn_keyboard_key_pressed_on.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, ACCENT_CONT_HI, m, border=None, inset_x=1, inset_y=1, radius=4, accent_bar=ACCENT))

        # 6. Action key (Enter / Search / Go / Done) -> rich Pixel Lavender container (high contrast 8.4:1 with white icon!)
        for fn in ('btn_keyboard_key_dark_active_klp.9.png', 'btn_keyboard_key_dark_active_ics.9.png'):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, ACCENT_CONTAINER, m, border=ACCENT, inset_x=1, inset_y=1, radius=6))

        # 7. Key popup preview bubbles & more-keys panels (#2E2B3A rounded pill, zero bevels)
        for fn in (
            'keyboard_key_feedback_background.9.png',
            'keyboard_key_feedback_background_ics.9.png',
            'keyboard_key_feedback_background_klp.9.png',
            'keyboard_key_feedback_left_background_ics.9.png',
            'keyboard_key_feedback_left_background_klp.9.png',
            'keyboard_key_feedback_right_background_ics.9.png',
            'keyboard_key_feedback_right_background_klp.9.png',
            'keyboard_key_feedback_more_background.9.png',
            'keyboard_key_feedback_more_background_ics.9.png',
            'keyboard_key_feedback_more_background_klp.9.png',
            'keyboard_key_feedback_left_more_background_ics.9.png',
            'keyboard_key_feedback_left_more_background_klp.9.png',
            'keyboard_key_feedback_right_more_background_ics.9.png',
            'keyboard_key_feedback_right_more_background_klp.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_POPUP, m, border=OUTLINE_POPUP, inset_x=2, inset_y=2, radius=6))

        for fn in (
            'keyboard_popup_panel_background_gb.9.png',
            'keyboard_popup_panel_background_ics.9.png',
            'keyboard_popup_panel_background_klp.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, SURFACE_POPUP, m, border=OUTLINE_POPUP, inset_x=1, inset_y=1, radius=6))

        # 8. Popup selected highlight & suggestion pressed
        for fn in (
            'btn_keyboard_key_popup_selected_klp.9.png',
            'btn_keyboard_key_popup_selected_ics.9.png',
            'btn_keyboard_key_light_popup_selected.9.png',
            'btn_suggestion_pressed.9.png',
        ):
            emit_9p(f'res/drawable-mdpi/{fn}', lambda w, h, m: draw_rounded_9p(w, h, ACCENT_CONTAINER, m, border=None, inset_x=0, inset_y=0, radius=3))

        # 9. Spacebar subtle LED bar
        for fn in ('sym_keyboard_space_led_holo.9.png', 'sym_keyboard_space_led_gb.9.png'):
            def mk_space(w, h, m):
                im, dr, s = ss_canvas(w, h)
                dr.rounded_rectangle([4 * s, (h - 4) * s, (w - 4) * s, (h - 2) * s], radius=1.0 * s, fill=(0xD0, 0xBC, 0xFF, 0xAA))
                data = encode_png(im.resize((w, h), Image.LANCZOS), make_nptc_chunk(*m))
                verify_nptc(data, w, h)
                return data
            emit_9p(f'res/drawable-mdpi/{fn}', mk_space)

        # 10. Subtle dividers
        for div in ('suggestions_strip_divider.png', 'more_keys_divider.png', 'more_suggestions_divider.png'):
            rel = f'res/drawable-mdpi/{div}'
            if rel in names:
                w, h = struct.unpack_from('>II', z.read(rel), 16)
                im = Image.new('RGBA', (w, h), OUTLINE_SOFT)
                write_file(out_dir, rel, encode_png(im))
                count += 1

    print(f'GEN_LATINIME_OK count={count}')


# ─── Material Symbols Rounded Badge Icons (Settings.apk) ──────────────────────

def draw_badge(size, bg_rgb, glyph_fn, fg_rgb=(255, 255, 255)):
    im, dr, s = ss_canvas(size, size, scale=4)
    # Soft squircle badge (matches Mini Pixel squircle icon language)
    pad = size * 0.06 * s
    dr.rounded_rectangle([pad, pad, size * s - pad - 1, size * s - pad - 1],
                         radius=size * 0.30 * s, fill=(bg_rgb[0], bg_rgb[1], bg_rgb[2], 255))
    glyph_fn(dr, size * s, (fg_rgb[0], fg_rgb[1], fg_rgb[2], 255), (bg_rgb[0], bg_rgb[1], bg_rgb[2], 255))
    return encode_png(im.resize((size, size), Image.LANCZOS))


def g_wifi(dr, sz, fg, bg):
    cx, cy = sz * 0.5, sz * 0.68
    w = max(1, int(sz * 0.08))
    for r_f in (0.40, 0.27):
        r = sz * r_f
        dr.arc([cx - r, cy - r, cx + r, cy + r], start=222, end=318, fill=fg, width=w)
    dr.ellipse([cx - sz * 0.065, cy - sz * 0.065, cx + sz * 0.065, cy + sz * 0.065], fill=fg)


def g_bt(dr, sz, fg, bg):
    cx, cy = sz * 0.5, sz * 0.5
    w = max(1, int(sz * 0.07))
    pts = [
        (cx - sz * 0.14, cy - sz * 0.13),
        (cx + sz * 0.15, cy + sz * 0.13),
        (cx, sz * 0.76),
        (cx, sz * 0.24),
        (cx + sz * 0.15, cy - sz * 0.13),
        (cx - sz * 0.14, cy + sz * 0.13),
    ]
    dr.line(pts, fill=fg, width=w, joint='curve')


def g_palette(dr, sz, fg, bg):
    dr.ellipse([sz * 0.24, sz * 0.24, sz * 0.76, sz * 0.76], fill=fg)
    dr.ellipse([sz * 0.52, sz * 0.52, sz * 0.80, sz * 0.80], fill=bg)
    for px, py in ((0.40, 0.37), (0.55, 0.35), (0.36, 0.52), (0.46, 0.62)):
        r = sz * 0.055
        dr.ellipse([sz * px - r, sz * py - r, sz * px + r, sz * py + r], fill=bg)


def g_data(dr, sz, fg, bg):
    w = max(1, int(sz * 0.075))
    # Up/down arrows
    dr.line([(sz * 0.38, sz * 0.70), (sz * 0.38, sz * 0.30)], fill=fg, width=w)
    dr.polygon([(sz * 0.26, sz * 0.42), (sz * 0.50, sz * 0.42), (sz * 0.38, sz * 0.24)], fill=fg)
    dr.line([(sz * 0.62, sz * 0.30), (sz * 0.62, sz * 0.70)], fill=fg, width=w)
    dr.polygon([(sz * 0.50, sz * 0.58), (sz * 0.74, sz * 0.58), (sz * 0.62, sz * 0.76)], fill=fg)


def g_home(dr, sz, fg, bg):
    dr.polygon([(sz * 0.50, sz * 0.24), (sz * 0.78, sz * 0.48), (sz * 0.70, sz * 0.48),
                (sz * 0.70, sz * 0.75), (sz * 0.30, sz * 0.75), (sz * 0.30, sz * 0.48),
                (sz * 0.22, sz * 0.48)], fill=fg)


def g_sound(dr, sz, fg, bg):
    dr.polygon([(sz * 0.24, sz * 0.42), (sz * 0.36, sz * 0.42), (sz * 0.50, sz * 0.28),
                (sz * 0.50, sz * 0.72), (sz * 0.36, sz * 0.58), (sz * 0.24, sz * 0.58)], fill=fg)
    w = max(1, int(sz * 0.068))
    dr.arc([sz * 0.40, sz * 0.36, sz * 0.64, sz * 0.64], start=-50, end=50, fill=fg, width=w)
    dr.arc([sz * 0.36, sz * 0.27, sz * 0.76, sz * 0.73], start=-50, end=50, fill=fg, width=w)


def g_display(dr, sz, fg, bg):
    cx, cy = sz * 0.5, sz * 0.5
    dr.ellipse([cx - sz * 0.14, cy - sz * 0.14, cx + sz * 0.14, cy + sz * 0.14], fill=fg)
    w = max(1, int(sz * 0.065))
    for i in range(8):
        a = i * math.pi / 4.0
        dr.line([(cx + math.cos(a) * sz * 0.21, cy + math.sin(a) * sz * 0.21),
                 (cx + math.cos(a) * sz * 0.30, cy + math.sin(a) * sz * 0.30)], fill=fg, width=w)


def g_storage(dr, sz, fg, bg):
    dr.rounded_rectangle([sz * 0.25, sz * 0.28, sz * 0.75, sz * 0.46], radius=sz * 0.05, fill=fg)
    dr.rounded_rectangle([sz * 0.25, sz * 0.54, sz * 0.75, sz * 0.72], radius=sz * 0.05, fill=fg)
    dr.ellipse([sz * 0.31, sz * 0.34, sz * 0.37, sz * 0.40], fill=bg)
    dr.ellipse([sz * 0.31, sz * 0.60, sz * 0.37, sz * 0.66], fill=bg)


def g_battery(dr, sz, fg, bg):
    dr.rounded_rectangle([sz * 0.42, sz * 0.21, sz * 0.58, sz * 0.28], radius=sz * 0.02, fill=fg)
    dr.rounded_rectangle([sz * 0.33, sz * 0.27, sz * 0.67, sz * 0.77], radius=sz * 0.06, fill=fg)
    dr.rounded_rectangle([sz * 0.39, sz * 0.34, sz * 0.61, sz * 0.53], radius=sz * 0.02, fill=bg)


def g_apps(dr, sz, fg, bg):
    for row in range(2):
        for col in range(2):
            x = sz * (0.27 + col * 0.26)
            y = sz * (0.27 + row * 0.26)
            dr.rounded_rectangle([x, y, x + sz * 0.20, y + sz * 0.20], radius=sz * 0.05, fill=fg)


def g_lock(dr, sz, fg, bg):
    w = max(1, int(sz * 0.075))
    dr.arc([sz * 0.35, sz * 0.23, sz * 0.65, sz * 0.56], start=180, end=360, fill=fg, width=w)
    dr.rounded_rectangle([sz * 0.28, sz * 0.42, sz * 0.72, sz * 0.76], radius=sz * 0.07, fill=fg)
    dr.ellipse([sz * 0.45, sz * 0.54, sz * 0.55, sz * 0.64], fill=bg)


def g_location(dr, sz, fg, bg):
    dr.ellipse([sz * 0.30, sz * 0.22, sz * 0.70, sz * 0.62], fill=fg)
    dr.polygon([(sz * 0.33, sz * 0.50), (sz * 0.67, sz * 0.50), (sz * 0.50, sz * 0.78)], fill=fg)
    dr.ellipse([sz * 0.42, sz * 0.34, sz * 0.58, sz * 0.50], fill=bg)


def g_language(dr, sz, fg, bg):
    w = max(1, int(sz * 0.062))
    dr.ellipse([sz * 0.24, sz * 0.24, sz * 0.76, sz * 0.76], outline=fg, width=w)
    dr.ellipse([sz * 0.38, sz * 0.24, sz * 0.62, sz * 0.76], outline=fg, width=max(1, int(sz * 0.048)))
    dr.line([(sz * 0.25, sz * 0.50), (sz * 0.75, sz * 0.50)], fill=fg, width=max(1, int(sz * 0.05)))


def g_clock(dr, sz, fg, bg):
    w = max(1, int(sz * 0.068))
    dr.ellipse([sz * 0.24, sz * 0.24, sz * 0.76, sz * 0.76], outline=fg, width=w)
    dr.line([(sz * 0.50, sz * 0.50), (sz * 0.50, sz * 0.34)], fill=fg, width=w)
    dr.line([(sz * 0.50, sz * 0.50), (sz * 0.64, sz * 0.56)], fill=fg, width=w)


def g_info(dr, sz, fg, bg):
    w = max(1, int(sz * 0.068))
    dr.ellipse([sz * 0.24, sz * 0.24, sz * 0.76, sz * 0.76], outline=fg, width=w)
    dr.ellipse([sz * 0.46, sz * 0.34, sz * 0.54, sz * 0.42], fill=fg)
    dr.rounded_rectangle([sz * 0.46, sz * 0.48, sz * 0.54, sz * 0.68], radius=sz * 0.03, fill=fg)


def g_code(dr, sz, fg, bg):
    w = max(1, int(sz * 0.072))
    dr.line([(sz * 0.40, sz * 0.34), (sz * 0.25, sz * 0.50), (sz * 0.40, sz * 0.66)], fill=fg, width=w, joint='curve')
    dr.line([(sz * 0.60, sz * 0.34), (sz * 0.75, sz * 0.50), (sz * 0.60, sz * 0.66)], fill=fg, width=w, joint='curve')


def g_person(dr, sz, fg, bg):
    dr.ellipse([sz * 0.36, sz * 0.23, sz * 0.64, sz * 0.51], fill=fg)
    dr.pieslice([sz * 0.22, sz * 0.52, sz * 0.78, sz * 1.00], start=180, end=360, fill=fg)
    dr.rounded_rectangle([sz * 0.22, sz * 0.68, sz * 0.78, sz * 0.77], radius=sz * 0.04, fill=fg)


def g_backup(dr, sz, fg, bg):
    dr.rounded_rectangle([sz * 0.24, sz * 0.44, sz * 0.76, sz * 0.68], radius=sz * 0.12, fill=fg)
    dr.ellipse([sz * 0.33, sz * 0.30, sz * 0.61, sz * 0.58], fill=fg)
    dr.ellipse([sz * 0.50, sz * 0.36, sz * 0.70, sz * 0.56], fill=fg)


def g_access(dr, sz, fg, bg):
    dr.ellipse([sz * 0.43, sz * 0.22, sz * 0.57, sz * 0.36], fill=fg)
    w = max(1, int(sz * 0.07))
    dr.line([(sz * 0.26, sz * 0.43), (sz * 0.74, sz * 0.43)], fill=fg, width=w)
    dr.line([(sz * 0.50, sz * 0.43), (sz * 0.50, sz * 0.60)], fill=fg, width=w)
    dr.line([(sz * 0.50, sz * 0.60), (sz * 0.37, sz * 0.77)], fill=fg, width=w)
    dr.line([(sz * 0.50, sz * 0.60), (sz * 0.63, sz * 0.77)], fill=fg, width=w)


def g_sync(dr, sz, fg, bg):
    w = max(1, int(sz * 0.07))
    dr.arc([sz * 0.27, sz * 0.27, sz * 0.73, sz * 0.73], start=20, end=155, fill=fg, width=w)
    dr.arc([sz * 0.27, sz * 0.27, sz * 0.73, sz * 0.73], start=200, end=335, fill=fg, width=w)
    dr.polygon([(sz * 0.66, sz * 0.26), (sz * 0.78, sz * 0.40), (sz * 0.62, sz * 0.42)], fill=fg)
    dr.polygon([(sz * 0.34, sz * 0.74), (sz * 0.22, sz * 0.60), (sz * 0.38, sz * 0.58)], fill=fg)


def g_phone(dr, sz, fg, bg):
    im_tmp = Image.new('RGBA', (int(sz), int(sz)), TRANSPARENT)
    dt = ImageDraw.Draw(im_tmp)
    cx, cy = sz * 0.5, sz * 0.5
    pts = []
    for i in range(21):
        t = i / 20.0
        ang = math.radians(102 + t * 88)
        r = sz * 0.26
        pts.append((cx + sz * 0.07 + math.cos(ang) * r, cy - sz * 0.07 + math.sin(ang) * r))
    dt.line(pts, fill=fg, width=max(2, int(sz * 0.11)), joint='curve')
    p0, p1 = pts[-1], pts[0]
    r = sz * 0.075
    dt.rounded_rectangle([p0[0] - r * 0.2, p0[1] - r, p0[0] + r * 1.5, p0[1] + r * 0.8], radius=r * 0.4, fill=fg)
    dt.rounded_rectangle([p1[0] - r * 0.6, p1[1] - r * 1.5, p1[0] + r, p1[1] + r * 0.2], radius=r * 0.4, fill=fg)
    dr._image.alpha_composite(im_tmp)


SETTINGS_ICON_SPECS = {
    'ic_settings_style.png':         ((0x4F, 0x37, 0x8B), g_palette, (0xE8, 0xDD, 0xFF)),
    'ic_settings_wireless.png':      ((0x1F, 0x3E, 0x6E), g_wifi,    (0x8A, 0xB4, 0xF8)),
    'ic_settings_wifi.png':          ((0x1F, 0x3E, 0x6E), g_wifi,    (0x8A, 0xB4, 0xF8)),
    'ic_settings_bluetooth.png':     ((0x20, 0x3B, 0x66), g_bt,      (0xA8, 0xC7, 0xFA)),
    'ic_settings_bluetooth2.png':    ((0x20, 0x3B, 0x66), g_bt,      (0xA8, 0xC7, 0xFA)),
    'ic_settings_data_usage.png':    ((0x14, 0x4B, 0x3A), g_data,    (0x7D, 0xD9, 0xB2)),
    'ic_settings_home.png':          ((0x3E, 0x2F, 0x6E), g_home,    (0xD0, 0xBC, 0xFF)),
    'ic_settings_sound.png':         ((0x4D, 0x37, 0x16), g_sound,   (0xF5, 0xC3, 0x6B)),
    'ic_settings_display.png':       ((0x56, 0x38, 0x15), g_display, (0xFF, 0xD4, 0x80)),
    'ic_settings_storage.png':       ((0x34, 0x2F, 0x4B), g_storage, (0xCC, 0xC2, 0xDC)),
    'ic_settings_battery.png':       ((0x16, 0x4A, 0x34), g_battery, (0x7D, 0xD9, 0xB2)),
    'ic_settings_applications.png':  ((0x4B, 0x26, 0x42), g_apps,    (0xF2, 0xB8, 0xD4)),
    'ic_settings_multiuser.png':     ((0x24, 0x3A, 0x5E), g_person,  (0xA8, 0xC7, 0xFA)),
    'ic_settings_nfc_payment.png':   ((0x1E, 0x42, 0x54), g_data,    (0x88, 0xD1, 0xF1)),
    'ic_settings_location.png':      ((0x5A, 0x24, 0x26), g_location,(0xFF, 0xB4, 0xAB)),
    'ic_settings_security.png':      ((0x1D, 0x47, 0x3E), g_lock,    (0x80, 0xDE, 0xCA)),
    'ic_settings_language.png':      ((0x2E, 0x35, 0x5E), g_language,(0xB4, 0xC5, 0xFF)),
    'ic_settings_backup.png':        ((0x28, 0x3B, 0x50), g_backup,  (0x9E, 0xCB, 0xF0)),
    'ic_settings_date_time.png':     ((0x46, 0x31, 0x58), g_clock,   (0xDF, 0xBE, 0xFF)),
    'ic_settings_accessibility.png': ((0x1A, 0x41, 0x54), g_access,  (0x8C, 0xDA, 0xF7)),
    'ic_settings_development.png':   ((0x3B, 0x2D, 0x5A), g_code,    (0xD0, 0xBC, 0xFF)),
    'ic_settings_about.png':         ((0x34, 0x32, 0x40), g_info,    (0xE2, 0xE2, 0xE6)),
    'ic_settings_sync.png':          ((0x18, 0x44, 0x44), g_sync,    (0x80, 0xDF, 0xDC)),
    'ic_settings_notifications.png': ((0x50, 0x2A, 0x3A), g_sound,   (0xF2, 0xB8, 0xD4)),
    'ic_settings_dock.png':          ((0x35, 0x32, 0x45), g_home,    (0xC9, 0xC3, 0xDC)),
    'ic_settings_cell_standby.png':  ((0x26, 0x3E, 0x5C), g_data,    (0x8A, 0xB4, 0xF8)),
    'ic_settings_phone_idle.png':    ((0x2B, 0x3F, 0x36), g_phone,   (0x8D, 0xD9, 0xAD)),
    'ic_settings_voice_calls.png':   ((0x1B, 0x4A, 0x34), g_phone,   (0x7D, 0xD9, 0xB2)),
}


def generate_settings(orig_apk, out_dir):
    count = 0
    # Emit brand new ic_settings_style.png (32x32 mdpi)
    write_file(out_dir, 'res/drawable-mdpi/ic_settings_style.png',
               draw_badge(32, *SETTINGS_ICON_SPECS['ic_settings_style.png']))
    count += 1
    with zipfile.ZipFile(orig_apk, 'r') as z:
        for n in z.namelist():
            if not n.endswith('.png'):
                continue
            bn = os.path.basename(n)
            if bn not in SETTINGS_ICON_SPECS:
                continue
            if 'drawable-mdpi' not in n and 'drawable-ldrtl-mdpi' not in n:
                continue
            w, h = struct.unpack_from('>II', z.read(n), 16)
            bg, fn, fg = SETTINGS_ICON_SPECS[bn]
            write_file(out_dir, n, draw_badge(min(w, h), bg, fn, fg))
            count += 1
    print(f'GEN_SETTINGS_OK count={count}')


# ─── Dialer & Contacts Minimalist Pixel Assets ────────────────────────────────

def draw_avatar(size, bg_rgb=(0x31, 0x2B, 0x42), fg_rgb=(0xD0, 0xBC, 0xFF)):
    im, dr, s = ss_canvas(size, size, scale=4)
    dr.rectangle([0, 0, size * s, size * s], fill=(bg_rgb[0], bg_rgb[1], bg_rgb[2], 255))
    # Subtle inner circular halo
    dr.ellipse([size * 0.14 * s, size * 0.14 * s, size * 0.86 * s, size * 0.86 * s],
               fill=(min(255, bg_rgb[0] + 18), min(255, bg_rgb[1] + 16), min(255, bg_rgb[2] + 24), 255))
    g_person(dr, size * s, (fg_rgb[0], fg_rgb[1], fg_rgb[2], 255), bg_rgb)
    return encode_png(im.resize((size, size), Image.LANCZOS))


def draw_call_btn(size, bg_rgb=CALL_GREEN[:3]):
    im, dr, s = ss_canvas(size, size, scale=4)
    pad = size * 0.08 * s
    dr.ellipse([pad, pad, size * s - pad, size * s - pad], fill=(bg_rgb[0], bg_rgb[1], bg_rgb[2], 255))
    g_phone(dr, size * s, (255, 255, 255, 255), bg_rgb)
    return encode_png(im.resize((size, size), Image.LANCZOS))


def draw_backspace(w, h, fg=INK_SECONDARY):
    im, dr, s = ss_canvas(w, h, scale=4)
    # Clean outline backspace polygon + X
    x0, x1 = w * 0.14 * s, w * 0.88 * s
    y0, y1 = h * 0.14 * s, h * 0.86 * s
    tip = w * 0.36 * s
    ym = (y0 + y1) / 2.0
    sw = max(1, int(min(w, h) * 0.12 * s))
    dr.polygon([(x0, ym), (tip, y0), (x1, y0), (x1, y1), (tip, y1)], outline=fg, width=sw)
    cx = (tip + x1) / 2.0
    r = (y1 - y0) * 0.22
    dr.line([(cx - r, ym - r), (cx + r, ym + r)], fill=fg, width=sw)
    dr.line([(cx + r, ym - r), (cx - r, ym + r)], fill=fg, width=sw)
    return encode_png(im.resize((w, h), Image.LANCZOS))


def generate_dialer_contacts(orig_apk, out_dir, label):
    count = 0
    with zipfile.ZipFile(orig_apk, 'r') as z:
        names = set(z.namelist())
        for n in sorted(names):
            if not n.endswith('.png') or ('drawable-mdpi/' not in n and 'drawable-ldrtl-mdpi/' not in n):
                continue
            bn = os.path.basename(n)
            raw = z.read(n)
            w, h = struct.unpack_from('>II', raw, 16)
            if bn == 'ic_dial_action_call.png':
                write_file(out_dir, n, draw_call_btn(min(w, h), CALL_GREEN[:3]))
                count += 1
            elif bn == 'ic_dial_action_delete.png':
                write_file(out_dir, n, draw_backspace(w, h, INK_SECONDARY))
                count += 1
            elif bn in ('ic_list_item_avatar.png', 'ic_contact_picture_holo_dark.png', 'ic_contact_picture_holo_light.png',
                        'ic_contact_picture_180_holo_dark.png', 'ic_contact_picture_180_holo_light.png',
                        'picture_unknown.png', 'picture_dialing.png', 'picture_conference.png', 'picture_emergency.png'):
                bg = (0x31, 0x2B, 0x42) if 'emergency' not in bn else (0x5F, 0x1A, 0x1A)
                fg = (0xD0, 0xBC, 0xFF) if 'emergency' not in bn else (0xFF, 0xB4, 0xAB)
                write_file(out_dir, n, draw_avatar(min(w, h), bg, fg))
                count += 1
            elif bn == 'ic_list_item_businessavatar.png':
                write_file(out_dir, n, draw_avatar(min(w, h), (0x1F, 0x3A, 0x4E), (0x8A, 0xB4, 0xF8)))
                count += 1
            elif bn == 'ic_voicemail_avatar.png':
                write_file(out_dir, n, draw_avatar(min(w, h), (0x2A, 0x40, 0x38), (0x7D, 0xD9, 0xB2)))
                count += 1
            elif bn == 'list_section_divider_holo_custom.9.png':
                _, _, meta = read_stock_nptc(z, n)
                if meta:
                    write_file(out_dir, n, draw_solid_9p(w, h, SURFACE_WINDOW, meta, bottom_line=OUTLINE_SOFT))
                    count += 1
            elif bn == 'search_bg.9.png':
                _, _, meta = read_stock_nptc(z, n)
                if meta:
                    write_file(out_dir, n, draw_rounded_9p(w, h, SURFACE_PILL, meta, border=OUTLINE, inset_x=0, inset_y=0, radius=4))
                    count += 1
            elif bn == 'divider.9.png':
                _, _, meta = read_stock_nptc(z, n)
                if meta:
                    write_file(out_dir, n, draw_solid_9p(w, h, OUTLINE_SOFT, meta))
                    count += 1
    print(f'GEN_{label}_OK count={count}')


def main():
    mode, orig_apk, out_dir = sys.argv[1], sys.argv[2], sys.argv[3]
    os.makedirs(out_dir, exist_ok=True)
    if mode == 'latinime':
        generate_latinime(orig_apk, out_dir)
    elif mode == 'settings':
        generate_settings(orig_apk, out_dir)
    elif mode == 'dialer':
        generate_dialer_contacts(orig_apk, out_dir, 'DIALER')
    elif mode == 'contacts':
        generate_dialer_contacts(orig_apk, out_dir, 'CONTACTS')
    else:
        raise ValueError(f'Unknown mode: {mode}')


if __name__ == '__main__':
    main()
