# Milestone 4.1 — Mini Pixel Design System, Hinted LDPI Font & Global `framework-res.apk` Overhaul

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were untouched.

## 1. Deliverables & Patch Suite

- Design system & customization contract: [docs/m4_design_system.md](m4_design_system.md)
- Seed defaults: [patches/m4_1/01_seed_customization_defaults.ps1](../patches/m4_1/01_seed_customization_defaults.ps1)
- Font installer (`-FontFamily pjs|inter`): [patches/m4_1/02_install_pixel_font.ps1](../patches/m4_1/02_install_pixel_font.ps1)
- Deterministic asset & binary `npTc` 9-patch generator: [patches/m4_1/gen_pixel_framework_assets.py](../patches/m4_1/gen_pixel_framework_assets.py)
- `framework-res.apk` theme patcher: [patches/m4_1/03_theme_framework_res.ps1](../patches/m4_1/03_theme_framework_res.ps1)
- Orchestrators: [patches/m4_1/apply_m4_1.ps1](../patches/m4_1/apply_m4_1.ps1), [patches/m4_1/rollback_m4_1.ps1](../patches/m4_1/rollback_m4_1.ps1)
- Pre-M4.1 backups: `..\artifacts\backups_m4_1\` (`11.94 MB`, 15 files + SHA-256 `manifest.json` + `settings.db`)
- Cached font assets: `..\artifacts\m4_assets\fonts\` (`40.83 MB`, Inter v4.1 + Plus Jakarta Sans static TTFs)

## 2. Module 1 — Design System & Seeded `Settings.System` Keys

Locked in the Mini Pixel (Material You Dark) palette (`#000000` shade, `#121116` window/ActionBar, `#1D1B24` cards/dialogs/toasts, `#2B2933` pills/tracks, `#3A3746` dividers/outlines, Pixel Lavender `#D0BCFF` / `#381E72` / `#4F378B` + 6 presets) and initialized all 9 contract keys via `01_seed_customization_defaults.ps1` (`com.tassve.ACTION_THEME_CHANGED` broadcast verified):

- `tassve_accent_color` = `#D0BCFF`
- `tassve_accent_on_color` = `#381E72`
- `tassve_icon_shape` = `squircle`
- `tassve_themed_icons` = `0`
- `tassve_show_search_bar` = `0`
- `tassve_drawer_blur` = `1`
- `tassve_clock_widget_style` = `stacked`
- `tassve_qs_compact_tiles` = `4`
- `tassve_anim_scale` = `0.5`

## 3. Module 2 — Crisp Hinted LDPI System Font A/B Findings

Verified via `fontTools` that both candidates are pure static TrueType (`.ttf`, no `fvar` variable table, full `fpgm`/`prep`/`cvt `/`gasp` TrueType hinting, `0` missing ASCII/symbol glyphs) — critical because API 19 FreeType does not support variable fonts. Stock Roboto shipped with **no hinting tables (`hint=[]`)**.

| Metric | Stock Roboto | Inter v4.1 | **Plus Jakarta Sans (Winner)** |
| --- | --- | --- | --- |
| Hinting tables | `[]` (none) | `fpgm, prep, cvt , gasp` | **`fpgm, prep, cvt , gasp`** |
| Static TTF (`fvar=False`) | Yes | Yes | **Yes** |
| Total size (12 mapped TTFs) | `1.38 MB` | `5.02 MB` | **`1.55 MB`** (`-69%` vs Inter) |
| `hhea` normalized to 2048 UPM | `(1900, -500, 0)` | `(1984, -494, 0)` | `(2126, -455, 0)` |
| Live 240x320 legibility | Thin, slightly fuzzy | Crisp, neutral corporate | **Razor-sharp, geometric Google Sans/Pixel feel** |
| Vertical clipping / missing glyphs | None | None | **None** |

Winner installed across all 12 `Roboto*.ttf` slots (`DroidSans.ttf` and `DroidSans-Bold.ttf` symlinks preserved; non-Latin fallback, serif, monospace, symbol, and emoji fonts untouched). Screenshots: `m4_1_before_*.png`, `m4_1_font_inter_*.png`, `m4_1_font_pjs_*.png`.

## 4. Module 3 — `framework-res.apk` Repackaging Pipeline & Overhaul

### Verified Toolchain Pipeline (No `aapt2` / `aapt` Required)
- `apktool 2.12.1` (`aapt2`) cannot compile API 19 `framework-res.apk` `styles.xml:2901`, and `legacy-sdk` has no `build-tools/aapt`.
- Built a deterministic Python compiler (`gen_pixel_framework_assets.py`) inspected directly against stock compiled `.9.png` files inside `framework-res.apk`:
  - Valid PNG `npTc` chunk inserted before `IDAT`, **big-endian** `Res_png_9patch` fields (`pad`, `xDivs`, `yDivs`, `colors`), CRC32 verified round-trip, zero raw 1 px black-border source PNGs.
  - 4x supersampled Pillow rendering (LANCZOS) for rounded primitives; exact pixel-aligned horizontal bands for `progress_*` / `scrubber_*` tracks so active/inactive track heights match perfectly.
  - `FASTOCTREE` 64-color palette quantization (`dither=NONE`) on flat UI assets (`overscroll_*` kept smooth RGBA), reducing `framework-res.apk` size below baseline.
- `resources.arsc` patched directly via `patches/m3_5/patch_arsc_values.py` preserving original `META-INF`, `AndroidManifest.xml`, zero duplicate entries, and `ZIP_STORED` 4-byte alignment (`arsc_compress=0 arsc_mod4=0`).
- **Size result:** `11,041,175 B -> 11,021,724 B` (**`-19,451 B`**, `110` drawables replaced, `5,370` entries).

### `resources.arsc` Colors Patched (19 entries)
- `holo_blue_light` (`0x01060012`): `0xff33b5e5 -> 0xffd0bcff`
- `holo_blue_bright` (`0x0106001b`): `0xff00ddff -> 0xffd0bcff`
- `holo_blue_dark` (`0x01060013`): `0xff0099cc -> 0xff4f378b`
- `background_dark` (`0x0106000e`), `background_holo_dark` (`0x0106004b`): `0xff000000 -> 0xff121116`
- `highlighted_text_holo_dark` (`0x0106005d`): `0x6633b5e5 -> 0x66d0bcff`; `highlighted_text_dark` (`0x0106002d`): `0x9983cc39 -> 0x66d0bcff`
- `link_text_holo_dark` (`0x0106005f`), `link_text_dark` (`0x0106002f`): `0xff5c5cff -> 0xffd0bcff`
- `group_button_dialog_pressed_holo_dark` (`0x01060061`): `0x46c5c1ff -> 0x46d0bcff`; `focused` (`0x01060062`): `0x2699cc00 -> 0x26d0bcff`
- `dim_foreground_dark`/`holo_dark` (+ disabled), `hint_foreground_dark`/`holo_dark`, `bright_foreground_disabled_holo_dark`, `bright_foreground_dark_disabled` -> `#B5B0C0` / `#847F90` / `#6E697A` / `0x80F4EFF4`.

### Drawables Overhauled (110 files, `drawable-mdpi` + `drawable-ldpi`)
- **Switches (7):** capsule `#1D1B24` + `#3A3746` track (`#D0BCFF` focus ring); pill thumb `#3A3746`/`#6E697A` (OFF) and tonal `#4F378B`/`#D0BCFF` (ON, keeps KitKat's white `"ON"`/`"OFF"` text crisp!).
- **Checkboxes (10) & Radio buttons (10):** Material 3 rounded squares (`#D0BCFF` fill + `#381E72` checkmark) and circular rings/dots.
- **Progress bars & SeekBars/Sliders (10):** exact pixel-aligned `4 px` `#2B2933` / `#4F378B` / `#D0BCFF` tracks + circular `#D0BCFF` thumb with soft halos.
- **Dialogs, Popups & Toasts (8):** rounded `#1D1B24` cards + `1 px` `#3A3746` border (`dialog_full/top/middle/bottom`, `menu_hardkey_panel`, `menu_dropdown_panel`), opaque `#F71D1B24` pill `toast_frame` (`ldpi` + `mdpi`).
- **Buttons, Toggles & TextFields (25):** flat pill buttons (`btn_default_*`, `btn_toggle_*`), clean `#D0BCFF` / `#6E697A` underline TextFields (single & multiline).
- **Lists, Dividers, Tabs, ActionBar & CAB (16):** soft translucent `#D0BCFF` list highlights, `#2B2933` hairline dividers, `#D0BCFF` tab indicator, flat `#121116` ActionBar bars, `#241D35` + `#D0BCFF` CAB bar.
- **Overscroll, Fastscroll & Spinners (24):** lavender `overscroll_edge`/`glow` (`ldpi` + `mdpi`), pill `fastscroll_thumb_*`, clean underline `spinner_*_am.9.png`, and alpha-preserved lavender/tonal circular `spinner_16/20/48/76_*_holo.png`.

## 5. Visual Verification (`..\artifacts\screenshots\m4_1_*.png`)

- `m4_1_settings.png`, `m4_1_display.png`, `m4_1_dev_options.png`: flat `#121116` ActionBar, crisp capsule pill `OFF`/`ON` switches, Material 3 checkboxes, hairline dividers, razor-sharp Plus Jakarta Sans.
- `m4_1_dialog.png`: rounded `#1D1B24` `Sleep` AlertDialog, `#D0BCFF` title/divider, crisp radio buttons.
- `m4_1_volume.png`: rounded card + laser-straight uniform `#D0BCFF` slider bar & circular thumb (zero track step after pixel-aligned polish pass).
- `m4_1_toast.png`: opaque `#F71D1B24` rounded pill Toast with `#3A3746` border (zero background bleed-through).
- `m4_1_drawer.png`, `m4_1_home.png`: crisp 9–12 sp Plus Jakarta Sans labels, zero clipping.
- `m4_1_qs.png`: M4.0's 8 Quick Settings tiles intact and cleanly legible.
- Zero black 9-patch border artifacts, zero clipped text, zero unreadable dark-on-dark labels, zero missing drawables.

## 6. Benchmark Comparison vs. M3.5 (`bench_rom.ps1`)

| Metric | M3.5 Final Soak | **M4.1 Pixel Foundation** | Delta |
| --- | --- | --- | --- |
| Cold boot (`sys.boot_completed=1`) | `49.7 s` | **`47.7 s`** | **`-2.0 s (-4.0%)`** |
| Idle ActiveUsed RAM | `74.67 MB` | `75.91 MB` | `+1.24 MB` |
| Idle Total PSS | `101.29 MB` | **`96.13 MB`** | **`-5.16 MB (-5.1%)`** |
| Idle Headroom (`270 - TotalPSS`) | `168.71 MB` | **`173.87 MB`** | **`+5.16 MB`** |
| Post-stress ActiveUsed / Total PSS | `81.36` / `106.29 MB` | `84.57` / `109.73 MB` | `+3.21` / `+3.44 MB` |
| Launch: `Settings` / `Dialer` / `Calculator` | `1,831` / `1,833` / `1,414 ms` | `3,807` / `2,123` / `1,425 ms` | Cold 1st launch OK |
| `/system` Used / Free | `190.4M` / `351.5M` | **`190.5M` / `351.4M`** | **`+0.1M`** |
| Crashes (`fatal/anr/native/strict/sysui`) | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `Resources$NotFoundException` / `LMK_KILLS` | `0` / `0` | **`0` / `0`** | Clean |
| Repeated error loops (`>=5`) | `9` (stock goldfish) | **`9` (identical)** | Zero new loops |
| `cacerts` / TLS 1.2 default | `174` / `True` | **`174` / `True`** | Intact |

Report JSON/MD: `..\artifacts\benchmarks\m4_1_pixel_foundation_20261227_210743.{json,md}`.

## 7. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: **`CLEANED_WORK_DIR=OK`**
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Disk: `backups_m4_1` `11.94 MB` | `m4_assets` `40.83 MB` | `C:` free **`21.94 GB`**
