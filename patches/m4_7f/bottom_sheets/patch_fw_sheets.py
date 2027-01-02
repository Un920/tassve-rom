#!/usr/bin/env python3
"""
Milestone 4.7F — Pixel Bottom-Sheet AlertDialog patcher for framework-res.apk:
1. Compiles M3 bottom-sheet layouts with aapt.exe (API 19) and remaps 0x7f refs
   to exact KitKat internal 0x01XXXXXX IDs:
   - res/layout/alert_dialog_holo.xml
   - res/layout/select_dialog_item_holo.xml
   - res/layout/select_dialog_singlechoice_holo.xml
   - res/layout/select_dialog_multichoice_holo.xml
2. Compiles M3 bottom-sheet window animations with aapt.exe:
   - res/anim/dialog_enter.xml (slide-up + fade, decelerate_quint / cubic)
   - res/anim/dialog_exit.xml  (slide-down + fade, accelerate_cubic / quad)
3. Rebuilds res/drawable-{mdpi,hdpi,xhdpi}/dialog_{full,top,middle,bottom}_holo_dark.9.png
   with #1E1C24 fill, zero border, 25dp rounded TOP corners, flat 0dp bottom corners.
4. Keeps dialog_divider_horizontal_holo_{dark,light}.9.png and list_divider_holo_dark.9.png transparent.
5. Preserves ZIP_STORED + 4-byte-aligned resources.arsc.
"""
import io
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile
import zlib
from PIL import Image, ImageDraw

AAPT = r'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe'
ANDROID_JAR = r'C:\Users\Un9\Desktop\GT-S5570I\artifacts\legacy-sdk\platforms\android-19\android.jar'

SURFACE = (0x1E, 0x1C, 0x24, 0xFF)  # #1E1C24 dark bottom sheet surface
TRANS = (0x00, 0x00, 0x00, 0x00)

ID_MAP = {
    'p_parentPanel':     0x0102026d,
    'p_topPanel':        0x0102026e,
    'p_titleTemplate':   0x0102026f,
    'p_alertTitle':      0x01020270,
    'p_titleDivider':    0x01020271,
    'p_buttonPanel':     0x01020272,
    'p_contentPanel':    0x01020275,
    'p_scrollView':      0x01020276,
    'p_customPanel':     0x01020277,
    'p_titleDividerTop': 0x01020278,
}

DIMEN_MAP = {
    'd_title_h':   0x0105003a,
    'd_btn_bar_h': 0x0105003b,
}

MANIFEST_XML = '''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.tassve.fwsheet"
    android:versionCode="1"
    android:versionName="1.0">
    <uses-sdk android:minSdkVersion="19" android:targetSdkVersion="19" />
</manifest>
'''

IDS_XML = '''<?xml version="1.0" encoding="utf-8"?>
<resources>
    <item type="id" name="p_parentPanel" />
    <item type="id" name="p_topPanel" />
    <item type="id" name="p_titleTemplate" />
    <item type="id" name="p_alertTitle" />
    <item type="id" name="p_titleDivider" />
    <item type="id" name="p_buttonPanel" />
    <item type="id" name="p_contentPanel" />
    <item type="id" name="p_scrollView" />
    <item type="id" name="p_customPanel" />
    <item type="id" name="p_titleDividerTop" />
    <dimen name="d_title_h">28dp</dimen>
    <dimen name="d_btn_bar_h">0dp</dimen>
</resources>
'''

ALERT_DIALOG_HOLO_XML = '''<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@id/p_parentPanel"
    android:orientation="vertical"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginStart="0dp"
    android:layout_marginEnd="0dp"
    android:paddingBottom="10dp">

    <LinearLayout
        android:id="@id/p_topPanel"
        android:orientation="vertical"
        android:layout_width="match_parent"
        android:layout_height="wrap_content">

        <View
            android:id="@id/p_titleDividerTop"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:background="@android:color/transparent"
            android:visibility="gone" />

        <LinearLayout
            android:id="@id/p_titleTemplate"
            android:orientation="horizontal"
            android:gravity="center_vertical|start"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:layout_marginStart="18dp"
            android:layout_marginEnd="18dp"
            android:layout_marginTop="2dp"
            android:layout_marginBottom="10dp"
            android:minHeight="28dp">

            <ImageView
                android:id="@android:id/icon"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:paddingEnd="8dp"
                android:src="@null" />

            <com.android.internal.widget.DialogTitle
                android:id="@id/p_alertTitle"
                style="?android:attr/windowTitleStyle"
                android:singleLine="true"
                android:ellipsize="end"
                android:textAlignment="viewStart"
                android:textColor="#FFF4EFF4"
                android:textSize="17sp"
                android:fontFamily="sans-serif-medium"
                android:layout_width="match_parent"
                android:layout_height="wrap_content" />
        </LinearLayout>

        <View
            android:id="@id/p_titleDivider"
            android:layout_width="match_parent"
            android:layout_height="0dp"
            android:background="@android:color/transparent"
            android:visibility="gone" />
    </LinearLayout>

    <LinearLayout
        android:id="@id/p_contentPanel"
        android:orientation="vertical"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:minHeight="0dp">

        <ScrollView
            android:id="@id/p_scrollView"
            android:clipToPadding="false"
            android:layout_width="match_parent"
            android:layout_height="wrap_content">

            <TextView
                android:id="@android:id/message"
                style="?android:attr/textAppearanceMedium"
                android:textColor="#FFB5B0C0"
                android:textSize="13sp"
                android:paddingStart="18dp"
                android:paddingEnd="18dp"
                android:paddingTop="2dp"
                android:paddingBottom="10dp"
                android:layout_width="match_parent"
                android:layout_height="wrap_content" />
        </ScrollView>
    </LinearLayout>

    <FrameLayout
        android:id="@id/p_customPanel"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:minHeight="0dp">

        <FrameLayout
            android:id="@android:id/custom"
            android:layout_width="match_parent"
            android:layout_height="wrap_content" />
    </FrameLayout>

    <LinearLayout
        android:id="@id/p_buttonPanel"
        android:orientation="vertical"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:showDividers="none"
        android:minHeight="0dp">

        <LinearLayout
            style="?android:attr/buttonBarStyle"
            android:orientation="horizontal"
            android:gravity="end|center_vertical"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:paddingStart="16dp"
            android:paddingEnd="16dp"
            android:paddingTop="8dp"
            android:paddingBottom="4dp"
            android:showDividers="none"
            android:measureWithLargestChild="false">

            <Button
                android:id="@android:id/button3"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="0dp"
                android:minHeight="34dp"
                android:paddingStart="14dp"
                android:paddingEnd="14dp"
                android:maxLines="1"
                android:textAllCaps="false"
                android:textColor="#FFD0BCFF"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />

            <Button
                android:id="@android:id/button2"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="0dp"
                android:minHeight="34dp"
                android:paddingStart="14dp"
                android:paddingEnd="14dp"
                android:maxLines="1"
                android:textAllCaps="false"
                android:textColor="#FFD0BCFF"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />

            <Button
                android:id="@android:id/button1"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="0dp"
                android:minHeight="34dp"
                android:paddingStart="14dp"
                android:paddingEnd="14dp"
                android:maxLines="1"
                android:textAllCaps="false"
                android:textColor="#FF381E72"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />
        </LinearLayout>
    </LinearLayout>
</LinearLayout>
'''

SELECT_ITEM_XML = '''<?xml version="1.0" encoding="utf-8"?>
<TextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/text1"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:minHeight="44dp"
    android:gravity="center_vertical|start"
    android:ellipsize="marquee"
    android:textAppearance="?android:attr/textAppearanceMedium"
    android:textColor="#FFF4EFF4"
    android:textSize="14sp"
    android:fontFamily="sans-serif-medium"
    android:paddingStart="14dp"
    android:paddingEnd="14dp"
    android:paddingTop="9dp"
    android:paddingBottom="9dp" />
'''

SINGLE_CHOICE_XML = '''<?xml version="1.0" encoding="utf-8"?>
<CheckedTextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/text1"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:minHeight="44dp"
    android:gravity="center_vertical|start"
    android:ellipsize="marquee"
    android:textAppearance="?android:attr/textAppearanceMedium"
    android:textColor="#FFF4EFF4"
    android:textSize="14sp"
    android:fontFamily="sans-serif-medium"
    android:checkMark="@null"
    android:drawableLeft="?android:attr/listChoiceIndicatorSingle"
    android:drawableStart="?android:attr/listChoiceIndicatorSingle"
    android:drawablePadding="12dp"
    android:paddingStart="14dp"
    android:paddingEnd="14dp"
    android:paddingTop="9dp"
    android:paddingBottom="9dp" />
'''

MULTI_CHOICE_XML = '''<?xml version="1.0" encoding="utf-8"?>
<CheckedTextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/text1"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:minHeight="44dp"
    android:gravity="center_vertical|start"
    android:ellipsize="marquee"
    android:textAppearance="?android:attr/textAppearanceMedium"
    android:textColor="#FFF4EFF4"
    android:textSize="14sp"
    android:fontFamily="sans-serif-medium"
    android:checkMark="@null"
    android:drawableLeft="?android:attr/listChoiceIndicatorMultiple"
    android:drawableStart="?android:attr/listChoiceIndicatorMultiple"
    android:drawablePadding="12dp"
    android:paddingStart="14dp"
    android:paddingEnd="14dp"
    android:paddingTop="9dp"
    android:paddingBottom="9dp" />
'''

DIALOG_ENTER_XML = '''<?xml version="1.0" encoding="utf-8"?>
<set xmlns:android="http://schemas.android.com/apk/res/android"
    android:shareInterpolator="false">
    <translate
        android:interpolator="@android:interpolator/decelerate_quint"
        android:duration="260"
        android:fromYDelta="100%p"
        android:toYDelta="0%" />
    <alpha
        android:interpolator="@android:interpolator/decelerate_cubic"
        android:duration="180"
        android:fromAlpha="0.0"
        android:toAlpha="1.0" />
</set>
'''

DIALOG_EXIT_XML = '''<?xml version="1.0" encoding="utf-8"?>
<set xmlns:android="http://schemas.android.com/apk/res/android"
    android:shareInterpolator="false">
    <translate
        android:interpolator="@android:interpolator/accelerate_cubic"
        android:duration="190"
        android:fromYDelta="0%"
        android:toYDelta="100%p" />
    <alpha
        android:interpolator="@android:interpolator/accelerate_quad"
        android:duration="160"
        android:fromAlpha="1.0"
        android:toAlpha="0.0" />
</set>
'''


def parse_r_java(r_path):
    remap = {}
    with open(r_path, 'r', encoding='utf-8') as f:
        text = f.read()
    for name, target in {**ID_MAP, **DIMEN_MAP}.items():
        m = re.search(rf'public static final int {name}\s*=\s*(0x[0-9a-fA-F]+);', text)
        if m:
            remap[int(m.group(1), 16)] = target
    return remap


def remap_axml_ids(raw, remap):
    data = bytearray(raw)
    pos = 8
    remapped = 0
    while pos < len(data):
        ctype, chdr, csz = struct.unpack_from('<HHI', data, pos)
        if ctype == 0x0102:
            astart, asz, acnt = struct.unpack_from('<HHH', data, pos + 24)
            for i in range(acnt):
                ao = pos + 16 + astart + i * asz
                _, _, _, _, _, ttype, tdata = struct.unpack_from('<iiiHBBI', data, ao)
                if ttype in (0x01, 0x02) and (tdata & 0xFF000000) == 0x7F000000:
                    if tdata not in remap:
                        raise RuntimeError(f'Unmapped 0x7f resource ref: {hex(tdata)}')
                    struct.pack_into('<I', data, ao + 16, remap[tdata])
                    remapped += 1
        pos += csz
    pos = 8
    while pos < len(data):
        ctype, chdr, csz = struct.unpack_from('<HHI', data, pos)
        if ctype == 0x0102:
            astart, asz, acnt = struct.unpack_from('<HHH', data, pos + 24)
            for i in range(acnt):
                ao = pos + 16 + astart + i * asz
                _, _, _, _, _, ttype, tdata = struct.unpack_from('<iiiHBBI', data, ao)
                assert not (ttype in (0x01, 0x02) and (tdata & 0xFF000000) == 0x7F000000), hex(tdata)
        pos += csz
    return bytes(data), remapped


def compile_xmls():
    tmp = tempfile.mkdtemp(prefix='tassve_fwsheet_')
    try:
        res_dir = os.path.join(tmp, 'res')
        os.makedirs(os.path.join(res_dir, 'values'))
        os.makedirs(os.path.join(res_dir, 'layout'))
        os.makedirs(os.path.join(res_dir, 'anim'))
        gen_dir = os.path.join(tmp, 'gen')
        os.makedirs(gen_dir)
        manifest = os.path.join(tmp, 'AndroidManifest.xml')
        out_apk = os.path.join(tmp, 'sheet_res.apk')

        with open(manifest, 'w', encoding='utf-8') as f: f.write(MANIFEST_XML)
        with open(os.path.join(res_dir, 'values', 'ids.xml'), 'w', encoding='utf-8') as f: f.write(IDS_XML)
        with open(os.path.join(res_dir, 'layout', 'alert_dialog_holo.xml'), 'w', encoding='utf-8') as f: f.write(ALERT_DIALOG_HOLO_XML)
        with open(os.path.join(res_dir, 'layout', 'select_dialog_item_holo.xml'), 'w', encoding='utf-8') as f: f.write(SELECT_ITEM_XML)
        with open(os.path.join(res_dir, 'layout', 'select_dialog_singlechoice_holo.xml'), 'w', encoding='utf-8') as f: f.write(SINGLE_CHOICE_XML)
        with open(os.path.join(res_dir, 'layout', 'select_dialog_multichoice_holo.xml'), 'w', encoding='utf-8') as f: f.write(MULTI_CHOICE_XML)
        with open(os.path.join(res_dir, 'anim', 'dialog_enter.xml'), 'w', encoding='utf-8') as f: f.write(DIALOG_ENTER_XML)
        with open(os.path.join(res_dir, 'anim', 'dialog_exit.xml'), 'w', encoding='utf-8') as f: f.write(DIALOG_EXIT_XML)

        cmd = [AAPT, 'package', '-f', '-m', '-M', manifest, '-S', res_dir, '-I', ANDROID_JAR, '-J', gen_dir, '-F', out_apk]
        p = subprocess.run(cmd, capture_output=True, text=True)
        if p.returncode != 0:
            raise RuntimeError(f'aapt failed:\n{p.stdout}\n{p.stderr}')

        r_java = os.path.join(gen_dir, 'com', 'tassve', 'fwsheet', 'R.java')
        remap = parse_r_java(r_java)
        result = {}
        total = 0
        targets = (
            'res/layout/alert_dialog_holo.xml',
            'res/layout/select_dialog_item_holo.xml',
            'res/layout/select_dialog_singlechoice_holo.xml',
            'res/layout/select_dialog_multichoice_holo.xml',
            'res/anim/dialog_enter.xml',
            'res/anim/dialog_exit.xml',
        )
        with zipfile.ZipFile(out_apk, 'r') as z:
            for fn in targets:
                fixed, cnt = remap_axml_ids(z.read(fn), remap)
                result[fn] = fixed
                total += cnt
        print(f'COMPILED_SHEET_XMLS_OK files={len(result)} remapped_refs={total}')
        return result
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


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


def encode_png(img, nptc_body=None):
    buf = io.BytesIO()
    img.save(buf, format='PNG', optimize=True, compress_level=9)
    raw = buf.getvalue()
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
            crc = zlib.crc32(b'npTc' + nptc_body) & 0xFFFFFFFF
            out += struct.pack('>I', len(nptc_body)) + b'npTc' + nptc_body + struct.pack('>I', crc)
            inserted = True
        out += raw[pos:chunk_end]
        pos = chunk_end
    assert inserted
    return bytes(out)


def make_sheet_9p(part, density_scale):
    """#1E1C24 bottom-sheet 9-patch: 25dp rounded TOP corners, 0dp flat bottom, zero border."""
    s = 4
    w = int(round(96 * density_scale))
    r = int(round(25 * density_scale))
    if part in ('full', 'top'):
        h = r + int(round(8 * density_scale))
        img = Image.new('RGBA', (w * s, h * s), TRANS)
        dr = ImageDraw.Draw(img)
        # Draw rounded rect extending past bottom so bottom corners are completely flat (0dp)
        dr.rounded_rectangle([0, 0, w * s - 1, (h + r * 2) * s - 1], radius=r * s, fill=SURFACE)
        xdivs = [r + 2, w - r - 2]
        ydivs = [r + 1, h - 1]
        pad = (0, 0, 0, 0)
    elif part in ('middle', 'bottom'):
        h = int(round(16 * density_scale))
        img = Image.new('RGBA', (w * s, h * s), SURFACE)
        xdivs = [4, w - 4]
        ydivs = [2, h - 2]
        pad = (0, 0, 0, 0)
    else:
        raise ValueError(part)

    out_img = img.resize((w, h), Image.LANCZOS)
    nptc = make_nptc(xdivs, ydivs, pad, [0x00000001] * 9)
    return encode_png(out_img, nptc)


def make_transparent_9p(orig_bytes):
    orig = Image.open(io.BytesIO(orig_bytes))
    w, h = orig.size
    parsed = read_nptc(orig_bytes)
    img = Image.new('RGBA', (w, h), TRANS)
    if parsed:
        xdivs, ydivs, pad, colors = parsed
        return encode_png(img, make_nptc(xdivs, ydivs, pad, [0x00000000] * len(colors)))
    return encode_png(img)


def main():
    if len(sys.argv) != 3:
        print('Usage: patch_fw_sheets.py <src_framework-res.apk> <dst_framework-res.apk>')
        sys.exit(2)
    src_apk, dst_apk = sys.argv[1], sys.argv[2]
    repls = compile_xmls()
    xml_count = len(repls)

    with zipfile.ZipFile(src_apk, 'r') as z:
        names = set(z.namelist())
        for dens, scale in (('mdpi', 1.0), ('hdpi', 1.5), ('xhdpi', 2.0)):
            for part, fn in (
                ('full', 'dialog_full_holo_dark.9.png'),
                ('top', 'dialog_top_holo_dark.9.png'),
                ('middle', 'dialog_middle_holo_dark.9.png'),
                ('bottom', 'dialog_bottom_holo_dark.9.png'),
            ):
                key = f'res/drawable-{dens}/{fn}'
                if key in names:
                    repls[key] = make_sheet_9p(part, scale)

            for div_fn in (
                'dialog_divider_horizontal_holo_dark.9.png',
                'dialog_divider_horizontal_holo_light.9.png',
                'list_divider_holo_dark.9.png',
            ):
                key = f'res/drawable-{dens}/{div_fn}'
                if key in names:
                    repls[key] = make_transparent_9p(z.read(key))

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
            zi.create_system = info.create_system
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
        with open(dst_apk, 'rb') as fp:
            fp.seek(ai.header_offset + 26)
            fnl, exl = struct.unpack('<HH', fp.read(4))
            off = ai.header_offset + 30 + fnl + exl
            assert off % 4 == 0, f'resources.arsc misaligned: {off}'
    print(f'FW_SHEETS_OK xmls={xml_count} repls={len(repls)} size={os.path.getsize(dst_apk)} arsc_mod4=0')


if __name__ == '__main__':
    main()
