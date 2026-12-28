#!/usr/bin/env python3
"""
Milestone 4.7A Framework Motion Patcher:
Injects compiled Pixel M3 window/activity/task/wallpaper transition XMLs into framework-res.apk
preserving ZIP_STORED 4-byte-aligned resources.arsc.
"""
import os
import sys
import zipfile

SRC_APK = sys.argv[1]
ANIM_DUMMY_APK = sys.argv[2]
DST_APK = sys.argv[3]


def repack_zip_replace(src_zip, dst_zip, replacements):
    with zipfile.ZipFile(src_zip, "r") as zin, zipfile.ZipFile(dst_zip, "w") as zout:
        seen = set()
        for info in zin.infolist():
            name = info.filename
            if name in seen:
                continue
            seen.add(name)
            data = replacements[name] if name in replacements else zin.read(name)
            zi = zipfile.ZipInfo(name, date_time=info.date_time)
            zi.external_attr = info.external_attr
            zi.flag_bits = info.flag_bits & ~0x8
            zi.extra = b""
            if name == "resources.arsc" or info.compress_type == zipfile.ZIP_STORED:
                zi.compress_type = zipfile.ZIP_STORED
                pos = zout.fp.tell()
                header_len = 30 + len(name.encode("utf-8"))
                pad = (4 - ((pos + header_len) % 4)) % 4
                if pad:
                    zi.extra = b"\x00" * pad
            else:
                zi.compress_type = info.compress_type
            zout.writestr(zi, data)
        for name, data in replacements.items():
            if name not in seen:
                zi = zipfile.ZipInfo(name, date_time=(2026, 12, 28, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, data)


def main():
    repls = {}
    with zipfile.ZipFile(ANIM_DUMMY_APK, "r") as zd:
        for name in zd.namelist():
            if name.startswith("res/anim/") and name.endswith(".xml"):
                repls[name] = zd.read(name)
    assert len(repls) >= 12, f"Expected >=12 anim XMLs, got {len(repls)}"
    os.makedirs(os.path.dirname(DST_APK), exist_ok=True)
    repack_zip_replace(SRC_APK, DST_APK, repls)

    with zipfile.ZipFile(DST_APK, "r") as z:
        ai = z.getinfo("resources.arsc")
        assert ai.compress_type == zipfile.ZIP_STORED
        data_off = ai.header_offset + 30 + len(ai.filename) + len(ai.extra)
        assert data_off % 4 == 0, f"resources.arsc misaligned: {data_off}"
    print(f"FW_MOTION_OK anims={len(repls)} size={os.path.getsize(DST_APK)} arsc_mod4=0")


if __name__ == "__main__":
    main()
