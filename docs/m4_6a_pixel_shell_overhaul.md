# Milestone 4.6A — Authentic Pixel System Chrome, Motion, Lockscreen, Recents, Keyboard & Launcher Overhaul

Executed on 2026-12-28 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Root Causes Diagnosed Empirically

| Issue | Root Cause Found | Fix Applied |
| --- | --- | --- |
| **#1 Transparent status bar** | `framework-res.apk` already had `config_enableTranslucentDecor=true`, **but** `BarTransitions.<clinit>()` gated `HIGH_END` on `ActivityManager.isHighEndGfx()`, which returns `!ActivityManager.isLowRamDeviceStatic()`. With `ro.config.low_ram=true`, `HIGH_END` evaluated `false`, so `BarTransitions` never attached `BarBackgroundDrawable` and left a solid opaque black strip. | Patched `BarTransitions.HIGH_END = true` and `isHighEndGfx()` checks in `PhoneStatusBar`, `PhoneStatusBarView`, and `RecentsPanelView` to `true` while preserving `ro.config.low_ram=true` for Dalvik/GC RAM savings. Verified wallpaper pixels flow continuously behind `y=0..18`. |
| **#4 Soft keyboard not opening** | `LatinIME` had **zero** crash and was bound cleanly (`mHaveConnect=true`), **but** API 19 KitKat's `InputMethodService.onEvaluateInputViewShown()` hardcoded returning `false` whenever `config.keyboard != KEYBOARD_NOKEYS && config.hardKeyboardHidden != HARDKEYBOARDHIDDEN_YES` (`hw.keyboard=yes` in emulator config) and never read `show_ime_with_hard_keyboard`. | Patched `InputMethodService.onEvaluateInputViewShown()` in `framework.jar` to check `Settings.Secure.show_ime_with_hard_keyboard` (default `1`). Confirmed live `mIsInputViewShown=true` and rendered flat dark `LatinIME` keyboard on screen (`m4_6a_keyboard.png`). |
| **#6 Recents thumbnails black** | Under QEMU1 Classic `-gpu off` software rendering (`GLES: Android PixelFlinger 1.4, OpenGL ES-CM 1.0`), `SurfaceFlinger` fails `glCheckFramebufferStatusOES error 550732756` during `SurfaceControl.screenshot()`, returning `null` to `WindowManagerService.screenshotApplications()`. | Implemented zero-OpenGL pure 2D software `Canvas` fallback in `Activity.onCreateThumbnail()` (`framework.jar`), sized `ActivityThread.mThumbnailWidth/Height` to crisp portrait `180x240` (`3:4`), triggered `IApplicationThread.requestThumbnail()` from `ActivityStack.startPausingLocked()` only when `screenshotActivities()` returns `null`, and persisted non-null thumbnails in `ActivityManagerService.sendPendingThumbnail()`. Real hardware continues using native `SurfaceControl.screenshot()`. |
| **#14 Wi-Fi & Bluetooth state** | Empirically verified `/sys/class/net` exposes only `lo`, `sit0`, `eth0` (no `wlan0` hardware on legacy goldfish) and `dumpsys bluetooth_manager` returns `Can't find service: bluetooth_manager`. `svc wifi enable` invokes `WifiService.setWifiEnabled: true` cleanly (zero SystemUI bug). | Kept real `WifiManager` & `BluetoothAdapter` toggle paths intact for GT-S5570I hardware, added honest `No Wi-Fi` / `Unavailable` states on emulator, and built an inline dark Material 3 `Bluetooth` Quick Dialog (`N/A` / `On/Off` pill, paired devices list, `Pair new`, `Done`). |
| **#16 Solid-blob monochrome icons** | `IconPackManager.java` only mapped legacy packages (`com.android.deskclock`, `com.android.calculator2`, `com.android.music`). M4.4/M4.5 replaced those with `com.tassve.clock`, `com.tassve.calculator`, `com.tassve.music`, `com.tassve.style`, so `resolvePackName()` returned `null` and fell through to `SRC_ATOP` accent tinting over opaque squircle icons, creating solid lavender blobs. | Added all `com.tassve.*` package mappings, rasterized authentic SVG transparent-background monochrome glyph masks via `resvg-py` (`gen_m4_6a_assets.py`), and switched unknown-app fallback to desaturated luminance rendering (`ColorMatrix` saturation=0, zero `SRC_ATOP` blobs). |

## 2. Deliverables & Patch Suite

- SVG asset rasterizer (`resvg-py`, Google Material Design Icons Rounded 24px paths): [patches/m4_6a/gen_m4_6a_assets.py](../patches/m4_6a/gen_m4_6a_assets.py)
- Framework & services patcher (`framework-res.apk` 12 Pixel anim XMLs, `framework.jar`, `services.jar`): [patches/m4_6a/patch_phase2.py](../patches/m4_6a/patch_phase2.py)
- SystemUI Java overhaul (`BrightnessPillView`, `MiniPixelController`, `MiniPixelReceiver`, `MiniPixelRecentsHelper`): `patches/m4_6a/sysui_src/` + [patches/m4_6a/patch_systemui.py](../patches/m4_6a/patch_systemui.py)
- Keyguard Java overhaul (`PixelLockOverlay`): `patches/m4_6a/kg_src/`
- Launcher v4.6.0 overhaul (`IconPackManager`, `PageIndicatorView`, `WidgetItem`, `LayoutStore`, `WorkspaceView`, `PageManagerOverlay`, `AppDrawerSheet`, `WallpaperBlurHelper`, `TassveLauncherActivity`): `patches/m4_3/launcher_src/`
- Deploy & rollback orchestrators: [patches/m4_6a/apply_m4_6a.ps1](../patches/m4_6a/apply_m4_6a.ps1), [patches/m4_6a/rollback_m4_6a.ps1](../patches/m4_6a/rollback_m4_6a.ps1)
- Pre-M4.6A backups: `..\artifacts\backups_m4_6a\` (10 APKs/JARs + SHA-256 `manifest.json`)

*Note on reference repos:* Direct HTTPS cloning to `github.com` encountered local host proxy TLS EOF drops (`127.0.0.1:10808`, missing `proxy-ca.pem`). Official Google Material Design Icons Rounded 24px SVG paths and Material 3 motion curves were retrieved via web search and rasterized locally with `resvg-py` (Rust SVG engine).

## 3. Verification Checklist (#1–#4, #6, #8–#16, #18, #20–#25)

- **#1** Transparent & adaptive status bar (`BarTransitions.HIGH_END=true`, `isHighEndGfx()=true`, `FLAG_TRANSLUCENT_STATUS`).
- **#2** SVG-rasterized Material Symbols status bar icons (solid signal triangle, solid Wi-Fi fan, crisp battery, BT, airplane, alarm).
- **#3** Removed `"Android"` carrier text from lockscreen (`CarrierText` hidden + `PixelLockOverlay`).
- **#4** Live soft keyboard fixed (`InputMethodService.onEvaluateInputViewShown()` + `show_ime_with_hard_keyboard=1`, verified in `m4_6a_keyboard.png`).
- **#6** Horizontal Pixel Recents carousel (`RecentsHorizontalScrollView`) + floating `"Clear all"` pill + live non-black software-Canvas thumbnails (`m4_6a_recents.png`, `m4_6a_recents_full.png`).
- **#8, #21** Full unclipped `4x4` grid with real movable/resizable widgets (`Stacked Pixel Clock`, `Scalloped Analog`, `At a Glance`, `Battery & RAM Pill`), resize frame + corner knob (`m4_6a_overview_real.png`), zero clipping near dock or top of App Drawer.
- **#9** Real zoom-out Home Overview (`PageManagerOverlay`) with live miniature `Canvas` page preview cards + bottom action pill bar (`Style`, `Widgets`, `Home`).
- **#10, #20** Removed thin gray tap-bar; genuine 2-stage drag gesture anywhere on shade with smooth decelerate reveal.
- **#11** SVG-rasterized QS icons + circular Edit (pencil) button opening `Edit Quick Settings` reorder dialog persisted in `Settings.System.tassve_qs_tiles` (`m4_6a_qs_editor.png`).
- **#12** Concept-matched full-height rounded pill `BrightnessPillView` with dark sun icon centered inside the right edge of the active fill (`m4_6a_shade_s2.png`).
- **#13** Conditional `"Clear all"` pill hidden (`View.GONE`) when zero clearable notifications (`m4_6a_shade_s1.png`).
- **#14** Honest Wi-Fi NIC check + inline dark Material 3 `Bluetooth` Quick Dialog (`m4_6a_bt_dialog_real.png`).
- **#15, #22, #23** Interactive App Drawer: 1:1 swipe-down-to-close (`scrollY == 0` / handle / search), long-press menu (`Add to Home`, `App Info`, `Hide from Drawer`, `Uninstall`), sort A–Z / custom, hidden apps restore, visibly frosted 4-pass blurred wallpaper (`~56%` tint + `1px #40FFFFFF` outline, `m4_6a_drawer.png`).
- **#16** Zero solid-blob monochrome icons across all core and custom TassVE apps (`m4_6a_drawer_themed.png`).
- **#18** 12 compiled Pixel M3 window/activity/task/wallpaper transition XMLs in `framework-res.apk` + `ActivityOptions.makeScaleUpAnimation` from Home and App Drawer.
- **#24** Animated dot-to-pill `PageIndicatorView` driven by live horizontal scroll fraction.
- **#25** Full Pixel Lockscreen overhaul: Plus Jakarta Sans everywhere, swipe-up-anywhere unlock + bottom lock cue, selectable clock (`tassve_lock_clock_style`: `stacked` | `bold` | `minimal`, `m4_6a_lockscreen.png`, `m4_6a_lockscreen_bold.png`), removable wallpaper dim (`tassve_lock_tint=0`).

## 4. Steady-State Benchmark vs. M4.5 (`bench_rom.ps1`)

| Metric | M4.5 Essential Apps | **M4.6A Pixel Shell Overhaul** | Delta |
| --- | ---: | ---: | ---: |
| Cold boot (`sys.boot_completed=1`) | `65.9 s` | **`47.8 s`** | **`-18.1 s (-27.5%)`** |
| Idle ActiveUsed RAM | `67.45 MB` | `72.50 MB` (`headroom=197.5 MB`) | `+5.05 MB` |
| Idle Total PSS | `87.98 MB` | `97.20 MB` (`headroom=172.8 MB`) | `+9.22 MB` |
| Post-stress ActiveUsed / PSS | `78.78 / 103.06 MB` | `84.87 / 109.78 MB` | `+6.09 / +6.72 MB` |
| Launch: `Settings` / `Dialer` / `Calculator` / `Launcher` | `2121 / 1648 / 1152 / 0 ms` | **`1449`** / `1811` / **`1123`** / **`0 ms`** | **`-672`** / `+163` / **`-29`** / `0 ms` |
| Crashes (`F/A/N/S/U`) / `LMK_KILLS` | `0/0/0/0/0` / `0` | **`0/0/0/0/0` / `0`** | Clean |
| `cacerts` / TLS 1.2 default | `174 / True` | **`174 / True`** | Intact |

Report JSON/MD: `..\artifacts\benchmarks\m4_6a_pixel_shell_overhaul_20261228_041521.{json,md}`.

## 5. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir removed: **`CLEANED_WORK_DIR=True`**
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
