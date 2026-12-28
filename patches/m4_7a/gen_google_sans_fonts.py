#!/usr/bin/env python3
"""
Milestone 4.7A: Instantiate static API-19-compatible TTFs from Google Sans Flex v6.000 (OFL-1.1).
KitKat (FreeType / Skia API 19) only supports static TTFs with no 'fvar' table.
Tuned with opsz=18 for crisp 120 dpi LDPI legibility and clean line-height metrics.
"""
import os
import sys
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

SRC_TTF = sys.argv[1]
OUT_DIR = sys.argv[2]

# (output_filename, axes, weight_class, is_bold, is_italic, mac_style, subfamily_name)
TARGETS = [
    ("Roboto-Regular.ttf",             {"opsz": 18, "wdth": 100, "wght": 400, "ROND": 0, "slnt": 0,   "SPAC": 0}, 400, False, False, 0, "Regular"),
    ("Roboto-Medium.ttf",              {"opsz": 18, "wdth": 100, "wght": 500, "ROND": 0, "slnt": 0,   "SPAC": 0}, 500, False, False, 0, "Medium"),
    ("Roboto-Bold.ttf",                {"opsz": 18, "wdth": 100, "wght": 700, "ROND": 0, "slnt": 0,   "SPAC": 0}, 700, True,  False, 1, "Bold"),
    ("Roboto-Light.ttf",               {"opsz": 18, "wdth": 100, "wght": 300, "ROND": 0, "slnt": 0,   "SPAC": 0}, 300, False, False, 0, "Light"),
    ("Roboto-Thin.ttf",                {"opsz": 18, "wdth": 100, "wght": 200, "ROND": 0, "slnt": 0,   "SPAC": 0}, 200, False, False, 0, "Thin"),
    ("Roboto-Italic.ttf",              {"opsz": 18, "wdth": 100, "wght": 400, "ROND": 0, "slnt": -10, "SPAC": 0}, 400, False, True,  2, "Italic"),
    ("Roboto-MediumItalic.ttf",        {"opsz": 18, "wdth": 100, "wght": 500, "ROND": 0, "slnt": -10, "SPAC": 0}, 500, False, True,  2, "Medium Italic"),
    ("Roboto-BoldItalic.ttf",          {"opsz": 18, "wdth": 100, "wght": 700, "ROND": 0, "slnt": -10, "SPAC": 0}, 700, True,  True,  3, "Bold Italic"),
    ("Roboto-LightItalic.ttf",         {"opsz": 18, "wdth": 100, "wght": 300, "ROND": 0, "slnt": -10, "SPAC": 0}, 300, False, True,  2, "Light Italic"),
    ("Roboto-ThinItalic.ttf",          {"opsz": 18, "wdth": 100, "wght": 200, "ROND": 0, "slnt": -10, "SPAC": 0}, 200, False, True,  2, "Thin Italic"),
    ("RobotoCondensed-Regular.ttf",    {"opsz": 18, "wdth": 85,  "wght": 400, "ROND": 0, "slnt": 0,   "SPAC": 0}, 400, False, False, 0, "Condensed"),
    ("RobotoCondensed-Bold.ttf",       {"opsz": 18, "wdth": 85,  "wght": 700, "ROND": 0, "slnt": 0,   "SPAC": 0}, 700, True,  False, 1, "Condensed Bold"),
    ("RobotoCondensed-Italic.ttf",     {"opsz": 18, "wdth": 85,  "wght": 400, "ROND": 0, "slnt": -10, "SPAC": 0}, 400, False, True,  2, "Condensed Italic"),
    ("RobotoCondensed-BoldItalic.ttf", {"opsz": 18, "wdth": 85,  "wght": 700, "ROND": 0, "slnt": -10, "SPAC": 0}, 700, True,  True,  3, "Condensed Bold Italic"),
]


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    for out_name, axes, wclass, is_bold, is_italic, mac_style, subfam in TARGETS:
        ft = TTFont(SRC_TTF)
        static_ft = instancer.instantiateVariableFont(
            ft,
            axes,
            inplace=False,
            overlap=instancer.OverlapMode.KEEP_AND_SET_FLAGS,
            updateFontNames=False,
        )
        ft.close()

        # Drop any leftover variation/STAT tables so KitKat treats it as a pure static TTF
        for tbl in ("fvar", "gvar", "MVAR", "AVAR", "avar", "HVAR", "VVAR", "STAT"):
            if tbl in static_ft:
                del static_ft[tbl]

        os2 = static_ft["OS/2"]
        os2.usWeightClass = wclass
        if "Condensed" in subfam:
            os2.usWidthClass = 4  # Semi-condensed (matches wdth=85)
        else:
            os2.usWidthClass = 5  # Medium / normal

        # Set exact fsSelection bits cleanly (bit 0=ITALIC, bit 5=BOLD, bit 6=REGULAR, bit 7=USE_TYPO_METRICS)
        sel = os2.fsSelection & ~(0x01 | 0x20 | 0x40)
        if is_italic:
            sel |= 0x01
        if is_bold:
            sel |= 0x20
        if not is_bold and not is_italic:
            sel |= 0x40
        os2.fsSelection = sel
        static_ft["head"].macStyle = mac_style
        static_ft["post"].italicAngle = -10.0 if is_italic else 0.0

        # Ensure clean vertical metrics with zero clipping at 120 dpi
        hhea = static_ft["hhea"]
        hhea.ascent = 1932
        hhea.descent = -572
        hhea.lineGap = 0
        os2.sTypoAscender = 1932
        os2.sTypoDescender = -572
        os2.sTypoLineGap = 0
        os2.usWinAscent = max(os2.usWinAscent, 2000)
        os2.usWinDescent = max(os2.usWinDescent, 600)

        # Update subfamily name cleanly
        fam = "Google Sans Flex"
        name_tbl = static_ft["name"]
        for rec_id, val in [(1, fam), (2, subfam), (4, f"{fam} {subfam}")]:
            name_tbl.setName(val, rec_id, 3, 1, 0x409)

        dst = os.path.join(OUT_DIR, out_name)
        static_ft.save(dst)
        static_ft.close()

        # Verify pure static TrueType (magic 00 01 00 00, fvar=False)
        with open(dst, "rb") as fp:
            magic = fp.read(4)
        assert magic == b"\x00\x01\x00\x00", f"Bad sfnt magic in {out_name}: {magic!r}"
        chk = TTFont(dst)
        assert "fvar" not in chk, f"fvar leaked in {out_name}"
        assert "gvar" not in chk, f"gvar leaked in {out_name}"
        sz = os.path.getsize(dst)
        upm = chk["head"].unitsPerEm
        h_sum = (chk["hhea"].ascent - chk["hhea"].descent + chk["hhea"].lineGap) / upm
        chk.close()
        print(f"  OK {out_name:32s} {sz:7d} B  wght={wclass} ital={int(is_italic)} hhea_ratio={h_sum:.3f} fvar=False")

    print(f"GOOGLE_SANS_FLEX_STATIC_OK count={len(TARGETS)}")


if __name__ == "__main__":
    main()
