#!/usr/bin/env python3
"""Generate Mini Pixel (Material You Dark) compiled PNG & .9.png assets for API 19 framework-res.apk.

- Uses 4x supersampling (LANCZOS) for crisp rounded geometry on 120 dpi LDPI.
- Emits compiled binary Android 9-patch PNGs with valid big-endian `npTc` chunks
  (NO raw 1px black-border source PNGs!).
- Preserves exact stock pixel dimensions and compatible npTc padding/div geometry.
- Self-verifies every generated .9.png chunk before finishing.
"""
import io
import os
import struct
import sys
import zipfile
import zlib
from PIL import Image, ImageDraw

# Mini Pixel (Material You Dark) tokens — docs/m4_design_system.md
SURFACE_WINDOW   = (0x12, 0x11, 0x16, 0xFF)  # #121116
SURFACE_CARD     = (0x1D, 0x1B, 0x24, 0xFF)  # #1D1B24
SURFACE_CARD_TR  = (0x1D, 0x1B, 0x24, 0xF7)  # #F71D1B24 (crisp floating toast)
SURFACE_PILL     = (0x2B, 0x29, 0x33, 0xFF)  # #2B2933
SURFACE_DIS      = (0x18, 0x17, 0x1F, 0xFF)  # #18171F
OUTLINE          = (0x3A, 0x37, 0x46, 0xFF)  # #3A3746
OUTLINE_SOFT     = (0x2B, 0x29, 0x33, 0xFF)  # #2B2933
INK_HINT         = (0x84, 0x7F, 0x90, 0xFF)  # #847F90
INK_DISABLED     = (0x49, 0x45, 0x4F, 0xFF)  # #49454F
INK_OFF_THUMB    = (0x3A, 0x37, 0x46, 0xFF)  # #3A3746
INK_OFF_RING     = (0x6E, 0x69, 0x7A, 0xFF)  # #6E697A
ACCENT           = (0xD0, 0xBC, 0xFF, 0xFF)  # #D0BCFF Pixel Lavender
ACCENT_BRIGHT    = (0xE8, 0xDD, 0xFF, 0xFF)  # #E8DDFF
ACCENT_ON        = (0x38, 0x1E, 0x72, 0xFF)  # #381E72
ACCENT_CONTAINER = (0x4F, 0x37, 0x8B, 0xFF)  # #4F378B
ACCENT_CONT_HI   = (0x5E, 0x43, 0xA4, 0xFF)  # #5E43A4
ACCENT_BAR       = (0x24, 0x1D, 0x35, 0xFF)  # #241D35
TRANSPARENT      = (0x00, 0x00, 0x00, 0x00)

NO_COLOR = 0x00000001
TRANS_COLOR = 0x00000000


def rgba_to_argb_u32(c):
    r, g, b, a = c
    return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF)


def make_nptc_chunk(xdivs, ydivs, pad, colors):
    """Build Android compiled binary Res_png_9patch chunk (big-endian)."""
    nx, ny, nc = len(xdivs), len(ydivs), len(colors)
    # sanity: grid count = (nx_regions * ny_regions)
    header = struct.pack('<BBBB', 0, nx, ny, nc) + struct.pack('>II', 0, 0)
    header += struct.pack('>IIII', pad[0], pad[1], pad[2], pad[3])
    header += struct.pack('>I', 0)
    body = header
    body += struct.pack(f'>{nx}I', *xdivs)
    body += struct.pack(f'>{ny}I', *ydivs)
    body += struct.pack(f'>{nc}I', *colors)
    return body


def png_bytes(img, nptc_body=None, quantize=True):
    """Encode PIL RGBA image as compact PNG with optional npTc chunk before IDAT."""
    buf = io.BytesIO()
    img.save(buf, format='PNG', optimize=True, compress_level=9)
    raw = buf.getvalue()
    if quantize and img.mode == 'RGBA':
        q = img.quantize(colors=64, method=Image.FASTOCTREE, dither=Image.NONE)
        qbuf = io.BytesIO()
        q.save(qbuf, format='PNG', optimize=True, compress_level=9)
        qraw = qbuf.getvalue()
        if len(qraw) < len(raw):
            raw = qraw
    if nptc_body is None:
        return raw

    # Insert npTc chunk right before first IDAT chunk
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
    assert inserted, 'No IDAT chunk found in encoded PNG'
    return bytes(out)


def verify_nptc(data, expect_w, expect_h):
    assert data[:8] == b'\x89PNG\r\n\x1a\n'
    w, h = struct.unpack_from('>II', data, 16)
    assert (w, h) == (expect_w, expect_h), f'Size mismatch {w}x{h} != {expect_w}x{expect_h}'
    idx = data.find(b'npTc')
    assert idx >= 4, 'Missing npTc chunk'
    clen = struct.unpack_from('>I', data, idx - 4)[0]
    payload = data[idx + 4:idx + 4 + clen]
    stored_crc = struct.unpack_from('>I', data, idx + 4 + clen)[0]
    calc_crc = zlib.crc32(b'npTc' + payload) & 0xFFFFFFFF
    assert stored_crc == calc_crc, 'npTc CRC mismatch'
    _, nx, ny, nc = struct.unpack_from('<BBBB', payload, 0)
    assert clen == 32 + 4 * nx + 4 * ny + 4 * nc, f'Invalid npTc length {clen}'


def ss_canvas(w, h, scale=4):
    img = Image.new('RGBA', (w * scale, h * scale), TRANSPARENT)
    return img, ImageDraw.Draw(img), scale


def finish(img, w, h):
    return img.resize((w, h), Image.LANCZOS)


def solid_9p(w, h, color, xdivs=(0, 1), ydivs=(0, 1), pad=(0, 0, 0, 0)):
    img = Image.new('RGBA', (w, h), color)
    ncolors = 1
    if xdivs == (0, w) and ydivs == (0, h):
        colors = [rgba_to_argb_u32(color)]
    else:
        colors = [rgba_to_argb_u32(color)] * 9
    # Use exact segment count
    nx_r = (1 if xdivs[0] == 0 else 2) + (0 if xdivs[-1] == w else 1)
    # Simpler: count transitions properly
    xs = [0] + list(xdivs) + [w]
    ys = [0] + list(ydivs) + [h]
    xr = sum(1 for i in range(len(xs) - 1) if xs[i + 1] > xs[i])
    yr = sum(1 for i in range(len(ys) - 1) if ys[i + 1] > ys[i])
    colors = [rgba_to_argb_u32(color)] * (xr * yr)
    return png_bytes(img, make_nptc_chunk(list(xdivs), list(ydivs), pad, colors))


def rounded_card_9p(w, h, fill, border=None, border_px=1, radius=10, inset=(0, 0, 0, 0),
                    corners='all', pad=(8, 8, 8, 8), xdivs=None, ydivs=None):
    img, dr, s = ss_canvas(w, h)
    l, t, r, b = [v * s for v in inset]
    x0, y0, x1, y1 = l, t, w * s - r - 1, h * s - b - 1
    rad = radius * s
    bw = border_px * s if border else 0

    if corners == 'all':
        dr.rounded_rectangle([x0, y0, x1, y1], radius=rad, fill=fill, outline=border, width=bw)
    elif corners == 'top':
        dr.rounded_rectangle([x0, y0, x1, y1 + rad], radius=rad, fill=fill, outline=border, width=bw)
        if y1 + 1 <= h * s - 1:
            dr.rectangle([0, y1 + 1, w * s - 1, h * s - 1], fill=TRANSPARENT)
    elif corners == 'bottom':
        dr.rounded_rectangle([x0, y0 - rad, x1, y1], radius=rad, fill=fill, outline=border, width=bw)
        if y0 - 1 >= 0:
            dr.rectangle([0, 0, w * s - 1, y0 - 1], fill=TRANSPARENT)
    elif corners == 'middle':
        dr.rectangle([x0, 0, x1, h * s - 1], fill=fill)
        if border:
            dr.rectangle([x0, 0, x0 + bw - 1, h * s - 1], fill=border)
            dr.rectangle([x1 - bw + 1, 0, x1, h * s - 1], fill=border)

    im = finish(img, w, h)
    if xdivs is None:
        xdivs = [min(w // 2 - 1, max(2, radius + inset[0] + 1)), max(w // 2 + 1, w - radius - inset[2] - 1)]
    if ydivs is None:
        ydivs = [min(h // 2 - 1, max(2, radius + inset[1] + 1)), max(h // 2 + 1, h - radius - inset[3] - 1)]

    xs = [0] + list(xdivs) + [w]
    ys = [0] + list(ydivs) + [h]
    xr = sum(1 for i in range(len(xs) - 1) if xs[i + 1] > xs[i])
    yr = sum(1 for i in range(len(ys) - 1) if ys[i + 1] > ys[i])
    colors = [NO_COLOR] * (xr * yr)
    # Mark pure center solid if safe
    if xr == 3 and yr == 3:
        colors[4] = rgba_to_argb_u32(fill)
    return png_bytes(im, make_nptc_chunk(list(xdivs), list(ydivs), pad, colors))


def make_switch_bg(w, h, fill, border, border_px=1):
    # Inset slightly vertically to look sleek like Material You pill track
    return rounded_card_9p(
        w, h, fill=fill, border=border, border_px=border_px,
        radius=9, inset=(1, 4, 1, 4), corners='all',
        pad=(2, 2, 2, 2), xdivs=[9, 11], ydivs=[13, 15]
    )


def make_switch_thumb(w, h, fill, border, border_px=1):
    # Pill thumb sized to fit KitKat Switch's white "ON"/"OFF" label cleanly
    return rounded_card_9p(
        w, h, fill=fill, border=border, border_px=border_px,
        radius=9, inset=(3, 4, 3, 4), corners='all',
        pad=(14, 14, 2, 2), xdivs=[24, 28], ydivs=[12, 16]
    )


def make_checkbox(checked, border_c, fill_c=None, check_c=None, halo_c=None):
    w, h = 32, 32
    img, dr, s = ss_canvas(w, h)
    if halo_c:
        dr.ellipse([1 * s, 1 * s, 31 * s, 31 * s], fill=halo_c)
    x0, y0, x1, y1 = 6 * s, 6 * s, 26 * s, 26 * s
    if checked:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=5 * s, fill=fill_c, outline=border_c, width=int(1.5 * s))
        # Crisp Material 3 checkmark
        pts = [(10.5 * s, 16.5 * s), (14.2 * s, 20.2 * s), (21.6 * s, 12.2 * s)]
        dr.line(pts, fill=check_c, width=int(2.6 * s), joint='curve')
    else:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=5 * s, fill=TRANSPARENT, outline=border_c, width=int(2.0 * s))
    return png_bytes(finish(img, w, h))


def make_radio(checked, ring_c, dot_c=None, halo_c=None):
    w, h = 32, 32
    img, dr, s = ss_canvas(w, h)
    if halo_c:
        dr.ellipse([1 * s, 1 * s, 31 * s, 31 * s], fill=halo_c)
    dr.ellipse([6 * s, 6 * s, 26 * s, 26 * s], fill=TRANSPARENT, outline=ring_c, width=int(2.0 * s))
    if checked:
        dr.ellipse([11 * s, 11 * s, 21 * s, 21 * s], fill=dot_c)
    return png_bytes(finish(img, w, h))


def make_track_9p(w, h, fill, thickness=4, rounded_end=False):
    # Exact pixel-aligned horizontal band so stretched active/bg tracks match height perfectly
    img = Image.new('RGBA', (w, h), TRANSPARENT)
    y0 = (h - thickness) // 2
    y1 = y0 + thickness - 1
    dr = ImageDraw.Draw(img)
    dr.rectangle([0, y0, w - 1, y1], fill=fill)
    # Match stock progress/scrubber npTc: x=[0,w], y=[0,2,h-2,h], nc=3
    return png_bytes(img, make_nptc_chunk([0, w], [0, 2, h - 2, h], (0, 0, 0, 0), [TRANS_COLOR, NO_COLOR, TRANS_COLOR]))


def make_scrubber_thumb(dia, fill, halo_c=None, edge_c=None):
    w, h = 32, 32
    img, dr, s = ss_canvas(w, h)
    cx, cy = 16 * s, 16 * s
    if halo_c:
        hr = 15 * s
        dr.ellipse([cx - hr, cy - hr, cx + hr, cy + hr], fill=halo_c)
    r = (dia / 2.0) * s
    dr.ellipse([cx - r, cy - r, cx + r, cy + r], fill=fill, outline=edge_c, width=(s if edge_c else 0))
    return png_bytes(finish(img, w, h))


def make_textfield_9p(w, h, line_color, line_px=2, tick_h=3):
    img, dr, s = ss_canvas(w, h)
    yb = (h - 6) * s
    # Bottom underline + tiny clean end ticks
    dr.rectangle([3 * s, yb - line_px * s, (w - 3) * s, yb], fill=line_color)
    dr.rectangle([3 * s, yb - tick_h * s, (3 + 1) * s, yb], fill=line_color)
    dr.rectangle([(w - 4) * s, yb - tick_h * s, (w - 3) * s, yb], fill=line_color)
    im = finish(img, w, h)
    return png_bytes(im, make_nptc_chunk([12, 14], [12, 16], (12, 12, 7, 8), [TRANS_COLOR]*6 + [NO_COLOR]*3))


def make_actionbar_9p(w, h, fill, hairline=None):
    img = Image.new('RGBA', (w, h), fill)
    if hairline:
        dr = ImageDraw.Draw(img)
        dr.line([(0, h - 1), (w - 1, h - 1)], fill=hairline)
    colors = [rgba_to_argb_u32(fill)] * 6 + [rgba_to_argb_u32(hairline if hairline else fill)] * 3
    return png_bytes(img, make_nptc_chunk([12, 13], [17, 18], (0, 0, 0, 0), colors))


def make_overscroll_edge(w, h, rgb=(0xD0, 0xBC, 0xFF)):
    img = Image.new('RGBA', (w, h), TRANSPARENT)
    px = img.load()
    cx = (w - 1) / 2.0
    for y in range(h):
        vy = 1.0 - (y / max(1, h - 1))
        for x in range(w):
            dx = abs(x - cx) / max(1.0, cx)
            vx = max(0.0, 1.0 - dx * dx)
            a = int(170 * vx * vy)
            px[x, y] = (rgb[0], rgb[1], rgb[2], a)
    return png_bytes(img, quantize=False)


def make_overscroll_glow(w, h, rgb=(0xD0, 0xBC, 0xFF)):
    img = Image.new('RGBA', (w, h), TRANSPARENT)
    px = img.load()
    cx = (w - 1) / 2.0
    for y in range(h):
        ny = y / max(1.0, h - 1)
        for x in range(w):
            nx = (x - cx) / max(1.0, cx * 0.95)
            d2 = nx * nx + ny * ny
            if d2 < 1.0:
                a = int(95 * (1.0 - d2) ** 1.6)
                px[x, y] = (rgb[0], rgb[1], rgb[2], a)
    return png_bytes(img, quantize=False)


def make_fastscroll_thumb(w, h, fill):
    img, dr, s = ss_canvas(w, h)
    # Sleek vertical pill centered horizontally
    dr.rounded_rectangle([11 * s, 4 * s, 19 * s, (h - 4) * s], radius=4 * s, fill=fill)
    return png_bytes(finish(img, w, h))


def recolor_alpha_only(src_bytes, rgb):
    """Preserve exact alpha mask & size of stock Holo PNG (e.g. rotating spinners) with new RGB."""
    im = Image.open(io.BytesIO(src_bytes)).convert('RGBA')
    _, _, _, a = im.split()
    solid = Image.new('RGBA', im.size, (rgb[0], rgb[1], rgb[2], 255))
    solid.putalpha(a)
    return png_bytes(solid)


def make_spinner_am_9p(w, h, line_c, arrow_c):
    img, dr, s = ss_canvas(w, h)
    # Clean Material bottom underline + minimal right-bottom triangle
    dr.line([(2 * s, (h - 5) * s), ((w - 2) * s, (h - 5) * s)], fill=line_c, width=int(1.2 * s))
    tri = [((w - 2) * s, (h - 5) * s), ((w - 2) * s, (h - 11) * s), ((w - 8) * s, (h - 5) * s)]
    dr.polygon(tri, fill=arrow_c)
    im = finish(img, w, h)
    return png_bytes(im, make_nptc_chunk([8, 10], [8, 22], (8, 14, 4, 8), [NO_COLOR] * 9))


def main():
    if len(sys.argv) < 3:
        print('Usage: gen_pixel_framework_assets.py <base_framework_res.apk> <out_dir>', file=sys.stderr)
        sys.exit(2)
    base_apk, out_dir = sys.argv[1], sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)

    assets = {}

    # 1. Switches (mdpi) — sleek Material You capsule track + tonal container pill thumb (keeps white ON/OFF crisp!)
    assets['res/drawable-mdpi/switch_bg_holo_dark.9.png']          = make_switch_bg(20, 28, SURFACE_CARD, OUTLINE, 1)
    assets['res/drawable-mdpi/switch_bg_focused_holo_dark.9.png']  = make_switch_bg(20, 28, (0x24, 0x21, 0x2E, 0xFF), ACCENT, 1)
    assets['res/drawable-mdpi/switch_bg_disabled_holo_dark.9.png'] = make_switch_bg(20, 28, SURFACE_DIS, OUTLINE_SOFT, 1)
    assets['res/drawable-mdpi/switch_thumb_holo_dark.9.png']          = make_switch_thumb(52, 28, INK_OFF_THUMB, INK_OFF_RING, 1)
    assets['res/drawable-mdpi/switch_thumb_activated_holo_dark.9.png'] = make_switch_thumb(52, 28, ACCENT_CONTAINER, ACCENT, 2)
    assets['res/drawable-mdpi/switch_thumb_pressed_holo_dark.9.png']  = make_switch_thumb(52, 28, ACCENT_CONT_HI, ACCENT_BRIGHT, 2)
    assets['res/drawable-mdpi/switch_thumb_disabled_holo_dark.9.png'] = make_switch_thumb(52, 28, SURFACE_PILL, OUTLINE, 1)

    # 2. Checkboxes (mdpi 32x32)
    halo_soft = (0xD0, 0xBC, 0xFF, 0x33)
    halo_press = (0xD0, 0xBC, 0xFF, 0x4D)
    assets['res/drawable-mdpi/btn_check_off_holo_dark.png']                  = make_checkbox(False, INK_HINT)
    assets['res/drawable-mdpi/btn_check_off_focused_holo_dark.png']          = make_checkbox(False, ACCENT, halo_c=halo_soft)
    assets['res/drawable-mdpi/btn_check_off_pressed_holo_dark.png']          = make_checkbox(False, ACCENT, halo_c=halo_press)
    assets['res/drawable-mdpi/btn_check_off_disabled_holo_dark.png']         = make_checkbox(False, INK_DISABLED)
    assets['res/drawable-mdpi/btn_check_off_disabled_focused_holo_dark.png'] = make_checkbox(False, INK_DISABLED, halo_c=(0x84,0x7F,0x90,0x22))
    assets['res/drawable-mdpi/btn_check_on_holo_dark.png']                   = make_checkbox(True, ACCENT, ACCENT, ACCENT_ON)
    assets['res/drawable-mdpi/btn_check_on_focused_holo_dark.png']           = make_checkbox(True, ACCENT_BRIGHT, ACCENT, ACCENT_ON, halo_c=halo_soft)
    assets['res/drawable-mdpi/btn_check_on_pressed_holo_dark.png']           = make_checkbox(True, ACCENT_BRIGHT, ACCENT, ACCENT_ON, halo_c=halo_press)
    assets['res/drawable-mdpi/btn_check_on_disabled_holo_dark.png']          = make_checkbox(True, INK_DISABLED, INK_DISABLED, SURFACE_CARD)
    assets['res/drawable-mdpi/btn_check_on_disabled_focused_holo_dark.png']  = make_checkbox(True, INK_DISABLED, INK_DISABLED, SURFACE_CARD, halo_c=(0x84,0x7F,0x90,0x22))

    # 3. Radio buttons (mdpi 32x32)
    assets['res/drawable-mdpi/btn_radio_off_holo_dark.png']                  = make_radio(False, INK_HINT)
    assets['res/drawable-mdpi/btn_radio_off_focused_holo_dark.png']          = make_radio(False, ACCENT, halo_c=halo_soft)
    assets['res/drawable-mdpi/btn_radio_off_pressed_holo_dark.png']          = make_radio(False, ACCENT, halo_c=halo_press)
    assets['res/drawable-mdpi/btn_radio_off_disabled_holo_dark.png']         = make_radio(False, INK_DISABLED)
    assets['res/drawable-mdpi/btn_radio_off_disabled_focused_holo_dark.png'] = make_radio(False, INK_DISABLED, halo_c=(0x84,0x7F,0x90,0x22))
    assets['res/drawable-mdpi/btn_radio_on_holo_dark.png']                   = make_radio(True, ACCENT, ACCENT)
    assets['res/drawable-mdpi/btn_radio_on_focused_holo_dark.png']           = make_radio(True, ACCENT_BRIGHT, ACCENT, halo_c=halo_soft)
    assets['res/drawable-mdpi/btn_radio_on_pressed_holo_dark.png']           = make_radio(True, ACCENT_BRIGHT, ACCENT, halo_c=halo_press)
    assets['res/drawable-mdpi/btn_radio_on_disabled_holo_dark.png']          = make_radio(True, INK_DISABLED, INK_DISABLED)
    assets['res/drawable-mdpi/btn_radio_on_disabled_focused_holo_dark.png']  = make_radio(True, INK_DISABLED, INK_DISABLED, halo_c=(0x84,0x7F,0x90,0x22))

    # 4. Progress bars & SeekBars/Sliders (mdpi) — exact pixel-aligned 4px tracks
    assets['res/drawable-mdpi/progress_bg_holo_dark.9.png']        = make_track_9p(4, 16, SURFACE_PILL, thickness=4)
    assets['res/drawable-mdpi/progress_secondary_holo_dark.9.png'] = make_track_9p(4, 16, ACCENT_CONTAINER, thickness=4)
    assets['res/drawable-mdpi/progress_primary_holo_dark.9.png']   = make_track_9p(22, 16, ACCENT, thickness=4)
    assets['res/drawable-mdpi/scrubber_track_holo_dark.9.png']     = make_track_9p(10, 12, SURFACE_PILL, thickness=4)
    assets['res/drawable-mdpi/scrubber_secondary_holo.9.png']      = make_track_9p(10, 12, ACCENT_CONTAINER, thickness=4)
    assets['res/drawable-mdpi/scrubber_primary_holo.9.png']        = make_track_9p(10, 12, ACCENT, thickness=4)
    assets['res/drawable-mdpi/scrubber_control_normal_holo.png']   = make_scrubber_thumb(16, ACCENT, edge_c=ACCENT_ON)
    assets['res/drawable-mdpi/scrubber_control_pressed_holo.png']  = make_scrubber_thumb(18, ACCENT_BRIGHT, halo_c=halo_press, edge_c=ACCENT_ON)
    assets['res/drawable-mdpi/scrubber_control_focused_holo.png']  = make_scrubber_thumb(16, ACCENT, halo_c=halo_soft, edge_c=ACCENT_ON)
    assets['res/drawable-mdpi/scrubber_control_disabled_holo.png'] = make_scrubber_thumb(12, INK_DISABLED)

    # 5. Dialogs, Popups & Toasts (mdpi + ldpi toast)
    assets['res/drawable-mdpi/dialog_full_holo_dark.9.png']   = rounded_card_9p(96, 40, SURFACE_CARD, OUTLINE, 1, radius=12, corners='all',    pad=(8, 8, 8, 8), xdivs=[14, 82], ydivs=[14, 26])
    assets['res/drawable-mdpi/dialog_top_holo_dark.9.png']    = rounded_card_9p(96, 22, SURFACE_CARD, OUTLINE, 1, radius=12, corners='top',    pad=(8, 8, 8, 0), xdivs=[14, 82], ydivs=[14, 21])
    assets['res/drawable-mdpi/dialog_middle_holo_dark.9.png'] = rounded_card_9p(96, 16, SURFACE_CARD, OUTLINE, 1, radius=0,  corners='middle', pad=(8, 8, 0, 0), xdivs=[14, 82], ydivs=[0, 16])
    assets['res/drawable-mdpi/dialog_bottom_holo_dark.9.png'] = rounded_card_9p(96, 22, SURFACE_CARD, OUTLINE, 1, radius=12, corners='bottom', pad=(8, 8, 0, 8), xdivs=[14, 82], ydivs=[1, 8])
    assets['res/drawable-mdpi/menu_hardkey_panel_holo_dark.9.png']  = rounded_card_9p(64, 24, SURFACE_CARD, OUTLINE, 1, radius=10, corners='all', pad=(8, 8, 8, 4), xdivs=[12, 52], ydivs=[11, 13])
    assets['res/drawable-mdpi/menu_dropdown_panel_holo_dark.9.png'] = rounded_card_9p(64, 32, SURFACE_CARD, OUTLINE, 1, radius=10, corners='all', pad=(8, 8, 8, 8), xdivs=[12, 52], ydivs=[12, 20])
    assets['res/drawable-ldpi/toast_frame.9.png'] = rounded_card_9p(38, 32, SURFACE_CARD_TR, OUTLINE, 1, radius=14, corners='all', pad=(16, 16, 8, 8), xdivs=[16, 22], ydivs=[15, 17])
    assets['res/drawable-mdpi/toast_frame.9.png'] = rounded_card_9p(52, 44, SURFACE_CARD_TR, OUTLINE, 1, radius=20, corners='all', pad=(24, 24, 11, 11), xdivs=[24, 28], ydivs=[21, 23])

    # 6. Buttons & Toggle Buttons (mdpi 26x32)
    assets['res/drawable-mdpi/btn_default_normal_holo_dark.9.png']           = rounded_card_9p(26, 32, SURFACE_PILL, OUTLINE, 1, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 8, 8), xdivs=[12, 14], ydivs=[15, 17])
    assets['res/drawable-mdpi/btn_default_pressed_holo_dark.9.png']          = rounded_card_9p(26, 32, ACCENT_CONTAINER, ACCENT, 1, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 8, 8), xdivs=[12, 14], ydivs=[15, 17])
    assets['res/drawable-mdpi/btn_default_focused_holo_dark.9.png']          = rounded_card_9p(26, 32, SURFACE_PILL, ACCENT, 2, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 8, 8), xdivs=[12, 14], ydivs=[15, 17])
    assets['res/drawable-mdpi/btn_default_disabled_holo_dark.9.png']         = rounded_card_9p(26, 32, SURFACE_DIS, OUTLINE_SOFT, 1, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 8, 8), xdivs=[12, 14], ydivs=[15, 17])
    assets['res/drawable-mdpi/btn_default_disabled_focused_holo_dark.9.png'] = rounded_card_9p(26, 32, SURFACE_DIS, ACCENT_CONTAINER, 1, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 8, 8), xdivs=[12, 14], ydivs=[15, 17])

    for state, fill, brd in [
        ('off_normal',           SURFACE_PILL,     OUTLINE),
        ('off_pressed',          ACCENT_BAR,       ACCENT),
        ('off_focused',          SURFACE_PILL,     ACCENT),
        ('off_disabled',         SURFACE_DIS,      OUTLINE_SOFT),
        ('off_disabled_focused', SURFACE_DIS,      ACCENT_CONTAINER),
        ('on_normal',            ACCENT_CONTAINER, ACCENT),
        ('on_pressed',           ACCENT_CONT_HI,   ACCENT_BRIGHT),
        ('on_focused',           ACCENT_CONTAINER, ACCENT_BRIGHT),
        ('on_disabled',          SURFACE_PILL,     OUTLINE),
        ('on_disabled_focused',  SURFACE_PILL,     OUTLINE),
    ]:
        assets[f'res/drawable-mdpi/btn_toggle_{state}_holo_dark.9.png'] = rounded_card_9p(
            26, 32, fill, brd, 1, radius=11, inset=(2, 3, 2, 3), pad=(12, 12, 4, 4), xdivs=[12, 14], ydivs=[15, 17]
        )

    # 7. TextFields (mdpi 26x32)
    for prefix in ('textfield_', 'textfield_multiline_'):
        assets[f'res/drawable-mdpi/{prefix}activated_holo_dark.9.png']        = make_textfield_9p(26, 32, ACCENT, 2, 4)
        assets[f'res/drawable-mdpi/{prefix}focused_holo_dark.9.png']          = make_textfield_9p(26, 32, ACCENT, 2, 4)
        assets[f'res/drawable-mdpi/{prefix}default_holo_dark.9.png']          = make_textfield_9p(26, 32, INK_OFF_RING, 1, 3)
        assets[f'res/drawable-mdpi/{prefix}disabled_holo_dark.9.png']         = make_textfield_9p(26, 32, OUTLINE, 1, 2)
        assets[f'res/drawable-mdpi/{prefix}disabled_focused_holo_dark.9.png'] = make_textfield_9p(26, 32, ACCENT_CONTAINER, 1, 2)

    # 8. List states, Dividers, Tabs (mdpi)
    assets['res/drawable-mdpi/list_pressed_holo_dark.9.png']  = solid_9p(6, 6, (0xD0, 0xBC, 0xFF, 0x33), (2, 4), (2, 4))
    assets['res/drawable-mdpi/list_selected_holo_dark.9.png'] = solid_9p(6, 6, (0xD0, 0xBC, 0xFF, 0x26), (2, 4), (2, 4))
    assets['res/drawable-mdpi/list_longpressed_holo.9.png']   = solid_9p(6, 6, (0xD0, 0xBC, 0xFF, 0x3D), (2, 4), (2, 4))
    assets['res/drawable-mdpi/list_activated_holo.9.png']     = solid_9p(6, 6, (0xD0, 0xBC, 0xFF, 0x2B), (2, 4), (2, 4))
    assets['res/drawable-mdpi/list_focused_holo.9.png']       = rounded_card_9p(6, 6, (0xD0, 0xBC, 0xFF, 0x22), (0xD0, 0xBC, 0xFF, 0x80), 1, radius=0, pad=(0,0,0,0), xdivs=[2,4], ydivs=[2,4])
    assets['res/drawable-mdpi/list_divider_holo_dark.9.png']  = solid_9p(1, 1, OUTLINE_SOFT, (0, 1), (0, 1))
    # Section divider: sleek subtle bottom hairline instead of thick 2013 line
    sec = Image.new('RGBA', (6, 32), TRANSPARENT)
    ImageDraw.Draw(sec).line([(0, 30), (5, 30)], fill=OUTLINE)
    assets['res/drawable-mdpi/list_section_divider_holo_dark.9.png'] = png_bytes(
        sec, make_nptc_chunk([2, 4], [2, 4], (0, 0, 0, 0), [TRANS_COLOR]*6 + [NO_COLOR]*3)
    )
    for tname in ('tab_selected_holo.9.png', 'tab_selected_focused_holo.9.png', 'tab_selected_pressed_holo.9.png'):
        t_img = Image.new('RGBA', (2, 8), TRANSPARENT)
        ImageDraw.Draw(t_img).rectangle([0, 4, 1, 7], fill=ACCENT)
        assets[f'res/drawable-mdpi/{tname}'] = png_bytes(
            t_img, make_nptc_chunk([0, 2], [0, 2], (0, 0, 0, 0), [TRANS_COLOR, NO_COLOR])
        )

    # 9. ActionBar / CAB flat OLED surfaces (kills 2013 gray/teal gradients!)
    assets['res/drawable-mdpi/ab_solid_dark_holo.9.png']              = make_actionbar_9p(24, 24, SURFACE_WINDOW, OUTLINE_SOFT)
    assets['res/drawable-mdpi/ab_stacked_solid_dark_holo.9.png']      = make_actionbar_9p(24, 24, SURFACE_WINDOW, OUTLINE_SOFT)
    assets['res/drawable-mdpi/ab_bottom_solid_dark_holo.9.png']       = make_actionbar_9p(24, 24, SURFACE_WINDOW, OUTLINE_SOFT)
    assets['res/drawable-mdpi/ab_transparent_dark_holo.9.png']        = make_actionbar_9p(24, 24, TRANSPARENT, OUTLINE_SOFT)
    assets['res/drawable-mdpi/ab_stacked_transparent_dark_holo.9.png'] = make_actionbar_9p(24, 24, TRANSPARENT, OUTLINE_SOFT)
    assets['res/drawable-mdpi/ab_bottom_transparent_dark_holo.9.png'] = make_actionbar_9p(24, 24, TRANSPARENT, OUTLINE_SOFT)
    assets['res/drawable-mdpi/cab_background_top_holo_dark.9.png']    = make_actionbar_9p(24, 24, ACCENT_BAR, ACCENT)
    assets['res/drawable-mdpi/cab_background_bottom_holo_dark.9.png'] = make_actionbar_9p(24, 24, ACCENT_BAR, OUTLINE)

    # 10. Overscroll edge/glow (ldpi + mdpi) — Pixel Lavender instead of Holo blue!
    assets['res/drawable-ldpi/overscroll_edge.png'] = make_overscroll_edge(240, 8)
    assets['res/drawable-ldpi/overscroll_glow.png'] = make_overscroll_glow(240, 93)
    assets['res/drawable-mdpi/overscroll_edge.png'] = make_overscroll_edge(522, 12)
    assets['res/drawable-mdpi/overscroll_glow.png'] = make_overscroll_glow(522, 135)

    # 11. Fastscroll thumbs + Spinners (mdpi)
    assets['res/drawable-mdpi/fastscroll_thumb_default_holo.png'] = make_fastscroll_thumb(30, 54, INK_OFF_RING)
    assets['res/drawable-mdpi/fastscroll_thumb_pressed_holo.png'] = make_fastscroll_thumb(30, 54, ACCENT)
    assets['res/drawable-mdpi/spinner_default_holo_dark_am.9.png']     = make_spinner_am_9p(22, 32, INK_OFF_RING, INK_HINT)
    assets['res/drawable-mdpi/spinner_focused_holo_dark_am.9.png']     = make_spinner_am_9p(22, 32, ACCENT, ACCENT)
    assets['res/drawable-mdpi/spinner_pressed_holo_dark_am.9.png']     = make_spinner_am_9p(22, 32, ACCENT_BRIGHT, ACCENT_BRIGHT)
    assets['res/drawable-mdpi/spinner_disabled_holo_dark_am.9.png']    = make_spinner_am_9p(22, 32, OUTLINE, INK_DISABLED)
    assets['res/drawable-mdpi/spinner_ab_default_holo_dark_am.9.png']  = make_spinner_am_9p(22, 32, INK_OFF_RING, INK_HINT)
    assets['res/drawable-mdpi/spinner_ab_focused_holo_dark_am.9.png']  = make_spinner_am_9p(22, 32, ACCENT, ACCENT)
    assets['res/drawable-mdpi/spinner_ab_pressed_holo_dark_am.9.png']  = make_spinner_am_9p(22, 32, ACCENT_BRIGHT, ACCENT_BRIGHT)
    assets['res/drawable-mdpi/spinner_ab_disabled_holo_dark_am.9.png'] = make_spinner_am_9p(22, 32, OUTLINE, INK_DISABLED)

    # Recolor stock circular loading spinners (preserving alpha geometry)
    with zipfile.ZipFile(base_apk, 'r') as z:
        znames = set(z.namelist())
        for sz in (16, 20, 48, 76):
            for kind, rgb in [('outer', (0xD0, 0xBC, 0xFF)), ('inner', (0x4F, 0x37, 0x8B))]:
                rp = f'res/drawable-mdpi/spinner_{sz}_{kind}_holo.png'
                if rp in znames:
                    assets[rp] = recolor_alpha_only(z.read(rp), rgb)

        # Write & verify strictly against base_apk entries + exact dimensions
        written = 0
        total_bytes = 0
        for rel, data in sorted(assets.items()):
            assert rel in znames, f'Target entry does not exist in base APK: {rel}'
            orig = z.read(rel)
            ow, oh = struct.unpack_from('>II', orig, 16)
            if rel.endswith('.9.png'):
                verify_nptc(data, ow, oh)
            else:
                w, h = struct.unpack_from('>II', data, 16)
                assert (w, h) == (ow, oh), f'Size mismatch {rel}: {w}x{h} != {ow}x{oh}'
            dst = os.path.join(out_dir, rel.replace('/', os.sep))
            os.makedirs(os.path.dirname(dst), exist_ok=True)
            with open(dst, 'wb') as f:
                f.write(data)
            written += 1
            total_bytes += len(data)

    print(f'GEN_ASSETS_OK count={written} total_bytes={total_bytes}')


if __name__ == '__main__':
    main()
