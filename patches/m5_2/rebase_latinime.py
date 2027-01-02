#!/usr/bin/env python3
"""
Milestone 5.2 — Rebase M4.4 flat dark Pixel theme onto CM11 ARMv6 LatinIME.apk.
Dynamically resolves CM11 color IDs (0x7f0bxxxx) via `aapt dump resources`.
Preserves AndroidManifest.xml, META-INF/*, classes.dex, and all res/raw/*.dict SHA-256 bit-identical.
Enforces universal 4-byte ZIP_STORED alignment via M4.8 optimize_apk.py.
"""
import hashlib
import os
import re
import shutil
import subprocess
import sys
import zipfile

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
AAPT = r"C:\Users\Un9\AppData\Local\Android\Sdk\build-tools\36.1.0\aapt.exe"
GEN_ASSETS_PY = os.path.join(REPO_ROOT, "patches", "m4_4", "gen_m4_4_assets.py")
PATCH_ARSC_PY = os.path.join(REPO_ROOT, "patches", "m3_5", "patch_arsc_values.py")
OPT_APK_PY = os.path.join(REPO_ROOT, "patches", "m4_8", "optimize_apk.py")

COLOR_SPECS = [
    ("color/highlight_color_ics",                    "0x1c", "0xff33b5e5", "0xffd0bcff"),
    ("color/typed_word_color_ics",                   "0x1c", "0xd833b5e5", "0xffd0bcff"),
    ("color/suggested_word_color_ics",               "0x1c", "0xb233b5e5", "0xe6d0bcff"),
    ("color/highlight_translucent_color_ics",        "0x1c", "0x9933b5e5", "0x66d0bcff"),
    ("color/key_hint_label_color_holo",              "0x1c", "0xa0ffffff", "0xa0b5b0c0"),
    ("color/spacebar_text_color_holo",               "0x1c", "0xffc0c0c0", "0xb0b5b0c0"),
    ("color/highlight_color_klp",                    "0x1c", "0xfff0f0f0", "0xffd0bcff"),
    ("color/typed_word_color_klp",                   "0x1c", "0xd8f0f0f0", "0xffd0bcff"),
    ("color/suggested_word_color_klp",               "0x1c", "0xb2f0f0f0", "0xe6d0bcff"),
    ("color/highlight_translucent_color_klp",        "0x1c", "0x99e0e0e0", "0x66d0bcff"),
    ("color/emoji_category_page_id_view_background", "0x1c", "0xff000000", "0xff121116"),
]


def dump_res_ids(apk_path):
    out = subprocess.check_output([AAPT, "dump", "resources", apk_path], text=True, errors="replace")
    ids = {}
    for line in out.splitlines():
        m = re.search(r"spec resource (0x[0-9a-fA-F]+) [^:]+:([^/]+)/([^:\s]+)", line)
        if m:
            ids[f"{m.group(2)}/{m.group(3)}"] = int(m.group(1), 16)
    return ids


def main():
    if len(sys.argv) != 4:
        print("Usage: rebase_latinime.py <cm11_LatinIME.apk> <out_LatinIME.apk> <work_dir>")
        sys.exit(2)
    src_apk, out_apk, work_dir = sys.argv[1:4]
    os.makedirs(work_dir, exist_ok=True)
    os.makedirs(os.path.dirname(out_apk), exist_ok=True)

    cm_ids = dump_res_ids(src_apk)
    color_args = []
    for key, ttype, old_hex, new_hex in COLOR_SPECS:
        if key in cm_ids:
            color_args.append(f"0x{cm_ids[key]:08x}:{ttype}:{old_hex}:{new_hex}")
        else:
            print(f"  WARN: missing color {key} in CM11 LatinIME")

    assets_dir = os.path.join(work_dir, "latinime_assets")
    if os.path.exists(assets_dir):
        shutil.rmtree(assets_dir)
    os.makedirs(assets_dir)
    subprocess.check_call([sys.executable, GEN_ASSETS_PY, "latinime", src_apk, assets_dir])

    arsc_apk = os.path.join(work_dir, "latinime_arsc.apk")
    subprocess.check_call([sys.executable, PATCH_ARSC_PY, src_apk, arsc_apk] + color_args)

    repl = {}
    for root, _, files in os.walk(assets_dir):
        for fn in files:
            full = os.path.join(root, fn)
            rel = os.path.relpath(full, assets_dir).replace(os.sep, "/")
            repl[rel] = open(full, "rb").read()

    raw_before = {}
    replaced = 0
    mid_apk = os.path.join(work_dir, "latinime_mid.apk")
    with zipfile.ZipFile(arsc_apk, "r") as zin, zipfile.ZipFile(mid_apk, "w") as zout:
        seen = set()
        for info in zin.infolist():
            name = info.filename
            if name in seen:
                continue
            seen.add(name)
            if name.startswith("res/raw/") or name.startswith("res/xml/"):
                raw_before[name] = hashlib.sha256(zin.read(name)).hexdigest()
            data = repl[name] if name in repl else zin.read(name)
            if name in repl:
                replaced += 1
            zi = zipfile.ZipInfo(name, date_time=info.date_time)
            zi.compress_type = zipfile.ZIP_STORED if (name == "resources.arsc" or info.compress_type == zipfile.ZIP_STORED) else info.compress_type
            zi.external_attr = info.external_attr
            zi.create_system = info.create_system
            zi.flag_bits = info.flag_bits & ~0x8
            zi.extra = b""
            if zi.compress_type == zipfile.ZIP_STORED:
                pad = (4 - ((zout.fp.tell() + 30 + len(name.encode("utf-8"))) % 4)) % 4
                if pad:
                    zi.extra = b"\x00" * pad
            zout.writestr(zi, data)

    subprocess.check_call([sys.executable, OPT_APK_PY, mid_apk, out_apk, "--prune-high-dpi"])

    with zipfile.ZipFile(out_apk, "r") as zchk:
        for rn, h0 in raw_before.items():
            assert hashlib.sha256(zchk.read(rn)).hexdigest() == h0, f"Dict/raw modified: {rn}"
    print(f"LATINIME_REBASE_OK replaced={replaced}/{len(repl)} verified_raw_xml={len(raw_before)} size={os.path.getsize(out_apk)}")


if __name__ == "__main__":
    main()
