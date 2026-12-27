# Milestone 4.0 (Pre-M4) — Relocated Repo-Bridge Verification & Empty Quick Settings Fix

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were untouched.

## 1. Relocated Emulator Repo-Bridge Verification

`scripts\_emulator_repo.ps1` (`Resolve-EmulatorScript`) resolved all companion scripts in `..\tassve-emulator\scripts\`:
- `launch_emu.ps1` -> `C:\Users\Un9\Desktop\GT-S5570I\tassve-emulator\scripts\launch_emu.ps1`
- `stop_emu.ps1` -> `C:\Users\Un9\Desktop\GT-S5570I\tassve-emulator\scripts\stop_emu.ps1`
- `checkpoint_avd.ps1` -> `C:\Users\Un9\Desktop\GT-S5570I\tassve-emulator\scripts\checkpoint_avd.ps1`

Live boot/ADB/shutdown verification succeeded: `emulator-5554 device`, `sys.boot_completed=1`, `uid=0(root)`, clean shutdown with `ORPHAN_EMU=NONE`.

## 2. Reproduce -> Diagnose -> Root Cause

### Live Baseline Observations
- Screenshots: `..\artifacts\screenshots\m4_0_shade_before.png`, `..\artifacts\screenshots\m4_0_qs_before.png`
- `uiautomator dump` of expanded shade showed `settings_button_holder` (`[207,0][240,37]`) completely empty with no child `settings_button` (`ImageView`).
- `service call statusbar 3` (`expandSettingsPanel`) did not expand Quick Settings.

### SystemUI.apk Disassembly & Live Database Check
Disassembled `SystemUI.apk` (`apktool 2.12.1` + `baksmali 3.0.10`):
- `res/values/bools.xml`: `config_hasSettingsPanel=true`, `config_hasFlipSettingsPanel=true`, `quick_settings_show_rotation_lock=false`.
- `PhoneStatusBar$2.onChange()` reads `Settings.Secure.getIntForUser(cr, "user_setup_complete", 0, mCurrentUserId)`.
- When `mUserSetup == false`:
  - `mSettingsButton.setVisibility(...)` hides the Quick Settings flip button in `status_bar_expanded_header.xml`.
  - `mSettingsPanel.setEnabled(false)` disables the Quick Settings panel.
  - Both `switchToSettings()` and `animateExpandSettingsPanel()` return early without opening Quick Settings.
- Live `settings.db` check confirmed:
  - `global.device_provisioned = 1`
  - **`secure.user_setup_complete = 0`**

### Exact Root Cause
The API 19 SDK emulator image ships with `secure.user_setup_complete = 0`, which causes AOSP KitKat `PhoneStatusBar` to treat user setup as incomplete, hiding the Quick Settings flip button and blocking Quick Settings expansion entirely.

## 3. Minimal Root-Cause Fix

- Patch script: [patches/m4_0/01_fix_quick_settings.ps1](../patches/m4_0/01_fix_quick_settings.ps1) (safety-gated via `Assert-ModSlotAllowed`).
- Rollback script: [patches/m4_0/rollback_m4_0.ps1](../patches/m4_0/rollback_m4_0.ps1).
- Backup: `..\artifacts\backups_m4_0\data\data\com.android.providers.settings\databases\settings.db` (`69,632 B`, SHA-256 `2290ACC5721646A1E92671164D562E8E8BDE0B4448CAF815C6C0FE497F1F5A04`) with `manifest.json`.
- Fix: update `content://settings/secure` row `user_setup_complete` from `0` to `1` (no `SystemUI.apk` smali/XML edits needed).

## 4. Verification Results

- **After screenshots:** `..\artifacts\screenshots\m4_0_shade_after.png` (flip button restored in header at `[207,0][240,37]`) and `..\artifacts\screenshots\m4_0_qs_after.png` (`3x3` Quick Settings panel cleanly rendered at `240x320`).
- **8 live Quick Settings tiles verified in `uiautomator dump` (`23,095 B`):**
  1. `Owner` (`[0,36][78,119]`)
  2. `Brightness` (`[81,36][159,119]`)
  3. `Settings` (`[162,36][240,119]`)
  4. `Wi-Fi Off` (`[0,122][78,205]`)
  5. `Android` / 3G signal (`[81,122][159,205]`)
  6. `Charging, 50%` (`[162,122][240,205]`)
  7. `Airplane mode` (`[0,208][78,291]`)
  8. `Location Off` (`[81,208][159,291]`)
- **Cold-boot persistence:** Confirmed `user_setup_complete|1` persists in `settings.db` after full cold reboot.
- **Boot & interaction logcat health:** `FATAL EXCEPTION=0`, `ANR in=0`, `Native crash=0`, `NullPointerException=0`, `Resources$NotFoundException=0`, `ActivityNotFoundException=0`.
- **RAM / disk sanity:** `Total RAM: 339,048 kB`, `Free RAM: 262,387 kB`, `Used RAM: 114,399 kB` (`95,743 kB` used PSS). `/system: 190.4M used / 351.5M free`. `/data: 45.0M used / 132.0M free`.
- **Observed emulator note:** `vold`/`MountService` briefly looped on `/storage/sdcard` mount attempts during the first session (I/O error on `/sdcard`); `/system` and `/data` were unaffected.
- **Cleanup & integrity:** `ORPHAN_EMU=NONE`, `..\artifacts\work\` removed, stock `legacy-sdk` API 19 `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
