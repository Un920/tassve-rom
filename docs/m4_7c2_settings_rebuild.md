# Milestone 4.7C-2 — Ground-Up Pixel Material 3 Settings Rebuild

Executed on 2026-12-29 strictly against `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, and the host Android SDK were untouched.

## Summary

Rebuilt `TassVESettings.apk` (`/system/priv-app/`, pure zero-dependency API 19 Java, `106,129 B` / `103.6 KB`) from the ground up in authentic Google Pixel Material 3 (Android 15/16 grouped-card style) with **zero stock KitKat Holo fallbacks**.

### Modular Source Architecture (`patches/m4_6b/settings_src/`)
- `SettingsActivity.java` — Collapsing large Google Sans `"Settings"` headline transitioning smoothly into a compact top bar on scroll, rounded live Search pill (with clear button and clean top-bar swap when filtering), Shared X-Axis slide+fade transitions respecting live `animScale`, `com.tassve.ACTION_THEME_CHANGED` live receiver (in-place updates, zero scroll reset), and `onCreate`/`onNewIntent` routing for standard `android.settings.*` intents.
- `M3Ui.java` — Android 15/16 grouped-card builder (`#1D1B24` tonal containers, `20dp`/`15px` outer corners, `4dp`/`3px` inner corners, `2px` row gaps exposing `#121116` background, zero harsh borders/dividers), circular tinted category icon badges, tactile press-scale & rounded state-list ripples, compact live `StylePreviewView`.
- `M3Switch.java`, `M3SeekPill.java`, `M3Dialog.java` — Animated M3 switches respecting live `animScale`, thick full-height M3 capsule pill sliders (`28–30px` tall with leading icon, vertical thumb bar, trailing stop dot), and rebuilt system M3 `AlertDialog` helpers (actions, single/multi choice, confirm, text/password input, date/time pickers).
- `SearchIndex.java` — Instant live search across every category and sub-setting (jumping straight to the native M3 sub-screen).
- `NetworkPages.java` — **Network & internet** (Wi-Fi master switch + live scan/saved networks via `WifiManager`, connect/password/disconnect/forget dialogs, honest empty state when no `wlan0`, Mobile data, roaming, preferred 2G/3G, Airplane mode, Wi-Fi hotspot & USB tethering status) and **Connected devices** (Bluetooth master switch + live scan/paired devices via `BluetoothAdapter`, pair/forget, USB connection status).
- `DevicePages.java` — **Apps** (async-loaded list, `Apps`/`All apps` filter, search, real icons & sizes) + native M3 **App info** (Open, Force stop, Uninstall/Disable, Storage & Cache with Clear cache/Clear data, Permissions list), **Notifications** (behavior toggles, interactive Quick Settings Tile Editor with enable/disable & reorder up/down, Status Bar Icon Tuner), **Battery** (hero percentage pill card with smooth Canvas pill bar, charging/voltage/temp/health/tech, Battery saver switch, live RAM summary), and **Storage** (async `StatFs` M3 segmented usage bar across `/data`, `/system`, `/sdcard`, `/cache`, free; tappable breakdown; one-tap Clear cached data).
- `MediaDisplayPages.java` — **Sound & vibration** (Ring/Vibrate/Silent segmented pill updating in place, 4 thick pill sliders for Media/Call/Ring/Alarm, native `RingtoneManager` ringtone & notification pickers with live audio preview, 5 system sound/vibrate switches), **Display** (thick Brightness pill slider, Auto-rotate, Screen timeout, Font size live preview & selector calling `updatePersistentConfiguration`), **Lockscreen** (clock style, wallpaper dim/tint pill slider, owner info text), and **Wallpaper & style** (live preview, Change wallpaper -> exported `WallpaperPickerActivity`, 7 accent presets + Hex picker, Icon shape, Themed icons, Frosted drawer blur, Dock & drawer tint, Home search bar, Reset defaults).
- `SystemPages.java` — **Security** (Screen lock status/config, Unknown sources, Make passwords visible, Device administrators list), **System** hub, **Languages & input** (Locale picker via `updateConfiguration`, Keyboard picker, auto-caps/punct/replace toggles), **Date & time** (auto date/time/tz, 24h format, manual M3 Date/Time/Timezone pickers), **Developer options** (master switch, USB debugging, Stay awake, Show taps, live Window/Transition/Animator scales calling `IWindowManager.setAnimationScales(float[])`, Force GPU rendering, Disable HW overlays, Background process limit calling `setProcessLimit`), **Reset options** (network reset, app prefs reset, Mini Pixel defaults, factory reset double confirmation), and **About phone** (GT-S5570I, Android 4.4.4, Build number tap-7x unlock with countdown toast, `/proc/version`, live IPv4/MAC, 270 MB RAM profile, TLS 1.2 / 174 CAs).

### Assets & Intent Intercepts
- Expanded [gen_m4_6b_assets.py](../patches/m4_6b/gen_m4_6b_assets.py) with genuine Material Symbols Rounded 24px SVG paths rasterized via `resvg_py` (~40 crisp icons for `TassVESettings`).
- Registered `SettingsActivity` for 22 standard `android.settings.*` actions (including `APPLICATION_DETAILS_SETTINGS` with `scheme="package"`) and disabled the 16 competing legacy UI activities inside `com.android.settings` (leaving providers/services/receivers intact) via [apply_m4_7c2.ps1](../patches/m4_7c2/apply_m4_7c2.ps1).
- Key privileged permissions granted on `/system/priv-app/`: `SET_ANIMATION_SCALE`, `WRITE_SECURE_SETTINGS`, `SET_PROCESS_LIMIT`, `CHANGE_CONFIGURATION`, `FORCE_STOP_PACKAGES`, `DELETE_CACHE_FILES`, `SET_TIME`, `SET_TIME_ZONE`, `MASTER_CLEAR`.

## Verification & Metrics

- **Built APK:** `TassVESettings.apk` — `106,129 B` (`103.6 KB`, DEX `152,472 B`, SHA-256 `E0CA69DD57AE...`, under `120 KB` cap).
- **Benchmark (`m4_7c2_pixel_settings_rebuild_20261229_115556`):**
  - Cold boot: `48 s` (`sys.boot_completed=1`).
  - Idle ActiveUsed: `69.24 MB` (`200.76 MB` headroom vs 270 MB cap); Total PSS: `93.68 MB`.
  - Post-stress ActiveUsed: `78.56 MB`; Total PSS: `101.35 MB`; LMK kills: `0`.
  - `TassVESettings` PSS: `4,567 KB` (`~4.5 MB`).
  - Cold launch: `2,320 ms` (first post-boot cold launch, comparable to `Phone: 2,373 ms`); `1,559 ms` (cached-dalvik after `am force-stop`).
  - Crashes: `fatal=0`, `anr=0`, `native=0`, `strict=0`, `systemui=0` (8 pre-existing emulator hardware log loops; zero from `com.tassve.settings`).
  - TLS: `TLS 1.2` default (`[TLSv1, TLSv1.1, TLSv1.2]`), `174` CA roots.
- **Safety:** `ORPHAN_EMU=NONE`, stock `system.img` SHA-256 unchanged (`792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158`).
- **Backups & Rollback:** Pre-rebuild sources + live `TassVESettings.apk` + SHA-256 manifest + disabled activity list in `..\artifacts\backups_m4_7c2\`; rollback via [rollback_m4_7c2.ps1](../patches/m4_7c2/rollback_m4_7c2.ps1).
- **Live proof screenshots** (`..\artifacts\screenshots\`):
  - `m4_7c2_settings_home.png`, `m4_7c2_settings_home_scrolled.png`, `m4_7c2_home_bottom.png`
  - `m4_7c2_search_results.png`, `m4_7c2_network.png`, `m4_7c2_apps.png`, `m4_7c2_app_info.png`, `m4_7c2_launcher_app_info.png`
  - `m4_7c2_notifications.png`, `m4_7c2_battery.png`, `m4_7c2_storage.png`, `m4_7c2_sound.png`, `m4_7c2_display.png`, `m4_7c2_security.png`, `m4_7c2_developer.png`, `m4_7c2_about.png`
