# Milestone 4.7D — Ground-Up Pixel Material 3 Essential Apps (In-Call, Phone, Clock & Calculator)

Executed on 2026-12-29 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

## Summary

Overhauled the live Android In-Call Screen (`com.android.dialer/com.android.incallui.InCallActivity` inside `Dialer.apk`), `TassVEPhone.apk`, `TassVEClock.apk`, and `TassVECalculator.apk` in authentic Google Pixel Material 3 (pure zero-dependency API 19 Java, Google Sans Flex, Material Symbols Rounded 24px SVGs rasterized via `resvg-py`, live `com.tassve.ACTION_THEME_CHANGED` reactive, respecting live `Settings.Global` animation scales), plus motion parity on `TassVEContacts.apk` and `TassVEMessages.apk`.

### 1. Pixel M3 In-Call Screen (`Dialer.apk` — `patches/m4_7d/`)
- Identified active call host via live `888` call + `dumpsys activity top`: `com.android.dialer/com.android.incallui.InCallActivity` (`CallCardFragment`, `CallButtonFragment`, `DialpadFragment`).
- Preserved original `META-INF`, `AndroidManifest.xml`, and `classes.dex` byte-for-byte via `repack_preserve.py` so 100% of telephony/RIL audio & call controls remain intact.
- Rebuilt layouts (`incall_screen.xml`, `call_card.xml`, `primary_call_info.xml`, `secondary_call_info.xml`, `call_button_fragment.xml`, `dtmf_twelve_key_dialer_view.xml`, `dialpad_incall.xml`, `dialpad_key_incall.xml`) and selectors with crisp `resvg-py` Material Symbols assets (`patches/m4_7d/gen_incall_assets.py`):
  - Seamless `#121116` dark surface extending under translucent status bar (zero full-width red bar, zero black bottom strip, zero stretched avatar).
  - Centered `64px` circular tonal avatar (`#24222D` + `#3A3746` ring + `#D0BCFF` glyph), bold caller name/number, lavender live call timer pill.
  - Symmetric 3+2 grid of `36px` circular tonal action pills (`#24222D` off / `#D0BCFF` active with `#381E72` glyph): `Keypad`, `Mute`, `Speaker`, `Hold`/`Swap`, `Add`/`Merge`, with balanced icon padding and concise labels.
  - Inline in-call DTMF dialpad overlay with rounded `#1D1B24` pill display and crisp tonal pill keys with T9 letters.
  - Centered rounded red Hang-up pill (`#EA4335` normal / `#C5221F` pressed).

### 2. Phone (`TassVEPhone.apk` — `patches/m4_6b/phone_src/`)
- Fixed dialpad number clipping completely at `240x320`: auto-sizing digits (`21.5px` down to `13px`) inside a `HorizontalScrollView` (`includeFontPadding=false`), drag handle pill, balanced `34px` pill keys with crisp digits + T9 letters.
- Added smooth M3 animations respecting live `animScale`: slide+fade dialpad bottom sheet + FAB morph, tactile key/row/FAB press-scale ripples, sliding bottom-nav indicator pill, and Shared X-Axis tab transitions.

### 3. Clock (`TassVEClock.apk` — `patches/m4_6b/clock_src/`)
- Fixed Timer button clipping completely at `240x320` across both Timer modes:
  - **Custom Timer setup:** Pixel-style `00h 00m 00s` right-to-left shift numeric keypad (`1..9`, `00`, `0`, backspace) + accent Start pill.
  - **Running/Paused Timer:** `110px` circular accent progress ring, explicit-width centered `h:mm:ss` / `mm:ss` digits + total subtitle, `Delete`, `+1:00`, `Reset`, and morphing width/radius Pause/Resume FAB.
- Replaced legacy Holo Add/Edit Alarm popup with custom frameless **Pixel Material 3 Time Picker** (`M3TimePickerDialog.java`): full-width `#211F26` rounded dialog, dual interactive `HH : MM` pills, `AM`/`PM` tonal toggle (12h/24h aware), interactive touch/drag `M3ClockDialView`, 7 day-of-week circular chips, label input, right-aligned `Cancel`/`OK` (plus M3 delete confirm).
- Added animated `M3Switch.java`, expandable/collapsible alarm cards with rotating chevron, sliding bottom-nav active pill, Shared X-Axis tab transitions, and tactile press ripples across all tabs.

### 4. Calculator (`TassVECalculator.apk` — `patches/m4_6b/calc_src/`)
- Fixed expression & live preview clipping completely: auto-sizing `HorizontalScrollView` on **both** expression (`34px`) and preview (`20px`) rows with `includeFontPadding=false`, keeping `History` icon+label cleanly visible under the translucent status bar.
- Added tactile press-scale ripples on every circular key, smooth expression-to-result slide/scale transition on `=`, animated collapsible scientific strip with rotating chevron, and custom M3 rounded History dialog.

### 5. Motion Parity (`TassVEContacts.apk` & `TassVEMessages.apk`)
- Added live `Settings.Global` animation-scale reading, tactile press-scale ripples, oval press selectors, and Shared X-Axis transitions on list/detail & conversation/thread navigation.
- Set `@color/surface_window` (`#FF121116`) window background across all 5 TassVE apps to eliminate cold-launch black flash.

## Verification & Metrics

- **Built APKs (all under size caps):**
  - `Dialer_m4_7d.apk` — `1,657,173 B` (original `1,652,017 B`, `arsc_mod4=0`, 44 assets, 14 XMLs replaced, 10 new drawables/PNGs)
  - `TassVEPhone.apk` — `34,323 B` (`33.5 KB`)
  - `TassVEClock.apk` — `54,868 B` (`53.6 KB`, idle PSS `2,720 KB` / `2.66 MB`)
  - `TassVECalculator.apk` — `29,411 B` (`28.7 KB`)
  - `TassVEContacts.apk` — `30,038 B` (`29.3 KB`)
  - `TassVEMessages.apk` — `29,802 B` (`29.1 KB`)
- **Benchmark (`m4_7d_pixel_essential_apps_20261229_135236`):**
  - Cold boot: **`45.6 s`** (`sys.boot_completed=1`)
  - Idle ActiveUsed: **`70.88 MB`** (`199.12 MB` headroom vs 270 MB cap); Total PSS: **`95.69 MB`** (`174.31 MB` headroom)
  - Post-stress ActiveUsed: **`80.74 MB`**; Total PSS: **`101.55 MB`**; LMK kills: **`0`**
  - Launch latency: `Settings: 1,079 ms`, `Phone: 1,750 ms`, `Calculator: 1,153 ms`, `Launcher: 0 ms`
  - `/system` used/free: **`167.2M` / `374.7M`**
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops)
  - TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** Pre-M4.7D APKs + source trees + SHA-256 manifest (35 files) in `..\artifacts\backups_m4_7d\`; rollback via [rollback_m4_7d.ps1](../patches/m4_7d/rollback_m4_7d.ps1).
- **Live proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7d_incall_888.png`, `m4_7d_incall_dtmf.png`
  - `m4_7d_phone_dialpad.png`
  - `m4_7d_clock_alarm_picker.png`, `m4_7d_clock_timer_keypad.png`, `m4_7d_clock_timer_running.png`
  - `m4_7d_calc_long.png`
