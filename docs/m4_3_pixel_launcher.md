# Milestone 4.3 — Custom Ultra-Lean Mini Pixel Launcher & Native Pixel Widgets

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod`. Replaced AOSP `Launcher2.apk` (`15,426,846 B`, `41BFA5541E95`) with a custom, pure-Java, zero-dependency Mini Pixel launcher (`TassVELauncher.apk`, `com.tassve.launcher`, **`113,738 B` / `111.1 KB`**, **`-99.26%`** APK size, **`-14.6 MB`** `/system` used). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Deliverables & Architecture

- Pure-Java source (`minSdk=19` / `targetSdk=19`, `android.*` + `org.json.*` only — zero AndroidX, zero Kotlin stdlib, zero Material library): `patches/m4_3/launcher_src/`
  - `TassveLauncherActivity.java` — HOME + DEFAULT + LAUNCHER host (`singleTask`, `clearTaskOnLaunch`, `stateNotNeeded`, `FLAG_SHOW_WALLPAPER`, `FLAG_TRANSLUCENT_STATUS`), `ActivityOptions.makeScaleUpAnimation` launch zoom, physical Home/Back handling, first-boot default Material You wallpaper seeding, dock swipe-up intercept (`mDockSwiped` guard prevents accidental dock app taps on swipe).
  - `ThemeManager.java` — reads all `tassve_*` `Settings.System` keys at start and listens live via `BroadcastReceiver` for `com.tassve.ACTION_THEME_CHANGED` (instant restyle, zero reboot).
  - `WorkspaceView.java` — smooth multi-page horizontal swipe pager (`VelocityTracker` + `OverScroller`), clean `4x2` grid (`4x3` in `minimal` clock mode), drag-and-drop move/swap/remove (`× Remove` top pill), long-press empty space -> `PageManagerOverlay`, swipe-up gesture -> `AppDrawerSheet`.
  - `PageManagerOverlay.java` — rounded `#1D1B24` overlay: Add Page, Delete Empty Page (`×`), Reorder Pages (`‹` / `›`), Set Main Home Page (vector accent house icon + `MAIN`), Clock Style selector, built-in Wallpaper Picker, and Settings shortcut.
  - `AppDrawerSheet.java` — vertical reveal sheet with pre-blurred frosted wallpaper surface + crisp `1 px` `#38FFFFFF` rounded top outline, instant local search `EditText`, 4-column alphabetical `GridView` (ViewHolder pattern), long-press app menu (`Add to Home` / `App Info`).
  - `IconPackManager.java` — shared `LruCache` (48 entries) of `36x36px` LDPI bitmaps, selectable icon shape mask (`circle` | `squircle` | `rounded_square` | `square`), Material You themed-icon tinting (`tassve_themed_icons=1`), built-in Material Symbols Rounded icon pack mapped onto core system apps (handles goldfish `com.android.gallery/com.android.camera.GalleryPicker` cleanly).
  - `PixelWidgetHost.java` — native API 19 widgets scaled for `240x320` (zero polling, broadcast-driven):
    1. **At a Glance:** Plus Jakarta Sans date + live battery `%` & charging indicator (`↑`) + `Settings.System.NEXT_ALARM_FORMATTED`.
    2. **Stacked Two-Tone Digital Clock:** bold hours in active accent over crisp minutes (reactive to `ACTION_TIME_TICK` + `ACTION_THEME_CHANGED`).
    3. **Scalloped / Flower Analog Clock:** native 12-lobe polar `Path` (`r = R0 + A cos(12θ)`) drawn directly on `Canvas` with high-contrast hands and center pin.
    4. **Minimal mode:** At a Glance only, unlocking a full 3rd row of home icons (`4x3`).
  - `WallpaperBlurHelper.java` — samples live wallpaper down to `60x80 px` (~19 KB RAM), runs a 2-pass separable box blur, pre-composites dark frosted scrim directly into the cached bitmap (single `drawBitmap` per frame, zero runtime blur overhead). Falls back to `#EE121116` when `tassve_drawer_blur=0`.
  - `LayoutStore.java` — persists pages, `mainPage`, per-page shortcuts, and 4-icon floating dock (`Phone`, `Messaging`, `Browser`, `Camera`) to internal `layout.json`, auto-filtering to installed packages.
  - `AppItem.java` — compact immutable shortcut model.
- Asset generator: [patches/m4_3/gen_launcher_assets.py](../patches/m4_3/gen_launcher_assets.py)
- Build & sign pipeline: [patches/m4_3/build_launcher.ps1](../patches/m4_3/build_launcher.ps1)
- Installer, orchestrator & rollback: [patches/m4_3/01_install_pixel_launcher.ps1](../patches/m4_3/01_install_pixel_launcher.ps1), [patches/m4_3/apply_m4_3.ps1](../patches/m4_3/apply_m4_3.ps1), [patches/m4_3/rollback_m4_3.ps1](../patches/m4_3/rollback_m4_3.ps1)
- Pre-M4.3 backup: `..\artifacts\backups_m4_3\` (`Launcher2.apk`, `15,426,846 B`, SHA-256 `41BFA5541E95...` + `manifest.json`).

## 2. Toolchain & Binary Footprint

- **Toolchain (read-only invocation of installed tools):**
  - `javac` OpenJDK `26.0.1` (`--release 8` against `artifacts\legacy-sdk\platforms\android-19\android.jar`)
  - `aapt.exe` (v1), `d8.bat` (`9.0.3-dev`, `--min-api 19`), `zipalign.exe`, `apksigner.bat` (`0.9`, v1 JAR signature for API 19) from `build-tools\36.1.0`
  - `Python 3.13.5` + `Pillow 13.0.0` (asset generation)
- **Final APK:** `TassVELauncher.apk` — **`113,738 B` (`111.1 KB`)** (`classes.dex`: `77,912 B` / `76.1 KB`, SHA-256 `4E853BC52141401334ADB3898F306FBFEB83ADD9849F0E412E66440B9A40F6AE`).
- **Assets generated (`51.9 KB` raw):** 14 full-color + 14 monochrome alpha-mask `36x36px` LDPI Material Symbols icons + launcher icon (`ic_launcher.png`), and 3 dark Material You `240x320` abstract wallpapers (`wp_pixel_lavender.png` `9,027 B`, `wp_pixel_blue.png` `9,213 B`, `wp_midnight_slate.png` `9,223 B`).

## 3. Live Verification (`..\artifacts\screenshots\m4_3_*.png`)

- `m4_3_home_stacked.png`: direct boot straight into `TassveLauncherActivity` (zero chooser dialog), unclipped `02 / 02` stacked two-tone Pixel clock, `Sun, Dec 27 · ↑50%` At a Glance, crisp squircle icons (including warm coral `Gallery` icon after fixing `GalleryPicker` class match order), full `Downloads` label, floating frosted dock (`Phone`, `Messaging`, `Browser`, `Camera`), no search bar.
- `m4_3_home_scalloped.png`: live `tassve_clock_widget_style=scalloped_analog` broadcast swaps cleanly to the 12-lobe vector scalloped analog clock.
- `m4_3_minimal_rounded.png`: live `minimal` clock + `rounded_square` icon shape unlocks extra vertical room (`4x3` grid).
- `m4_3_search_bar_on.png`: live `tassve_show_search_bar=1` reveals sleek `Search apps` pill with crisp magnifying glass vector; restored to `0`.
- `m4_3_shapes_themed.png`: live `com.tassve.ACTION_THEME_CHANGED` with Pixel Blue `#8AB4F8` + `circle` + `tassve_themed_icons=1` instantaneously recolors clock, page indicator, and all monochrome icon glyphs inside dark tonal circles with zero reboot; restored to default Pixel Lavender `#D0BCFF` + `squircle` + `0`.
- `m4_3_drawer_blur.png`: swipe-up from dock opens pre-blurred frosted wallpaper sheet (`60x80` cached bitmap, `107 ms` warm blur on software ARM emulator, `1 px` `#38FFFFFF` rounded outline, 4-column alphabetical grid).
- `m4_3_page_manager.png` / `m4_3_page_manager_2pages.png`: long-press empty workspace opens `Home Pages & Style`, showing vector accent Home icon + `MAIN`, `+ Add Page`, empty `Page 2` with `×` delete button and `‹`/`›` reorder arrows, `Clock Style`, `Wallpaper`, and `Settings`.
- `m4_3_shade_harmony.png`: M4.2 OLED `#000000` notification shade harmonizes seamlessly over `TassVELauncher`.
- **Functional launches verified:** Phone (`com.android.dialer/.DialtactsActivity`), Settings (`com.android.settings/.Settings`), Calculator (`com.android.calculator2/.Calculator`), and `APP_SWITCH` Recents trigger with zero crashes.

## 4. Benchmark Comparison vs. M4.2 / M4.1 / M3.5 (`bench_rom.ps1`)

| Metric | M3.5 Final Soak | M4.1 Pixel Foundation | M4.2 Pixel SystemUI | **M4.3 Pixel Launcher** | Delta vs M4.2 |
| --- | --- | --- | --- | --- | --- |
| Cold boot (`sys.boot_completed=1`) | `49.7 s` | `47.7 s` | `49.7 s` | **`47.4 s`** | **`-2.3 s (-4.6%)`** |
| Launcher PSS (idle / post-stress) | *(Launcher2)* | *(Launcher2)* | `9.11 MB` | **`6.11 MB` / `5.35 MB`** *(after drawer: `6.78 MB`)* | **`-3.00 MB (-32.9%)`** |
| Idle ActiveUsed RAM | `74.67 MB` | `75.91 MB` | `75.88 MB` | **`67.09 MB`** | **`-8.79 MB (-11.6%)`** |
| Idle Total PSS | `101.29 MB` | `96.13 MB` | `101.90 MB` | **`91.21 MB`** | **`-10.69 MB (-10.5%)`** |
| Idle Headroom (`270 - TotalPSS`) | `168.71 MB` | `173.87 MB` | `168.10 MB` | **`178.79 MB`** | **`+10.69 MB`** |
| Post-stress ActiveUsed / Total PSS | `81.36` / `106.29 MB` | `84.57` / `109.73 MB` | `80.16` / `104.82 MB` | **`80.26` / `105.52 MB`** | `+0.10` / `+0.70 MB` |
| Launch: `Settings` / `Dialer` / `Calculator` | `1,831` / `1,833` / `1,414 ms` | `3,807` / `2,123` / `1,425 ms` | `2,481` / `1,878` / `1,447 ms` | **`1,481` / `2,321` / `1,395 ms`** | **`-1,000` / `+443` / `-52 ms`** |
| `/system` Used / Free | `190.4M` / `351.5M` | `190.5M` / `351.4M` | `189.6M` / `352.3M` | **`175.0M` / `366.9M`** | **`-14.6M` (freed!)** |
| Crashes (`fatal/anr/native/strict/sysui`) | `0/0/0/0/0` | `0/0/0/0/0` | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `Resources$NotFoundException` / `LMK_KILLS` | `0` / `0` | `0` / `0` | `0` / `0` | **`0` / `0`** | Clean |
| Repeated error loops (`>=5`) | `9` | `9` | `8` | **`6`** | **`-2` loops** |
| `cacerts` / TLS 1.2 default | `174` / `True` | `174` / `True` | `174` / `True` | **`174` / `True`** | Intact |

*Note:* `bench_rom.ps1`'s legacy `Launcher` launch probe queries the removed `com.android.launcher/com.android.launcher2.Launcher` component and expectedly reports `does not exist`. Report JSON/MD: `..\artifacts\benchmarks\m4_3_pixel_launcher_20261227_223020.{json,md}`.

## 5. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: `..\artifacts\work\m4_3\` cleaned
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Default `Settings.System` keys verified restored to M4 contract defaults (`#D0BCFF`, `#381E72`, `squircle`, `themed=0`, `search=0`, `blur=1`, `stacked`, `qs=4`, `anim=0.5`).
