# Milestone 4.7C — Pixel Settings, Wallpaper & Style, M3 Switches & Global Dialog Overhaul

Executed on 2026-12-29 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

Scope covered `TassVESettings`, `TassVEStyle`, `TassVEFiles`, `TassVEMessages`, and `framework-res.apk` Holo dialogs (pure zero-dependency API 19 Java; Phone, Call Screen, Clock, and Calculator remain for M4.7D).

## Changes

1. **Material 3 Animated Switches & Scroll-Reset Fix:**
   - Added `M3Switch.java` to both [TassVESettings](../patches/m4_6b/settings_src/src/com/tassve/settings/M3Switch.java) and [TassVEStyle](../patches/m4_4/style_src/src/com/tassve/style/M3Switch.java): rounded pill track (outlined `#49454F` when off, solid accent when on), animated sliding circular thumb (small with subtle `×` glyph when off, larger `#381E72`/on-accent with crisp checkmark when on), `220ms` spring/decelerate slide.
   - Replaced all `"ON"/"OFF"` text pills in Settings and Wallpaper & Style.
   - Fixed the scroll-reset bug: toggling any switch or setting updates only that view's state/subtitle in place without rebuilding the layout or resetting `ScrollView` `scrollY`. `StyleActivity` builds swatches, pills, and toggle rows once and updates colors/states in place. `SettingsActivity.renderKeepScroll()` preserves `scrollY` across theme broadcasts and `onResume()`.
2. **Wallpaper & Style Cleanup & Wallpaper Picker Handoff:**
   - Removed the obsolete `"Home clock widget"` option from `StyleActivity` and the `SettingsActivity` style fallback (clock is now an independent movable widget on Home).
   - Placed a prominent `"Change wallpaper"` button at the top of Wallpaper & Style right below the live scalloped clock preview, launching `com.tassve.launcher/.WallpaperPickerActivity`.
3. **Zero `AlertDialog.Builder` & Global M3 Dialogs:**
   - Removed every `AlertDialog.Builder` call and import from `TassVESettings`, `TassVEStyle`, `TassVEFiles`, and `TassVEMessages` (verified: 0 code references remaining).
   - Added compact zero-dependency `M3Dialog.java` helpers providing `28dp` rounded dark (`#211F26`) bottom sheets and centered confirmation/input/info dialogs with zero Holo divider bars, custom Canvas radio/checkbox rows, M3 pill action buttons, and smooth scale+fade / slide-up entrances.
   - Added [patch_fw_dialogs.py](../patches/m4_7c/patch_fw_dialogs.py) to patch `framework-res.apk`:
     - Binary AXML edit on `res/layout/alert_dialog_holo.xml` hiding `titleDivider` (`0x01020271`) and `titleDividerTop` (`0x01020278`) (transparent background, `0dp` height, `visibility=gone`) and setting `buttonPanel` (`0x01020272`) `showDividers=0` (`7` AXML edits).
     - Replaced `dialog_{full,top,middle,bottom}_holo_dark.9.png` across `mdpi`/`hdpi`/`xhdpi` with `#211F26` rounded dark cards (valid `npTc` chunks, exact stock sizes) and made `dialog_divider_horizontal_holo_dark.9.png` transparent (`16` total replacements, `ZIP_STORED` `resources.arsc` 4-byte aligned).
4. **M3 Animations & Build Tooling Fix:**
   - Added tactile press-scale feedback (`1.0 -> 0.96/0.97`) on setting rows, pills, swatches, and dialog buttons.
   - Added Shared X-Axis slide+fade transitions (`210ms`) entering/exiting sub-screens in `SettingsActivity`.
   - Added animated `ArgbEvaluator` color transitions (`260ms`) in `StylePreviewView` and `StyleActivity`.
   - Fixed Windows command-line length overflow in [build_m4_6b_apk.ps1](../patches/m4_6b/build_m4_6b_apk.ps1) by packaging compiled classes into `classes.jar` before invoking `d8.bat`.

## Verification & Metrics

- **Built APKs (all under caps):**
  - `TassVEStyle.apk`: `33,253 B` (`32.5 KB`, DEX `41,732 B`, cap `100 KB`, SHA-256 `D79BE2D886DE...`)
  - `TassVESettings.apk`: `55,105 B` (`53.8 KB`, DEX `67,228 B`, cap `120 KB`, SHA-256 `4A2896216B0A...`)
  - `TassVEFiles.apk`: `42,891 B` (`41.9 KB`, DEX `41,704 B`, cap `100 KB`, SHA-256 `61D1E3E7A66C...`)
  - `TassVEMessages.apk`: `29,802 B` (`29.1 KB`, DEX `25,324 B`, cap `120 KB`, SHA-256 `46E4C925FAFC...`)
  - `framework-res.apk`: `11,022,741 B` (`arsc_mod4=0`, `axml_edits=7`, `repls=16`)
- **Cold reboot:** `56.8 s` (`sys.boot_completed=1`).
- **Cold launch times (cached dalvik, after `am force-stop`):**
  - `TassVESettings`: `1,152 ms` (`< 1.5s`)
  - `TassVEStyle`: `1,291 ms` (`< 1.5s`)
- **Memory PSS:** `TassVESettings` + `TassVEStyle` total `4,910 KB` (~`4.8 MB`).
- **Stability:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** Pre-M4.7C backup (24 source files + SHA-256 manifest + 5 live guest APKs) in `..\artifacts\backups_m4_7c\`; rollback via [rollback_m4_7c.ps1](../patches/m4_7c/rollback_m4_7c.ps1).
- **Live proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7c_settings_home.png`, `m4_7c_settings_network.png`
  - `m4_7c_style_top.png`, `m4_7c_style_lavender.png`
  - `m4_7c_style_scrolled_before.png`, `m4_7c_style_scrolled_after.png`, `m4_7c_style_toggled_midscroll.png`
  - `m4_7c_wp_picker.png`, `m4_7c_m3_dialog_reset.png`, `m4_7c_files.png`

## Follow-Up Fixes (Rebuilt System M3 AlertDialog, Pixel Dialog Rows & Live Animation Scales)

1. **System `AlertDialog` Framework Rebuilt to Material 3:**
   - Upgraded [patch_fw_dialogs.py](../patches/m4_7c/patch_fw_dialogs.py) to rebuild Android's core system `AlertDialog` inside `framework-res.apk` (so every app — ours, stock, and 3rd-party — calling standard `AlertDialog.Builder` gets genuine Pixel M3 dialogs):
     - `dialog_{full,top,middle,bottom}_holo_dark.9.png` across `mdpi`/`hdpi`/`xhdpi`: `28dp` rounded `#2B2930` surface, zero harsh border, valid `npTc` stretch regions.
     - `res/layout/alert_dialog_holo.xml`: `titleDivider` (`0x01020271`) and `titleDividerTop` (`0x01020278`) hidden (`0dp`, transparent, `gone`), `buttonPanel` (`0x01020272`) `showDividers=0` (zero divider lines around buttons; `10` AXML edits).
     - `dialog_divider_horizontal_holo_dark/light.9.png` and `list_divider_holo_dark.9.png`: transparent.
     - `btn_radio_{on,off}*_holo_dark.png` and `btn_check_{on,off}*_holo_dark.png`: crisp Pixel Lavender (`#D0BCFF`) M3 controls.
     - `res/anim/dialog_enter.xml` and `dialog_exit.xml`: M3 scale+fade (`0.88->1.0` / `1.0->0.92`, `4` edits).
     - Output: `FW_DIALOGS_M3_OK axml_edits=10 anim_edits=4 repls=60 size=11061342 arsc_mod4=0`.
   - Polished [M3SheetHelper.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/M3SheetHelper.java) (`#2B2930` surface, compact row padding, `24px` circular tinted icon badges).
2. **Multi-Pill Rows Replaced with Pixel Settings Dialog Rows:**
   - Replaced cramped multi-pill rows in `StyleActivity` (`Icon shape`, `Dock & drawer tint`, `Animation speed`) and `SettingsActivity.renderStyle()` (`Icon shape`, `Lockscreen clock style`) with clean Title + subtitle rows opening the rebuilt system `AlertDialog`.
   - Updated `Settings` `M3Dialog.java` to delegate directly to the rebuilt system `AlertDialog` with accent flat text action buttons (`TassVESettings.apk` shrank from `55,105 B` to `51,009 B`).
3. **Live Animation Scale Fix (`0x`, `0.5x`, `1.0x`, `2.0x`):**
   - Root cause: neither `TassVEStyle` nor `TassVESettings` declared `android.permission.SET_ANIMATION_SCALE`, and `Settings.Global.putFloat(...)` alone does not update `WindowManagerService` in memory on KitKat.
   - Added `android.permission.SET_ANIMATION_SCALE` to both manifests (verified granted via `dumpsys package`).
   - Added `applyLiveAnimScale(float)` calling `IWindowManager.setAnimationScales(new float[] { s, s, s })` via `ServiceManager.getService("window")` in both `StyleStore` and `SettingsStore`.
   - Verified `0.0 / 0.5 / 1.0 / 2.0` live (`settings get global` reports exact `0.0`, `0.5`, `1.0`, `2.0`).

### Follow-Up Verification
- **Built APKs:** `TassVEStyle.apk` `33,253 B` (`32.5 KB`), `TassVESettings.apk` `51,009 B` (`49.8 KB`), `TassVELauncher.apk` `142,256 B` (`138.9 KB`), `framework-res.apk` `11,061,342 B`.
- **Cold reboot:** `58.4 s`.
- **Stability:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `lmk=0`.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Proof screenshots:** `m4_7c_fix_style_top.png`, `m4_7c_fix_style_rows.png`, `m4_7c_fix_wp_choose_sheet.png`, `m4_7c_fix_rebuilt_alert_radio.png`, `m4_7c_fix_rebuilt_alert_confirm.png`, `m4_7c_fix_rebuilt_alert_radio_v2.png`.
