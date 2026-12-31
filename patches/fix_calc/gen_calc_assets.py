#!/usr/bin/env python3
"""
fix(calc) Pixel Calculator 9.1 (M3 Expressive) Asset Generator.
Extracts real vector <path> data directly from the disassembled
com.google.android.calculator v9.1 APK in
../artifacts/m4_ref/google_calculator_src/res/drawable/
and rasterizes crisp LDPI PNGs via resvg-py.
"""
import io
import os
import re
import sys
import xml.etree.ElementTree as ET
import resvg_py
from PIL import Image

GCALC_DRW = os.path.abspath(
    os.path.join(
        os.path.dirname(__file__),
        "..", "..", "..", "artifacts", "m4_ref", "google_calculator_src", "res", "drawable"
    )
)

ANDROID_NS = "{http://schemas.android.com/apk/res/android}"

# Material Symbols Rounded 24x24 paths for icons not shipped as standalone XML in Calc 9.1
EXTRA_PATHS = {
    "ic_more_vert": "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    "ic_copy": "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z",
    "calculator": "M19 3H5c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2V5c0-1.1-.9-2-2-2zM6.25 7.72h5v1.5h-5v-1.5zM11.5 16h-2v2H8v-2H6v-1.5h2v-2h1.5v2h2V16zm6.5 1.25h-5v-1.5h5v1.5zm0-2.5h-5v-1.5h5v1.5zm.06-4.14-1.06 1.06-1.41-1.41-1.41 1.41-1.06-1.06 1.41-1.41-1.41-1.41 1.06-1.06 1.41 1.41 1.41-1.41 1.06 1.06-1.41 1.41 1.41 1.41z",
}

# Exact stroked paths from $arrow_expand_icon_animation__0.xml & strings.xml
PATH_EXPAND = "M4.54 4.04 C4.54,4.04 0.04,8.81 0.04,8.81 C0.04,8.81 -4.55,3.94 -4.55,3.94 M-4.61 -4.1 C-4.61,-4.1 0.08,-8.5 0.08,-8.5 C0.08,-8.5 4.48,-4 4.48,-4"
PATH_COLLAPSE = "M4.48 8.52 C4.48,8.52 0.04,4.39 0.04,4.39 C0.04,4.39 -4.61,8.61 -4.61,8.61 M-4.61 -8.31 C-4.61,-8.31 0.08,-4.19 0.08,-4.19 C0.08,-4.19 4.48,-8.41 4.48,-8.41"

TOOLBAR_VECTORS = {
    "ic_history": "gs_history_vd_theme_24.xml",
    "ic_clear_history": "gs_cleaning_services_fill1_vd_theme_24.xml",
}

KEY_GLYPHS = [
    # Standard 5x4
    "glyph_clr", "glyph_parens", "glyph_op_pct", "glyph_op_div",
    "glyph_op_mul", "glyph_op_sub", "glyph_op_add", "glyph_eq",
    "glyph_del", "glyph_point",
    "glyph_digit_0", "glyph_digit_1", "glyph_digit_2", "glyph_digit_3", "glyph_digit_4",
    "glyph_digit_5", "glyph_digit_6", "glyph_digit_7", "glyph_digit_8", "glyph_digit_9",
    # Scientific 3x4 (normal + INV)
    "glyph_op_sqrt", "glyph_op_sqr", "glyph_const_pi", "glyph_op_pow", "glyph_op_fact",
    "glyph_mode_deg", "glyph_mode_rad",
    "glyph_fun_sin", "glyph_fun_cos", "glyph_fun_tan",
    "glyph_fun_arcsin", "glyph_fun_arccos", "glyph_fun_arctan",
    "glyph_inv", "glyph_const_e",
    "glyph_fun_ln", "glyph_fun_log", "glyph_fun_exp", "glyph_fun_10pow",
]


def _collect_nodes(elem, color="#FFFFFF"):
    out = []
    for child in elem:
        tag = child.tag.split("}")[-1]
        if tag == "clip-path":
            continue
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


def _raster_svg(svg, w, h):
    b = resvg_py.svg_to_bytes(svg_string=svg, width=w, height=h)
    return Image.open(io.BytesIO(b)).convert("RGBA")


def render_vector_square(xml_name, size=22, pad=2, color="#FFFFFF"):
    p = os.path.join(GCALC_DRW, xml_name)
    if not os.path.exists(p):
        raise FileNotFoundError(f"Missing Google Calculator drawable: {p}")
    root = ET.parse(p).getroot()
    vw = float(root.attrib.get(ANDROID_NS + "viewportWidth", "24"))
    vh = float(root.attrib.get(ANDROID_NS + "viewportHeight", "24"))
    body = _collect_nodes(root, color)
    if not body:
        raise ValueError(f"No paths extracted from {xml_name}")
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" width="96" height="96">{body}</svg>'
    hi = _raster_svg(svg, 96, 96)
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


def render_key_glyph(xml_name, max_h=30, max_w=48, color="#FFFFFF"):
    p = os.path.join(GCALC_DRW, xml_name)
    if not os.path.exists(p):
        raise FileNotFoundError(f"Missing Google Calculator glyph: {p}")
    root = ET.parse(p).getroot()
    vw = float(root.attrib.get(ANDROID_NS + "viewportWidth", "24"))
    vh = float(root.attrib.get(ANDROID_NS + "viewportHeight", "24"))
    body = _collect_nodes(root, color)
    if not body:
        raise ValueError(f"No paths extracted from {xml_name}")
    # Preserve native optical scale relative to Google's shared 352.52 viewportHeight
    # so short glyphs (minus, dot, cos, pi, e) match digits/ascenders naturally.
    if vw >= vh:
        rw = 160
        rh = max(32, round(160 * (vh / vw)))
    else:
        rh = 160
        rw = max(32, round(160 * (vw / vh)))
    svg = f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" width="{rw}" height="{rh}">{body}</svg>'
    hi = _raster_svg(svg, rw, rh)
    bb = hi.getbbox()
    assert bb is not None, f"Blank rasterized glyph for {xml_name}"
    if vh > 100.0:
        # Keep vertical optical proportions from the full viewport (no vertical tight-crop distortion)
        crop = hi.crop((bb[0], 0, bb[2], rh))
    else:
        crop = hi.crop(bb)
    cw, ch = crop.size
    scale = min(max_h / float(ch), max_w / float(cw))
    nw = max(1, round(cw * scale))
    nh = max(1, round(ch * scale))
    out = crop.resize((nw, nh), Image.Resampling.LANCZOS)
    if vh > 100.0:
        # Trim empty top/bottom rows only *after* optical sizing would be wrong;
        # keep centered full-height canvas so CalcKeyButton scales all 352.52 glyphs uniformly.
        return out
    return out


def render_path_square(path_data, size=22, pad=2, color="#FFFFFF"):
    inner = max(1, size - 2 * pad)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" '
        f'width="{inner}" height="{inner}">'
        f'<path d="{path_data}" fill="{color}"/></svg>'
    )
    img = _raster_svg(svg, inner, inner)
    assert img.getbbox() is not None, "Blank path icon"
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(img, ((size - inner) // 2, (size - inner) // 2))
    return canvas


def render_stroked_arrow(path_data, size=22, pad=3, color="#FFFFFF"):
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" width="96" height="96">'
        f'<g transform="translate(12,12)">'
        f'<path d="{path_data}" fill="none" stroke="{color}" stroke-width="2.2" '
        f'stroke-linecap="round" stroke-linejoin="round"/></g></svg>'
    )
    hi = _raster_svg(svg, 96, 96)
    bb = hi.getbbox()
    assert bb is not None, "Blank stroked arrow icon"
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


def render_badge(path_data, bg_hex, fg_hex="#FFFFFF", size=48):
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48" width="{size}" height="{size}">'
        f'<rect x="2" y="2" width="44" height="44" rx="13" fill="{bg_hex}"/>'
        f'<g transform="translate(11,11) scale(1.0833)">'
        f'<path d="{path_data}" fill="{fg_hex}"/></g></svg>'
    )
    img = _raster_svg(svg, size, size)
    assert img.getbbox() is not None, "Blank launcher badge"
    return img


def main():
    out_res = sys.argv[1] if len(sys.argv) > 1 else "."
    d = os.path.join(out_res, "drawable-nodpi")
    os.makedirs(d, exist_ok=True)

    # Launcher badge (consistent with M4.6B palette)
    render_badge(EXTRA_PATHS["calculator"], "#2F6E6D", "#FFFFFF", 48).save(
        os.path.join(d, "ic_launcher.png"), "PNG", optimize=True
    )

    # Toolbar & UI icons
    for fname, xml_name in TOOLBAR_VECTORS.items():
        render_vector_square(xml_name, 22, 2).save(
            os.path.join(d, f"{fname}.png"), "PNG", optimize=True
        )
    render_path_square(EXTRA_PATHS["ic_more_vert"], 22, 2).save(
        os.path.join(d, "ic_more_vert.png"), "PNG", optimize=True
    )
    render_path_square(EXTRA_PATHS["ic_copy"], 22, 2).save(
        os.path.join(d, "ic_copy.png"), "PNG", optimize=True
    )
    render_stroked_arrow(PATH_EXPAND, 22, 3).save(
        os.path.join(d, "ic_expand_sci.png"), "PNG", optimize=True
    )
    render_stroked_arrow(PATH_COLLAPSE, 22, 3).save(
        os.path.join(d, "ic_collapse_sci.png"), "PNG", optimize=True
    )

    # All 39 Pixel Calculator 9.1 key glyphs
    total_bytes = 0
    for g in KEY_GLYPHS:
        max_h = 34 if g.startswith("glyph_fun_") or g.startswith("glyph_mode_") or g == "glyph_inv" else 42
        max_w = 56 if g.startswith("glyph_fun_arc") else 46
        img = render_key_glyph(f"{g}.xml", max_h=max_h, max_w=max_w)
        out_p = os.path.join(d, f"{g}.png")
        img.save(out_p, "PNG", optimize=True)
        total_bytes += os.path.getsize(out_p)

    print(f"ASSETS_GCALC_OK ({len(KEY_GLYPHS)} glyphs = {total_bytes} B + 6 UI icons + launcher)")


if __name__ == "__main__":
    main()
