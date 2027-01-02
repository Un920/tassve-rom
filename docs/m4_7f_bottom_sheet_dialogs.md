# Milestone 4.7F — System-Wide Pixel Bottom-Sheet Dialog Framework

Executed on 2027-01-02 strictly against `tassve_kk_mod` (`emulator-5554`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, host `Android\Sdk`, and physical device `52037214fa0114c3` were untouched.

## Summary

Transformed Android's core `AlertDialog` / `AlertActivity` framework (`framework-res.apk` + `framework2.jar` `AlertController`) and unified SystemUI and TassVE app modals into flush Pixel Material 3 bottom sheets matching the `Set wallpaper` sheet:

1. **`framework-res.apk` ([patch_fw_sheets.py](../patches/m4_7f/bottom_sheets/patch_fw_sheets.py)):**
   - Recompiled 4 layouts with `aapt.exe` (API 19) and remapped all `0x7f` IDs to exact KitKat internal `0x01XXXXXX` IDs (`0` `0x7f` refs remaining): `alert_dialog_holo.xml`, `select_dialog_item_holo.xml`, `select_dialog_singlechoice_holo.xml`, `select_dialog_multichoice_holo.xml`.
   - Recompiled `dialog_enter.xml` (slide-up + fade, `decelerate_quint` / `decelerate_cubic`, `260ms`) and `dialog_exit.xml` (slide-down + fade, `accelerate_cubic` / `accelerate_quad`, `190ms`), scaled automatically by `WindowManager` animation scales.
   - Rebuilt `dialog_{full,top,middle,bottom}_holo_dark.9.png` across `mdpi`/`hdpi`/`xhdpi` as borderless `#1E1C24` sheets (`25dp` rounded TOP corners, `0dp` flat bottom corners). Kept divider 9-patches transparent.
   - Output: `11,049,145 B`, `xmls=6`, `repls=27`, `arsc_mod4=0`.

2. **`framework2.jar` ([PixelAlertSheetHelper.java](../patches/m4_7f/bottom_sheets/fw2_src/com/android/internal/app/PixelAlertSheetHelper.java), [patch_fw2_smali.py](../patches/m4_7f/bottom_sheets/patch_fw2_smali.py)):**
   - Hooked `AlertController.installContent()` in `framework2.jar` (registers `4->8`, `methods=9700/65535`, `fields=10069/65535`, `587,610 B`).
   - Anchors all `AlertDialog` windows to `Gravity.BOTTOM | Gravity.FILL_HORIZONTAL`, `MATCH_PARENT` width, `WRAP_CONTENT` height with `80%` max-height cap so tall lists scroll cleanly with visible top scrim.
   - Applies unified `#1E1C24` (`25dp` top, `0dp` bottom) surface, zero side margins, centered `32dp x 3dp` `#5E5A68` drag handle, and swipe-down-to-dismiss on the grip/header (with velocity + distance thresholds and cancelability check).
   - Styles list rows into `#2B2933` `16dp` rounded tonal option cards with `6dp` transparent spacing.
   - Replaces hardcoded lavender radio/checkbox drawables with pure-`Canvas` `PixelChoiceDrawable`, dynamically tinted from `Settings.System` `tassve_accent_color` / `tassve_accent_on_color`.
   - Styles right-aligned action buttons as M3 pills: filled accent primary pill (`accentOn` text) + tonal `#2B2933` cancel/neutral pills (`accent` text), zero legacy divider lines.
   - Polishes `EditText` fields inside `customPanel` with rounded `#2B2933` (`14dp`) containers and `SOFT_INPUT_ADJUST_RESIZE`.

3. **SystemUI & TassVE App Modal Unification:**
   - **SystemUI** (`PixelShadeView.java`, `PixelRecentsView.java`): converted Wi-Fi Quick Dialog, Bluetooth Quick Dialog, QS Tile Editor, and Recents App Options modal to flush `#1E1C24` bottom sheets with drag handle, swipe-down-to-dismiss, and slide-up/down M3 Emphasized animations respecting live animation scale (`1,364,300 B`, `arsc_mod4=0`).
   - **Settings** (`M3Dialog.java`) & **Style** (`StyleActivity.java`, `M3Dialog.java`): removed button text color overrides that masked `accentOn` on filled primary pills; delegated `Style` confirm dialog to `AlertDialog.Builder`.
   - **Files** (`M3Dialog.java`), **Messages** (`M3Dialog.java`), **Calculator** (`CalculatorActivity.java`), **Gallery** (`GalleryTheme.java`), **Clock** (`M3TimePickerDialog.java`): delegated standard dialogs to `AlertDialog.Builder`; converted Clock's custom time-picker dialog to flush `#1E1C24` bottom sheet.
   - **Launcher** (`M3SheetHelper.java`): aligned tokens (`#1E1C24`, `25dp` top / `0dp` bottom, flush `0` margins, `#5E5A68` drag handle + swipe-down-to-dismiss, `#2B2933` `16dp` cards, dynamic accent badge alpha replacing hardcoded lavender).
   - **Contacts** (`ContactsActivity.java`, `ContactsSettingsActivity.java`) & **Phone** (`PhoneActivity.java`, `PhoneSettingsActivity.java`): updated custom modal helpers to flush `#1E1C24` bottom sheets. Fixed `keytool` stderr handling in `patches/m4_7d2/build_phone.ps1`.

## Built Artifacts

| Artifact | Size | Notes |
| --- | --- | --- |
| `framework-res.apk` | `11,049,145 B` | `xmls=6`, `repls=27`, `arsc_mod4=0` |
| `framework2.jar` | `587,610 B` | `methods=9700/65535`, `fields=10069/65535` |
| `SystemUI.apk` | `1,364,300 B` | `methods=4770/65535`, `arsc_mod4=0` |
| `TassVELauncher.apk` | `150,937 B` (`147.4 KB`) | DEX `154,952 B` |
| `TassVESettings.apk` | `201,921 B` (`197.2 KB`) | DEX `296,800 B` |
| `TassVEStyle.apk` | `33,253 B` (`32.5 KB`) | DEX `42,216 B` |
| `TassVEContacts.apk` | `101,861 B` (`99.5 KB`) | DEX `137,448 B` |
| `TassVEMessages.apk` | `29,887 B` (`29.2 KB`) | DEX `26,580 B` |
| `TassVEPhone.apk` | `71,995 B` (`70.3 KB`) | DEX `85,668 B` |
| `TassVEFiles.apk` | `68,629 B` (`67.0 KB`) | DEX `77,472 B` |
| `TassVEClock.apk` | `76,022 B` (`74.2 KB`) | DEX `98,120 B` |
| `TassVECalculator.apk` | `90,308 B` (`88.2 KB`) | DEX `59,536 B` |
| `TassVEGallery.apk` | `106,104 B` (`103.6 KB`) | DEX `134,072 B` |

## Verification & Safety

- **Cold reboot:** `139.9 s` (`sys.boot_completed=1`, first boot dalvik rebuild for `framework2.jar` + SystemUI + 10 APKs).
- **Dynamic Coral accent proof** (`#FFB4AB` / `#5F1412`): zero stale lavender across all dialogs.
- **Swipe-down-to-dismiss:** verified on live confirmation dialog (`mCurrentFocus` transitioned from dialog `Window{b22f1c70}` back to `StyleActivity` `Window{b21519a0}`).
- **Crash audit:** `fatal=0`, `anr=0`, `native=0`, `strict=0`, `sysui_died=0` (`tombstone_*` files pre-date this run from `2027-01-01 12:31`).
- **Proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7f_single_choice.png` — `Dock & drawer tint` single-choice bottom sheet with Coral radio button & tonal Cancel pill
  - `m4_7f_confirm.png` — `Reset style defaults?` confirmation bottom sheet with tonal Cancel + filled Coral Reset pills
  - `m4_7f_text_input.png` — `TassVEFiles` `New folder` text-input bottom sheet with rounded `#2B2933` field + Coral Create pill
  - `m4_7f_sysui_sheet.png` — SystemUI `Edit Quick Settings` bottom sheet with Coral peek dots, arrows & Done pill
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** `..\artifacts\backups_m4_7f\bottom_sheets\` (`13` live binaries + `15` source files + `manifest.json`), rollback via [rollback_m4_7f_bottom_sheets.ps1](../patches/m4_7f/rollback_m4_7f_bottom_sheets.ps1).
