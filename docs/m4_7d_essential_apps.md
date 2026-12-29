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

## M4.7D-2 Follow-Up — Authentic Google Pixel Clock Replica (`TassVEClock.apk`, `71,926 B` / `70.2 KB`)

Addressed all 4 real-device Clock defects by modeling `TassVEClock` directly on Google Pixel Clock (Material 3 / Expressive 8.1+) and MDC-Android `ClockHandView` / `ClockFaceView` patterns (plus AOSP DeskClock `AlarmManager` + `fullScreenIntent` flow):
1. **Full-Screen Alarm Alert & M3 Notifications** (`AlarmAlertActivity.java`, `AlarmKlaxon.java`, `AlarmReceiver.java`) — alarms now wake the screen and launch `AlarmAlertActivity` (`FLAG_SHOW_WHEN_LOCKED | FLAG_DISMISS_KEYGUARD | FLAG_TURN_SCREEN_ON | FLAG_KEEP_SCREEN_ON`) directly over locked `Keyguard` or any foreground app, with pulsing halo, big digital clock, label, looping `STREAM_ALARM` audio + vibration, **`Snooze · 10m`** (reschedules via `AlarmManager.setExact`), and red **`Stop`** pill. Replaced legacy blue-square small icon & grey X dismiss action with crisp `resvg-py` monochrome `stat_notify_alarm`, `ic_notif_snooze`, and `ic_notif_stop`.
2. **Ringless M3 Expressive Stopwatch** (`ClockActivity.java`) — removed the filling progress ring completely; replaced with Google Clock 8.1+ large digital readout card, stacked labeled buttons (`Start` / `Pause` / `Resume` / `Lap` / `Reset`), structured block lap cards (`#N`, `+delta`, `total`), and `66ms` ARMv6-friendly tick.
3. **Quick Timers + Background Timer Expiry Alert** (`TimerStore.java`, `TimerReceiver.java`, `TimerAlertActivity.java`) — Timer tab now opens to a 3x2 **Quick timers** grid (`1m`, `5m`, `10m`, `15m`, `30m`, `1h`) with a `+` squircle FAB launching the `00h 00m 00s` custom keypad sheet. Active timers persist in `SharedPreferences`, schedule exact `AlarmManager.setExact(RTC_WAKEUP)` expiry, show an ongoing M3 notification (`Pause`/`Resume`, `+1:00`, `Delete`) when leaving the app, and launch full-screen `TimerAlertActivity` (negative overtime counter, pulsing coral halo, looping alarm sound/vibe, `+1:00` & `Stop` pills) even when locked or inside another app.
4. **Animated Radial Time Picker** (`M3TimePickerDialog.java`) — added MDC-style shortest-path angular `ValueAnimator`, simultaneous 24h inner/outer radius interpolation, selector thumb pulse on press/release, and cross-fade + scale swap between Hour and Minute faces.

- **M4.7D-2 Verification (`m4_7d2_pixel_clock_replica_20261229_165318`):**
  - Cold boot: `62.4 s` | Idle ActiveUsed: **`68.9 MB`** (`201.1 MB` headroom) | Idle Total PSS: **`91.17 MB`** (`178.83 MB` headroom) | Stress ActiveUsed: `80.32 MB` | Stress PSS: `103.05 MB` | `LMK_KILLS=0`.
  - Launch: `Settings: 1,444 ms`, `Phone: 1,714 ms`, `Calculator: 1,239 ms`, `Launcher: 0 ms`.
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops).
  - Live lockscreen test: `BEFORE_ALARM=Keyguard` -> `OVER_LOCK_FOCUS=com.tassve.clock/.AlarmAlertActivity`.
  - Backup of pre-M4.7D-2 Clock sources: `..\artifacts\backups_m4_7d2\`.
  - Proof screenshots (`..\artifacts\screenshots\`): `m4_7d2_stopwatch.png`, `m4_7d2_timer_presets.png`, `m4_7d2_timer_running.png`, `m4_7d2_timer_alert.png`, `m4_7d2_alarm_alert.png`, `m4_7d2_alarm_notif.png`, `m4_7d2_alarm_picker_min.png`.
  - Safety: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).

## M4.7D-3 Follow-Up — Live Timer Notification, Wheel Picker, Smooth Alarm Cards & Screen-Off Wake (`TassVEClock.apk`, `80,343 B` / `78.5 KB`, SHA-256 `53ACF0DFEACE`)

Fixed 4 real-device Clock defects reported after M4.7D-2:
1. **Live Unclipped Timer Notification** (`res/layout/notif_timer.xml`, `res/drawable/notif_{badge,pill}_bg.xml`, `TimerTickService.java`, `TimerStore.java`, `TimerReceiver.java`) — replaced standard 3-action KitKat notification (which truncated to `Pa...` / `+1:...` / `De...` and froze outside the app because API 19 `Chronometer` only counts up) with a custom `RemoteViews` layout using `tassve_notif_*` IDs (so SystemUI `MiniPixelController` does not rewrite it). Full-width equal-weight pill buttons (`Pause`/`Resume`, themed `+1:00`, coral `Stop`); expired state hides toggle and shows coral `Time's up` + `00:00` + `+1:00`/`Stop`. A lightweight `START_NOT_STICKY` `TimerTickService` updates the countdown on exact 1s boundaries only while running and `pm.isScreenOn()` (resuming via `ACTION_SCREEN_ON`, stopping itself immediately on pause/reset/stop/expiry).
2. **Scroll-Wheel Custom Timer Picker** (`M3WheelPicker.java`, `ClockActivity.java`) — replaced the `00h 00m 00s` numpad overlay with 3 circular-wrap `Canvas` + `Scroller` vertical scroll wheels (`HOURS` `00..23`, `MIN` `00..59`, `SEC` `00..59`, default `00:05:00`, fling/snap physics, tap-step ±1, haptics, dedicated header row above the wheel card) plus rounded `Cancel` and `Start` pills (auto-disabled at `00:00:00`).
3. **Zero Black-Corner Artifacts & Smooth In-Place Alarm Expansion** (`M3PillView.java`, `ClockActivity.java`, `AlarmAlertActivity.java`, `TimerAlertActivity.java`) — replaced `View.animate().scale()` + `StateListDrawable` pills (which left `#000000` dirty-rect corner boxes under API 19 `-gpu off` software rendering) with pure-`Canvas` `M3PillView` (animated color blend + `1.4px` press inset + `onMeasure()` support). Removed `attachPressScale` from Alarm cards and replaced `refreshAlarms()` rebuilds on expand/collapse, switch toggle, and day-chip toggle with in-place `ValueAnimator` height + alpha + rotating chevron animation. Also expanded alert pulsing-halo wrapper from `68px` to `78px` to eliminate bottom-edge clip at `1.24x` pulse scale.
4. **Reliable Screen-Off & Lockscreen Wake-Up** (`AlarmWakeLock.java`, `AlarmReceiver.java`, `TimerReceiver.java`, `AlarmAlertActivity.java`, `TimerAlertActivity.java`) — replaced `PARTIAL_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP` (ignored on API 19) with a held `SCREEN_BRIGHT_WAKE_LOCK | ACQUIRE_CAUSES_WAKEUP | ON_AFTER_RELEASE` (max `60s`, gapless refresh on re-acquire, released on Stop/Snooze/`+1:00`/`onDestroy`) and moved `FLAG_SHOW_WHEN_LOCKED | FLAG_DISMISS_KEYGUARD | FLAG_TURN_SCREEN_ON | FLAG_KEEP_SCREEN_ON` before `super.onCreate()`.

- **M4.7D-3 Verification (`m4_7d3_clock_fixes_20261229_182236`):**
  - Cold boot: `60.3 s` | Idle ActiveUsed: **`72.38 MB`** (`197.62 MB` headroom) | Idle Total PSS: **`94.16 MB`** (`175.84 MB` headroom) | Stress ActiveUsed: **`78.28 MB`** | Stress PSS: **`100.90 MB`** | `LMK_KILLS=0`.
  - Launch: `Settings: 1,550 ms`, `Phone: 1,456 ms`, `Calculator: 1,100 ms`, `Launcher: 0 ms`.
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (`8` pre-existing emulator hw log loops).
  - Live Timer notification tick & lifecycle: `07:49` → `07:44` outside app (`SVC_RUNNING=True` while active, `SVC_AFTER_STOP=False` after stop).
  - Live screen-OFF wake proofs (persisted in-guest, then pulled):
    - Alarm: `ALARM_BEFORE=mScreenOn=false` → `ALARM_AFTER=mScreenOn=true`, `ALARM_FOCUS=com.tassve.clock/.AlarmAlertActivity` (`m4_7d3_alarm_wake.png`).
    - Timer: `TIMER_BEFORE=mScreenOn=false` → `TIMER_AFTER=mScreenOn=true`, `TIMER_FOCUS=com.tassve.clock/.TimerAlertActivity` (`m4_7d3_timer_wake.png`).
    - *Test note:* QEMU1 Classic (`-engine classic -gpu off`) stalls host `adbd` transport after waking from `mScreenOn=false` (reproduced identically with plain `input keyevent 26` alone, without Clock receivers), so persisted guest logs + reboot retrieval were used to confirm completion.
  - Proof screenshots (`..\artifacts\screenshots\`): `m4_7d3_alarm_expanded.png`, `m4_7d3_timer_wheel.png`, `m4_7d3_timer_wheel_moved.png`, `m4_7d3_timer_started.png`, `m4_7d3_timer_notif_t1.png`, `m4_7d3_timer_notif_t2.png`, `m4_7d3_timer_expired_notif.png`, `m4_7d3_alarm_alert.png`, `m4_7d3_timer_alert.png`, `m4_7d3_alarm_wake.png`, `m4_7d3_timer_wake.png`.
  - Safety: `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).

## M4.7D-4 & M4.7D-5 Follow-Up — Authentic Pixel Material 3 Notifications & Wheel-Only Timer Tab

- **M4.7D-4 (`d441616`, `TassVEClock.apk`):** Removed custom `RemoteViews` (`notif_timer.xml`, `notif_badge_bg.xml`, `notif_pill_bg.xml`) so Clock ongoing & expired timer notifications flow through standard `Notification.Builder` and SystemUI's rounded `18dp` `mp_notif_card`. Removed quick timer preset grid and `+` FAB overlay from Timer tab so it opens directly to the 3-wheel selector (`HOURS` / `MIN` / `SEC`) + centered `Start` pill.
- **M4.7D-5 (`SystemUI_m4_7d5.apk` `1,329,842 B` `arsc_mod4=0` + `TassVEClock.apk` `76,022 B` `SHA256 2532239CAD85`):** Upgraded `MiniPixelController.styleNotificationRow()` in `SystemUI.apk` to match authentic Android 14/15 Pixel Material 3 notifications system-wide:
  - Dynamic Material You accent circle badge (`tassve_accent_color`) with `SRC_IN`-tinted dark glyph (`tassve_accent_on_color`), matching QS active tiles.
  - Stripped KitKat's oversized action icons, `action_divider`/`overflow_divider`, and `64dp` `minHeight` dead vertical voids.
  - Left-aligned borderless Google Sans Medium accent text actions (`weight=0`, `WRAP_CONTENT`, subtle press pill).
  - Updated `TimerStore.showOngoingNotification()` to lead with bold live countdown (`04:49` → `04:45`) as title, `Timer`/`Timer paused` subtitle, and 3 unclipped actions (`Pause`/`Resume`, `+1:00`, `Stop`).
  - Zero `AndroidRuntime:E` errors; proof screenshots: `m4_7d4_timer_tab.png`, `m4_7d5_timer_notif.png`, `m4_7d5_timer_notif_t2.png`, `m4_7d5_timer_expired_notif.png`, `m4_7d5_alarm_notif.png`.
