# Milestone 4.2 — Mini Pixel Notification Bar, 2-Stage Wide-Pill Quick Settings, Material Symbols Icons, Recents & Lockscreen

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod`. Pulled live `/system/priv-app/SystemUI.apk` (`2,186,407 B`, `1AD959DF6E9F`) and `/system/priv-app/Keyguard.apk` (`1,414,727 B`, `E64A76CB49C9`), preserving all M3.4b optimizations (`240x320` `RGB_565` `ImageWallpaper`, 3G-only routing, `8`-task Recents cap, `120x100dp` thumbnails) and M4.0 working Quick Settings access. Baselines, stock `system.img`, `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Deliverables & Patch Suite

- Material Symbols Rounded & binary 9-patch generator: [patches/m4_2/gen_pixel_systemui_assets.py](../patches/m4_2/gen_pixel_systemui_assets.py)
- Mini Pixel shade & live theme Smali classes: `patches/m4_2/smali_src/com/android/systemui/tassve/` (`MiniPixelController`, `MiniPixelReceiver`, `MiniPixelClick`, `MiniPixelSeek`)
- `SystemUI.apk` patcher (Modules 1 + 2 + Recents): [patches/m4_2/01_pixel_notification_shade.ps1](../patches/m4_2/01_pixel_notification_shade.ps1)
- `Keyguard.apk` patcher (Lockscreen): [patches/m4_2/02_pixel_recents_lockscreen.ps1](../patches/m4_2/02_pixel_recents_lockscreen.ps1)
- Orchestrators: [patches/m4_2/apply_m4_2.ps1](../patches/m4_2/apply_m4_2.ps1), [patches/m4_2/rollback_m4_2.ps1](../patches/m4_2/rollback_m4_2.ps1)
- Pre-M4.2 backups: `..\artifacts\backups_m4_2\` (`3.44 MB`, SHA-256 `manifest.json`)
- Output APK sizes (clean-repacked, `ZIP_STORED` 4-byte-aligned `resources.arsc`, zero duplicate entries):
  - `SystemUI.apk`: `2,186,407 B -> 1,258,906 B` (**`-927,501 B`**)
  - `Keyguard.apk`: `1,414,727 B -> 1,402,022 B` (**`-12,705 B`**)

## 2. Module 1 — Material Symbols Rounded Status Bar & SystemUI Assets

Generated `56` SystemUI assets (`54` injected directly + `2` notification card `.9.png` replaced by resolution-independent XML shapes) and `6` Keyguard assets using `4x` supersampled Pillow + M4.1's verified big-endian `npTc` encoder + `FASTOCTREE` quantization:

- **Status bar icons:** solid Pixel triangle mobile bars (`0–4` + null + airplane), solid rounded Wi-Fi wedges (`0–4` + null), crisp Plus Jakarta Sans `3G` badge (routing `4g`/`lte` badges to `3G` per M3.4b), minimal alarm/silent/vibrate/sync/bluetooth glyphs, refreshed header icons.
- **Tintable QS & footer icons (`mp_ic_*`):** pure white alpha masks (`wifi`/`off`, `data`/`off`, `sound_on`/`vibrate`/`silent`, `rotate`, `bt`/`off`, `airplane`, `battery`, `settings`, `power`, `sun`, `clear`) recolored dynamically via `ImageView.setColorFilter()` for live accent switching.
- **Notification & shade drawables:** pure OLED `#000000` `notification_panel_bg.9.png`, pill `status_bar_close_off/on.9.png`, rounded XML `mp_notif_card.xml` / `mp_notif_card_pressed.xml` (`#1D1B24` + `1 px` `#3A3746` border, `14 dp` corners, `6 dp` horizontal inset), rounded `recents_thumbnail_bg*.9.png`.

## 3. Module 2 — 2-Stage Mini Pixel Shade, Animations & Live Dynamic Accent

### Architecture (`com.android.systemui.tassve.MiniPixelController`)
Hooked into `PhoneStatusBar` via 4 minimal Smali hooks (`makeStatusBarView` -> `attach`, `animateExpandSettingsPanel` / `flipToSettings` / `switchToSettings` -> `setExpanded(true)`, `animateCollapsePanels` -> `setExpanded(false)`). Two package-private fields (`mNotificationPanel`, `mClearButton`) widened to `public` to eliminate cross-package `IllegalAccessError`.

- **Compact header (`40 dp`, `#000000`):** bold `22 dp` Plus Jakarta Sans clock + `11 dp` `#B5B0C0` date. Legacy `clear_all_button` / `settings_button_holder` retained `visibility="gone"` to prevent KitKat `NullPointerException`s.
- **Stage 1 (first pull-down):** top `2x2` wide Pixel pills (`Wi-Fi`, `Mobile data`, `Sound`, `Auto-rotate`; `44 dp` tall, `16 dp` radius, `6 dp` gap) + `20 dp` centered pill expand handle + rounded notification cards + compact footer (`32 dp` circular Settings & Power buttons + tonal `"Clear all"` pill).
- **Stage 2 (tap handle or `expandSettingsPanel`):** smoothly reveals the `28 dp` rounded Brightness pill slider (`Settings.System.SCREEN_BRIGHTNESS`, clamped `[10, 255]`, `LayerDrawable` `progress` layer tinted dynamically) + all `8` wide Pixel pills (`Bluetooth`, `Airplane`, `Battery Charging 50%`, `Settings System` added below Stage 1's row) — fits completely on `240x320` (`320x427 dp`) with zero clipping or wrapping.
- **Lightweight animations (832 MHz / 270 MB safe, zero blur):**
  - KitKat's native 1:1 finger-tracked shade drag & scrim fade.
  - Stage 1 -> Stage 2 reveal via `ViewPropertyAnimator` (`alpha 0->1`, `translationY -10dp->0`, `200 ms`). *(Caught and removed API-19-incompatible `ViewPropertyAnimator.setInterpolator(TimeInterpolator)` `NoSuchMethodError` during live handle-tap test.)*
  - Tactile tile press bounce via `ScaleAnimation` (`1.0 -> 0.94 -> 1.0`, `110 ms` reverse).
- **Real toggles:** Wi-Fi (`WifiManager`), Mobile data (reflected `ConnectivityManager` with `DATA_ROAMING_SETTINGS` fallback), Sound (`AudioManager` Ring/Vibrate/Silent cycle), Auto-rotate (`Settings.System.ACCELEROMETER_ROTATION`), Bluetooth (`BluetoothAdapter`, null-safe), Airplane (`Settings.Global.AIRPLANE_MODE_ON` + broadcast), Battery (`ACTION_BATTERY_CHANGED` sticky + `POWER_USAGE_SUMMARY`), Settings, Power (`PowerManager.goToSleep()`), Clear all (invokes `mClearButton.performClick()`).

### Live Dynamic Accent Verification (`com.tassve.ACTION_THEME_CHANGED`)
- `MiniPixelReceiver` listens for `com.tassve.ACTION_THEME_CHANGED` (plus Wi-Fi, Airplane, Ringer, Battery, Bluetooth state broadcasts).
- Empirical test: set `tassve_accent_color=#8AB4F8` / `tassve_accent_on_color=#0B2E5C`, broadcast `com.tassve.ACTION_THEME_CHANGED` -> brightness sun, slider fill/thumb, all active pills/icons/labels, expand handle, and `"Clear all"` text recolored live to Pixel Blue with **zero reboot** (`m4_2_theme_blue.png`). Restored default Pixel Lavender `#D0BCFF` / `#381E72`.

## 4. Module 3 — Recents Panel & Minimalist Pixel Lockscreen

- **Recents (`SystemUI.apk`):** translucent `#D808080C` scrim, rounded `#1D1B24` task cards (`#3A3746` border) with top-left icon, bold label, subtle divider, and right-aligned `120x100dp` thumbnail frame (M3.4b size & 8-task cap strictly preserved; zero Holo blue). Left key `139` / `KEYCODE_APP_SWITCH` opens Recents cleanly (`m4_2_recents.png`).
- **Lockscreen (`Keyguard.apk`):**
  - Disabled legacy camera widget (`kg_enable_camera_default_widget=false`), cleaned casing (`kg_use_all_caps=false`), lavender accents.
  - Added crisp centered native `TextClock` (`54 dp` bold `#F4EFF4`) + date (`13 dp` `#B5B0C0`) directly in `keyguard_selector_view.xml` above `Charging, 50%` (zero Smali needed, zero `240x320` clipping).
  - Replaced `GlowPad` handle/unlock/glowdot PNGs (`6/6` injected into `res/drawable-mdpi-v4/`) with a minimalist circular ring + Material Rounded padlock, and replaced `kg_bouncer_bg_white.9.png` with dark rounded `#E6121116` (`m4_2_lockscreen.png`).

## 5. Visual Verification (`..\artifacts\screenshots\m4_2_*.png`)

- `m4_2_home.png`: crisp Pixel triangle signal bar, battery, and `1:22` Plus Jakarta Sans clock.
- `m4_2_stage1.png`: pure OLED `#000000` shade, `2x2` wide pills, handle bar, circular Settings/Power buttons, `"Clear all"` pill.
- `m4_2_stage2.png`: full `2x4` wide pills + thick rounded brightness slider, zero text truncation/wrapping.
- `m4_2_stage2_toggled.png`: live tap on `Airplane` toggled `Off -> On` (`#1D1B24 -> #D0BCFF`).
- `m4_2_theme_blue.png`: live `ACTION_THEME_CHANGED` broadcast recolored Stage 2 to Pixel Blue `#8AB4F8` with zero reboot.
- `m4_2_recents.png`: rounded `#1D1B24` `Calculator` & `Settings` cards with preserved `120x100dp` thumbnail frames. *(Blank black thumbnails are expected under `-gpu off` software rendering.)*
- `m4_2_lockscreen.png`: centered bold `1:27`, `Sun, Dec 27`, `Charging, 50%`, minimalist circular lock handle, `Android`.

## 6. Benchmark Comparison vs. M4.1 (`bench_rom.ps1`)

| Metric | M4.1 Pixel Foundation | **M4.2 Pixel SystemUI & Keyguard** | Delta |
| --- | --- | --- | --- |
| Cold boot (`sys.boot_completed=1`) | `47.7 s` | `49.7 s` | `+2.0 s` |
| `com.android.systemui` PSS | `15.67 MB` | **`15.46 MB`** | **`-0.21 MB`** |
| Idle ActiveUsed RAM | `75.91 MB` | **`75.88 MB`** | **`-0.03 MB`** |
| Idle Total PSS | `96.13 MB` | `101.90 MB` | `+5.77 MB` (`acore`/`mms`/`calendar` active) |
| Post-stress ActiveUsed RAM | `84.57 MB` | **`80.16 MB`** | **`-4.41 MB`** |
| Post-stress Total PSS | `109.73 MB` | **`104.82 MB`** | **`-4.91 MB`** |
| Launch: `Settings` / `Dialer` / `Calculator` | `3,807` / `2,123` / `1,425 ms` | **`2,481` / `1,878` / `1,447 ms`** | **`-1,326` / `-245` / `+22 ms`** |
| `/system` Used / Free | `190.5M` / `351.4M` | **`189.6M` / `352.3M`** | **`-0.9M` (smaller!)** |
| Crashes (`fatal/anr/native/strict/sysui`) | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `Resources$NotFoundException` / `LMK_KILLS` | `0` / `0` | **`0` / `0`** | Clean |
| Repeated error loops (`>=5`) | `9` | **`8`** | **`-1` loop** |
| `cacerts` / TLS 1.2 default | `174` / `True` | **`174` / `True`** | Intact |

Report JSON/MD: `..\artifacts\benchmarks\m4_2_pixel_systemui_20261227_215918.{json,md}`.

## 7. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: **`CLEANED_WORK_DIR=OK`**
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Disk: `backups_m4_2` `3.44 MB` | `C:` free **`23.02 GB`**
