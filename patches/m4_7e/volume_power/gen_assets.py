#!/usr/bin/env python3
"""
Milestone 4.7E Volume Controller & Power Menu Asset Generator.
Rasterizes crisp Material Symbols Rounded 24px SVGs via resvg-py + PIL
and emits zero-dependency API 19 Java icon cache classes (Base64 PNGs).
"""
import base64
import io
import os
import resvg_py
from PIL import Image

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
ICONS_DIR = os.path.abspath(os.path.join(REPO_ROOT, "..", "artifacts", "m4_assets", "icons_ms_rounded"))
FW_OUT = os.path.join(os.path.dirname(__file__), "fw_src", "src", "android", "view", "tassve", "PixelVolumeIcons.java")
POLICY_OUT = os.path.join(os.path.dirname(__file__), "policy_src", "src", "com", "android", "internal", "policy", "impl", "tassve", "PixelPowerIcons.java")

# Official Material Symbols Rounded 24px SVG path data (viewBox 0 -960 960 960 or 0 0 24 24)
CUSTOM_SVGS = {
    "music_note": (
        "0 -960 960 960",
        "M400-120q-66 0-113-47t-47-113q0-66 47-113t113-47q23 0 42.5 5.5T480-418v-382q0-17 11.5-28.5T520-840h160q17 0 28.5 11.5T720-800v80q0 17-11.5 28.5T680-680H560v400q0 66-47 113t-113 47Z",
    ),
    "call": (
        "0 -960 960 960",
        "M798-120q-125 0-247-54.5T329-329Q229-429 174.5-551T120-798q0-18 12-30t30-12h162q14 0 25 9.5t13 22.5l26 140q2 16-1 27t-11 19l-97 98q20 37 47.5 71.5T387-386q31 31 65 57.5t72 48.5l94-94q9-9 23.5-13.5T670-390l138 28q14 4 23 14.5t9 23.5v162q0 18-12 30t-30 12Z",
    ),
    "notifications_active": (
        "0 -960 960 960",
        "M160-200v-80h80v-280q0-83 50-147.5T420-792v-28q0-25 17.5-42.5T480-880q25 0 42.5 17.5T540-820v28q80 20 130 84.5T720-560v280h80v80H160ZM480-80q-33 0-56.5-23.5T400-160h160q0 33-23.5 56.5T480-80Zm340-480q-17 0-28.5-11.5T780-600q0-51-19.5-98T706-782q-12-12-12-28.5t12-28.5q12-12 28.5-12t28.5 12q46 46 71.5 107.5T860-600q0 17-11.5 28.5T820-560Zm-680 0q-17 0-28.5-11.5T100-600q0-69 25.5-130.5T197-838q12-12 28.5-12t28.5 12q12 12 12 28.5T254-782q-35 35-54.5 82T180-600q0 17-11.5 28.5T140-560Z",
    ),
    "notifications_off": (
        "0 -960 960 960",
        "M160-200v-80h80v-280q0-33 8.5-65t25.5-61l-166-166q-11-11-11-28t11-28q11-11 28-11t28 11l680 680q11 11 11 28t-11 28q-11 11-28 11t-28-11L678-200H160Zm560-140L380-680q24-18 52-29t58-14v-28q0-25 17.5-42.5T550-810q25 0 42.5 17.5T610-750v28q80 20 130 84.5T790-490v150h-70ZM480-80q-33 0-56.5-23.5T400-160h160q0 33-23.5 56.5T480-80Z",
    ),
    "more_horiz": (
        "0 -960 960 960",
        "M240-400q-33 0-56.5-23.5T160-480q0-33 23.5-56.5T240-560q33 0 56.5 23.5T320-480q0 33-23.5 56.5T240-400Zm240 0q-33 0-56.5-23.5T400-480q0-33 23.5-56.5T480-560q33 0 56.5 23.5T560-480q0 33-23.5 56.5T480-400Zm240 0q-33 0-56.5-23.5T640-480q0-33 23.5-56.5T720-560q33 0 56.5 23.5T800-480q0 33-23.5 56.5T720-400Z",
    ),
    # Authentic 6-spoke Pixel Emergency asterisk
    "emergency": (
        "0 -960 960 960",
        "M420-120v-256L198-248q-14 8-30 4t-24-18l-60-104q-8-14-4-30t18-24l222-128-222-128q-14-8-18-24t4-30l60-104q8-14 24-18t30 4l222 128v-256q0-17 11.5-28.5T460-920h120q17 0 28.5 11.5T620-880v256l222-128q14-8 30-4t24 18l60 104q8 14 4 30t-18 24L720-480l222 128q14 8 18 24t-4 30l-60 104q-8 14-24 18t-30-4L620-308v256q0 17-11.5 28.5T580-120H460q-17 0-28.5-11.5T420-160Z",
    ),
    "restart_alt": (
        "0 -960 960 960",
        "M440-122q-121-15-200.5-105.5T160-440q0-66 26-126.5T260-672l57 57q-38 34-57.5 79T240-440q0 88 56 155.5T440-202v80Zm80 0v-80q87-16 143.5-83T720-440q0-100-70-170t-170-70h-3l44 44-56 56-140-140 140-140 56 56-44 44h3q134 0 227 93t93 227q0 121-79.5 211.5T520-122Z",
    ),
    "recovery": (
        "0 -960 960 960",
        "M686-132 444-376q-20 8-40.5 12t-43.5 4q-100 0-170-70t-70-170q0-36 10-68.5t28-61.5l146 146 72-72-146-146q29-18 61.5-28t68.5-10q100 0 170 70t70 170q0 23-4 43.5T584-516l244 242q12 12 12 29t-12 29l-84 84q-12 12-29 12t-29-12Z",
    ),
}

FILE_SVGS = {
    "volume_up": "volume_up_fill1.svg",
    "volume_off": "volume_off_fill1.svg",
    "vibration": "vibration_fill1.svg",
    "alarm": "alarm_fill1.svg",
    "settings": "settings_fill1.svg",
    "lock": "lock_fill1.svg",
    "power": "power_settings_new_default.svg",
}


def load_svg_string(key):
    if key in FILE_SVGS:
        p = os.path.join(ICONS_DIR, FILE_SVGS[key])
        if os.path.exists(p):
            svg = open(p, encoding="utf-8").read()
            svg = svg.replace('fill="currentColor"', 'fill="#FFFFFF"')
            if 'fill=' not in svg:
                svg = svg.replace("<path ", '<path fill="#FFFFFF" ')
            return svg
    if key in CUSTOM_SVGS:
        vb, d = CUSTOM_SVGS[key]
        return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vb}" width="96" height="96"><path d="{d}" fill="#FFFFFF"/></svg>'
    raise KeyError(f"Unknown icon key: {key}")


def rasterize_png_b64(key, size=24, pad=2):
    svg = load_svg_string(key)
    raw = resvg_py.svg_to_bytes(svg_string=svg, width=96, height=96)
    hi = Image.open(io.BytesIO(raw)).convert("RGBA")
    bb = hi.getbbox()
    assert bb is not None, f"Empty bbox for icon {key}"
    crop = hi.crop(bb)
    cw, ch = crop.size
    target = max(1, size - 2 * pad)
    scale = target / float(max(cw, ch))
    nw = max(1, round(cw * scale))
    nh = max(1, round(ch * scale))
    scaled = crop.resize((nw, nh), Image.Resampling.LANCZOS)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    canvas.alpha_composite(scaled, ((size - nw) // 2, (size - nh) // 2))
    buf = io.BytesIO()
    canvas.save(buf, "PNG", optimize=True)
    b = buf.getvalue()
    assert len(b) > 40, f"Suspiciously tiny PNG for {key}: {len(b)}"
    return base64.b64encode(b).decode("ascii"), canvas.size, len(b)


def write_java_icon_class(out_path, pkg, cls_name, keys, size=24, pad=2):
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    lines = [
        f"package {pkg};",
        "",
        "import android.graphics.Bitmap;",
        "import android.graphics.BitmapFactory;",
        "import android.util.Base64;",
        "import java.util.HashMap;",
        "",
        "/** Generated by patches/m4_7e/volume_power/gen_assets.py (Material Symbols Rounded 24px). */",
        f"public final class {cls_name} {{",
        "    private static final HashMap<String, Bitmap> CACHE = new HashMap<String, Bitmap>();",
        "    private static final HashMap<String, String> DATA = new HashMap<String, String>();",
        "",
        "    static {",
    ]
    for k in keys:
        b64, sz, nbytes = rasterize_png_b64(k, size=size, pad=pad)
        lines.append(f'        DATA.put("{k}", "{b64}");')
        print(f"  [{cls_name}] {k:22s} {sz[0]}x{sz[1]} ({nbytes} B)")
    lines += [
        "    }",
        "",
        f"    private {cls_name}() {{}}",
        "",
        "    public static synchronized Bitmap get(String name) {",
        "        Bitmap cached = CACHE.get(name);",
        "        if (cached != null && !cached.isRecycled()) return cached;",
        "        String b64 = DATA.get(name);",
        "        if (b64 == null) return null;",
        "        try {",
        "            byte[] raw = Base64.decode(b64, Base64.DEFAULT);",
        "            BitmapFactory.Options opts = new BitmapFactory.Options();",
        "            opts.inScaled = false;",
        "            Bitmap bm = BitmapFactory.decodeByteArray(raw, 0, raw.length, opts);",
        "            if (bm != null) CACHE.put(name, bm);",
        "            return bm;",
        "        } catch (Throwable ignored) {",
        "            return null;",
        "        }",
        "    }",
        "}",
        "",
    ]
    with open(out_path, "w", encoding="utf-8", newline="\n") as fp:
        fp.write("\n".join(lines))
    print(f"WROTE {out_path}")


def main():
    vol_keys = [
        "volume_up",
        "volume_off",
        "vibration",
        "music_note",
        "call",
        "notifications_active",
        "notifications_off",
        "alarm",
        "more_horiz",
        "settings",
    ]
    pwr_keys = [
        "emergency",
        "lock",
        "power",
        "restart_alt",
        "recovery",
    ]
    write_java_icon_class(FW_OUT, "android.view.tassve", "PixelVolumeIcons", vol_keys, size=24, pad=2)
    write_java_icon_class(POLICY_OUT, "com.android.internal.policy.impl.tassve", "PixelPowerIcons", pwr_keys, size=24, pad=2)


if __name__ == "__main__":
    main()
