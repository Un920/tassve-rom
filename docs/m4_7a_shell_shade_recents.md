# Milestone 4.7A — Google Sans Flex, True Transparent Pixel Status Bar, Rebuilt Shade, Recents & Motion

Executed on 2026-12-28 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and the host Android SDK were untouched.

Scope covered exclusively **Issues #1, #2, #3, #14, #15, #16, #23, #25, #26**, and SystemUI's **#30** dialogs.

## 1. Module 1 — Authentic Google Sans Flex System Font (#3)

- Downloaded official OFL-1.1 release `GoogleSansFlex-v6.000.Android.zip` (`1,799,362 B`, `GoogleSansFlex-Regular.ttf`) from `github.com/googlefonts/googlesans-flex` into `..\artifacts\m4_assets\fonts\google_sans_flex\` (outside Git).
- Instantiated 14 pure static API-19-compatible TTFs using `fontTools.varLib.instancer` (`patches/m4_7a/gen_google_sans_fonts.py`) pinned to `opsz=18`, `ROND=0`, `SPAC=0`, `hhea=(1932, -572, 0)` (`hhea_ratio=1.252`, zero vertical clipping):
  - Normal (`wdth=100`): Regular (`400`), Medium (`500`), Bold (`700`), Light (`300`), Thin (`200`)
  - Italic (`wdth=100, slnt=-10`): Italic, MediumItalic, BoldItalic, LightItalic, ThinItalic
  - Condensed (`wdth=85`): Regular, Bold, Italic, BoldItalic
- Verified every TTF has TrueType magic `00 01 00 00` and zero variation tables (`fvar=False`, `gvar=False`).
- Installed into `/system/fonts/Roboto*.ttf` and added a `sans-serif-medium` family in `/system/etc/system_fonts.xml`. Preserved `DroidSans.ttf -> Roboto-Regular.ttf`, `DroidSans-Bold.ttf -> Roboto-Bold.ttf` symlinks, and all non-Latin, mono, and emoji fonts.

## 2. Module 2 — 100% Transparent Pixel Status Bar, Left Clock & Material Symbols (#2, #3)

- **Root cause of dark gradient band (#2):** Even after M4.6A enabled `BarTransitions.HIGH_END = true`, `BarTransitions$BarBackgroundDrawable.draw()` still applied `const/16 v4, 0x88` (53% alpha dark gradient scrim) in `MODE_TRANSLUCENT`. Patched to `const/4 v4, 0x0` (`#00000000`, 0% alpha) and set `system_bar_background_semi_transparent=#00000000`, keeping `system_bar_background_opaque=#ff121116` for opaque dark apps.
- **Top-left Pixel clock (#3):** Moved `@id/clock` in `status_bar.xml` to the first child of `status_bar_contents` (`gravity="start|center_vertical"`, Google Sans Medium via `PixelFont.applyMedium()`), with notification icons flowing cleanly to its right. Removed KitKat's `-6.0dip` overlap in `signal_cluster_view.xml` and sized signal/Wi-Fi/airplane glyphs cleanly to `14.5dip`.
- **Root cause of legacy Battery & status icons (#3):** KitKat's `BatteryMeterView` draws procedurally on `Canvas` rather than from PNGs, and M4.6A wrote status icons only into `drawable-mdpi-v4/` instead of `drawable-mdpi`, `drawable-hdpi`, `drawable-xhdpi`, and `drawable-ldrtl-*` buckets.
  - Replaced `BatteryMeterView.draw(Canvas)` with a delegation to pure Java `PixelBatteryRenderer.draw()` rendering a sleek modern Pixel vertical pill battery with rounded cap, subtle translucent track, crisp level fill (`#F2B8B5` low <= 15%), and transparent `PorterDuff.Mode.CLEAR` lightning bolt cutout when charging.
  - Fetched **50 official Google Material Symbols Rounded 24px SVGs** from `fonts.gstatic.com` (`..\artifacts\m4_assets\icons_ms_rounded\`), rasterized via `resvg-py`, and injected **198 PNG overrides** across all density buckets (`drawable-mdpi`, `drawable-hdpi`, `drawable-xhdpi`, `drawable-ldrtl-mdpi`, `drawable-ldrtl-hdpi`, `drawable-ldrtl-xhdpi`).

## 3. Module 3 — Rebuilt OLED Pixel Notification Shade & M3 Modal Dialogs (#25, #26, #30)

- Ground-up rebuilt `MiniPixelController.java` + `status_bar_expanded.xml` + `status_bar_expanded_header.xml`:
  - Pure OLED `#000000` backdrop; removed KitKat's bottom `mHandleBar` draw inside `NotificationPanelView.draw()`.
  - Compact header (`Mon, December 28` left in Google Sans Medium, dynamic battery/network status right).
  - **Stage 1:** 2×2 wide Material 3 Quick Settings pills (`38dp` tall, `19dp` full-pill radius, `#1F1E25` inactive with **zero border**, dynamic accent active fill with on-accent ink/icon — tested live with user's `#FFB4AB` Coral accent).
  - **Stage 2 (1:1 finger-tracked vertical expansion):** Smoothly grows/fades the thick full-height `BrightnessPillView` (`28dp` tall, `#2B2933` track, full-height accent fill, centered official Material Symbols `light_mode` sun glyph) + full 2×4 QS grid + circular tonal Settings/Edit/Power footer buttons (`32dp`). Hooks `PhoneStatusBar.makeExpandedInvisible()` -> `resetCollapsed()` so every fresh pull-down starts cleanly at Stage 1.
  - **Notification cards (#25):** Stripped legacy KitKat `notification_bg` square gray boxes and `notification_template_icon_bg` square icon plates recursively across both `expanded` and `bigContentView` trees inside `BaseStatusBar.inflateViews()`. Styled cards as clean `18dp` rounded `#1C1B22` surfaces (zero border) with circular `#2B2933` icon badges and Google Sans typography.
  - **Conditional `"Clear all"` pill:** Driven directly by `PhoneStatusBar.setAreThereNotifications()` via `NotificationData.hasClearableItems()` -> strictly `View.GONE` when zero clearable notifications exist.
  - **Pure M3 modal dialogs (#30):** Verified zero `AlertDialog` references remain in `SystemUI.apk`. Rebuilt both **Edit Quick Settings** (official Material Symbols up/down arrows, Stage-1 peek dot indicators, filled `"Done"` pill) and **Bluetooth Quick Dialog** (`N/A`/`On`/`Off` pill toggle, paired devices, tonal `"Pair new"` + filled `"Done"` pills) as `26dp` rounded `#211F26` modal cards with **zero border, zero horizontal Holo divider line**, dimmed backdrop, and smooth `0.92 -> 1.0` scale + fade entrance.

## 4. Module 4 — Recents Carousel Fix & Pixel Motion (#1, #14, #15, #16, #23)

- **Recents edge-to-edge fitting (#1):** KitKat's `RecentsPanelView.updateThumbnail()` forced `ScaleType.MATRIX` against legacy `120dp` dimensions, shrinking thumbnails into the top-left corner. Replaced with pure-Java `RoundedThumbDrawable` (`BitmapShader` + `CENTER_CROP` matrix + silky anti-aliased `14dp` rounded corners) inside `176×235dp` (`3:4`) card frames, removing KitKat's boxed thumbnail frame and callout line. Updated `RecentsHorizontalScrollView` side padding to `58dp` and centered the most recent card on open.
- **Recents `"Clear all"` & empty state (#14):** Flat M3 tonal pill (`#2B2933` fill, dynamic accent Google Sans Medium text, zero border/shadow, exact centering), strictly `View.GONE` when task count is 0 via `RecentsPanelView.updateUiElements()`. Replaced Holo blue empty text with centered Google Sans Medium `"No recent items"`.
- **Pixel transitions (#15, #16, #23):**
  - App open (#15): Compiled 12 Pixel cubic-decelerate transition XMLs into `framework-res.apk` (`activity_open/close`, `task_open/close`, `wallpaper_open/close`, `arsc_mod4=0`) and synced `TassVELauncher` `mHomeLayer` scale (`1.0 -> 0.94`) & alpha (`1.0 -> 0.72`).
  - Home return (#16): Added lightweight `AppReturnMorphOverlay.java` in `TassVELauncher` that smoothly shrinks a rounded window card into the exact screen bounds of the app's icon when present on the current Home page (or scales down toward center + fades out when launched from Drawer/another page), while zooming `mHomeLayer` back `0.94 -> 1.0`.
  - Recents transition (#23): Replaced empty `recents_launch_from_launcher_enter.xml` and legacy fades with Pixel `1.10 -> 1.0` scale-down + fade animations and `MiniPixelRecentsHelper.animateCarouselOpen()`.

## 5. Scripts & Backup

- Font generator: [patches/m4_7a/gen_google_sans_fonts.py](../patches/m4_7a/gen_google_sans_fonts.py)
- Asset rasterizer: [patches/m4_7a/gen_m4_7a_assets.py](../patches/m4_7a/gen_m4_7a_assets.py)
- SystemUI & motion patchers: [patches/m4_7a/patch_systemui_m4_7a.py](../patches/m4_7a/patch_systemui_m4_7a.py), [patches/m4_7a/patch_motion_m4_7a.py](../patches/m4_7a/patch_motion_m4_7a.py)
- Build, deploy & rollback: [patches/m4_7a/build_m4_7a.ps1](../patches/m4_7a/build_m4_7a.ps1), [patches/m4_7a/apply_m4_7a.ps1](../patches/m4_7a/apply_m4_7a.ps1), [patches/m4_7a/rollback_m4_7a.ps1](../patches/m4_7a/rollback_m4_7a.ps1)
- Pre-M4.7A backup (18 files + SHA-256 `manifest.json`): `..\artifacts\backups_m4_7a\`
- Verified live screenshots under `..\artifacts\screenshots\`:
  - `m4_7a_statusbar_home.png`, `m4_7a_statusbar_with_notif.png`
  - `m4_7a_shade_stage1.png`, `m4_7a_shade_stage2.png`, `m4_7a_shade_with_notif.png`
  - `m4_7a_qs_editor_m3.png`, `m4_7a_bt_dialog_m3.png`
  - `m4_7a_recents_fitted.png`, `m4_7a_recents_empty.png`

## 6. Steady-State Benchmark vs. M4.6B (`bench_rom.ps1`)

Report: `..\artifacts\benchmarks\m4_7a_pixel_shell_v2_20261228_144855.{json,md}`.

| Metric | M4.6B | **M4.7A** | Delta |
| --- | ---: | ---: | ---: |
| Cold boot (`sys.boot_completed=1`) | `52.7 s` | **`47.6 s`** | **`-5.1 s (-9.7%)`** |
| Idle ActiveUsed RAM | `72.61 MB` | `74.33 MB` (`headroom=195.67 MB`) | `+1.72 MB` |
| Idle Total PSS | `98.12 MB` | `99.90 MB` (`headroom=170.10 MB`) | `+1.78 MB` |
| Post-stress ActiveUsed / PSS | `82.18 / 105.01 MB` | `83.66 / 106.65 MB` | `+1.48 / +1.64 MB` |
| Launch: `Settings / Phone / Calc / Lnch` | `6801 / 2966 / 1027 / 0 ms` | **`1207 / 1262 / 1062 / 0 ms`** | Phone **`-57.5%`** |
| Crashes (`F/A/N/S/U`) / `LMK_KILLS` | `0/0/0/0/0` / `0` | **`0/0/0/0/0` / `0`** | Clean |
| CA certs / TLS 1.2 default | `174 / True` | **`174 / True`** | Intact |

## 7. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir `..\artifacts\work\m4_7a\` cleaned.
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
