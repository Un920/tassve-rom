#!/usr/bin/env python3
"""Deterministic Mini Pixel LDPI icon & binary npTc 9-patch asset generator
for Milestone 4.5: TassVECalculator, TassVEClock, TassVEMusic, Mms, and Gallery.
Reuses the verified big-endian Res_png_9patch npTc encoder from M4.4.
"""
import io
import math
import os
import struct
import sys
import zipfile
import zlib
from PIL import Image, ImageDraw

SURFACE_WINDOW   = (0x12, 0x11, 0x16, 0xFF)
SURFACE_CARD     = (0x1D, 0x1B, 0x24, 0xFF)
SURFACE_PILL     = (0x2B, 0x29, 0x33, 0xFF)
OUTLINE          = (0x3A, 0x37, 0x46, 0xFF)
ACCENT           = (0xD0, 0xBC, 0xFF, 0xFF)
ACCENT_ON        = (0x38, 0x1E, 0x72, 0xFF)
ACCENT_CONTAINER = (0x4F, 0x37, 0x8B, 0xFF)
INK_PRIMARY      = (0xF4, 0xEF, 0xF4, 0xFF)
INK_SECONDARY    = (0xB5, 0xB0, 0xC0, 0xFF)
INK_DISABLED     = (0x6E, 0x69, 0x7A, 0xFF)
TRANSPARENT      = (0x00, 0x00, 0x00, 0x00)
NO_COLOR         = 0x00000001


def make_nptc_chunk(xdivs, ydivs, pad, colors):
    nx, ny, nc = len(xdivs), len(ydivs), len(colors)
    header = struct.pack('<BBBB', 0, nx, ny, nc) + struct.pack('>II', 0, 0)
    header += struct.pack('>IIII', pad[0], pad[1], pad[2], pad[3])
    header += struct.pack('>I', 0)
    return header + struct.pack(f'>{nx}I', *xdivs) + struct.pack(f'>{ny}I', *ydivs) + struct.pack(f'>{nc}I', *colors)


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
    return bytes(out)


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
    return w, h, (xdivs, ydivs, pad, [NO_COLOR] * nc)


def write_file(root, rel, data):
    p = os.path.join(root, rel.replace('/', os.sep))
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, 'wb') as f:
        f.write(data)


def ss(w, h, scale=4):
    im = Image.new('RGBA', (w * scale, h * scale), TRANSPARENT)
    return im, ImageDraw.Draw(im), float(scale)


def gen_calc_icon(out_dir):
    size = 36
    im, dr, s = ss(size, size)
    dr.rounded_rectangle([2 * s, 2 * s, 34 * s, 34 * s], radius=10 * s, fill=(0x24, 0x22, 0x30, 255))
    # 2x2 mini symbol quadrants
    # +
    dr.line([(10 * s, 12.5 * s), (15.5 * s, 12.5 * s)], fill=INK_PRIMARY, width=int(2.2 * s))
    dr.line([(12.75 * s, 9.75 * s), (12.75 * s, 15.25 * s)], fill=INK_PRIMARY, width=int(2.2 * s))
    # -
    dr.line([(20.5 * s, 12.5 * s), (26 * s, 12.5 * s)], fill=INK_SECONDARY, width=int(2.2 * s))
    # x
    dr.line([(10.5 * s, 21 * s), (15 * s, 25.5 * s)], fill=INK_SECONDARY, width=int(2.2 * s))
    dr.line([(15 * s, 21 * s), (10.5 * s, 25.5 * s)], fill=INK_SECONDARY, width=int(2.2 * s))
    # = pill in lavender
    dr.rounded_rectangle([19 * s, 19.2 * s, 27.8 * s, 27.8 * s], radius=4 * s, fill=ACCENT)
    dr.line([(21.1 * s, 22.3 * s), (25.7 * s, 22.3 * s)], fill=ACCENT_ON, width=int(1.7 * s))
    dr.line([(21.1 * s, 24.8 * s), (25.7 * s, 24.8 * s)], fill=ACCENT_ON, width=int(1.7 * s))
    write_file(out_dir, 'drawable-ldpi/ic_launcher.png', encode_png(im.resize((size, size), Image.LANCZOS)))
    print('GEN_CALC_ICON_OK')


def gen_clock_icon(out_dir):
    size = 36
    im, dr, s = ss(size, size)
    dr.rounded_rectangle([2 * s, 2 * s, 34 * s, 34 * s], radius=10 * s, fill=(0x25, 0x22, 0x35, 255))
    dr.ellipse([8 * s, 8 * s, 28 * s, 28 * s], fill=ACCENT_CONTAINER)
    dr.ellipse([9.5 * s, 9.5 * s, 26.5 * s, 26.5 * s], outline=ACCENT, width=int(1.6 * s))
    dr.line([(18 * s, 18 * s), (18 * s, 12.2 * s)], fill=INK_PRIMARY, width=int(2.0 * s))
    dr.line([(18 * s, 18 * s), (22.6 * s, 20.6 * s)], fill=ACCENT, width=int(2.0 * s))
    dr.ellipse([16.5 * s, 16.5 * s, 19.5 * s, 19.5 * s], fill=ACCENT)
    write_file(out_dir, 'drawable-ldpi/ic_launcher.png', encode_png(im.resize((size, size), Image.LANCZOS)))
    print('GEN_CLOCK_ICON_OK')


def gen_music_icon(out_dir):
    size = 36
    im, dr, s = ss(size, size)
    dr.rounded_rectangle([2 * s, 2 * s, 34 * s, 34 * s], radius=10 * s, fill=(0x31, 0x23, 0x45, 255))
    # Music note glyph
    dr.ellipse([10.5 * s, 20.5 * s, 17.5 * s, 26.5 * s], fill=ACCENT)
    dr.ellipse([19.5 * s, 18.5 * s, 26.5 * s, 24.5 * s], fill=ACCENT)
    dr.line([(16.5 * s, 23 * s), (16.5 * s, 11.5 * s)], fill=ACCENT, width=int(2.2 * s))
    dr.line([(25.5 * s, 21 * s), (25.5 * s, 9.8 * s)], fill=ACCENT, width=int(2.2 * s))
    dr.polygon([(15.5 * s, 11.2 * s), (26.5 * s, 9.2 * s), (26.5 * s, 13.0 * s), (15.5 * s, 15.0 * s)], fill=ACCENT)
    write_file(out_dir, 'drawable-ldpi/ic_launcher.png', encode_png(im.resize((size, size), Image.LANCZOS)))
    print('GEN_MUSIC_ICON_OK')


def draw_send_icon(w, h, fg):
    im, dr, s = ss(w, h)
    # Material rounded paper-plane send icon
    p = [
        (w * 0.16 * s, h * 0.18 * s),
        (w * 0.88 * s, h * 0.50 * s),
        (w * 0.16 * s, h * 0.82 * s),
        (w * 0.28 * s, h * 0.55 * s),
        (w * 0.62 * s, h * 0.50 * s),
        (w * 0.28 * s, h * 0.45 * s),
    ]
    dr.polygon(p, fill=fg)
    return encode_png(im.resize((w, h), Image.LANCZOS))


def draw_compose_icon(w, h, fg):
    im, dr, s = ss(w, h)
    sw = max(1, int(min(w, h) * 0.08 * s))
    # Rounded square note + diagonal pencil
    dr.rounded_rectangle([w * 0.16 * s, h * 0.22 * s, w * 0.78 * s, h * 0.84 * s],
                         radius=w * 0.10 * s, outline=fg, width=sw)
    dr.line([(w * 0.44 * s, h * 0.56 * s), (w * 0.84 * s, h * 0.16 * s)], fill=fg, width=int(sw * 1.25))
    return encode_png(im.resize((w, h), Image.LANCZOS))


def draw_bubble_9p(w, h, fill, border, nptc_meta, radius=6):
    xdivs, ydivs, pad, colors = nptc_meta
    # Ensure safe padding inside bubble
    im, dr, s = ss(w, h)
    x0, y0 = 2 * s, 2 * s
    x1, y1 = (w - 2) * s - 1, (h - 2) * s - 1
    if border is not None:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=radius * s, fill=fill, outline=border, width=max(1, int(0.8 * s)))
    else:
        dr.rounded_rectangle([x0, y0, x1, y1], radius=radius * s, fill=fill)
    out = im.resize((w, h), Image.LANCZOS)
    return encode_png(out, make_nptc_chunk(xdivs, ydivs, pad, colors))


def gen_mms_assets(orig_apk, out_dir):
    count = 0
    with zipfile.ZipFile(orig_apk, 'r') as z:
        for n in sorted(z.namelist()):
            if not n.endswith('.png'):
                continue
            bn = os.path.basename(n)
            if not ('drawable-mdpi' in n or 'drawable-hdpi' in n or 'drawable-xhdpi' in n):
                continue
            raw = z.read(n)
            w, h = struct.unpack_from('>II', raw, 16)
            if bn == 'ic_send_holo_light.png':
                write_file(out_dir, n, draw_send_icon(w, h, ACCENT))
                count += 1
            elif bn == 'ic_send_disabled_holo_light.png':
                write_file(out_dir, n, draw_send_icon(w, h, INK_DISABLED))
                count += 1
            elif bn == 'ic_menu_msg_compose_holo_dark.png':
                write_file(out_dir, n, draw_compose_icon(w, h, ACCENT))
                count += 1
            elif bn == 'hairline_left.9.png':
                _, _, meta = read_stock_nptc(z, n)
                if meta:
                    write_file(out_dir, n, draw_bubble_9p(w, h, SURFACE_CARD, OUTLINE, meta, radius=5))
                    count += 1
            elif bn == 'hairline_right.9.png':
                _, _, meta = read_stock_nptc(z, n)
                if meta:
                    write_file(out_dir, n, draw_bubble_9p(w, h, ACCENT_CONTAINER, None, meta, radius=5))
                    count += 1
    print(f'GEN_MMS_OK count={count}')


def main():
    mode = sys.argv[1]
    out_dir = sys.argv[2]
    os.makedirs(out_dir, exist_ok=True)
    if mode == 'calc':
        gen_calc_icon(out_dir)
    elif mode == 'clock':
        gen_clock_icon(out_dir)
    elif mode == 'music':
        gen_music_icon(out_dir)
    elif mode == 'mms':
        gen_mms_assets(sys.argv[3], out_dir)
    else:
        raise ValueError(f'Unknown mode: {mode}')


if __name__ == '__main__':
    main()
