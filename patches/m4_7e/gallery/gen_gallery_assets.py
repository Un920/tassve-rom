#!/usr/bin/env python3
"""
Milestone 4.7E TassVE Gallery Asset Generator
Extracts vector <path> data directly from local reference drawables
(Apache-2.0 LineageOS Glimpse, plus Google Contacts / DocumentsUI refs in
../artifacts/m4_ref/) and rasterizes crisp 22x22 LDPI white PNG glyphs via
resvg-py, plus a 48x48 launcher icon from li_gallery.svg.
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
GLIMPSE_DRW = os.path.join(ARTIFACTS, "m4_ref", "glimpse_src", "app", "src", "main", "res", "drawable")
GCONTACTS_DRW = os.path.join(ARTIFACTS, "m4_ref", "google_contacts_src", "res", "drawable")
GDOCS_DRW = os.path.join(ARTIFACTS, "m4_ref", "google_documentsui_src", "res", "drawable")
LI_GALLERY_SVG = os.path.join(ARTIFACTS, "m4_assets", "pixel_icons_svg", "li_gallery.svg")

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Map output PNG name -> (source_dir, xml_filename)
XML_ICON_MAP = {
    # Navigation (filled + outline)
    "ic_nav_photos": (GLIMPSE_DRW, "ic_photo_size_select_actual.xml"),
    "ic_nav_photos_filled": (GLIMPSE_DRW, "ic_photo_size_select_actual.xml"),
    "ic_nav_albums": (GLIMPSE_DRW, "ic_albums.xml"),
    "ic_nav_albums_filled": (GLIMPSE_DRW, "ic_albums.xml"),
    "ic_nav_search": (GCONTACTS_DRW, "gs_search_vd_theme_24.xml"),
    "ic_nav_search_filled": (GCONTACTS_DRW, "gs_search_vd_theme_24.xml"),
    # Core actions
    "ic_back": (GLIMPSE_DRW, "ic_back.xml"),
    "ic_close": (GLIMPSE_DRW, "ic_close.xml"),
    "ic_settings": (GLIMPSE_DRW, "ic_settings.xml"),
    "ic_more": (GCONTACTS_DRW, "gs_more_vert_vd_theme_24.xml"),
    "ic_share": (GLIMPSE_DRW, "ic_share.xml"),
    "ic_edit": (GLIMPSE_DRW, "ic_edit.xml"),
    "ic_info": (GLIMPSE_DRW, "ic_info.xml"),
    "ic_delete": (GLIMPSE_DRW, "ic_delete.xml"),
    "ic_restore": (GLIMPSE_DRW, "ic_restore_from_trash.xml"),
    "ic_folder": (GCONTACTS_DRW, "quantum_gm_ic_folder_vd_theme_24.xml"),
    "ic_folder_move": (GCONTACTS_DRW, "gs_move_item_vd_theme_24.xml"),
    "ic_check": (GLIMPSE_DRW, "ic_check.xml"),
    "ic_search": (GCONTACTS_DRW, "gs_search_vd_theme_24.xml"),
    "ic_video": (GCONTACTS_DRW, "gs_videocam_fill1_vd_theme_24.xml"),
    "ic_fav_outline": (GLIMPSE_DRW, "ic_star_border.xml"),
    "ic_fav_filled": (GLIMPSE_DRW, "ic_star.xml"),
    "ic_wallpaper": (GLIMPSE_DRW, "ic_image.xml"),
    # Editor tools
    "ic_enhance": (GCONTACTS_DRW, "quantum_gm_ic_auto_fix_vd_theme_24.xml"),
    "ic_crop": (GCONTACTS_DRW, "quantum_gm_ic_crop_rotate_vd_theme_24.xml"),
    "ic_rotate_right": (GCONTACTS_DRW, "quantum_gm_ic_rotate_90_degrees_cw_vd_theme_24.xml"),
    "ic_save": (GCONTACTS_DRW, "quantum_gm_ic_save_alt_vd_theme_24.xml"),
    "ic_hide": (GLIMPSE_DRW, "ic_no_photography.xml"),
    "ic_select_all": (GCONTACTS_DRW, "gs_check_circle_vd_theme_24.xml"),
    "ic_undo": (GCONTACTS_DRW, "quantum_gm_ic_rotate_90_degrees_ccw_vd_theme_24.xml"),
}

# Clean minimal geometric SVG icons for remaining media/editor controls
SIMPLE_SVGS = {
    "ic_play": '<polygon points="7,5 19,12 7,19" fill="#FFFFFF"/>',
    "ic_pause": '<rect x="6" y="5" width="4" height="14" rx="1.2" fill="#FFFFFF"/><rect x="14" y="5" width="4" height="14" rx="1.2" fill="#FFFFFF"/>',
    "ic_volume_on": (
        '<polygon points="4,9 8.5,9 13,5 13,19 8.5,15 4,15" fill="#FFFFFF"/>'
        '<path d="M16 8.5 A5 5 0 0 1 16 15.5" fill="none" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<path d="M18.5 6 A8.5 8.5 0 0 1 18.5 18" fill="none" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
    ),
    "ic_volume_off": (
        '<polygon points="4,9 8.5,9 13,5 13,19 8.5,15 4,15" fill="#FFFFFF"/>'
        '<line x1="16" y1="9" x2="21" y2="15" stroke="#FFFFFF" stroke-width="2.1" stroke-linecap="round"/>'
        '<line x1="21" y1="9" x2="16" y2="15" stroke="#FFFFFF" stroke-width="2.1" stroke-linecap="round"/>'
    ),
    "ic_filter": (
        '<circle cx="9.5" cy="9.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
        '<circle cx="14.5" cy="9.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
        '<circle cx="12" cy="14.5" r="5" fill="none" stroke="#FFFFFF" stroke-width="1.9"/>'
    ),
    "ic_tune": (
        '<line x1="4" y1="7" x2="20" y2="7" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="9" cy="7" r="2.6" fill="#FFFFFF"/>'
        '<line x1="4" y1="12" x2="20" y2="12" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="16" cy="12" r="2.6" fill="#FFFFFF"/>'
        '<line x1="4" y1="17" x2="20" y2="17" stroke="#FFFFFF" stroke-width="2" stroke-linecap="round"/>'
        '<circle cx="11" cy="17" r="2.6" fill="#FFFFFF"/>'
    ),
    "ic_flip_h": (
        '<polygon points="3,12 9,6 9,18" fill="#FFFFFF"/>'
        '<polygon points="21,12 15,6 15,18" fill="none" stroke="#FFFFFF" stroke-width="1.8" stroke-linejoin="round"/>'
        '<line x1="12" y1="4" x2="12" y2="20" stroke="#FFFFFF" stroke-width="1.8" stroke-dasharray="2.5,2.2"/>'
    ),
    "ic_flip_v": (
        '<polygon points="12,3 6,9 18,9" fill="#FFFFFF"/>'
        '<polygon points="12,21 6,15 18,15" fill="none" stroke="#FFFFFF" stroke-width="1.8" stroke-linejoin="round"/>'
        '<line x1="4" y1="12" x2="20" y2="12" stroke="#FFFFFF" stroke-width="1.8" stroke-dasharray="2.5,2.2"/>'
    ),
}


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


def render_simple_svg(body, size=22, pad=2):
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96">{body}</svg>'
    raw = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    return _fit_to_canvas(Image.open(io.BytesIO(raw)).convert("RGBA"), size, pad)


def render_launcher_icon(out_res):
    ldpi_dir = os.path.join(out_res, "drawable-ldpi")
    nodpi_dir = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(ldpi_dir, exist_ok=True)
    os.makedirs(nodpi_dir, exist_ok=True)
    bg = Image.new("RGBA", (48, 48), (255, 255, 255, 255))
    if os.path.exists(LI_GALLERY_SVG):
        txt = open(LI_GALLERY_SVG, "r", encoding="utf-8", errors="ignore").read()
        txt = re.sub(r'stroke="(?!none)[^"]*"', 'stroke="#1F1F1F"', txt)
        txt = re.sub(r'fill="(?!none)[^"]*"', 'fill="#1F1F1F"', txt)
        txt = re.sub(r'stroke-width="([0-9.]+)"', lambda m: f'stroke-width="{max(12.0, float(m.group(1)))}"', txt)
        raw = resvg_py.svg_to_bytes(svg_string=txt, width=30, height=30)
        glyph = Image.open(io.BytesIO(raw)).convert("RGBA")
        assert glyph.getbbox() is not None, "Blank launcher glyph"
        bg.alpha_composite(glyph, (9, 9))
    else:
        glyph = render_xml_icon(GLIMPSE_DRW, "ic_photo_size_select_actual.xml", 30, "#1F1F1F", 2)
        bg.alpha_composite(glyph, (9, 9))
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
    for name, body in SIMPLE_SVGS.items():
        img = render_simple_svg(body, 22, 2)
        img.save(os.path.join(d, f"{name}.png"), "PNG", optimize=True)
        count += 1
    render_launcher_icon(out_res)
    print(f"GALLERY_ASSETS_OK ({count} icons + ic_launcher)")


if __name__ == "__main__":
    main()
