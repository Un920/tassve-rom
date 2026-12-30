#!/usr/bin/env python3
"""
Milestone 4.7D-2 Asset Generator
Extracts REAL vector <path> data directly from the disassembled Google Phone
(com.google.android.dialer v250) APK in ../artifacts/m4_ref/google_phone_src/res/drawable/
and rasterizes crisp 240x320 LDPI PNG glyphs via resvg-py.
"""
import io
import os
import re
import sys
import resvg_py
from PIL import Image, ImageDraw

GPHONE_DRW = os.path.abspath(
    os.path.join(os.path.dirname(__file__), "..", "..", "..", "artifacts", "m4_ref", "google_phone_src", "res", "drawable")
)

# Fallback Material Symbols Rounded 24px paths only for icons whose obfuscated ID isn't directly linked
FALLBACK_PATHS = {
    "search": ("24", "24", ["M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z"]),
    "menu": ("24", "24", ["M4 18h16c.55 0 1-.45 1-1s-.45-1-1-1H4c-.55 0-1 .45-1 1s.45 1 1 1zm0-5h16c.55 0 1-.45 1-1s-.45-1-1-1H4c-.55 0-1 .45-1 1s.45 1 1 1zM3 7c0 .55.45 1 1 1h16c.55 0 1-.45 1-1s-.45-1-1-1H4c-.55 0-1 .45-1 1z"]),
    "call_in": ("24", "24", ["M19.3 4.7a1 1 0 0 0-1.4 0L8.5 14.1V9a1 1 0 0 0-2 0v7.5a1 1 0 0 0 1 1H15a1 1 0 0 0 0-2H9.9l9.4-9.4a1 1 0 0 0 0-1.4z"]),
    "call_out": ("24", "24", ["M9 6a1 1 0 0 0 0 2h5.1l-9.4 9.4a1 1 0 1 0 1.4 1.4l9.4-9.4V14.5a1 1 0 0 0 2 0V7a1 1 0 0 0-1-1H9z"]),
    "call_missed": ("24", "24", ["M12 16.5c-.28 0-.55-.11-.75-.31l-6.1-6.1V13a1 1 0 1 1-2 0V7.5a1 1 0 0 1 1-1H9.6a1 1 0 0 1 0 2H6.7L12 13.8l6.6-6.6a1 1 0 1 1 1.4 1.4l-7.25 7.25c-.2.2-.47.65-.75.65z"]),
    "back": ("24", "24", ["M19 11H7.83l4.88-4.88a1 1 0 0 0-1.42-1.42l-6.59 6.59a1 1 0 0 0 0 1.42l6.59 6.59a1 1 0 0 0 1.42-1.42L7.83 13H19a1 1 0 0 0 0-2z"]),
    "person": ("24", "24", ["M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z"]),
    "settings": ("24", "24", ["M19.43 12.98c.04-.32.07-.64.07-.98s-.03-.66-.07-.98l2.11-1.65c.19-.15.24-.42.12-.64l-2-3.46c-.12-.22-.39-.3-.61-.22l-2.49 1c-.52-.4-1.08-.73-1.69-.98l-.38-2.65A.49.49 0 0 0 14 2h-4c-.25 0-.46.18-.49.42l-.38 2.65c-.61.25-1.17.59-1.69.98l-2.49-1c-.23-.09-.49 0-.61.22l-2 3.46c-.13.22-.07.49.12.64l2.11 1.65c-.04.32-.07.65-.07.98s.03.66.07.98l-2.11 1.65c-.19.15-.24.42-.12.64l2 3.46c.12.22.39.3.61.22l2.49-1c.52.4 1.08.73 1.69.98l.38 2.65c.03.24.24.42.49.42h4c.25 0 .46-.18.49-.42l.38-2.65c.61-.25 1.17-.59 1.69-.98l2.49 1c.23.09.49 0 .61-.22l2-3.46c.12-.22.07-.49-.12-.64l-2.11-1.65zM12 15.5c-1.93 0-3.5-1.57-3.5-3.5s1.57-3.5 3.5-3.5 3.5 1.57 3.5 3.5-1.57 3.5-3.5 3.5z"]),
    "delete": ("24", "24", ["M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"]),
    "message": ("24", "24", ["M20 2H4c-1.1 0-2 .9-2 2v18l4-4h14c1.1 0 2-.9 2-2V4c0-1.1-.9-2-2-2zm-2 12H6v-2h12v2zm0-3H6V9h12v2zm0-3H6V6h12v2z"]),
    "copy": ("24", "24", ["M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"]),
    "bluetooth": ("24", "24", ["M17.71 7.71L12 2h-1v7.59L6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 11 14.41V22h1l5.71-5.71-4.3-4.29 4.3-4.29zM13 5.83l1.88 1.88L13 9.58V5.83zm1.88 10.46L13 18.17v-3.75l1.88 1.88z"]),
    "chevron_left": ("24", "24", ["M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z"]),
    "chevron_right": ("24", "24", ["M10 6L8.59 7.41 13.17 12l-4.58 4.59L10 18l6-6z"]),
}

# Verified resource IDs from disassembled Google Phone v250 APK
GPHONE_IDS = {
    "home": "0x7f080287",           # M3 Expressive Home (960x960)
    "contacts": "0x7f080274",       # M3 Expressive Contacts (960x960)
    "keypad_tab": "0x7f08023e",     # M3 Expressive Keypad (960x960)
    "voicemail": "0x7f08035d",      # M3 Expressive Voicemail (960x960)
    "phone": "0x7f08014d",          # Call answer / phone
    "call_end": "0x7f080145",       # Call end
    "add_call": "0x7f080142",       # Add call
    "keypad": "0x7f080478",         # In-call dialpad dots
    "mute": "0x7f08048f",           # Mic / mute
    "mute_on": "0x7f0802af",        # M3 Expressive Mic Off (960x960)
    "speaker": "0x7f0804b1",        # Speaker
    "speaker_on": "0x7f080361",     # M3 Expressive Speaker On (960x960)
    "hold": "0x7f080494",           # Hold pause bars
    "swap": "0x7f0804aa",           # Swap calls
    "merge": "0x7f080469",          # Merge calls
    "backspace": "0x7f080464",      # Dialpad backspace
    "close": "0x7f080474",          # Close / collapse
    "more_vert": "0x7f080492",      # More overflow
    "star": "0x7f0804a9",           # Star filled
    "star_outline": "0x7f0804a8",   # Star outline
    "voice_search": "0x7f08048e",   # Mic search
    "person_add": "0x7f080497",     # Add contact
    "chevron_down": "0x7f080460",   # Down arrow
}


def load_vector(key):
    if key in GPHONE_IDS:
        did = GPHONE_IDS[key]
        p = os.path.join(GPHONE_DRW, f"APKTOOL_DUMMYVAL_{did}.xml")
        if os.path.exists(p):
            txt = open(p, encoding="utf-8", errors="ignore").read()
            vw = re.search(r'android:viewportWidth="([^"]+)"', txt)
            vh = re.search(r'android:viewportHeight="([^"]+)"', txt)
            paths = re.findall(r'android:pathData="([^"]+)"', txt)
            if paths:
                return (vw.group(1) if vw else "24", vh.group(1) if vh else "24", paths)
    if key in FALLBACK_PATHS:
        return FALLBACK_PATHS[key]
    raise KeyError(f"Unknown vector key: {key}")


def render_glyph(key, size, color="#FFFFFF", pad=1):
    vw, vh, paths = load_vector(key)
    target = max(1, size - 2 * pad)
    path_tags = "".join(f'<path d="{d}" fill="{color}"/>' for d in paths)
    svg = (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {vw} {vh}" '
        f'width="128" height="128">{path_tags}</svg>'
    )
    b = resvg_py.svg_to_bytes(svg_string=svg, width=128, height=128)
    hi = Image.open(io.BytesIO(b)).convert("RGBA")
    bb = hi.getbbox()
    if not bb:
        return Image.new("RGBA", (size, size), (0, 0, 0, 0))
    crop = hi.crop(bb)
    cw, ch = crop.size
    scale = target / float(max(cw, ch))
    nw = max(1, round(cw * scale))
    nh = max(1, round(ch * scale))
    scaled = crop.resize((nw, nh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(scaled, ((size - nw) // 2, (size - nh) // 2))
    return canvas


def render_launcher(size=48):
    ss = size * 4
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    pad = 8
    draw.rounded_rectangle((pad, pad, ss - pad, ss - pad), radius=int(ss * 0.28), fill=(0x1E, 0x8E, 0x3E, 0xFF))
    g = render_glyph("phone", int(ss * 0.56), "#FFFFFF", pad=0)
    img.alpha_composite(g, ((ss - g.width) // 2, (ss - g.height) // 2))
    return img.resize((size, size), Image.Resampling.LANCZOS)


def save_png(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)


def emit_phone(out_dir):
    d = os.path.join(out_dir, "drawable-nodpi")
    save_png(render_launcher(48), os.path.join(d, "ic_launcher.png"))
    for name, key in [
        ("ic_home", "home"),
        ("ic_contacts", "contacts"),
        ("ic_keypad", "keypad_tab"),
        ("ic_voicemail", "voicemail"),
        ("ic_menu", "menu"),
        ("ic_search", "search"),
        ("ic_close", "close"),
        ("ic_voice", "voice_search"),
        ("ic_phone", "phone"),
        ("ic_backspace", "backspace"),
        ("ic_star", "star"),
        ("ic_star_outline", "star_outline"),
        ("ic_call_in", "call_in"),
        ("ic_call_out", "call_out"),
        ("ic_call_missed", "call_missed"),
        ("ic_person_add", "person_add"),
        ("ic_person", "person"),
        ("ic_settings", "settings"),
        ("ic_delete", "delete"),
        ("ic_message", "message"),
        ("ic_copy", "copy"),
        ("ic_more", "more_vert"),
        ("ic_back", "back"),
    ]:
        save_png(render_glyph(key, 24, "#FFFFFF", 2), os.path.join(d, f"{name}.png"))
    print("GPHONE_PHONE_ASSETS_OK")


def emit_incall(out_dir):
    # Emit clean monochrome white glyphs into res/drawable-nodpi (tinted live in Java with theme accent!)
    d = os.path.join(out_dir, "res", "drawable-nodpi")
    for name, key in [
        ("tassve_g_keypad", "keypad"),
        ("tassve_g_mute", "mute"),
        ("tassve_g_mute_on", "mute_on"),
        ("tassve_g_speaker", "speaker"),
        ("tassve_g_speaker_on", "speaker_on"),
        ("tassve_g_hold", "hold"),
        ("tassve_g_add", "add_call"),
        ("tassve_g_swap", "swap"),
        ("tassve_g_merge", "merge"),
        ("tassve_g_more", "more_vert"),
        ("tassve_g_end", "call_end"),
        ("tassve_g_answer", "phone"),
        ("tassve_g_person", "person"),
        ("tassve_g_close", "close"),
        ("tassve_g_backspace", "backspace"),
        ("tassve_g_bluetooth", "bluetooth"),
        ("tassve_g_message", "message"),
        ("tassve_g_chev_l", "chevron_left"),
        ("tassve_g_chev_r", "chevron_right"),
    ]:
        save_png(render_glyph(key, 24, "#FFFFFF", 2), os.path.join(d, f"{name}.png"))
    # Also update fallback avatar & hangup icons in mdpi/hdpi/ldrtl-mdpi so nothing old ever flashes
    for bucket, sz_av, sz_ic in [("res/drawable-mdpi", 72, 22), ("res/drawable-hdpi", 108, 30)]:
        av = Image.new("RGBA", (sz_av * 2, sz_av * 2), (0, 0, 0, 0))
        dr = ImageDraw.Draw(av)
        dr.ellipse((2, 2, sz_av * 2 - 2, sz_av * 2 - 2), fill=(0x24, 0x22, 0x2D, 0xFF))
        pg = render_glyph("person", int(sz_av * 1.1), "#D0BCFF", 0)
        av.alpha_composite(pg, ((av.width - pg.width) // 2, (av.height - pg.height) // 2))
        save_png(av.resize((sz_av, sz_av), Image.Resampling.LANCZOS), os.path.join(out_dir, f"{bucket}/picture_unknown.png"))
        save_png(render_glyph("call_end", sz_ic, "#FFFFFF", 1), os.path.join(out_dir, f"{bucket}/ic_in_call_phone_hangup.png"))
    print("GPHONE_INCALL_ASSETS_OK")


def main():
    out_dir = sys.argv[1]
    mode = sys.argv[2] if len(sys.argv) > 2 else "all"
    if mode in ("phone", "all"):
        emit_phone(out_dir)
    if mode in ("incall", "all"):
        emit_incall(out_dir)


if __name__ == "__main__":
    main()
