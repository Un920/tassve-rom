#!/usr/bin/env python3
"""
Milestone 4.7C Polish — Compile authentic Google Pixel Material 3 AlertDialog layouts
with aapt.exe (API 19) and remap placeholder IDs to KitKat internal 0x0102xxxx IDs:
1. res/layout/alert_dialog_holo.xml:
   - Title color #FFF4EFF4 (M3 onSurface, NOT Holo blue)
   - Hidden titleDivider & titleDividerTop (0dp, gone, transparent)
   - Right-aligned footer buttons (gravity=end, layout_weight=0, Lavender #FFD0BCFF)
   - Zero dividers around buttons
2. res/layout/select_dialog_singlechoice_holo.xml:
   - Left-side radio button (drawableStart=?android:attr/listChoiceIndicatorSingle, checkMark=@null)
   - Clean M3 padding & #FFF4EFF4 text
3. res/layout/select_dialog_multichoice_holo.xml:
   - Left-side checkbox (drawableStart=?android:attr/listChoiceIndicatorMultiple, checkMark=@null)
   - Clean M3 padding & #FFF4EFF4 text
"""
import os
import shutil
import struct
import subprocess
import sys
import tempfile
import zipfile

AAPT = r'C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe'
ANDROID_JAR = r'C:\Users\Un9\Desktop\GT-S5570I\artifacts\legacy-sdk\platforms\android-19\android.jar'

# Exact KitKat framework-res.apk internal IDs (verified from stock dump)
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

# Exact KitKat internal dimen IDs
DIMEN_MAP = {
    'd_title_h':   0x0105003a,  # alert_dialog_title_height
    'd_btn_bar_h': 0x0105003b,  # alert_dialog_button_bar_height
}

MANIFEST_XML = '''<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.tassve.fwlayout"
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
    <dimen name="d_title_h">48dp</dimen>
    <dimen name="d_btn_bar_h">48dp</dimen>
</resources>
'''

ALERT_DIALOG_HOLO_XML = '''<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@id/p_parentPanel"
    android:orientation="vertical"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:layout_marginStart="8dp"
    android:layout_marginEnd="8dp">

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
            android:layout_marginStart="20dp"
            android:layout_marginEnd="20dp"
            android:layout_marginTop="16dp"
            android:layout_marginBottom="8dp"
            android:minHeight="@dimen/d_title_h">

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
                android:textSize="18sp"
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
        android:minHeight="48dp">

        <ScrollView
            android:id="@id/p_scrollView"
            android:clipToPadding="false"
            android:layout_width="match_parent"
            android:layout_height="wrap_content">

            <TextView
                android:id="@android:id/message"
                style="?android:attr/textAppearanceMedium"
                android:textColor="#FFC8C2D0"
                android:textSize="14sp"
                android:paddingStart="20dp"
                android:paddingEnd="20dp"
                android:paddingTop="8dp"
                android:paddingBottom="12dp"
                android:layout_width="match_parent"
                android:layout_height="wrap_content" />
        </ScrollView>
    </LinearLayout>

    <FrameLayout
        android:id="@id/p_customPanel"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:minHeight="48dp">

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
        android:minHeight="@dimen/d_btn_bar_h">

        <LinearLayout
            style="?android:attr/buttonBarStyle"
            android:orientation="horizontal"
            android:gravity="end|center_vertical"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:paddingStart="12dp"
            android:paddingEnd="14dp"
            android:paddingTop="4dp"
            android:paddingBottom="10dp"
            android:showDividers="none"
            android:measureWithLargestChild="false">

            <Button
                android:id="@android:id/button2"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="56dp"
                android:minHeight="40dp"
                android:paddingStart="12dp"
                android:paddingEnd="12dp"
                android:maxLines="2"
                android:textAllCaps="false"
                android:textColor="#FFD0BCFF"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />

            <Button
                android:id="@android:id/button3"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="56dp"
                android:minHeight="40dp"
                android:paddingStart="12dp"
                android:paddingEnd="12dp"
                android:maxLines="2"
                android:textAllCaps="false"
                android:textColor="#FFD0BCFF"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />

            <Button
                android:id="@android:id/button1"
                style="?android:attr/buttonBarButtonStyle"
                android:layout_width="wrap_content"
                android:layout_height="wrap_content"
                android:minWidth="56dp"
                android:minHeight="40dp"
                android:paddingStart="12dp"
                android:paddingEnd="12dp"
                android:maxLines="2"
                android:textAllCaps="false"
                android:textColor="#FFD0BCFF"
                android:textSize="13sp"
                android:fontFamily="sans-serif-medium" />
        </LinearLayout>
    </LinearLayout>
</LinearLayout>
'''

SINGLE_CHOICE_XML = '''<?xml version="1.0" encoding="utf-8"?>
<CheckedTextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/text1"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:minHeight="?android:attr/listPreferredItemHeightSmall"
    android:gravity="center_vertical|start"
    android:ellipsize="marquee"
    android:textAppearance="?android:attr/textAppearanceMedium"
    android:textColor="#FFF4EFF4"
    android:textSize="14sp"
    android:checkMark="@null"
    android:drawableLeft="?android:attr/listChoiceIndicatorSingle"
    android:drawableStart="?android:attr/listChoiceIndicatorSingle"
    android:drawablePadding="14dp"
    android:paddingStart="16dp"
    android:paddingEnd="20dp" />
'''

MULTI_CHOICE_XML = '''<?xml version="1.0" encoding="utf-8"?>
<CheckedTextView xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@android:id/text1"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:minHeight="?android:attr/listPreferredItemHeightSmall"
    android:gravity="center_vertical|start"
    android:ellipsize="marquee"
    android:textAppearance="?android:attr/textAppearanceMedium"
    android:textColor="#FFF4EFF4"
    android:textSize="14sp"
    android:checkMark="@null"
    android:drawableLeft="?android:attr/listChoiceIndicatorMultiple"
    android:drawableStart="?android:attr/listChoiceIndicatorMultiple"
    android:drawablePadding="14dp"
    android:paddingStart="16dp"
    android:paddingEnd="20dp" />
'''


def parse_r_java(r_path):
    """Map generated 0x7fXXXXXX values -> KitKat 0x01XXXXXX values."""
    import re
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
        if ctype == 0x0102:  # START_ELEMENT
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
    # Double check zero 0x7f refs remain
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


def compile_layouts():
    tmp = tempfile.mkdtemp(prefix='tassve_m3dlg_')
    try:
        res_dir = os.path.join(tmp, 'res')
        os.makedirs(os.path.join(res_dir, 'values'))
        os.makedirs(os.path.join(res_dir, 'layout'))
        gen_dir = os.path.join(tmp, 'gen')
        os.makedirs(gen_dir)
        manifest = os.path.join(tmp, 'AndroidManifest.xml')
        out_apk = os.path.join(tmp, 'layouts.apk')

        with open(manifest, 'w', encoding='utf-8') as f: f.write(MANIFEST_XML)
        with open(os.path.join(res_dir, 'values', 'ids.xml'), 'w', encoding='utf-8') as f: f.write(IDS_XML)
        with open(os.path.join(res_dir, 'layout', 'alert_dialog_holo.xml'), 'w', encoding='utf-8') as f: f.write(ALERT_DIALOG_HOLO_XML)
        with open(os.path.join(res_dir, 'layout', 'select_dialog_singlechoice_holo.xml'), 'w', encoding='utf-8') as f: f.write(SINGLE_CHOICE_XML)
        with open(os.path.join(res_dir, 'layout', 'select_dialog_multichoice_holo.xml'), 'w', encoding='utf-8') as f: f.write(MULTI_CHOICE_XML)

        cmd = [AAPT, 'package', '-f', '-m', '-M', manifest, '-S', res_dir, '-I', ANDROID_JAR, '-J', gen_dir, '-F', out_apk]
        p = subprocess.run(cmd, capture_output=True, text=True)
        if p.returncode != 0:
            raise RuntimeError(f'aapt failed:\n{p.stdout}\n{p.stderr}')

        r_java = os.path.join(gen_dir, 'com', 'tassve', 'fwlayout', 'R.java')
        remap = parse_r_java(r_java)
        result = {}
        total = 0
        with zipfile.ZipFile(out_apk, 'r') as z:
            for fn in (
                'res/layout/alert_dialog_holo.xml',
                'res/layout/select_dialog_singlechoice_holo.xml',
                'res/layout/select_dialog_multichoice_holo.xml',
            ):
                fixed, cnt = remap_axml_ids(z.read(fn), remap)
                result[fn] = fixed
                total += cnt
        print(f'COMPILED_M3_LAYOUTS_OK files={len(result)} remapped_refs={total}')
        return result
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


if __name__ == '__main__':
    out = compile_layouts()
    if len(sys.argv) > 1:
        os.makedirs(sys.argv[1], exist_ok=True)
        for k, v in out.items():
            dst = os.path.join(sys.argv[1], os.path.basename(k))
            with open(dst, 'wb') as f:
                f.write(v)
            print(f'  wrote {dst} ({len(v)} B)')
