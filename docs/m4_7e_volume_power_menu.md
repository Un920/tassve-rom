# Milestone 4.7E — Pixel Material 3 Volume Controller & Power Menu

Executed on 2027-01-01 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and host `Android\Sdk` were untouched.

> **Coexistence note:** Earlier M4.7E Pixel File Picker backups/rollback remain preserved at `..\artifacts\backups_m4_7e\` (`apks\`, `src\`, `manifest.json`) and [rollback_m4_7e.ps1](../patches/m4_7e/rollback_m4_7e.ps1). All Volume Controller & Power Menu sources, backups, and rollback live under `patches\m4_7e\volume_power\`, `..\artifacts\backups_m4_7e\volume_power_menu\`, and [rollback_m4_7e_volume_power.ps1](../patches/m4_7e/rollback_m4_7e_volume_power.ps1).

## Summary

Replaced KitKat's horizontal Holo `VolumePanel` (`framework.jar`) and Holo list `GlobalActions` (`android.policy.jar`) with authentic Google Pixel Material 3 controllers (pure zero-dependency API 19 Java, Google Sans Flex, Material Symbols Rounded 24px SVGs rasterized via `resvg-py` + PIL as embedded Base64 PNG caches, live `tassve_accent_color` / `com.tassve.ACTION_THEME_CHANGED` reactive, respecting live `Settings.Global.ANIMATOR_DURATION_SCALE`), and wired SystemUI's Quick Settings footer Power button (`SystemUI.apk`) to open the exact same Pixel Power Menu.

### 1. Pixel Material 3 Volume Controller (`framework.jar` — `patches/m4_7e/volume_power/fw_src/`)
- Replaced `android.view.VolumePanel` UI hooks (`onShowVolumeChanged`, `onMuteChanged`, `MSG_RINGER_MODE_CHANGED`, `onDisplaySafeVolumeWarning`) with `android.view.tassve.PixelVolumeController` + `PixelVolumeMotion` + `PixelVolumeIcons` (10 Material Symbols Rounded 24px glyphs).
- **Compact vertical pill (`TYPE_VOLUME_OVERLAY`, `0x7e4`, right edge):**
  - Top circular Ringer Mode button (Ring / Vibrate / Silent) opening a collapsible 3-mode selector pill (`Ring` / `Vibrate` / `Silent`).
  - Thick vertical rounded pill slider (`#2B2933` track, rising live accent fill, dark-ink Material Symbols stream icon centered at bottom of fill; 1:1 finger drag + animated hardware key steps).
  - Bottom circular `...` More button opening the expanded Volume Sheet.
  - Auto-dismisses after `3s` idle (paused during touch drag, ringer selector open, or expanded sheet open).
- **Expanded 4-stream M3 Volume Sheet (`28dp` rounded `#1D1B24`):**
  - Header `"Sound & volume"` + tappable Ringer mode pill.
  - Thick full-height horizontal pill sliders for **Media**, **Call**, **Ring**, and **Alarm**.
  - Footer `"Settings"` pill (launches `Settings.ACTION_SOUND_SETTINGS` -> `TassVESettings` Sound & vibration) and `"Done"` accent pill.
- **Lockscreen volume key hook (`android.policy.jar`):** Added `PixelPowerBridge.handleKeyguardVolumeKey()` in `PhoneWindowManager.interceptKeyBeforeQueueing()` so hardware `KEYCODE_VOLUME_UP`/`DOWN` trigger the Pixel Volume pill cleanly on the idle lockscreen.
- Replaced Holo safe-volume `AlertDialog` with a clean M3 dark confirmation dialog.

### 2. Pixel Material 3 Power Menu (`android.policy.jar` — `patches/m4_7e/volume_power/policy_src/`)
- Hooked `GlobalActions.showDialog(ZZ)` -> `com.android.internal.policy.impl.tassve.PixelPowerMenu` + `PixelPowerMotion` + `PixelPowerIcons` (5 Material Symbols Rounded 24px glyphs), and neutralized legacy `GlobalActions$7`/`$8`/`$9` listeners so `mAirplaneModeOn`/`mAdapter` nulls never crash `system_server`.
- Full-screen dimmed backdrop (`#D808080C`) with M3 Emphasized scale+fade entrance/exit (Back or tap outside dismisses smoothly).
- Centered 2x2 grid of `22dp` rounded pure-`Canvas` action cards (`101x92 px` on `240x320`):
  - **Emergency:** tonal red `#5C1A1B` + `#FFB4AB` 6-spoke Pixel asterisk/label (launches `com.android.phone.EmergencyDialer.DIAL`).
  - **Lock:** locks screen cleanly via `PixelPowerBridge.lockScreen()`.
  - **Power off:** inline M3 confirmation card -> `WindowManagerFuncs.shutdown(false)`.
  - **Restart:** inline M3 confirmation card -> `ShutdownThread.reboot(ctx, null, false)`; **long-press Restart** opens inline M3 `"Reboot to Recovery?"` confirmation card -> `ShutdownThread.reboot(ctx, "recovery", false)`.
- Wired SystemUI `PixelShadeView.java` QS footer circular Power button to collapse the shade and broadcast `com.tassve.ACTION_SHOW_POWER_MENU` (verified `STATUS_BAR_SERVICE` permission).

### 3. Build Fixes Caught During Verification
- Hidden API 19 constants replaced cleanly (`TYPE_VOLUME_OVERLAY = 0x7e4`, `TYPE_KEYGUARD_DIALOG = 0x7d9`, `forceVolumeControlStream` via reflection).
- Preserved pre-existing `CallChromeBridge*.smali` and `TassveIncomingPopup*.smali` inside `SystemUI.apk` during merge (removed destructive `Remove-Item` in `build_and_apply.ps1`).
- Neutralized legacy `GlobalActions$7.onServiceStateChanged` (plus `$8`/`$9`) after catching a `system_server` NPE when bypassing `createDialog()`.

## Artifacts & DEX Sizes
- `framework.jar` — `3,659,847 B` (`58,519 / 65,535` methods)
- `android.policy.jar` — `120,844 B` (`1,996 / 65,535` methods)
- `SystemUI.apk` — `1,359,635 B` (`4,645 / 65,535` methods, `resources.arsc` `ZIP_STORED` 4-byte aligned)

## Verification & Benchmark (`m4_7e_volume_power_menu_20270101_202423`)
- Cold boot: **`59.5 s`** (`sys.boot_completed=1`)
- Idle ActiveUsed: **`67.98 MB`** (`202.02 MB` headroom vs 270 MB cap); Total PSS: **`92.3 MB`** (`177.7 MB` headroom)
- Post-stress ActiveUsed: **`79.16 MB`**; Total PSS: **`101.59 MB`**; `LMK_KILLS=0`
- Launch latency: `Settings: 2,852 ms`, `Phone: 2,597 ms`, `Calculator: 1,573 ms`, `Launcher: 0 ms`
- Crashes: **`fatal=0`**, **`anr=0`**, **`native=0`**, **`strict=0`**, **`systemui=0`** (`6` pre-existing emulator hw log loops)
- TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- Safety: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- Proof screenshots (`..\artifacts\screenshots\`):
  - `m4_7e_volume_compact_partial.png`, `m4_7e_volume_compact_full.png`, `m4_7e_volume_lockscreen.png`
  - `m4_7e_volume_ringer_selector.png`, `m4_7e_volume_expanded_sheet.png`
  - `m4_7e_power_menu_hold.png`, `m4_7e_power_menu_qs.png`, `m4_7e_power_menu_recovery.png`
  - `m4_7e_accent_recolor_volume.png` (live Mint `#7DD9B2` / `#003826` recolor proof)
  - `m4_7e_volume_default_media.png` (default Media stream `music_note` pill proof)

## Follow-Up Polish Pass (`m4_7e_polish`)

1. **Default Volume Control Setting (`Ring` | `Media`):**
   - Added `"Default volume control"` 2-pill selector (`tassve_volume_default_media`: `0` = Ring, `1` = Media) in `TassVESettings` `MediaDisplayPages.renderSound()` + `SearchIndex.java`.
   - Hooked `AudioService.getActiveStreamType(int)` (`framework.jar`) at `:cond_30` to call `PixelVolumeController.getDefaultVolumeStream(mContext)` instead of hardcoded `STREAM_RING`.
2. **Smooth Volume Controller Animations (`PixelVolumeController.java`):**
   - Deferred compact pill (`280ms`), expanded sheet (`280ms`, explicit center pivot), and ringer selector (`200ms`) entrance animations via one-shot `ViewTreeObserver.OnPreDrawListener` + `Choreographer.postFrameCallback`.
   - Replaced per-step `ValueAnimator` cancel/restart on both `VerticalVolumePillView` and `HorizontalVolumePillView` with a smooth `Choreographer.FrameCallback` exponential follower (with `onDetachedFromWindow()` cleanup).
   - Moved finger-drag `AudioManager.setStreamVolume()` IPC onto a coalesced background `HandlerThread("PixelVolIpc")`.
   - Live `fb0` burst proof: **`VOLUME_UNIQUE_FB0_FRAMES=6`**.
3. **Power Menu Entrance/Exit & Confirm Animations (`PixelPowerMenu.java`):**
   - Fixed missing entrance animation caused by starting `ValueAnimator` before `TYPE_KEYGUARD_DIALOG` layout/surface attach (and with `pivot = 0,0`).
   - Added one-shot `OnPreDrawListener` + `Choreographer` deferred `320ms` M3 Emphasized Decelerate entrance (explicit center pivot, backdrop fade `0->1`, scale `0.86->1.0`, rise `16dp->0`), `220ms` Emphasized Accelerate exit, and `240ms` inline confirm-card cross-reveal (`animateCardReveal()`).
   - Live `fb0` burst proof: **`POWER_UNIQUE_FB0_FRAMES=3`** (under `am broadcast` TCG latency).
4. **`/data` Partition Bloat Root Cause & Cleanup:**
   - **Root cause:** `/data/local/tmp` held **`120.3 MB`** (`73.5%` of `163.7 MB` used on the `177.0 MB` `/data` partition) of leftover raw `/dev/graphics/fb0` animation-burst dumps (`fb`, `fb2`–`fb6`, `vfb`, `rfb`, `qfb`) and old test `.png`/`.xml` captures from earlier milestones.
   - Verified `ORPHAN_DALVIK_COUNT=0` across `/data/dalvik-cache`.
   - Deleted `/data/local/tmp/*`: `/data` dropped from **`163.7M` used (`13.3M` free)** to **`42.5M` used (`134.5M` free)**.
- **Benchmark (`m4_7e_polish_20270101_211514`):**
  - Cold boot: **`50.3 s`** | Idle ActiveUsed: **`70.41 MB`** (`199.59 MB` headroom) | Idle PSS: **`94.9 MB`** | Stress ActiveUsed: **`78.67 MB`** | Stress PSS: **`100.74 MB`** | `LMK_KILLS=0`.
  - Launch latency: `Settings: 1,492 ms`, `Phone: 2,576 ms`, `Calculator: 1,512 ms`, `Launcher: 0 ms`.
  - Crashes: **`fatal=0`**, **`anr=0`**, **`native=0`**, **`strict=0`**, **`systemui=0`** (`6` pre-existing hw log loops).
