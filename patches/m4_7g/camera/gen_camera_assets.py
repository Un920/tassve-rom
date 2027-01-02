#!/usr/bin/env python3
"""
Milestone 4.7G TassVE Camera Asset Generator
Extracts vector <path> data from local reference drawables (Apache-2.0 LineageOS
Aperture, Glimpse, Google Contacts, and Material Symbols Rounded SVGs in
../artifacts/) and rasterizes crisp 22x22 LDPI white RGBA PNG glyphs via
resvg-py + PIL, plus the 48x48 Pixel Camera launcher icon.
"""
import io
import os
import re
import sys
import xml.etree.ElementTree as ET
import resvg_py
from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
ARTIFACTS = os.path.abspath(os.path.join(HERE, "..", "..", "..", "..", "artifacts"))
APERTURE_DRW = os.path.join(ARTIFACTS, "m4_ref", "aperture_src", "app", "src", "main", "res", "drawable")
GLIMPSE_DRW = os.path.join(ARTIFACTS, "m4_ref", "glimpse_src", "app", "src", "main", "res", "drawable")
GCONTACTS_DRW = os.path.join(ARTIFACTS, "m4_ref", "google_contacts_src", "res", "drawable")
MS_SVG = os.path.join(ARTIFACTS, "m4_assets", "icons_ms_rounded")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Map output PNG name -> (source_dir, xml_filename)
XML_ICON_MAP = {
    "ic_settings": (APERTURE_DRW, "ic_settings.xml"),
    "ic_back": (GLIMPSE_DRW, "ic_back.xml"),
    "ic_close": (APERTURE_DRW, "ic_close.xml"),
    "ic_check": (APERTURE_DRW, "ic_check.xml"),
    "ic_flash_auto": (APERTURE_DRW, "ic_flash_auto.xml"),
    "ic_flash_on": (APERTURE_DRW, "ic_flash_on.xml"),
    "ic_flash_off": (APERTURE_DRW, "ic_flash_off.xml"),
    "ic_timer_off": (APERTURE_DRW, "ic_timer_off.xml"),
    "ic_timer_3": (APERTURE_DRW, "ic_timer_3_alt_1.xml"),
    "ic_timer_10": (APERTURE_DRW, "ic_timer_10_alt_1.xml"),
    "ic_grid_off": (APERTURE_DRW, "ic_grid_3x3_off.xml"),
    "ic_grid_3x3": (APERTURE_DRW, "ic_grid_3x3.xml"),
    "ic_grid_4x4": (APERTURE_DRW, "ic_grid_4x4.xml"),
    "ic_grid_golden": (APERTURE_DRW, "ic_grid_goldenratio.xml"),
    "ic_aspect": (APERTURE_DRW, "ic_aspect_ratio.xml"),
    "ic_video": (GCONTACTS_DRW, "gs_videocam_fill1_vd_theme_24.xml"),
    "ic_gallery_placeholder": (APERTURE_DRW, "ic_image.xml"),
    "ic_location": (APERTURE_DRW, "ic_location_on.xml"),
}

# Material Symbols Rounded SVGs staged locally
SVG_FILE_MAP = {
    "ic_chevron_down": os.path.join(MS_SVG, "keyboard_arrow_down_default.svg"),
}

# Clean Material Symbols 24x24 geometric SVGs for remaining camera controls
SIMPLE_SVGS = {
    "ic_tune": (
        '<line x1="4" y1="7" x2="20" y2="7" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="9" cy="7" r="2.6" fill="#FFFFFF"/>'
        '<line x1="4" y1="12" x2="20" y2="12" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="16" cy="12" r="2.6" fill="#FFFFFF"/>'
        '<line x1="4" y1="17" x2="20" y2="17" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="11" cy="17" r="2.6" fill="#FFFFFF"/>'
    ),
    "ic_photo": (
        '<path d="M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z'
        'M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9z'
        'm3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z" fill="#FFFFFF"/>'
    ),
    "ic_refresh": (
        '<path d="M17.65 6.35A7.95 7.95 0 0 0 12 4a8 8 0 1 0 7.75 10h-2.08A6 6 0 1 1 12 6'
        'c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z" fill="#FFFFFF"/>'
    ),
    "ic_wb": (
        '<circle cx="12" cy="12" r="4.2" fill="#FFFFFF"/>'
        '<path d="M12 2.5v2.4M12 19.1v2.4M2.5 12h2.4M19.1 12h2.4'
        'M5.3 5.3l1.7 1.7M17 17l1.7 1.7M18.7 5.3L17 7M7 17l-1.7 1.7" '
        'stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
    ),
    "ic_filter": (
        '<circle cx="9.5" cy="9.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
        '<circle cx="14.5" cy="9.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
        '<circle cx="12" cy="14.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
    ),
    "ic_exposure": (
        '<path d="M5 19L19 5" stroke="#FFFFFF" stroke-width="1.8" stroke-linecap="round"/>'
        '<path d="M5 8h6M8 5v6" stroke="#FFFFFF" stroke-width="1.9" stroke-linecap="round"/>'
        '<path d="M13 17h6" stroke="#FFFFFF" stroke-width="1.9" stroke-linecap="round"/>'
    ),
    "ic_flip_camera": (
        '<path d="M7 7h10v3l4-4-4-4v3H5v6h2V7zm10 10H7v-3l-4 4 4 4v-3h12v-6h-2v4z" fill="#FFFFFF"/>'
    ),
}

CAMERA_GLYPH_PATH = (
    "M12 15.2a3.2 3.2 0 1 0 0-6.4 3.2 3.2 0 0 0 0 6.4z"
    "M9 2L7.17 4H4c-1.1 0-2 .9-2 2v12c0 1.1.9 2 2 2h16c1.1 0 2-.9 2-2V6c0-1.1-.9-2-2-2h-3.17L15 2H9z"
    "m3 15c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5z"
)


def _collect_nodes(elem, color):
    out = []
    for child in elem:
        tag = child.tag.split("}")[-1]
        if tag == "group":
            tx = child.attrib.get(ANDROID_NS + "translateX", "0")
            ty = child.attrib.get(ANDROID_NS + "translateY", "0")
            sx = child.attrib.get(ANDROID_NS + "scaleX", "1")
            sy = child.attrib.get(ANDROID_NS + "scaleY", "1")
            inner = _collect_nodes(child, color)
            if inner:
                out.append(f'<g transform="translate({tx},{ty}) scale({sx},{sy})">{inner}</g>')
        elif tag == "path":
            d = child.attrib.get(ANDROID_NS + "pathData", "")
            d = re.sub(r"^[^Mm]+", "", d).strip()
            if not d:
                continue
            ft = child.attrib.get(ANDROID_NS + "fillType", "")
            rule = ' fill-rule="evenodd"' if ft == "evenOdd" else ""
            stroke_c = child.attrib.get(ANDROID_NS + "strokeColor")
            fill_c = child.attrib.get(ANDROID_NS + "fillColor")
            if stroke_c and not fill_c:
                sw = child.attrib.get(ANDROID_NS + "strokeWidth", "2")
                out.append(f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{sw}" stroke-linecap="round" stroke-linejoin="round"/>')
            else:
                out.append(f'<path d="{d}" fill="{color}"{rule}/>')
    return "".join(out)


def _fit_to_canvas(hi, size=22, pad=2):
    bb = hi.getbbox()
    assert bb is not None, "Blank rasterized icon"
    crop = hi.crop(bb)
    cw, ch = crop.size
    target = max(1, size - 2 * pad)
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


def render_xml_icon(src_dir, xml_name, size=22, color="#FFFFFF", pad=2):
    p = os.path.join(src_dir, xml_name)
    if not os.path.exists(p):
        raise FileNotFoundError(f"Missing drawable XML: {p}")
    root = ET.parse(p).getroot()
    vw = root.attrib.get(ANDROID_NS + "viewportWidth", "24")
    vh = root.attrib.get(ANDROID_NS + "viewportHeight", "24")
    body = _collect_nodes(root, color)
    if not body:
        raise ValueError(f"No vector paths in {p}")
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" width="96" height="96">{body}</svg>'
    raw = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    return _fit_to_canvas(Image.open(io.BytesIO(raw)).convert("RGBA"), size, pad)


def render_svg_file(svg_path, size=22, pad=2):
    txt = open(svg_path, "r", encoding="utf-8", errors="ignore").read()
    txt = re.sub(r'fill="(?!none)[^"]*"', 'fill="#FFFFFF"', txt)
    if 'fill=' not in txt:
        txt = txt.replace("<path ", '<path fill="#FFFFFF" ')
    raw = resvg_py.svg_to_bytes(svg_string=txt, width=96, height=96)
    return _fit_to_canvas(Image.open(io.BytesIO(raw)).convert("RGBA"), size, pad)


def render_simple_svg(body, size=22, pad=2):
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96">{body}</svg>'
    raw = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    return _fit_to_canvas(Image.open(io.BytesIO(raw)).convert("RGBA"), size, pad)


def render_launcher_icon(out_res):
    ldpi_dir = os.path.join(out_res, "drawable-ldpi")
    nodpi_dir = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(ldpi_dir, exist_ok=True)
    os.makedirs(nodpi_dir, exist_ok=True)
    bg = Image.new("RGBA", (48, 48), "#3C4043")
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="28" height="28"><path d="{CAMERA_GLYPH_PATH}" fill="#FFFFFF"/></svg>'
    raw = resvg_py.svg_to_bytes(svg_string=svg, width=28, height=28)
    glyph = Image.open(io.BytesIO(raw)).convert("RGBA")
    assert glyph.getbbox() is not None, "Blank camera launcher glyph"
    bg.alpha_composite(glyph, (10, 10))
    bg.save(os.path.join(ldpi_dir, "ic_launcher.png"), "PNG", optimize=True)
    bg.save(os.path.join(nodpi_dir, "ic_launcher.png"), "PNG", optimize=True)


def main():
    out_res = sys.argv[1] if len(sys.argv) > 1 else "."
    d = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(d, exist_ok=True)
    count = 0
    for name, (src_dir, xml_name) in XML_ICON_MAP.items():
        img = render_xml_icon(src_dir, xml_name, 22, "#FFFFFF", 2)
        img.save(os.path.join(d, f"{name}.png"), "PNG", optimize=True)
        count += 1
    for name, svg_path in SVG_FILE_MAP.items():
        img = render_svg_file(svg_path, 22, 2)
        img.save(os.path.join(d, f"{name}.png"), "PNG", optimize=True)
        count += 1
    for name, body in SIMPLE_SVGS.items():
        img = render_simple_svg(body, 22, 2)
        img.save(os.path.join(d, f"{name}.png"), "PNG", optimize=True)
        count += 1
    render_launcher_icon(out_res)
    print(f"CAMERA_ASSETS_OK ({count} icons + ic_launcher)")


if __name__ == "__main__":
    main()
