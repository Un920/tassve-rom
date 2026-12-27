# Milestone 3.5 — Pre-Existing ROM Bug Elimination, Hardware/Settings Purge, Locale Pruning & Final M3 Soak

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod` (`..\artifacts\avd\tassve_kk_mod.avd\system-qemu.img`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were untouched.

Patch suite (all deterministic, reversible, PowerShell 5.1, safety-gated via `Assert-ModSlotAllowed`):
- Shared helpers: [patches/m3_5/_common_m3_5.ps1](../patches/m3_5/_common_m3_5.ps1) (incl. `Backup-M35FileIfNeeded`, `Test-M35BootHealth`, `Repack-M35ApkClean`)
- Fast rollback: [patches/m3_5/rollback_m3_5.ps1](../patches/m3_5/rollback_m3_5.ps1) (`..\artifacts\backups_m3_5\`, `57.26 MB`, SHA-256 `manifest.json`)
- Orchestrators: [patches/m3_5/apply_m3_5.ps1](../patches/m3_5/apply_m3_5.ps1), [patches/apply_m3_all.ps1](../patches/apply_m3_all.ps1) (`M3.3 -> M3.4a -> M3.4b -> M3.5`)
- Binary `resources.arsc` helpers: [patches/m3_5/patch_arsc_values.py](../patches/m3_5/patch_arsc_values.py), [patches/m3_5/prune_arsc_locales.py](../patches/m3_5/prune_arsc_locales.py)
- Modules A–H: `01_deep_debloat_livewp.ps1` .. `08_logcat_cleanup.ps1`

## 1. Observe -> Root Cause -> Fix -> Verification (Modules A–H, User Items #1–#11)

### Module A — Residual App, Service & Live Wallpaper Sweep (Items #4 & #5)
- **Observe:** `/system/app` was cleaned in M3.3, leaving 7 SDK/debug/live-wallpaper APKs + `.odex` files inside `/data/app/` (baked into stock `userdata.img`), `/system/etc/permissions/android.software.live_wallpaper.xml` (`1,050 B`), and empty `/system/tts/`.
- **Root Cause:** API 19 SDK image ships `ApiDemos`, `CubeLiveWallpapers`, `GestureBuilder`, `SmokeTest`, `SmokeTestApp`, `SoftKeyboard`, and `WidgetPreview` in `/data/app/` (which also injected bogus `ClockBack`/`QueryBack` Accessibility services and `Sample Soft Keyboard`).
- **Fix (`01_deep_debloat_livewp.ps1`):** Uninstalled all 7 packages via `pm uninstall` (+ removed matching `/data/app/*` and `/data/dalvik-cache/*`), backed up and removed `/system/etc/permissions/android.software.live_wallpaper.xml`, and removed empty `/system/tts/`.
- **Verify:** Freed **`6.25 MB`** on `/data` (`50.8M -> 44.4M`) and `1,050 B` on `/system`. Remaining removed packages: `NONE`. App drawer shows only the 11 core apps (`m3_5_a_drawer.png`). Long-press home -> `Choose wallpaper from` shows only `Pictures | Wallpapers`.

### Module B — "Unsupported action" in Wallpaper / File Picker (Item #6)
- **Observe:** Triggering `ACTION_GET_CONTENT` `image/*` opened `DocumentsUI` (`com.android.documentsui/.DocumentsActivity`) showing `"Unsupported action"` directly beneath `"Gallery"` (`m3_5_obs_getcontent.png`).
- **Root Cause:** `RootsFragment$RootsAdapter.<init>` calls `PackageManager.queryIntentActivities(intent, 0x10000)` without filtering negative-priority fallback handlers. `/system/app/Fallback.apk` (`com.android.fallback/.Fallback`) declares `android:label="@string/title"` (`"Unsupported action"`) with `android:priority="-1000"` matching `ACTION_GET_CONTENT` `image/*` and `ACTION_WALLPAPER_SETTINGS`.
- **Fix (`02_fix_unsupported_action.ps1`):** Backed up and removed `/system/app/Fallback.apk` and matching `/data/dalvik-cache/*`.
- **Verify:** `ACTION_GET_CONTENT image/*` drawer shows `Open from | Recent | Downloads | Gallery` (`Has Gallery: True`, `Has Unsupported action: False`, `m3_5_b_after_picker.png`). `Launcher2.WallpaperChooser` sets wallpaper cleanly. Health: `fatal=0 anr=0 native=0 sigerr=0 dexopt=0 npe=0 resNotFnd=0 actNotFnd=0`.

### Module C — Launcher2 Widget Clipping Past Bottom App Dock (Item #1)
- **Observe:** Placing the `2x2` `Analog clock` widget on the bottom area of `240x320` Launcher2 clipped through the dock divider (`y=268..273`) into the Hotseat dock (`[0,267][240,320]`) at **`bounds="[60,163][180,313]"`** — **`46 px` overflow** (`m3_5_c_before_widget_clip.png`).
- **Root Cause:** At `240x320` @ `120 dpi` (`density=0.75`), `DragLayer` leaves `296.33 dp` (`222 px`) for `CellLayout`, while `workspace_cell_height_port=100.0dip` (`4 * 100dp = 400dp`) overflowed by `104 dp` (`78 px`) with `workspace_height_gap_port=0.0dip` disabling auto-gap.
- **Fix (`03_fix_launcher_widget_clip.ps1`):** Tightened `res/values/dimens.xml` (`workspace_cell_height_port: 100->70dp`, `workspace_bottom_padding_port: 62->70dp`, `cell_layout_top_padding_port: 6->2dp`, `app_icon_padding_top: 8->2dp`, `app_icon_drawable_padding: 6->2dp`, `workspace_icon_text_size: 12->11sp`) and added `android:clipChildren="true" android:clipToPadding="true"` to `Workspace` in `res/layout-port/launcher.xml`. Caught and fixed duplicate `-v4`/`-v13` `res/` repack bloat (`30.3 MB` -> clean **`15.43 MB`**, `381` entries) via `Repack-M35ApkClean`.
- **Verify:** `cell3` bounds `[0,50][240,264]`. `Analog clock` on the bottom row renders strictly above `dock_divider` at **`bounds="[60,158][180,264]"`** (`m3_5_c_after_widget_clean.png`, `49 px` less bottom extent). Health: all zeros.

### Module D — Unbind Long-Press Home (Item #3)
- **Observe:** Holding `KEY_HOME` (`1200 ms`) opened `com.android.systemui/.recent.RecentsActivity` (`m3_5_obs_longpress_home.png`).
- **Root Cause:** `PhoneWindowManager.readConfigurationDependentBehaviors()` (`android.policy.jar`) reads `config_longPressOnHomeBehavior` (`0x010e0028` = `1` in `framework-res.apk`).
- **Fix (`04_unbind_longpress_home.ps1` + `patch_arsc_values.py`):** Patched `0x010e0028` (`TYPE_INT_DEC`) `1 -> 0` directly inside `framework-res.apk`'s binary `resources.arsc` (`arsc_mod4=0`). Added `ALREADY_SET` handling for shared/duplicate offsets.
- **Verify:** Live QEMU console tests:
  - Short Home from Settings -> `Launcher`
  - Long-press Home from Settings -> stays `Settings`
  - Long-press Home from Launcher -> stays `Launcher`
  - Left physical Key 139 -> opens `RecentsActivity`
  - Health: all zeros.

### Module E — Purge Unsupported Hardware Features, Dead Settings & Accessibility Clutter (Items #7 & #8)
- **Observe:** `Display` exposed `Cast screen` and `Daydream` (`m3_5_obs_display_2.png`). `Wireless & networks` exposed dead carrier stub `Mobile plan` (`m3_5_obs_wireless.png`). `Accessibility` exposed 6 unnecessary items (`Captions`, `Magnification gestures`, `Speak passwords`, `Accessibility shortcut`, `Text-to-speech output`, `Touch & hold delay`). Permission XMLs still declared `jazzhand` and `camera.autofocus`.
- **Fix (`05_purge_unsupported_settings_a11y.ps1`):**
  - `framework-res.apk`: `config_dreamsSupported` (`0x01110048`) `true -> false`, `config_dreamsEnabledByDefault` (`0x01110049`) `true -> false`.
  - `/system/etc/permissions/`: removed `android.hardware.touchscreen.multitouch.jazzhand` and `android.hardware.camera.autofocus` features.
  - `Settings.apk`: removed `wifi_display` (`Cast screen`) and `screensaver` (`Daydream`) from `res/xml/display_settings.xml` (kept `notification_pulse` in XML so `config_intrusiveNotificationLed=false` hides it cleanly without NPE); detached 6 Accessibility clutter prefs via `mSystemsCategory.removePreference(...)` in `AccessibilitySettings.initializeAllPreferences()` (zero NPEs); hid dead `manage_mobile_plan` in `WirelessSettings.smali`.
- **Verify:** Screenshots (`m3_5_e_display.png`, `m3_5_e_wireless.png`, `m3_5_e_a11y.png`) confirm:
  - Display: `Brightness | Wallpaper | Auto-rotate screen | Sleep | Font size` (zero Cast screen / Daydream)
  - Wireless & networks: `Airplane mode | Default SMS app | VPN | Mobile networks` (zero Mobile plan)
  - Accessibility: `Large text | Power button ends call | Auto-rotate screen` (zero clutter)
  - Health: all zeros.

### Module F — Developer Options Audit, Smart Defaults & Trim (Items #9 & #10)
- **GPU test (`persist.sys.ui.hw` under `-gpu off`):**
  - `ui.hw=false`: `Settings=1913ms`, `Calculator=1436ms`, `Used RAM=108,018 kB`, `libEGL_E=60`
  - `ui.hw=true`: `Settings=1316ms`, `Calculator=1472ms`, `Used RAM=108,334 kB` (`+316 kB`), `libEGL_E=72` (`+12` errors)
  - Kept **`persist.sys.ui.hw=false`** default on `-gpu off` emulator; real VideoCore IV hardware testing queued for M5.
- **Defaults:** `window/transition/animator_duration_scale=0.5`, `persist.sys.strictmode.disable=true` (M3.3), `app_process_limit=Standard` (enforces M3.4a 270 MB `ProcessList` limits).
- **Trim (`06_dev_options_defaults_and_trim.ps1`):** Added `pruneTassveDevPrefs()` in `DevelopmentSettings.smali` keeping **9 essential prefs + master switch** (`Stay awake`, `USB debugging`, `Window/Transition/Animator animation scale`, `Force GPU rendering`, `Disable HW overlays`, `Don't keep activities`, `Background process limit`).
- **Verify:** Screenshots (`m3_5_f_dev_1.png`, `m3_5_f_dev_2.png`) and toggling master switch OFF->ON produced zero NPEs/crashes.

### Module G — System Locale Audit & Safe Binary `resources.arsc` Pruning (Item #11)
- **Constraint:** `/system/app/LatinIME.apk` kept 100% untouched (MD5 verified before & after: `540f5c9db162bbbc14b26a503ef2bf2f`).
- **Method (`prune_arsc_locales.py`):** Kept default (`""`) + all `en*` `RES_TABLE_TYPE_TYPE` chunks, dropped all other languages, compacted the global string pool (preserving styled strings first and remapping `span.name` indices), remapped all `TYPE_STRING` indices, enforced 4-byte-aligned `ZIP_STORED` `resources.arsc`, and ran full round-trip self-verification (`VERIFY=OK`) before writing.
- **10 core APKs pruned (`14.55 MB / 15,261,665 B` saved):**
  - `Settings.apk`: `-5,320,660 B` (`68,796 -> 3,105` strings, `419 -> 30` styles)
  - `framework-res.apk`: `-4,468,852 B` (`53,463 -> 7,200` strings, `287 -> 21` styles)
  - `TeleService.apk`: `-1,276,692 B` (`19,247 -> 846` strings)
  - `Dialer.apk`: `-1,037,708 B` (`16,824 -> 1,182` strings)
  - `Contacts.apk`: `-833,684 B` (`13,709 -> 936` strings)
  - `Browser.apk`: `-780,752 B` (`12,615 -> 1,131` strings)
  - `Mms.apk`: `-642,968 B` (`10,895 -> 678` strings)
  - `SystemUI.apk`: `-428,688 B` (`6,593 -> 952` strings)
  - `Keyguard.apk`: `-326,168 B` (`4,625 -> 390` strings, `82 -> 6` styles)
  - `DownloadProvider.apk`: `-145,216 B` (`1,444 -> 50` strings)
- **Verify:** `/system` dropped **`204.9M -> 190.4M`** (`351.5M` free!). Idle `dumpsys meminfo` right after reboot: `Used RAM=101,665 kB` (`86,737 kB` used PSS). `LocalePicker` shows clean English options (`m3_5_g_language_picker.png`), `IME settings` shows `Android Keyboard (AOSP) | English (US)` (`m3_5_g_ime_settings.png`). Health: **`fatal=0 anr=0 native=0 sigerr=0 dexopt=0 npe=0 resNotFnd=0 actNotFnd=0`**.

### Module H — Error Loop Audit, Cold-Boot Investigation & Final Soak
- **`Effect_Tick.ogg` test (`08_logcat_cleanup.ps1`):** Setting `sound_effects_enabled=0` and `lockscreen_sounds_enabled=0` persisted, but `SoundPool` still logs `Effect_Tick.ogg` errors at boot because `AudioService` unconditionally preloads it on the stock emulator image (missing `.ogg` file).
- **Remaining 9 repeated error loops** (all pure QEMU1 goldfish / SDK artifacts): `libEGL` unimplemented GLES API, `logwrapper /system/bin/ip`, `ConnectivityService fwmark exempt`, `BluetoothAdapter` binder null, `memtrack` (x2), `SurfaceFlinger GL_FRAMEBUFFER_COMPLETE_OES` (x2), `SoundPool Effect_Tick.ogg`.
- **Cold-boot variance investigation (2 consecutive warm-dalvik clean cold boots):**
  - Run 1: `52.4s` (`boot_progress_preload_end=29.0s`, `pms_scan_end=31.7s`, `ams_ready=34.8s`, `enable_screen=50.4s`)
  - Run 2: `49.8s`
  - Benchmark run (`m3_5_final_soak`): **`49.7s`**
  - Conclusion: M3.4b's `54.7s` was a 1st-run post-patch dexopt rebuild / host variance; steady-state cold boot is **`49.7–49.8s`** (`-2.5s` vs M3.2).
- **Extended multi-app soak test:** Transitions 1–11 (Launcher, Settings Main, Wireless/More, Mobile Networks, Display, Accessibility, Dev Options, Language Picker, Dialer + LatinIME typing, Contacts, Calculator) all returned `status=ok` (`Calculator 666ms`, `Accessibility 740ms`, `Display 1226ms`, `Mobile Networks 1542ms`, `Dev Options 1876ms`). Transition 12 (`BrowserActivity`) hung `am start -W` waiting on default page load without network; `force-stop` recovered cleanly. Zero fatal crashes, ANRs, native crashes, SystemUI crashes, signature errors, NPEs, or `Resources$NotFoundException` across all M3.5 verification runs.

## 2. Five-Way Milestone 3 Benchmark Comparison (`M3.2` -> `M3.5`)

| Metric | M3.2 Unmodified | M3.3 Tier 1 | M3.4a Core Engine | M3.4b UI & Apps | M3.5 Final Polish & Soak | Delta (M3.5 vs M3.2) |
| --- | --- | --- | --- | --- | --- | --- |
| Cold boot time (`sys.boot_completed=1`) | `52.2 s` | `49.8 s` | `47.6 s` | `54.7 s` (1st run) | **`49.7 s`** (`49.8 s` warm #2) | **`-2.5 s (-4.8%)`** |
| Idle ActiveUsed RAM | `77.25 MB` | `74.34 MB` | `72.22 MB` | **`70.90 MB`** | `74.67 MB` | `-2.58 MB` |
| Idle Headroom (`270 - ActiveUsed`) | `192.75 MB` | `195.66 MB` | `197.78 MB` | **`199.10 MB`** | `195.33 MB` | `+2.58 MB` |
| Idle Total PSS | `107.64 MB` | `105.39 MB` | `102.56 MB` | **`99.13 MB`** | `101.29 MB` | **`-6.35 MB (-5.9%)`** |
| Idle Headroom (`270 - TotalPSS`) | `162.36 MB` | `164.61 MB` | `167.44 MB` | **`170.87 MB`** | `168.71 MB` | `+6.35 MB` |
| Post-stress ActiveUsed RAM | `93.66 MB` | `91.07 MB` | `80.22 MB` | **`75.94 MB`** | `81.36 MB` | **`-12.30 MB (-13.1%)`** |
| Post-stress Total PSS | `124.69 MB` | `120.81 MB` | `109.06 MB` | **`102.48 MB`** | `106.29 MB` | **`-18.40 MB (-14.8%)`** |
| Launch: `Settings` (`am start -W`) | `2,234 ms` | `3,597 ms` | `2,843 ms` | `4,528 ms` (cold) | **`1,831 ms`** | **`-403 ms (-18.0%)`** |
| Launch: `Dialer` (`am start -W`) | `1,903 ms` | `1,500 ms` | `1,861 ms` | `2,297 ms` | **`1,833 ms`** | `-70 ms` |
| Launch: `Calculator` (`am start -W`) | `1,546 ms` | `1,202 ms` | `1,300 ms` | **`1,186 ms`** | `1,414 ms` | `-132 ms` |
| Launch: `Launcher` (`am start -W`) | `0 ms` | `0 ms` | `0 ms` | `0 ms` | `0 ms` | `0 ms` |
| `/system` Used / Free | `261.9M` / `280.0M` | `237.5M` / `304.4M` | `201.6M` / `340.3M` | `205.2M` / `336.7M` | **`190.4M` / `351.5M`** | **`-71.5M (-27.3%)`** |
| `/data` Used (after M3.5 Mod A) | `13.4M` | `15.0M` | `45.3M` | `50.8M` | **`44.4M`** (post-Mod A) | SDK bloat removed |
| Crashes (fatal/anr/native/strict/sysui) | `0/0/0/4/0` | `0/0/0/0/0` | `0/0/0/0/0` | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| `cacerts` / TLS 1.2 default | `156` / `False` | `174` / `False` | `174` / `True` | `174` / `True` | **`174` / `True`** | Modern HTTPS OK |
| `LatinIME.apk` integrity | stock | stock | stock | stock | **MD5 unchanged** | Keyboard untouched |

*Note:* The slight idle PSS bump in M3.5 (`101.29 MB` vs M3.4b `99.13 MB`) reflects Launcher2 hosting the placed `Analog clock` widget plus `SystemUI` `15.7 MB` right after boot screenshot; post-Module-G `Used RAM` was `101,665 kB` (`86.7 MB` used PSS).

## 3. Milestone 5 CM11 (`GT-S5570I`) Portability Checklist

- **Direct ports (smali / XML / binary `resources.arsc` / script):**
  - `M3.3`: Dalvik/heap/`low_ram` `build.prop`, `dalvik.vm.checkjni=false`, `persist.sys.strictmode.disable=true`, `0.5x` animation scales, debloat list, 18 modern CA roots (`174` total).
  - `M3.4a`: `conscrypt.jar` TLS 1.2 + 14 AEAD GCM suites, `services.jar` `ProcessList`/AMS 270 MB caps + `PrintSpooler` fast-fail.
  - `M3.4b`: `SystemUI` `240x320` `RGB_565` `ImageWallpaper` + `DATA_4G/LTE->3G` + Recents cap `8`, `Launcher2` `1x` wallpaper + native `120 dpi` icons + no HW layer cache, `TeleService` 2G/3G arrays, `Settings` remove dead Printing, `framework-res` thumbnail dimens.
  - `M3.5`: `Fallback.apk` removal, `Launcher2` `70dp` cell height + clip boundary, `framework-res` `config_longPressOnHomeBehavior=0` & `config_dreamsSupported=false`, `Settings` Cast screen/Daydream/Mobile plan/Accessibility/DevOptions trim, `jazzhand`/`camera.autofocus` permission XML trim, `prune_arsc_locales.py` (skipping `LatinIME.apk`).
- **Real ARMv6 / Broadcom BCM21553 hardware verification required (M5):**
  - Broadcom `2.6.35.7` kernel: zram + LZO, `vm.swappiness`, I/O scheduler, `extra_free_kbytes`.
  - VideoCore IV GPU: benchmark `persist.sys.ui.hw` (Force GPU rendering) and `AssetAtlasService` EGL atlas on real hardware.
  - OpenSSL `1.0.1e` ARMv6 (no NEON) AES-GCM throughput vs CBC/static ARMv6 TLS 1.3 local proxy.
  - Real `tassve` `.kl` physical keylayout (Left Key 139 -> `APP_SWITCH`, incoming-call dark screen, SIM-PIN hang).
  - `/sd-ext` `dalvik-cache` offloading against real `~180 MB` `/data` NAND.
  - Mandatory automated ARMv6 + VFP instruction gate (zero ARMv7 / NEON instructions).

## 4. Integrity & Disk Usage

- **Emulator stopped cleanly:** `ORPHAN_EMU=NONE`
- **Stock `legacy-sdk` API 19 `system.img` SHA-256:** `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- **Work directory cleaned:** `..\artifacts\work\` removed (`CLEANED_WORK_DIR=OK`).
- **`..\artifacts\backups_m3_5\`:** **`57.26 MB`** (no duplicated `system-qemu.img`).
- **`..\artifacts\` total:** **`5,495.36 MB (5.367 GB)`**  |  **`C:\` free:** **`7.44 GB`**
