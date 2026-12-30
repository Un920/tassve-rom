#!/usr/bin/env python3
"""
Milestone 4.7E Pixel File Picker Asset Generator
Extracts REAL Material 3 vector <path> data directly from the disassembled
Google DocumentsUI (com.google.android.documentsui v17) APK in
../artifacts/m4_ref/google_documentsui_src/res/drawable/
and rasterizes crisp 240x320 LDPI PNG glyphs via resvg-py.
"""
import io
import os
import re
import sys
import resvg_py
from PIL import Image

DOCUI_DRW = os.path.abspath(
    os.path.join(os.path.dirname(__file__), "..", "..", "..", "artifacts", "m4_ref", "google_documentsui_src", "res", "drawable")
)

FALLBACK_PATHS = {
    "ic_menu": ("24", "24", ["M3 18h18v-2H3v2zm0-5h18v-2H3v2zm0-7v2h18V6H3z"]),
    "ic_grid_view": ("24", "24", ["M3 3v8h8V3H3zm6 6H5V5h4v4zm-6 4v8h8v-8H3zm6 6H5v-4h4v4zm4-16v8h8V3h-8zm6 6h-4V5h4v4zm-6 4v8h8v-8h-8zm6 6h-4v-4h4v4z"]),
    "ic_list_view": ("24", "24", ["M4 14h4v-4H4v4zm0 5h4v-4H4v4zM4 9h4V5H4v4zm5 5h12v-4H9v4zm0 5h12v-4H9v4zM9 5v4h12V5H9z"]),
    "ic_sort": ("24", "24", ["M3 18h6v-2H3v2zM3 6v2h18V6H3zm0 7h12v-2H3v2z"]),
    "ic_check": ("24", "24", ["M9 16.17L4.83 12l-1.42 1.41L9 19 21 7l-1.41-1.41z"]),
    "ic_recent": ("24", "24", ["M11.99 2C6.47 2 2 6.48 2 12s4.47 10 9.99 10C17.52 22 22 17.52 22 12S17.52 2 11.99 2zM12 20c-4.42 0-8-3.58-8-8s3.58-8 8-8 8 3.58 8 8-3.58 8-8 8zm.5-13H11v6l5.25 3.15.75-1.23-4.5-2.67z"]),
    "ic_phone_storage": ("24", "24", ["M17 1.01L7 1c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-1.99-2-1.99zM17 19H7V5h10v14z"]),
    "ic_sd_card": ("24", "24", ["M18 2h-8L4.02 8 4 20c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-6 6h-2V4h2v4zm3 0h-2V4h2v4zm3 0h-2V4h2v4z"]),
    "ic_save": ("24", "24", ["M17 3H5c-1.11 0-2 .9-2 2v14c0 1.1.89 2 2 2h14c1.1 0 2-.9 2-2V7l-4-4zm-5 16c-1.66 0-3-1.34-3-3s1.34-3 3-3 3 1.34 3 3-1.34 3-3 3zm3-10H5V5h10v4z"]),
}

DOCUI_XML = {
    "ic_menu": "ic_hamburger_m3.xml",
    "ic_grid_view": "ic_menu_view_grid_m3.xml",
    "ic_list_view": "ic_menu_view_list_m3.xml",
    "ic_sort": "ic_sort_m3.xml",
    "ic_check": "ic_check_m3.xml",
    "ic_recent": "ic_root_recent_m3.xml",
    "ic_phone_storage": "ic_root_smartphone.xml",
    "ic_sd_card": "ic_sd_storage.xml",
    "ic_chip_image": "ic_chip_image.xml",
    "ic_chip_video": "ic_chip_video.xml",
    "ic_chip_audio": "ic_chip_audio.xml",
    "ic_chip_doc": "ic_chip_document.xml",
    "ic_root_download": "ic_root_download.xml",
}


def load_vector(key):
    xml_name = DOCUI_XML.get(key)
    if xml_name:
        p = os.path.join(DOCUI_DRW, xml_name)
        if os.path.exists(p):
            txt = open(p, encoding="utf-8", errors="ignore").read()
            vw = re.search(r'android:viewportWidth="([^"]+)"', txt)
            vh = re.search(r'android:viewportHeight="([^"]+)"', txt)
            paths = [re.sub(r'^[^Mm]+', '', p) for p in re.findall(r'android:pathData="([^"]+)"', txt)]
            paths = [p for p in paths if p]
            if paths:
                return (vw.group(1) if vw else "24", vh.group(1) if vh else "24", paths)
    if key in FALLBACK_PATHS:
        return FALLBACK_PATHS[key]
    raise KeyError(f"Unknown picker vector key: {key}")


def render_centered_glyph(key, size=22, color="#FFFFFF", pad=2):
    vw, vh, paths = load_vector(key)
    target = max(1, size - 2 * pad)
    path_tags = "".join(f'<path d="{d}" fill="{color}"/>' for d in paths)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" '
        f'width="96" height="96">{path_tags}</svg>'
    )
    b = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    hi = Image.open(io.BytesIO(b)).convert("RGBA")
    bb = hi.getbbox()
    if not bb:
        return Image.new("RGBA", (size, size), (0, 0, 0, 0))
    crop = hi.crop(bb)
    cw, ch = crop.size
    scale = target / float(max(cw, ch))
    nw = max(1, round(cw * scale))
    nh = max(1, round(ch * scale))
    if (size - nw) % 2 != 0:
        nw = nw + 1 if nw + 1 <= size else nw - 1
    if (size - nh) % 2 != 0:
        nh = nh + 1 if nh + 1 <= size else nh - 1
    scaled = crop.resize((nw, nh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(scaled, ((size - nw) // 2, (size - nh) // 2))
    return canvas


def main():
    out_res = sys.argv[1] if len(sys.argv) > 1 else "."
    d = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(d, exist_ok=True)
    keys = list(DOCUI_XML.keys()) + ["ic_save"]
    for k in keys:
        img = render_centered_glyph(k, 22, "#FFFFFF", 2)
        img.save(os.path.join(d, f"{k}.png"), "PNG", optimize=True)
    print(f"ASSETS_PICKER_OK ({len(keys)} icons)")


if __name__ == "__main__":
    main()
