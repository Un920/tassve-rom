#!/usr/bin/env python3
"""
Milestone 4.7F Pixel Contacts Asset Generator
Extracts REAL Material Symbols / Quantum vector <path> data directly from the
disassembled Google Contacts (com.google.android.contacts v4.85) APK in
../artifacts/m4_ref/google_contacts_src/res/drawable/
and rasterizes crisp 22x22 LDPI PNG glyphs via resvg-py.
"""
import io
import os
import re
import sys
import xml.etree.ElementTree as ET
import resvg_py
from PIL import Image

GCONTACTS_DRW = os.path.abspath(
    os.path.join(
        os.path.dirname(__file__),
        "..", "..", "..", "artifacts", "m4_ref", "google_contacts_src", "res", "drawable"
    )
)

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

ICON_MAP = {
    # Bottom navigation (filled active + outlined inactive)
    "ic_nav_contacts_filled": "quantum_gm_ic_person_filled_vd_theme_24.xml",
    "ic_nav_contacts": "quantum_gm_ic_person_vd_theme_24.xml",
    "ic_nav_highlights_filled": "gs_assistant_fill1_vd_theme_24.xml",
    "ic_nav_highlights": "gs_assistant_vd_theme_24.xml",
    "ic_nav_organize_filled": "gs_book_fill1_vd_theme_24.xml",
    "ic_nav_organize": "gs_book_vd_theme_24.xml",
    # Actions, Organize, Settings, Editor
    "ic_search": "gs_search_vd_theme_24.xml",
    "ic_add": "gs_add_vd_theme_24.xml",
    "ic_phone": "gs_call_vd_theme_24.xml",
    "ic_message": "gs_google_messages_vd_theme_24.xml",
    "ic_mail": "gs_mail_vd_theme_24.xml",
    "ic_star_filled": "gs_star_fill1_vd_theme_24.xml",
    "ic_star_outline": "gs_star_vd_theme_24.xml",
    "ic_edit": "gs_edit_vd_theme_24.xml",
    "ic_more": "gs_more_vert_vd_theme_24.xml",
    "ic_share": "gs_share_vd_theme_24.xml",
    "ic_delete": "gs_delete_vd_theme_24.xml",
    "ic_merge": "quantum_gm_ic_auto_fix_vd_theme_24.xml",
    "ic_import": "gs_download_vd_theme_24.xml",
    "ic_export": "gs_upload_vd_theme_24.xml",
    "ic_block": "gs_block_vd_theme_24.xml",
    "ic_settings": "gs_settings_vd_theme_24.xml",
    "ic_back": "gs_arrow_back_vd_theme_24.xml",
    "ic_close": "gs_close_vd_theme_24.xml",
    "ic_check": "gs_check_vd_theme_24.xml",
    "ic_expand_more": "gs_keyboard_arrow_down_vd_theme_24.xml",
    "ic_expand_less": "gs_expand_less_vd_theme_24.xml",
    "ic_info": "gs_info_vd_theme_24.xml",
    "ic_photo_camera": "gs_photo_camera_vd_theme_24.xml",
    "ic_person": "quantum_gm_ic_person_vd_theme_24.xml",
    "ic_person_add": "gs_person_add_vd_theme_24.xml",
    "ic_business": "gs_work_vd_theme_24.xml",
    "ic_location": "gs_location_on_vd_theme_24.xml",
    "ic_event": "gs_event_vd_theme_24.xml",
    "ic_notes": "gs_note_stack_vd_theme_24.xml",
    "ic_sort": "gs_filter_list_vd_theme_24.xml",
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


def render_vector(xml_name, size=22, color="#FFFFFF", pad=2):
    p = os.path.join(GCONTACTS_DRW, xml_name)
    if not os.path.exists(p):
        raise FileNotFoundError(f"Missing Google Contacts drawable: {p}")
    root = ET.parse(p).getroot()
    vw = root.attrib.get(ANDROID_NS + "viewportWidth", "24")
    vh = root.attrib.get(ANDROID_NS + "viewportHeight", "24")
    body = _collect_nodes(root, color)
    if not body:
        raise ValueError(f"No paths extracted from {xml_name}")
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" width="96" height="96">{body}</svg>'
    b = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    hi = Image.open(io.BytesIO(b)).convert("RGBA")
    bb = hi.getbbox()
    assert bb is not None, f"Blank rasterized icon for {xml_name}"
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


def main():
    out_res = sys.argv[1] if len(sys.argv) > 1 else "."
    d = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(d, exist_ok=True)
    for fname, xml_name in ICON_MAP.items():
        img = render_vector(xml_name, 22, "#FFFFFF", 2)
        img.save(os.path.join(d, f"{fname}.png"), "PNG", optimize=True)
    # Keep ic_star alias pointing to filled star if referenced
    render_vector("gs_star_fill1_vd_theme_24.xml", 22, "#FFFFFF", 2).save(
        os.path.join(d, "ic_star.png"), "PNG", optimize=True
    )
    print(f"ASSETS_GCONTACTS_OK ({len(ICON_MAP)} icons)")


if __name__ == "__main__":
    main()
