#!/usr/bin/env python3
"""
Milestone 4.7D In-Call Screen Asset Generator (resvg-py)
Rasterizes crisp Material Symbols Rounded 24px SVG paths into exact pixel PNGs
for Dialer.apk's rebuilt Pixel Material 3 In-Call Screen (240x320 LDPI).
"""
import io
import os
import sys
import resvg_py
from PIL import Image, ImageDraw

OUT_DIR = sys.argv[1]

PATHS = {
    "person": "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z",
    "dialpad": "M12 19c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zM6 1c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm12-8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm-6 8c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm-6 0c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
    "mic_off": "M19 11h-1.7c0 .74-.16 1.43-.43 2.05l1.23 1.23c.56-.98.9-2.09.9-3.28zm-4.02.17c0-.06.02-.11.02-.17V5c0-1.66-1.34-3-3-3S9 3.34 9 5v.18l5.98 5.99zM4.27 3L3 4.27l6.01 6.01V11c0 1.66 1.33 3 2.99 3 .22 0 .44-.03.65-.08l1.66 1.66c-.71.33-1.5.52-2.31.52-2.76 0-5.3-2.1-5.3-5.1H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c.91-.13 1.77-.45 2.54-.9L19.73 21 21 19.73 4.27 3z",
    "volume_up": "M3 9v6h4l5 5V4L7 9H3zm13.5 3A4.5 4.5 0 0 0 14 7.97v8.05c1.48-.73 2.5-2.25 2.5-4.02zM14 3.23v2.06c2.89.86 5 3.54 5 6.71s-2.11 5.85-5 6.71v2.06c4.01-.91 7-4.49 7-8.77s-2.99-7.86-7-8.77z",
    "bluetooth": "M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.58V5.83zm1.88 10.46L13 18.17v-3.75l1.88 1.88z",
    "phone": "M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z",
    "call_end": "M12 9c-1.6 0-3.15.25-4.6.72v3.1c0 .39-.23.74-.56.9-.98.49-1.87 1.12-2.66 1.85-.18.18-.43.28-.7.28-.28 0-.53-.11-.71-.29L.29 13.08a.996.996 0 0 1 0-1.41C3.34 8.77 7.46 7 12 7s8.66 1.77 11.71 4.67c.18.18.29.43.29.71 0 .28-.11.53-.29.71l-2.48 2.48c-.18.18-.43.29-.71.29-.27 0-.52-.11-.7-.28a11.27 11.27 0 0 0-2.67-1.85.996.996 0 0 1-.56-.9v-3.1C15.15 9.25 13.6 9 12 9z",
    "pause": "M6 19h4V5H6v14zm8-14v14h4V5h-4z",
    "add_call": "M20 15.5c-1.25 0-2.45-.2-3.57-.57a1.02 1.02 0 0 0-1.02.24l-2.2 2.2a15.045 15.045 0 0 1-6.59-6.59l2.2-2.21a.96.96 0 0 0 .25-1A11.36 11.36 0 0 1 8.5 4c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1 0 9.39 7.61 17 17 17 .55 0 1-.45 1-1v-3.5c0-.55-.45-1-1-1zM21 6h-3V3h-2v3h-3v2h3v3h2V8h3z",
    "swap": "M6.99 11L3 15l3.99 4v-3H14v-2H6.99v-3zM21 9l-3.99-4v3H10v2h7.01v3L21 9z",
    "merge": "M17 20.41L18.41 19 15 15.59 13.59 17 17 20.41zM7.5 8H11v5.59L5.59 19 7 20.41l6-6V8h3.5L12 3.5 7.5 8z",
    "more_dot": "M7 10l5 5 5-5z",
}


def render_glyph(key, size, color="#F4EFF4", pad=2):
    target = max(1, size - 2 * pad)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" '
        f'width="96" height="96"><path d="{PATHS[key]}" fill="{color}"/></svg>'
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


def render_avatar(size=96):
    # Supersampled 4x crisp circular dark tonal avatar with subtle lavender ring + person glyph
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    pad = 8
    draw.ellipse((pad, pad, ss - pad, ss - pad), fill=(0x24, 0x22, 0x2D, 0xFF), outline=(0x3A, 0x37, 0x46, 0xFF), width=6)
    inner = render_glyph("person", int(ss * 0.50), "#D0BCFF", pad=0)
    ox = (ss - inner.width) // 2
    oy = (ss - inner.height) // 2
    img.alpha_composite(inner, (ox, oy))
    return img.resize((size, size), Image.Resampling.LANCZOS)


def render_pill_icon(key, bg_hex, fg_hex, size=48, glyph_sz=22, stroke_hex=None):
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    def hx(h):
        h = h.lstrip("#")
        return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), 255)
    pad = 4
    draw.ellipse((pad, pad, ss - pad, ss - pad), fill=hx(bg_hex),
                 outline=(hx(stroke_hex) if stroke_hex else None), width=4 if stroke_hex else 0)
    g = render_glyph(key, glyph_sz * 4, fg_hex, pad=0)
    img.alpha_composite(g, ((ss - g.width) // 2, (ss - g.height) // 2))
    return img.resize((size, size), Image.Resampling.LANCZOS)


def save_png(img, rel):
    p = os.path.join(OUT_DIR, rel)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    img.save(p, "PNG", optimize=True)


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    INK = "#F4EFF4"
    ACC = "#D0BCFF"
    ACC_ON = "#381E72"
    PILL = "#24222D"
    PILL_PRS = "#383546"

    # Emit crisp icons into mdpi (used directly on 120dpi LDPI without blurry xhdpi downscale),
    # plus hdpi and ldrtl-mdpi so every qualifier resolves cleanly.
    for bucket, sz_ic, sz_hang, sz_av in [
        ("res/drawable-mdpi", 20, 22, 72),
        ("res/drawable-hdpi", 28, 30, 108),
    ]:
        # Standard audio layer glyphs (shown over btn_fake_compound_background circle)
        save_png(render_glyph("volume_up", sz_ic, INK, 2), f"{bucket}/ic_sound_off_speakerphone_holo_dark.png")
        save_png(render_glyph("volume_up", sz_ic, ACC_ON, 2), f"{bucket}/ic_sound_speakerphone_holo_dark.png")
        save_png(render_glyph("phone", sz_ic, INK, 2), f"{bucket}/ic_sound_handset_holo_dark.png")
        save_png(render_glyph("bluetooth", sz_ic, INK, 2), f"{bucket}/ic_sound_bluetooth_holo_dark.png")
        save_png(render_glyph("volume_up", sz_ic, INK, 2), f"{bucket}/ic_sound_holo_dark.png")
        save_png(render_glyph("dialpad", sz_ic, INK, 2), f"{bucket}/ic_dialpad_holo_dark.png")
        save_png(render_glyph("mic_off", sz_ic, INK, 2), f"{bucket}/ic_mute_holo_dark.png")
        save_png(render_glyph("pause", sz_ic, INK, 4), f"{bucket}/ic_hold_pause_holo_dark.png")
        save_png(render_glyph("add_call", sz_ic, INK, 2), f"{bucket}/ic_add_contact_holo_dark.png")
        save_png(render_glyph("swap", sz_ic, INK, 2), f"{bucket}/ic_incall_switch_holo_dark.png")
        save_png(render_glyph("merge", sz_ic, INK, 2), f"{bucket}/ic_merge_holo_dark.png")
        save_png(render_glyph("call_end", sz_hang, "#FFFFFF", 1), f"{bucket}/ic_in_call_phone_hangup.png")
        save_png(render_avatar(sz_av), f"{bucket}/picture_unknown.png")

    # Active-state dark glyphs inside res/drawable-mdpi (referenced by custom M3 selector XMLs)
    # Wait: use existing filenames for zero new resource IDs — embed active circles cleanly via
    # dedicated PNG replacements OR put new drawables compiled by apktool into res/drawable-mdpi!
    # Wait: apktool compiles new drawables + updates public.xml/resources.arsc cleanly!
    # Still, keeping clean drawable-nodpi for our new M3 selector bitmaps is ultra crisp.
    for key, fname in [
        ("dialpad", "tassve_ic_dialpad_on.png"),
        ("mic_off", "tassve_ic_mute_on.png"),
        ("pause", "tassve_ic_hold_on.png"),
        ("dialpad", "tassve_ic_dialpad_off.png"),
        ("mic_off", "tassve_ic_mute_off.png"),
        ("pause", "tassve_ic_hold_off.png"),
    ]:
        is_on = fname.endswith("_on.png")
        col = ACC_ON if is_on else INK
        save_png(render_glyph(key, 20, col, 4 if key == "pause" else 2), f"res/drawable-nodpi/{fname}")

    # Tiny more indicator triangle at bottom-right of audio button
    more = Image.new("RGBA", (20, 20), (0, 0, 0, 0))
    dot = render_glyph("more_dot", 8, "#B5B0C0", 0)
    more.alpha_composite(dot, (12, 12))
    save_png(more, "res/drawable-mdpi/ic_more_indicator_holo_dark.png")
    save_png(more.resize((28, 28), Image.Resampling.LANCZOS), "res/drawable-hdpi/ic_more_indicator_holo_dark.png")

    # Mirror RTL buckets so RTL never falls back to old 2013 purple blob
    for bucket, sz_ic, sz_av in [
        ("res/drawable-ldrtl-mdpi", 20, 72),
        ("res/drawable-ldrtl-hdpi", 28, 108),
    ]:
        save_png(render_glyph("volume_up", sz_ic, INK, 2), f"{bucket}/ic_sound_off_speakerphone_holo_dark.png")
        save_png(render_glyph("volume_up", sz_ic, ACC_ON, 2), f"{bucket}/ic_sound_speakerphone_holo_dark.png")
        save_png(render_glyph("phone", sz_ic, INK, 2), f"{bucket}/ic_sound_handset_holo_dark.png")
        save_png(render_glyph("add_call", sz_ic, INK, 2), f"{bucket}/ic_add_contact_holo_dark.png")
        save_png(render_avatar(sz_av), f"{bucket}/picture_unknown.png")

    print("INCALL_ASSETS_OK")


if __name__ == "__main__":
    main()
