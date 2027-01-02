#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.1 / M4.7A / M4.7D3 / M4.7F onto CM11 ARMv6 framework-res.apk.
Dynamically resolves CM11 resource IDs via `aapt dump resources` (never hardcoded AOSP hex IDs!).
Preserves original CM11 AndroidManifest.xml & META-INF/* byte-for-byte.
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

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ARTIFACTS = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts"))
AAPT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe"
ANDROID_JAR = os.path.join(ARTIFACTS, "legacy-sdk", "platforms", "android-19", "android.jar")
GEN_FW_ASSETS_PY = os.path.join(REPO_ROOT, "patches", "m4_1", "gen_pixel_framework_assets.py")
PATCH_ARSC_PY = os.path.join(REPO_ROOT, "patches", "m3_5", "patch_arsc_values.py")
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")

# Import reusable constants & 9-patch helpers from M4.7F and M4.7D3
sys.path.insert(0, os.path.join(REPO_ROOT, "patches", "m4_7f", "bottom_sheets"))
import patch_fw_sheets as fw_sheets  # noqa: E402
sys.path.insert(0, os.path.join(REPO_ROOT, "patches", "m4_7d3"))
import patch_framework_missed as fw_missed  # noqa: E402

COLOR_SPECS = [
    ("color/holo_blue_light",                    "0x1c", "0xff33b5e5", "0xffd0bcff"),
    ("color/holo_blue_bright",                   "0x1c", "0xff00ddff", "0xffd0bcff"),
    ("color/holo_blue_dark",                     "0x1c", "0xff0099cc", "0xff4f378b"),
    ("color/background_dark",                    "0x1c", "0xff000000", "0xff121116"),
    ("color/background_holo_dark",               "0x1c", "0xff000000", "0xff121116"),
    ("color/highlighted_text_holo_dark",         "0x1c", "0x6633b5e5", "0x66d0bcff"),
    ("color/highlighted_text_dark",              "0x1c", "0x9983cc39", "0x66d0bcff"),
    ("color/link_text_holo_dark",                "0x1d", "0xff5c5cff", "0xffd0bcff"),
    ("color/link_text_dark",                     "0x1d", "0xff5c5cff", "0xffd0bcff"),
    ("color/group_button_dialog_pressed_holo_dark", "0x1c", "0x46c5c1ff", "0x46d0bcff"),
    ("color/group_button_dialog_focused_holo_dark", "0x1c", "0x2699cc00", "0x26d0bcff"),
    ("color/dim_foreground_dark",                "0x1d", "0xffbebebe", "0xffb5b0c0"),
    ("color/dim_foreground_dark_disabled",       "0x1c", "0x80bebebe", "0x80b5b0c0"),
    ("color/dim_foreground_holo_dark",           "0x1d", "0xffbebebe", "0xffb5b0c0"),
    ("color/dim_foreground_disabled_holo_dark",  "0x1c", "0x80bebebe", "0x80b5b0c0"),
    ("color/hint_foreground_dark",               "0x1d", "0xff808080", "0xff847f90"),
    ("color/hint_foreground_holo_dark",          "0x1d", "0xff808080", "0xff847f90"),
    ("color/bright_foreground_disabled_holo_dark", "0x1c", "0xff4c4c4c", "0xff6e697a"),
    ("color/bright_foreground_dark_disabled",    "0x1c", "0x80ffffff", "0x80f4eff4"),
]

MOTION_ANIMS = {
    "activity_open_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.88" android:toXScale="1.0" android:fromYScale="0.88" android:toYScale="1.0" />
    <translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:fromYDelta="4.0%" android:toYDelta="0.0%" />
</set>""",
    "activity_open_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.45" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>""",
    "activity_close_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.45" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>""",
    "activity_close_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.88" android:fromYScale="1.0" android:toYScale="0.88" />
</set>""",
    "task_open_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.88" android:toXScale="1.0" android:fromYScale="0.88" android:toYScale="1.0" />
    <translate android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:fromYDelta="4.0%" android:toYDelta="0.0%" />
</set>""",
    "task_open_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.45" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>""",
    "task_close_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="0.45" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>""",
    "task_close_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="240" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.88" android:fromYScale="1.0" android:toYScale="0.88" />
</set>""",
    "wallpaper_open_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="200" android:fromAlpha="0.72" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.94" android:toXScale="1.0" android:fromYScale="0.94" android:toYScale="1.0" />
</set>""",
    "wallpaper_open_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" android:zAdjustment="top" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="250" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.78" android:fromYScale="1.0" android:toYScale="0.78" />
</set>""",
    "wallpaper_close_enter.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="180" android:fromAlpha="0.0" android:toAlpha="1.0" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="0.86" android:toXScale="1.0" android:fromYScale="0.86" android:toYScale="1.0" />
</set>""",
    "wallpaper_close_exit.xml": """<?xml version="1.0" encoding="utf-8"?>
<set android:shareInterpolator="false" xmlns:android="http://schemas.android.com/apk/res/android">
    <alpha android:interpolator="@android:interpolator/decelerate_cubic" android:duration="220" android:fromAlpha="1.0" android:toAlpha="0.55" />
    <scale android:interpolator="@android:interpolator/decelerate_cubic" android:duration="260" android:pivotX="50.0%" android:pivotY="50.0%" android:fromXScale="1.0" android:toXScale="0.94" android:fromYScale="1.0" android:toYScale="0.94" />
</set>""",
}


def dump_res_ids(apk_path):
    out = subprocess.check_output([AAPT, "dump", "resources", apk_path], text=True, errors="replace")
    ids = {}
    for line in out.splitlines():
        m = re.search(r"spec resource (0x[0-9a-fA-F]+) [^:]+:([^/]+)/([^:\s]+)", line)
        if m:
            ids[f"{m.group(2)}/{m.group(3)}"] = int(m.group(1), 16)
    return ids


def compile_motion_anims():
    tmp = tempfile.mkdtemp(prefix="m52_anim_")
    try:
        anim_dir = os.path.join(tmp, "res", "anim")
        os.makedirs(anim_dir)
        mf = os.path.join(tmp, "AndroidManifest.xml")
        with open(mf, "w", encoding="utf-8") as f:
            f.write('<?xml version="1.0" encoding="utf-8"?><manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.tassve.animdummy"><application /></manifest>')
        for k, v in MOTION_ANIMS.items():
            with open(os.path.join(anim_dir, k), "w", encoding="utf-8") as f:
                f.write(v)
        out_apk = os.path.join(tmp, "anims.apk")
        subprocess.check_call([AAPT, "package", "-f", "-M", mf, "-S", os.path.join(tmp, "res"), "-I", ANDROID_JAR, "-F", out_apk],
                              stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        res = {}
        with zipfile.ZipFile(out_apk, "r") as z:
            for name in z.namelist():
                if name.startswith("res/anim/") and name.endswith(".xml"):
                    res[name] = z.read(name)
        assert len(res) == 12, len(res)
        return res
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def main():
    if len(sys.argv) != 4:
        print("Usage: rebase_framework_res.py <cm11_fw_res.apk> <out_fw_res.apk> <work_dir>")
        sys.exit(2)
    src_apk, out_apk, work_dir = sys.argv[1:4]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_apk), exist_ok=True)

    # 1. Dynamically resolve CM11 framework-res.apk resource IDs
    cm_ids = dump_res_ids(src_apk)
    color_args = []
    for key, ttype, old_hex, new_hex in COLOR_SPECS:
        assert key in cm_ids, f"Missing CM11 color: {key}"
        color_args.append(f"0x{cm_ids[key]:08x}:{ttype}:{old_hex}:{new_hex}")

    # Remap M4.7F bottom-sheet ID_MAP and DIMEN_MAP to CM11's actual IDs!
    fw_sheets.ID_MAP = {
        "p_parentPanel":     cm_ids["id/parentPanel"],
        "p_topPanel":        cm_ids["id/topPanel"],
        "p_titleTemplate":   cm_ids["id/title_template"],
        "p_alertTitle":      cm_ids["id/alertTitle"],
        "p_titleDivider":    cm_ids["id/titleDivider"],
        "p_buttonPanel":     cm_ids["id/buttonPanel"],
        "p_contentPanel":    cm_ids["id/contentPanel"],
        "p_scrollView":      cm_ids["id/scrollView"],
        "p_customPanel":     cm_ids["id/customPanel"],
        "p_titleDividerTop": cm_ids["id/titleDividerTop"],
    }
    fw_sheets.DIMEN_MAP = {
        "d_title_h":   cm_ids["dimen/alert_dialog_title_height"],
        "d_btn_bar_h": cm_ids["dimen/alert_dialog_button_bar_height"],
    }
    print(f"Resolved CM11 AlertDialog IDs: parentPanel=0x{cm_ids['id/parentPanel']:08x}, titleDividerTop=0x{cm_ids['id/titleDividerTop']:08x}")

    # 2. Generate M4.1 drawables/9-patches against CM11 framework-res.apk
    # Note: CM11 has res/drawable-ldpi/overscroll_edge.png at 391x9 vs AOSP 240x8; resize if needed.
    assets_dir = os.path.join(work_dir, "fw_m41_assets")
    if os.path.exists(assets_dir):
        shutil.rmtree(assets_dir)
    os.makedirs(assets_dir)
    sys.path.insert(0, os.path.dirname(GEN_FW_ASSETS_PY))
    import gen_pixel_framework_assets as fw_m41
    m41_orig_main = open(GEN_FW_ASSETS_PY, "r", encoding="utf-8").read()
    # Reuse generator with exact target sizes from CM11
    patched_gen = os.path.join(work_dir, "_gen_m41_cm11.py")
    patched_src = m41_orig_main.replace(
        "assert (w, h) == (ow, oh), f'Size mismatch {rel}: {w}x{h} != {ow}x{oh}'",
        "if (w, h) != (ow, oh):\n                    im = Image.open(io.BytesIO(data)).resize((ow, oh), Image.Resampling.LANCZOS)\n                    buf = io.BytesIO(); im.save(buf, 'PNG', optimize=True); data = buf.getvalue()"
    ).replace(
        "if rel.endswith('.9.png'):\n                verify_nptc(data, ow, oh)",
        "if rel.endswith('.9.png'):\n                gw, gh = struct.unpack_from('>II', data, 16)\n                if (gw, gh) != (ow, oh):\n                    print(f'  SKIP .9.png size diff {rel}: {gw}x{gh} != {ow}x{oh}')\n                    continue\n                verify_nptc(data, ow, oh)"
    )
    with open(patched_gen, "w", encoding="utf-8") as f:
        f.write(patched_src)
    subprocess.check_call([sys.executable, patched_gen, src_apk, assets_dir])

    # 3. Patch binary resources.arsc colors directly
    arsc_apk = os.path.join(work_dir, "fw_arsc.apk")
    subprocess.check_call([sys.executable, PATCH_ARSC_PY, src_apk, arsc_apk] + color_args)

    # 4. Build replacement map: M4.1 drawables + M4.7A motion anims + M4.7F sheet XMLs/9-patches + M4.7D3 missed call icons
    repls = {}
    for root, _, files in os.walk(assets_dir):
        for fn in files:
            full = os.path.join(root, fn)
            rel = os.path.relpath(full, assets_dir).replace(os.sep, "/")
            repls[rel] = open(full, "rb").read()

    motion_map = compile_motion_anims()
    repls.update(motion_map)

    sheet_xmls = fw_sheets.compile_xmls()
    repls.update(sheet_xmls)

    missed_count = 0
    with zipfile.ZipFile(arsc_apk, "r") as z:
        names = set(z.namelist())
        for dens, scale in (("ldpi", 0.75), ("mdpi", 1.0), ("hdpi", 1.5), ("xhdpi", 2.0)):
            for part, fn in (
                ("full", "dialog_full_holo_dark.9.png"),
                ("top", "dialog_top_holo_dark.9.png"),
                ("middle", "dialog_middle_holo_dark.9.png"),
                ("bottom", "dialog_bottom_holo_dark.9.png"),
            ):
                key = f"res/drawable-{dens}/{fn}"
                if key in names:
                    repls[key] = fw_sheets.make_sheet_9p(part, scale)
            for div_fn in (
                "dialog_divider_horizontal_holo_dark.9.png",
                "dialog_divider_horizontal_holo_light.9.png",
                "list_divider_holo_dark.9.png",
            ):
                key = f"res/drawable-{dens}/{div_fn}"
                if key in names:
                    repls[key] = fw_sheets.make_transparent_9p(z.read(key))
        for name in names:
            if name.endswith("/stat_notify_missed_call.png") or name.endswith("/sym_call_missed.png"):
                old_im = Image.open(io.BytesIO(z.read(name)))
                w, h = old_im.size
                png_bytes, _ = fw_missed.render_icon(min(w, h))
                repls[name] = png_bytes
                missed_count += 1

    # 5. Repack preserving CM11 AndroidManifest.xml + META-INF/* + 4-byte aligned ZIP_STORED
    mid_apk = os.path.join(work_dir, "fw_mid.apk")
    with zipfile.ZipFile(arsc_apk, "r") as zin, zipfile.ZipFile(mid_apk, "w") as zout:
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
            zi.extra = b""
            if name == "resources.arsc" or info.compress_type == zipfile.ZIP_STORED:
                zi.compress_type = zipfile.ZIP_STORED
                pad = (4 - ((zout.fp.tell() + 30 + len(name.encode("utf-8"))) % 4)) % 4
                if pad:
                    zi.extra = b"\x00" * pad
            else:
                zi.compress_type = info.compress_type
            zout.writestr(zi, data)
        # Add any brand new entries not in CM11 (e.g. anims)
        for name, data in repls.items():
            if name not in seen:
                zi = zipfile.ZipInfo(name, date_time=(2027, 1, 2, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, data)

    # 6. Run M4.8 safe high-DPI prune & universal 4-byte alignment
    subprocess.check_call([sys.executable, OPT_APK_PY, mid_apk, out_apk, "--prune-high-dpi"])

    print(f"FW_RES_REBASE_OK repls={len(repls)} missed_icons={missed_count} size={os.path.getsize(out_apk)}")


if __name__ == "__main__":
    main()
