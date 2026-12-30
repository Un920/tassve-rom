#!/usr/bin/env python3
"""
Replaces framework-res.apk's legacy 2011 Android stat_notify_missed_call.png
(and sym_call_missed.png) across all DPI buckets with crisp Pixel Material Symbols
Rounded glyphs via resvg-py, preserving META-INF, AndroidManifest.xml, resources.arsc
4-byte alignment, and every untouched entry byte-for-byte.
"""
import io
import os
import struct
import sys
import zipfile
import resvg_py
from PIL import Image

# Crisp Material Symbols Rounded 24x24: solid handset + clean missed-call bounce arrow
PHONE_MISSED_SVG = (
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="128" height="128">'
    # Smooth rounded missed bounce arrow (top-center)
    '<path fill="#FFFFFF" d="M6.4 5.2a1 1 0 0 1 1.4 0L12 9.4l4.6-4.6a1 1 0 1 1 1.4 1.4l-5.3 5.3a1 1 0 0 1-1.4 0L7.1 7.3V9.5a1 1 0 1 1-2 0V5.2a1 1 0 0 1 1-1h4.3a1 1 0 1 1 0 2H7.8z"/>'
    # Clean modern solid rounded hangup handset (bottom)
    '<path fill="#FFFFFF" d="M12 12.2c-2.9 0-5.6.56-8.1 1.58-.75.3-1.2.98-1.2 1.78v2.2c0 .92.75 1.66 1.66 1.66.26 0 .52-.06.76-.18l2.55-1.28c.57-.28.93-.87.93-1.5v-1.2c1.1-.28 2.24-.42 3.4-.42s2.3.14 3.4.42v1.2c0 .63.36 1.22.93 1.5l2.55 1.28c.24.12.5.18.76.18.91 0 1.66-.74 1.66-1.66v-2.2c0-.8-.45-1.48-1.2-1.78C17.6 12.76 14.9 12.2 12 12.2z"/>'
    '</svg>'
)

# Clean single-color status-bar missed-call arrow+handset variant (even cleaner at 16-24px!)
PIXEL_MISSED_ARROW_SVG = (
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="128" height="128">'
    '<path fill="#FFFFFF" d="M12 15.6c-2.7 0-5.3.52-7.6 1.46-.68.28-1.1.94-1.1 1.67v1.77c0 .83.67 1.5 1.5 1.5.25 0 .5-.06.72-.18l2.4-1.22c.53-.27.86-.82.86-1.42v-.95c1.05-.25 2.13-.38 3.22-.38s2.17.13 3.22.38v.95c0 .6.33 1.15.86 1.42l2.4 1.22c.22.12.47.18.72.18.83 0 1.5-.67 1.5-1.5v-1.77c0-.73-.42-1.39-1.1-1.67C17.3 16.12 14.7 15.6 12 15.6z"/>'
    '<path fill="#FFFFFF" d="M12 12.5c-.32 0-.62-.13-.85-.35L6.5 7.5v2.6a1.1 1.1 0 1 1-2.2 0V5a1.1 1.1 0 0 1 1.1-1.1h5.1a1.1 1.1 0 1 1 0 2.2H7.9l4.1 4.1 5.95-5.95a1.1 1.1 0 1 1 1.55 1.55l-6.65 6.35c-.23.22-.53.35-.85.35z"/>'
    '</svg>'
)


def render_icon(size, svg=PIXEL_MISSED_ARROW_SVG, pad_frac=0.08):
    b = resvg_py.svg_to_bytes(svg_string=svg, width=128, height=128)
    hi = Image.open(io.BytesIO(b)).convert("RGBA")
    bb = hi.getbbox()
    crop = hi.crop(bb) if bb else hi
    target = max(1, round(size * (1.0 - 2.0 * pad_frac)))
    cw, ch = crop.size
    sc = target / float(max(cw, ch))
    nw, nh = max(1, round(cw * sc)), max(1, round(ch * sc))
    sm = crop.resize((nw, nh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(sm, ((size - nw) // 2, (size - nh) // 2))
    out = io.BytesIO()
    canvas.save(out, "PNG", optimize=True)
    return out.getvalue(), canvas


def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b"" if rem == 0 else b"\x00" * (4 - rem)


def main():
    base_apk, out_apk, preview_png = sys.argv[1:4]
    replaced = 0
    with zipfile.ZipFile(base_apk, "r") as zin, zipfile.ZipFile(out_apk, "w") as zout:
        for info in zin.infolist():
            name = info.filename
            data = zin.read(name)
            if name.endswith("/stat_notify_missed_call.png") or name.endswith("/sym_call_missed.png"):
                old_im = Image.open(io.BytesIO(data))
                w, h = old_im.size
                data, canvas = render_icon(min(w, h))
                if "mdpi/stat_notify_missed_call.png" in name:
                    canvas.save(preview_png, "PNG")
                replaced += 1
            zi = zipfile.ZipInfo(filename=name, date_time=info.date_time)
            zi.compress_type = info.compress_type
            zi.external_attr = info.external_attr
            zi.flag_bits = info.flag_bits & ~0x8
            zi.extra = b""
            if zi.compress_type == zipfile.ZIP_STORED and (name == "resources.arsc" or name.endswith(".png") or name.endswith(".so")):
                zi.extra = pad4(zout.fp, name.encode("utf-8"))
            zout.writestr(zi, data)

    with zipfile.ZipFile(out_apk, "r") as zc:
        ai = zc.getinfo("resources.arsc")
        with open(out_apk, "rb") as fp:
            fp.seek(ai.header_offset + 26)
            fl, el = struct.unpack("<HH", fp.read(4))
            off = ai.header_offset + 30 + fl + el
        assert ai.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f"arsc align fail {off}"
    print(f"FW_MISSED_OK replaced={replaced} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}")


if __name__ == "__main__":
    main()
