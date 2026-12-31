# fix(calc) — Pixel Calculator 9.1 (Material 3 Expressive) Ground-Up Rebuild & Display Clipping Fix

Executed strictly against `tassve_kk_mod`. Protected baselines, stock `system.img`, `..\backups\`, `..\artifacts\downloads\`, and host `Android\Sdk` were untouched.

## Root Cause (Bottom Clipping Bug)
In the previous `CalculatorActivity.java`:
1. `mExprScroll` was hardcoded to `34px` with `4px` top/bottom padding (`26px` inner height) while drawing `27.5px` Google Sans Flex Bold text (`~33px` ascent-to-descent span), directly clipping the bottom of digits.
2. `mPreviewScroll` was hardcoded to `20px` for `15.5px` text + padding.
3. `mDisplayCard` used `weight=1f` above fixed-height keypad/strip views, shrinking to `75px` when the scientific strip opened on `240x320`.
4. `View.animate().scale()` + `StateListDrawable` risked `-gpu off` black corner artifacts, and `animMs()` double-scaled durations on top of Android's native `animator_duration_scale`.

## Changes
- **Reference APK inspected**: `com.google.android.calculator` v9.1 (`versionCode 85011599`, `8,299,061 B`) persisted in `..\artifacts\m4_ref\google_calculator.apk` and disassembled via `apktool_2.12.1.jar -s`.
- **Asset generator** ([gen_calc_assets.py](../patches/fix_calc/gen_calc_assets.py)): extracts all 39 `glyph_*.xml` button glyphs (preserving Google's shared `352.52` vertical viewport for natural optical sizing of `−`, `.`, `cos`, `π`, `e`), `gs_history`, `gs_cleaning_services`, `path_expand`/`path_collapse`, `more_vert`, `copy`, and launcher badge via `resvg-py`. Delegated from [gen_m4_6b_assets.py](../patches/m4_6b/gen_m4_6b_assets.py).
- **Pure zero-dependency API 19 rebuild** (`patches/m4_6b/calc_src/src/com/tassve/calculator/`):
  - `CalcTextView.java`: pure-`Canvas` auto-fit text view clamping text size against real `Paint.FontMetrics` (`ascent/descent/top/bottom`) before horizontal shrink/scroll — eliminates top/bottom clipping mathematically.
  - `CalcKeyButton.java`: pure-`Canvas` morphing pill (`roundPercent 1.0`) to squircle (`0.5`) on press/checked state with cached `SRC_IN` glyph tinting and zero double-scaled durations.
  - `ExprParser.java`: adds `DEG`/`RAD` trig + inverse trig, `eˣ`, `10ˣ`, `x²`, Google-style `a±b%`, scientific notation, and `formatGrouped()` thousands commas.
  - `HistoryStore.java`: persists up to 40 entries in `SharedPreferences`, grouped by date (`Today`/`Yesterday`/`MMM d`).
  - `CalculatorActivity.java`: flat `#121116` surface, locked `72px` display (shrinking formula/preview cleanly when History header appears), top toolbar (`History`, `DEG`/`RAD`, overflow menu), inline pull-down History panel (tap or drag display), collapsible 3x4 scientific pad + `INV` toggle, `AC` tonal wash (`ArgbEvaluator`), `=` promotion animation, zero-Holo M3 Clear dialog, live `ACTION_THEME_CHANGED` reactivity.
- **Deploy / rollback**: [apply_fix_calc.ps1](../patches/fix_calc/apply_fix_calc.ps1), [rollback_fix_calc.ps1](../patches/fix_calc/rollback_fix_calc.ps1), pre-fix backup + SHA-256 `manifest.json` in `..\artifacts\backups_fix_calc\`.

## Verification
- **Host parser test**: 24/24 checks passed (`ExprParser`).
- **Built APK**: `TassVECalculator.apk` (`90,308 B / 88.2 KB`, DEX `59,952 B`, SHA-256 `07455F1CC076`, under `102,400 B` cap).
- **Live memory**: `TOTAL PSS = 6,237 KB` (`~6.1 MB`).
- **Integrity**: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0`, `LMK_KILLS=0`, `ORPHAN_EMU=NONE`.
- **Stock `system.img` SHA-256**: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (unchanged).
- **Screenshots** (`..\artifacts\screenshots\`): `fix_calc_main.png`, `fix_calc_result.png`, `fix_calc_sci.png`, `fix_calc_sci_inv.png`, `fix_calc_history.png`, `fix_calc_clear_dialog.png`, `fix_calc_theme.png`.
