# Milestone 4.4 — Pixel "Wallpaper & Style" Hub, Mini Pixel Settings, Dialer/Contacts & Flat Dark LatinIME Skin

Executed on 2026-12-27/28 strictly against the isolated writable slot `tassve_kk_mod`. Pulled live `/system/priv-app/Settings.apk` (`6,405,172 B`, `336289C4B817`), `/system/priv-app/Dialer.apk` (`1,721,127 B`, `210765EF41E4`), `/system/priv-app/Contacts.apk` (`1,492,001 B`, `55FE1EE1FA74`), and `/system/app/LatinIME.apk` (`12,621,985 B`, `1E23F6EBF2A1`). `ContactsProvider.apk`, `SettingsProvider.apk`, baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Deliverables & Patch Suite

- Pure-Java hub source (`minSdk=19` / `targetSdk=19`, zero dependencies): `patches/m4_4/style_src/` (`StyleActivity.java`, `StyleStore.java`, `StylePreviewView.java`)
- Hub builder & icon generator: [patches/m4_4/gen_style_assets.py](../patches/m4_4/gen_style_assets.py), [patches/m4_4/build_style.ps1](../patches/m4_4/build_style.ps1)
- Deterministic Pillow + big-endian `npTc` 9-patch asset generator: [patches/m4_4/gen_m4_4_assets.py](../patches/m4_4/gen_m4_4_assets.py)
- `-v4`-safe clean-repack helper: [patches/m4_4/repack_preserve.py](../patches/m4_4/repack_preserve.py)
- Patchers & orchestrators: [patches/m4_4/01_pixel_settings.ps1](../patches/m4_4/01_pixel_settings.ps1), [patches/m4_4/02_pixel_keyboard.ps1](../patches/m4_4/02_pixel_keyboard.ps1), [patches/m4_4/03_pixel_dialer_contacts.ps1](../patches/m4_4/03_pixel_dialer_contacts.ps1), [patches/m4_4/apply_m4_4.ps1](../patches/m4_4/apply_m4_4.ps1), [patches/m4_4/rollback_m4_4.ps1](../patches/m4_4/rollback_m4_4.ps1)
- Updated launcher probe: [scripts/bench_rom.ps1](../scripts/bench_rom.ps1) (`com.tassve.launcher/.TassveLauncherActivity`)
- Pre-M4.4 backups: `..\artifacts\backups_m4_4\` (`21.21 MB`, 4 APKs + SHA-256 `manifest.json`)

| APK | Pre-M4.4 Size | Post-M4.4 Size | Delta | Notes |
| --- | --- | --- | --- | --- |
| `TassVEStyle.apk` (new `/system/priv-app/`) | — | **`29,157 B` (`28.5 KB`)** | `+28.5 KB` | DEX `28,348 B`, PSS **`4.18 MB`** (`4,277 kB`) |
| `Settings.apk` | `6,405,172 B` | **`3,780,359 B`** | **`-2.50 MB (-41%)`** | Deduplicated stale non-`-v4` entries; `arsc_mod4=0` |
| `LatinIME.apk` | `12,621,985 B` | **`12,606,673 B`** | `-15,312 B` | Direct ARSC patch; `252/252` raw/XML SHA-256 verified |
| `Dialer.apk` | `1,721,127 B` | **`1,652,017 B`** | `-69,110 B` | `-v4`-safe repack; `arsc_mod4=0` |
| `Contacts.apk` | `1,492,001 B` | **`1,459,206 B`** | `-32,795 B` | `-v4`-safe repack; `arsc_mod4=0` |

## 2. Module 1 — `TassVEStyle.apk` ("Wallpaper & style" Hub)

- Installed in `/system/priv-app/TassVEStyle.apk` with `WRITE_SETTINGS` & `WRITE_SECURE_SETTINGS` (verified live writing `Settings.Global` `window_animation_scale`, `transition_animation_scale`, and `animator_duration_scale` with zero `SecurityException`).
- **Live Mini Preview card (`StylePreviewView`):** updates instantaneously with active accent color, clock style (`Stacked` / `Analog` / `Minimal`), icon shape, themed mode, and search bar pill.
- **Controls:** all 7 Material You preset swatches with active checkmark ring, custom 6-digit hex input + `Apply` (auto WCAG relative luminance `on_accent` ink), Icon Shape pills (`Circle` / `Squircle` / `Round` / `Square`), Themed Monochrome Icons toggle, Home Clock Widget selector, Frosted Drawer Blur toggle, Home Search Bar toggle, Wallpaper Picker button (`ACTION_SET_WALLPAPER` chooser), Animation Speed selector (`Off` / `0.25x` / `0.5x` / `1.0x`), and `Reset to Mini Pixel defaults`.
- Focus fix: `mRootBg.requestFocus()` prevents the hex `EditText` cursor from blinking on open.
- **Live broadcast verification:** tapping Pixel Blue (`#8AB4F8`) inside `TassVEStyle` instantaneously recolored `TassVEStyle`, `TassVELauncher` (`03` stacked clock & page dot), and `SystemUI` Quick Settings (`Sound Ring` pill, expand handle, `Clear all`) with **zero reboot** (`m4_4_style_live_switch.png`, `m4_4_style_blue_launcher.png`, `m4_4_style_blue_shade.png`). Restored cleanly to defaults (`#D0BCFF` / `#381E72`, `squircle`, `themed=0`, `search=0`, `blur=1`, `stacked`, `qs=4`, `anim=0.5`, `global.*=0.5`).

## 3. Modules 2–4 — Settings, LatinIME, Dialer & Contacts

- **Settings (`01_pixel_settings.ps1`):** added top-level `"Wallpaper & style"` header launching `com.tassve.style/.StyleActivity` (verified via live tap), replaced dated 2013 Holo category icons with uniform Material Symbols Rounded squircle badges (`65` generated), darkened surfaces/dividers (`#121116` / `#2A2736` / `#D0BCFF`). Fixed PowerShell 5.1 UTF-8 mojibake (`"Moreâ€¦"` -> `"More..."`) by using strict `[System.IO.File]::ReadAllText(..., UTF8)`.
- **LatinIME (`02_pixel_keyboard.ps1`):** direct binary `resources.arsc` color patching (`11` IDs via `patch_arsc_values.py`, preserving `@string/authority` provider attribute and avoiding the `aapt2` manifest mismatch encountered on first pass) + `59/59` compiled binary `npTc` `.9.png`/`.png` flat dark Gboard skin assets (flat `#121116` tray, `#181620` suggestion strip with `#D0BCFF` highlight, `#262430`/`#3A364A` rounded letter keys, `#1D1B24`/`#322E40` functional keys, `#4F378B` + `#D0BCFF` action pill, `#2E2B3A` rounded popups). SHA-256 verified **all `252` `res/raw/*` dictionaries and `res/xml/*` language/layout files byte-identical**; `main:en` v42 dictionary loads cleanly (`ime list -s` reports `com.android.inputmethod.latin/.LatinIME`). *(Note: `tassve_kk_mod.avd/config.ini` has `hw.keyboard=yes`, which suppresses soft IME auto-popup on API 19 (`mInputStarted=true, mIsInputViewShown=false`); on real GT-S5570I touchscreen hardware without a physical keyboard, the on-screen keyboard displays directly.)*
- **Dialer & Contacts (`03_pixel_dialer_contacts.ps1`):** switched from `Theme.Holo.Light` to Mini Pixel Dark (`#121116` / `#1D1B24` / `#D0BCFF`), replaced dated blue gradient dial background with flat `#121116`, Plus Jakarta Sans lavender digits, sleek `#34A853` circular Call button, crisp backspace icon, dark rounded Contacts empty-state (`panel_message` + `background_holo_light`), and modern tonal lavender/slate avatars. Fixed `-v4` resource path mismatch via `repack_preserve.py`.

## 4. Visual Verification (`..\artifacts\screenshots\m4_4_*.png`)

- `m4_4_settings_main.png`: `"Wallpaper & style"` top entry, uniform Material Symbols squircle badges, clean `"More..."`, capsule `OFF` switch.
- `m4_4_style_hub.png`, `m4_4_style_bottom.png`: live preview, 7 swatches, hex input, shape/clock/anim pills, toggles, Reset button, zero overflow.
- `m4_4_style_live_switch.png`, `m4_4_style_blue_launcher.png`, `m4_4_style_blue_shade.png`: live Pixel Blue `#8AB4F8` recolor across `TassVEStyle`, `TassVELauncher`, and `SystemUI` shade with zero reboot.
- `m4_4_dialer_home.png`, `m4_4_dialer.png`: dark search bar, lavender dialpad digits, green circular Call button, zero Holo blue.
- `m4_4_contacts.png`: dark `#121116` empty-state, `#1D1B24` tab bar, dark rounded action pills, zero Holo blue or white flash.
- `m4_4_keyboard_suggest.png`: Dialer text entry (`pix` -> `Call 749` / `Add to contacts`) verified working cleanly.

## 5. Benchmark Comparison vs. M4.3 (`bench_rom.ps1`)

| Metric | M4.3 Pixel Launcher | **M4.4 Pixel Core Apps** | Delta |
| --- | --- | --- | --- |
| Cold boot (`sys.boot_completed=1`) | `47.4 s` | `64.2 s` *(1st boot post-dexopt)* | `+16.8 s` |
| Idle ActiveUsed RAM | `67.09 MB` | `69.64 MB` | `+2.55 MB` |
| Idle Total PSS | `91.21 MB` | `94.45 MB` | `+3.24 MB` |
| Idle Headroom (`270 - ActiveUsed` / `TotalPSS`) | `202.91` / `178.79 MB` | **`200.36` / `175.55 MB`** | `-2.55` / `-3.24 MB` |
| Post-stress ActiveUsed RAM | `80.26 MB` | **`72.98 MB`** | **`-7.28 MB (-9.1%)`** |
| Post-stress Total PSS | `105.52 MB` | **`96.69 MB`** | **`-8.83 MB (-8.4%)`** |
| Launch: `Settings` / `Dialer` / `Calculator` | `1,481` / `2,321` / `1,395 ms` | `1,852` / **`1,797`** / **`1,267 ms`** | `+371` / **`-524`** / **`-128 ms`** |
| Launch: `Launcher` probe | *(broken: `launcher2`)* | **`ok` (`0 ms`, `TassveLauncherActivity`)** | **Fixed!** |
| `/system` Used / Free | `175.0M` / `366.9M` | **`172.5M` / `369.4M`** | **`-2.5M` (freed!)** |
| Crashes (`fatal/anr/native/strict/sysui`) | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `LMK_KILLS` / `processDied` | `0` / `0` | **`0` / `0`** | Clean |
| `cacerts` / TLS 1.2 default | `174` / `True` | **`174` / `True`** | Intact |

Report JSON/MD: `..\artifacts\benchmarks\m4_4_pixel_core_apps_20261228_003612.{json,md}`.

## 6. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: **`CLEANED_WORK_DIR=True`**
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Disk: `backups_m4_4` `21.21 MB` | `C:` free **`22.87 GB`**
