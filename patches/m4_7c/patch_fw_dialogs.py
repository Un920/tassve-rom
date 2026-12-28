#!/usr/bin/env python3
"""
Milestone 4.7C framework-res.apk Dialog Overhaul:
1. Patches res/layout/alert_dialog_holo.xml in place (AXML):
   - Hides titleDivider (0x01020271) and titleDividerTop (0x01020278)
     (transparent background, 0dp height, visibility=gone).
   - Sets buttonPanel (0x01020272) showDividers=0 (kills top divider bar).
2. Replaces res/drawable-{mdpi,hdpi,xhdpi}/dialog_{full,top,middle,bottom}_holo_dark.9.png
   with clean Material 3 #211F26 rounded dark cards (valid npTc chunks, exact stock sizes)
   and makes dialog_divider_horizontal_holo_dark.9.png transparent.
3. Preserves ZIP_STORED + 4-byte-aligned resources.arsc and all other APK entries.
"""
import io
import os
import struct
import sys
import zipfile
import zlib
from PIL import Image, ImageDraw

SURFACE = (0x21, 0x1F, 0x26, 0xFF)   # M3 dialog surface #211F26
OUTLINE = (0x3A, 0x37, 0x46, 0xFF)   # subtle hairline
TRANS   = (0x00, 0x00, 0x00, 0x00)


def make_nptc(xdivs, ydivs, pad, colors):
    nx, ny, nc = len(xdivs), len(ydivs), len(colors)
    hdr = struct.pack('<BBBB', 0, nx, ny, nc) + struct.pack('>II', 0, 0)
    hdr += struct.pack('>IIII', *pad) + struct.pack('>I', 0)
    return hdr + struct.pack(f'>{nx}I', *xdivs) + struct.pack(f'>{ny}I', *ydivs) + struct.pack(f'>{nc}I', *colors)


def read_nptc(png_data):
    idx = png_data.find(b'npTc')
    if idx < 4:
        return None
    clen = struct.unpack_from('>I', png_data, idx - 4)[0]
    payload = png_data[idx + 4:idx + 4 + clen]
    _, nx, ny, nc = struct.unpack_from('<BBBB', payload, 0)
    pad = struct.unpack_from('>IIII', payload, 12)
    off = 32
    xdivs = list(struct.unpack_from(f'>{nx}I', payload, off)); off += 4 * nx
    ydivs = list(struct.unpack_from(f'>{ny}I', payload, off)); off += 4 * ny
    colors = list(struct.unpack_from(f'>{nc}I', payload, off))
    return xdivs, ydivs, pad, colors


def encode_9p(img, nptc_body):
    buf = io.BytesIO()
    img.save(buf, format='PNG', optimize=True, compress_level=9)
    raw = buf.getvalue()
    out = bytearray(raw[:8])
    pos = 8
    inserted = False
    while pos < len(raw):
        clen = struct.unpack_from('>I', raw, pos)[0]
        ctype = raw[pos + 4:pos + 8]
        chunk_end = pos + 12 + clen
        if not inserted and ctype == b'IDAT':
            crc = zlib.crc32(b'npTc' + nptc_body) & 0xFFFFFFFF
            out += struct.pack('>I', len(nptc_body)) + b'npTc' + nptc_body + struct.pack('>I', crc)
            inserted = True
        out += raw[pos:chunk_end]
        pos = chunk_end
    assert inserted
    return bytes(out)


def make_dialog_9p(orig_bytes, part, density_scale):
    orig = Image.open(io.BytesIO(orig_bytes))
    w, h = orig.size
    parsed = read_nptc(orig_bytes)
    assert parsed is not None, f'Missing npTc in dialog {part}'
    xdivs, ydivs, pad, colors = parsed

    s = 4
    img = Image.new('RGBA', (w * s, h * s), TRANS)
    dr = ImageDraw.Draw(img)
    r = max(4, min(min(w, h) // 2 - 2, int(round(16 * density_scale)))) * s
    inset = int(round(1 * density_scale)) * s
    x0, y0, x1, y1 = inset, inset, w * s - inset - 1, h * s - inset - 1

    if part == 'full':
        dr.rounded_rectangle([x0, y0, x1, y1], radius=r, fill=SURFACE, outline=OUTLINE, width=max(1, s // 2))
    elif part == 'top':
        dr.rounded_rectangle([x0, y0, x1, y1 + r], radius=r, fill=SURFACE, outline=OUTLINE, width=max(1, s // 2))
        dr.rectangle([x0 + s, h * s - s, x1 - s, h * s], fill=SURFACE)
    elif part == 'bottom':
        dr.rounded_rectangle([x0, y0 - r, x1, y1], radius=r, fill=SURFACE, outline=OUTLINE, width=max(1, s // 2))
        dr.rectangle([x0 + s, 0, x1 - s, s], fill=SURFACE)
    elif part == 'middle':
        dr.rectangle([x0, 0, x1, h * s], fill=SURFACE)
        dr.line([x0, 0, x0, h * s], fill=OUTLINE, width=max(1, s // 2))
        dr.line([x1, 0, x1, h * s], fill=OUTLINE, width=max(1, s // 2))
    elif part == 'divider':
        pass  # fully transparent

    out_img = img.resize((w, h), Image.LANCZOS)
    # Mark all color regions as NO_COLOR (0x01) so framework draws pixels cleanly
    safe_colors = [0x00000001] * len(colors)
    nptc = make_nptc(xdivs, ydivs, pad, safe_colors)
    return encode_9p(out_img, nptc)


def patch_alert_dialog_axml(raw):
    data = bytearray(raw)
    pos = 8
    strings = []
    patched = 0
    while pos < len(data):
        ctype, chdr, csz = struct.unpack_from('<HHI', data, pos)
        if ctype == 0x0001:
            scnt, stcnt, flags, sstart, ststart = struct.unpack_from('<IIIII', data, pos + 8)
            utf8 = bool(flags & 0x100)
            for i in range(scnt):
                off = pos + sstart + struct.unpack_from('<I', data, pos + 28 + i * 4)[0]
                if utf8:
                    l = data[off + 1]
                    s = data[off + 2:off + 2 + l].decode('utf-8', 'replace')
                else:
                    l = struct.unpack_from('<H', data, off)[0]
                    s = data[off + 2:off + 2 + l * 2].decode('utf-16le', 'replace')
                strings.append(s)
        elif ctype == 0x0102:
            astart, asz, acnt = struct.unpack_from('<HHH', data, pos + 24)
            tag = strings[struct.unpack_from('<i', data, pos + 20)[0]]
            elem_id = None
            attr_offsets = {}
            for i in range(acnt):
                ao = pos + 16 + astart + i * asz
                ans, aname, araw, tsz, tres, ttype, tdata = struct.unpack_from('<iiiHBBI', data, ao)
                nm = strings[aname]
                attr_offsets[nm] = (ao, ttype, tdata)
                if nm == 'id':
                    elem_id = tdata
            # Hide titleDivider (0x01020271) and titleDividerTop (0x01020278)
            if tag == 'View' and elem_id in (0x01020271, 0x01020278):
                if 'background' in attr_offsets:
                    ao = attr_offsets['background'][0]
                    # Set TYPE_INT_COLOR_ARGB8 (0x1c) = 0x00000000 (transparent)
                    struct.pack_into('<BI', data, ao + 15, 0x1c, 0x00000000)
                    patched += 1
                if 'layout_height' in attr_offsets:
                    ao = attr_offsets['layout_height'][0]
                    # Set TYPE_DIMENSION (0x05) = 0dp (0x00000001)
                    struct.pack_into('<BI', data, ao + 15, 0x05, 0x00000001)
                    patched += 1
                if 'visibility' in attr_offsets:
                    ao = attr_offsets['visibility'][0]
                    # Set visibility = gone (2)
                    struct.pack_into('<BI', data, ao + 15, 0x10, 2)
                    patched += 1
            # Remove buttonPanel top divider bar (0x01020272)
            if tag == 'LinearLayout' and elem_id == 0x01020272:
                if 'showDividers' in attr_offsets:
                    ao = attr_offsets['showDividers'][0]
                    struct.pack_into('<BI', data, ao + 15, 0x11, 0)
                    patched += 1
        pos += csz
    assert patched >= 5, f'Expected >=5 AXML edits, got {patched}'
    return bytes(data), patched


def main():
    src_apk, dst_apk = sys.argv[1], sys.argv[2]
    repls = {}
    with zipfile.ZipFile(src_apk, 'r') as z:
        axml, patched = patch_alert_dialog_axml(z.read('res/layout/alert_dialog_holo.xml'))
        repls['res/layout/alert_dialog_holo.xml'] = axml
        for dens, scale in (('mdpi', 0.75), ('hdpi', 1.125), ('xhdpi', 1.5)):
            for part, fn in (
                ('full', 'dialog_full_holo_dark.9.png'),
                ('top', 'dialog_top_holo_dark.9.png'),
                ('middle', 'dialog_middle_holo_dark.9.png'),
                ('bottom', 'dialog_bottom_holo_dark.9.png'),
                ('divider', 'dialog_divider_horizontal_holo_dark.9.png'),
            ):
                key = f'res/drawable-{dens}/{fn}'
                if key in z.namelist():
                    repls[key] = make_dialog_9p(z.read(key), part, scale)

    os.makedirs(os.path.dirname(dst_apk), exist_ok=True)
    with zipfile.ZipFile(src_apk, 'r') as zin, zipfile.ZipFile(dst_apk, 'w') as zout:
        seen = set()
        for info in zin.infolist():
            name = info.filename
            if name in seen:
                continue
            seen.add(name)
            data = repls[name] if name in repls else zin.read(name)
            zi = zipfile.ZipInfo(name, date_time=info.date_time)
            zi.external_attr = info.external_attr
            zi.flag_bits = info.flag_bits & ~0x8
            zi.extra = b''
            if name == 'resources.arsc' or info.compress_type == zipfile.ZIP_STORED:
                zi.compress_type = zipfile.ZIP_STORED
                pos = zout.fp.tell()
                pad = (4 - ((pos + 30 + len(name.encode('utf-8'))) % 4)) % 4
                if pad:
                    zi.extra = b'\x00' * pad
            else:
                zi.compress_type = info.compress_type
            zout.writestr(zi, data)

    with zipfile.ZipFile(dst_apk, 'r') as zc:
        ai = zc.getinfo('resources.arsc')
        assert ai.compress_type == zipfile.ZIP_STORED
        off = ai.header_offset + 30 + len(ai.filename) + len(ai.extra)
        assert off % 4 == 0, f'resources.arsc misaligned: {off}'
    print(f'FW_DIALOGS_OK axml_edits={patched} repls={len(repls)} size={os.path.getsize(dst_apk)} arsc_mod4=0')


if __name__ == '__main__':
    main()
