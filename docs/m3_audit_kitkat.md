# Milestone 3.1 — Deep Android 4.4 KitKat Audit & Optimization Blueprint

Captured 2026-12-27 from `tassve_kk_base` (Android 4.4.4, API 19, fingerprint `generic/sdk/generic:4.4.4/KK/1743154:eng/test-keys`) using `scripts/audit_kitkat.ps1` (strictly read-only). Raw dumps (outside Git): `..\artifacts\audits\m3_1_raw\00_…06_*.txt`.

Session facts: serial `emulator-5554` (KitKat auto-registers it; do not also `adb connect 127.0.0.1:5555`, it creates an offline duplicate transport), `uid=0(root)`, `ro.build.version.sdk=19`, 15 s idle settle after `sys.boot_completed=1`.

> Gotcha: the emulator started by `launch_emu.ps1` died silently when the launching tool session ended. Launch and audit in the same PowerShell session (or a detached host process).

## 1. Executive Telemetry Snapshot

### 1.1 RAM vs the 270 MB GT-S5570I cap

| Metric | Value |
| --- | --- |
| `MemTotal` | 339,048 kB (331.1 MiB). QEMU1 floor, about 61 MiB above the real 270 MB |
| `MemFree` / `Buffers` / `Cached` | 154,924 / 1,976 / 103,436 kB |
| `Active(anon)` / `Slab` / `Shmem` | 61,444 / 10,040 / 5,316 kB |
| `SwapTotal` | 0 kB (no swap, no zram) |
| `dumpsys meminfo` Used RAM | 105,438 kB = 88,106 used PSS + 1,976 buffers + 5,316 shmem + 10,040 slab |
| `dumpsys meminfo` Tuning | `64 (large 64), oom 39751 kB, restore limit 13250 kB (low-ram)` |
| PSS by category | `.so mmap` 23,281; `.dex mmap` 21,900; Dalvik 20,783; Dalvik Other 15,816; Native 12,234; `.apk mmap` 6,654 kB |

Used RAM of about 103 MiB leaves about 167 MiB of the real 270 MB for apps and cache at idle, before any debloat.

### 1.2 Top 15 processes by PSS

| # | Process | PID | PSS kB | OOM class | Note |
| - | --- | --- | --- | --- | --- |
| 1 | `system` | 379 | 16,928 | System | `system_server` |
| 2 | `zygote` | 58 | 16,637 | Native | shared preload |
| 3 | `com.android.systemui` | 437 | 15,842 | Persistent | hosts SystemUIService, KeyguardService, ImageWallpaper |
| 4 | `com.android.launcher` | 550 | 11,012 | Foreground | Launcher2 |
| 5 | `com.android.phone` | 537 | 7,745 | Persistent | TeleService, TelephonyDebugService |
| 6 | `com.android.inputmethod.latin` | 525 | 6,096 | Perceptible | LatinIME |
| 7 | `android.process.acore` | 575 | 5,861 | Cached | Contacts providers |
| 8 | `android.process.media` | 468 | 4,958 | Cached | MediaProvider, DownloadProvider |
| 9 | `com.android.settings` | 711 | 3,670 | Cached | |
| 10 | `com.android.dialer` | 739 | 3,536 | Cached | |
| 11 | `mediaserver` | 60 | 3,206 | Native | |
| 12 | `com.android.music` | 725 | 3,193 | A Services | `MediaPlaybackService` running at idle |
| 13 | `com.android.printspooler` | 611 | 2,758 | Cached | 43% procstats uptime |
| 14 | `surfaceflinger` | 57 | 2,583 | Native | |
| 15 | `com.android.externalstorage` | 692 | 2,545 | Cached | |

### 1.3 Storage

| Mount | Type | Used / Size |
| --- | --- | --- |
| `/system` (`mtdblock0`) | ext4 ro | 261.9M / 541.9M |
| `/data` (`mtdblock1`) | ext4 rw | 14.9M / 177.0M |
| `/cache` (`mtdblock2`) | ext4 rw | 4.1M / 65.0M |
| `/storage/sdcard` | fuse over vfat | 22.0K / 510.0M |

`du -s /system/*` on API 19 toolbox counts 512-byte blocks. Converted to MiB: `lib` 60.45, `framework` 54.71, `app` 48.24, `priv-app` 46.04, `usr` 18.93, `fonts` 10.06, `tts` 6.19, `bin` 4.34, `xbin` 1.77, `etc` 1.54, `media` 0.03. `/system/usr/srec` does not exist. `/system/media` holds only an empty `audio` dir (the UI sound `.ogg` files are missing, see section 4).

### 1.4 ODEX vs DEODEX — hybrid

- **92 `.odex` files** present: `/system/framework` 34, `/system/priv-app` 22, `/system/app` 36 (51.9 MB total).
- **Every probed archive also still contains `classes.dex`**: `framework.jar` (8,739,136 B dex), `framework2.jar`, `core.jar`, `services.jar` (3,143,324 B), `conscrypt.jar` (335,608 B), `okhttp.jar`, `telephony-common.jar`, `SystemUI.apk` (456,904 B), `TeleService.apk` (650,984 B), `Settings.apk` (1,371,164 B), `Launcher2.apk` (515,312 B).
- Pipeline impact (M3.2/M3.4):
  - No full deodex step needed. `baksmali` reads `classes.dex` from the archive directly.
  - Dalvik prefers the sibling `.odex`. After patching an archive, delete its `.odex` and let `dexopt` regenerate into `/data/dalvik-cache` (watch the 177 MB `/data`).
  - Boot-classpath jars (`framework`, `core`, `conscrypt`, `services` dependencies) have dependent odex files that record dependency checksums. Patching one means removing all dependent `.odex` files, or removing every `.odex` in the image. Plan for a one-time slower first boot.
  - Rollback is a copy of the original archive + `.odex` pair.

### 1.5 Host `system.img`

- Path: `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`
- Size: **576,716,800 bytes (550.00 MiB)**.
- Format: **raw (non-sparse) ext4**. Sparse magic absent, ext magic `0xEF53`, block size 4096, 140,800 blocks, `s_feature_incompat=0x42` (extents), guest mounts it as `ext4`.
- M3.2 plan: copy to a per-slot location, boot the clone slot with that copy as its system image, and never write to the shared base image. Guest `/system` is mounted `ro` on an MTD-emulated device, so edits happen either by host-side ext4 tooling on the copy or guest `mount -o remount,rw /system` on the clone only.

### 1.6 CM11 ZIP check

`..\artifacts\downloads\` (filename listing only): `aromafm-1.91.zip`, `backup_raw_s5570i.zip`, `CWM_GT-S5570i.zip`, `unlock_s5570i.zip`. **No CM11 4.4.4 GT-S5570I ZIP present.** Real CM11 comparison data is therefore not yet available; findings below describe the Google API 19 image.

## 2. Tier 1 Optimization Targets (M3.3)

### 2.1 Debloat candidates (sizes from `04_storage_bloat.txt`, apk + odex)

| Item | Disk | Action | Dependency note |
| --- | --- | --- | --- |
| `Email` + `Exchange2` | Email 8.5 MB, Exchange2 3.9 MB (apk + odex) | remove | none for core |
| `OpenWnn`, `PinyinIME` | 3.3, 1.4 MB (+ odex 0.3, 0.14) | remove | keep `LatinIME` until M4 keyboard |
| `PrintSpooler` | 0.34 MB; 2.7 MB PSS | remove | only printing framework consumer |
| `QuickSearchBox` | 0.8 MB | remove | Launcher2 search widget degrades; test |
| `LiveWallpapersPicker`, `BasicDreams`, `Protips`, `PicoTts` (+ `/system/tts/lang_pico` 12 `.bin`, about 6.2 MB), `SpeechRecorder`, `CustomLocale`, `Development`, `DevelopmentSettings`, `GpsLocationTest`, `ConnectivityTest`, `NetSpeed`, `SdkSetup` | about 8 MB total with TTS data | remove | emulator and test leftovers |
| `Music` | 1.0 MB; 3.2 MB PSS idle | disable until M4 replacement | `MediaPlaybackService` starts at boot |
| `/system/fonts/MTLmr3m.ttf` | 2.75 MB | remove after checking `fallback_fonts.xml` | CJK fallback |
| `DroidSansFallback.ttf` | 4.4 MB | keep for now | main CJK fallback; decide with locale scope |

Later (M4 replacements): `LatinIME` 13.0 MB, `Launcher2` 15.3 MB, `Browser` 3.8 MB, `Calendar` 2.6 MB, `DeskClock` 3.0 MB.

**Do not remove:** `SystemUI`, `Keyguard`, `Settings`, `SettingsProvider`, `TeleService`, `TelephonyProvider`, `Contacts`/`ContactsProvider`, `Dialer`, `Mms`, `MediaProvider`, `DownloadProvider`, `DownloadProviderUi`, `ExternalStorageProvider`, `DocumentsUI`, `DefaultContainerService`, `PackageInstaller`, `KeyChain`, `CertInstaller`, `InputDevices`, `Shell`, `VpnDialogs`, `ProxyHandler`, `FusedLocation`, `framework-res.apk`.

### 2.2 Svelte, Dalvik, CheckJNI, HWUI

Current state: `ro.config.low_ram=true`, `dalvik.vm.heapsize=64m`, `persist.sys.dalvik.vm.lib=libdvm.so`. Not set: `dalvik.vm.heapstartsize`, `heapgrowthlimit`, `heaptargetutilization`, `heapminfree`, `heapmaxfree`, `ro.hwui.*`.

Recommendations:
- Keep `ro.config.low_ram=true` and Dalvik (`libdvm.so`). Do not switch to ART.
- **`ro.kernel.android.checkjni=1` is on** (also `android.checkjni=1` on the kernel cmdline). Disable it. Expected gain: lower JNI CPU cost.
- Add `dalvik.vm.heapstartsize=5m`, `dalvik.vm.heapgrowthlimit=32m`, keep `heapsize=64m`, `heaptargetutilization=0.75`, `heapminfree=512k`, `heapmaxfree=2m`. Validate against OOM in launcher and browser.
- Animation scales 0.5 (or 0) via `settings put global`; `ro.hwui.*` caches stay small. `-gpu off` means HWUI is not exercised in the emulator, so verify on hardware in M5.

### 2.3 LMK and VM sysctls

| Item | Current | Proposed (270 MB) | Where |
| --- | --- | --- | --- |
| `lowmemorykiller/minfree` (pages) | `2841,4024,5207,7334,8517,9937` | `2048,3072,4096,5120,6144,8192` (8–32 MB) | live; `ProcessList` rewrites it at boot, so also patch in M3.4 |
| `lowmemorykiller/adj` | `0,1,2,3,9,15` | unchanged | live |
| `vm.swappiness` | 60 | 0 without swap; 60–80 with M5 zram | live / M5 |
| `vm.vfs_cache_pressure` | 100 | 50 | live |
| `vm.dirty_ratio` / `dirty_background_ratio` | 20 / 5 | 10 / 3 | live |
| `vm.min_free_kbytes` | 2350 | 2048 | live |
| `vm.overcommit_memory` | 1 | unchanged | live |
| I/O scheduler (`mmcblk0`, `mtdblock*`) | `cfq` (noop deadline available) | `noop` or `deadline` | live |
| `/proc/sys/vm/drop_caches` | exists, rw (not written) | test aid only | live |
| zram / swap | no `/sys/block/zram0`, `/proc/swaps` empty | zram + LZO | **M5** (kernel 3.4.0 goldfish here has none; 2.6.35.7 needs it built) |
| `extra_free_kbytes` | not present in `/proc/sys/vm`; `sys.sysctl.extra_free_kbytes=900` prop only | n/a | M5 kernel check |

Live-tunable in M3.3/M3.4: props, settings, LMK, VM sysctls, scheduler. Queued for M5 (Broadcom 2.6.35.7): zram/LZO, real swappiness effect, scheduler availability, ARMv6 execution. Emulator CPU reports `ARMv7 ... neon vfpv3`, so NEON code would run here and fail on hardware; the ARMv6 binary gate in M3.5 is mandatory.

### 2.4 Keylayout (Left key to Recent Apps)

`dumpsys input` shows device `qwerty2` (`/dev/input/event0`) uses **`/system/usr/keylayout/qwerty.kl`**; the virtual device uses `Generic.kl`.

- `qwerty.kl`: `key 139   MENU              WAKE_DROPPED` (also `229`, `59`, `68` map to MENU), `key 102   HOME              WAKE`, `key 158   BACK              WAKE_DROPPED`.
- `Generic.kl`: `key 139   MENU              WAKE_DROPPED`, `key 127   MENU              WAKE_DROPPED`, `key 172   HOME`, `key 102   MOVE_HOME`.

Change: in `qwerty.kl` replace `key 139   MENU              WAKE_DROPPED` with `key 139   APP_SWITCH        WAKE_DROPPED`. Mirror in `Generic.kl` line for 139. Verify with the QEMU console `event send EV_KEY:KEY_MENU:1 EV_SYN:0:0` then `:0`, and check `dumpsys window` for the Recents window. The real phone's own `.kl` (M5) must be checked separately.

### 2.5 CA store and TLS

- `/system/etc/security/cacerts/`: **156** files (2015 snapshot).
- TLS stack: `conscrypt.jar` (142 KB) + `libjavacrypto.so`, `libssl.so` (249,652 B), `libcrypto.so` (953,320 B), `bouncycastle.jar`, `okhttp.jar`.
- M3.3: add modern roots (hashed `*.0` names, mode 0644) to the clone image.
- M3.4: enable TLS 1.1/1.2 by default in conscrypt. M3.4/M5: static ARMv6 local TLS 1.3 proxy as fallback.

## 3. Tier 2 Deep System and Framework Class Targets (M3.4)

All targets keep `classes.dex` inside the archive (section 1.4). Each patch: `baksmali` the archive dex, edit smali, `smali`, rezip, delete sibling `.odex`, push to clone slot only.

| Target | Classes / resources | Change | Risk | Gain | Rollback / test |
| --- | --- | --- | --- | --- | --- |
| `/system/framework/conscrypt.jar` (boot classpath) | `org.conscrypt.OpenSSLSocketImpl`, `SSLParametersImpl`, `NativeCrypto` | default enabled protocols include TLS 1.1/1.2 | High (boot classpath, dependent odex removal) | modern HTTPS works | keep original jar+odex; test `SSLContext.getDefault()` protocols and an HTTPS fetch after boot |
| `/system/framework/services.jar` | `com.android.server.am.ProcessList` (minfree/oom tables), `ActivityManagerService` (cached/empty process caps) | tune caps and minfree for 270 MB | High | fewer cached processes, steadier free RAM | keep original; compare PSS and kill counts via benchmark harness |
| `/system/priv-app/SystemUI.apk` | Recents (`RecentTasksLoader`, `RecentsPanelView`) thumbnail size and count | smaller thumbnails and cache | Medium | part of SystemUI's 15.8 MB PSS | screenshot + `dumpsys meminfo` before/after |
| `/system/priv-app/TeleService.apk`, `Settings.apk` | phone `MobileNetworkSettings`, network-mode arrays in `res/values` | remove LTE/4G entries; lock modes to GSM/WCDMA | Medium | removes unsupported choices | open Settings > Mobile networks; check `settings get global preferred_network_mode` |

Network-mode state seen: `settings get global preferred_network_mode` returns `0` (GSM/WCDMA preferred). No `ro.telephony.default_network`, `telephony.lteOnGsmDevice` or `telephony.lteOnCdmaDevice` props exist in this image. The emulator reference RIL reports `gsm.network.type=LTE`. APK paths: `/system/priv-app/TeleService.apk` (2,165,154 B), `/system/priv-app/Settings.apk` (9,394,106 B); there is no `Phone.apk`.

## 4. Pre-Existing ROM Bugs and Hardware-Mismatch Checklist

### 4.1 Emulator-verifiable (M3.5)

- 4G/LTE removal as in section 3. Add explicit `ro.telephony.default_network=0`, `telephony.lteOnGsmDevice=0` to the mod image.
- `/system/etc/permissions` has only `android.hardware.camera.autofocus.xml`, `android.hardware.touchscreen.multitouch.jazzhand.xml`, `android.software.live_wallpaper.xml`, `com.android.location.provider.xml`, `com.android.media.remotedisplay.xml`, `handheld_core_hardware.xml`, `platform.xml`. The GT-S5570I has a fixed-focus-class camera and a 2-point touchscreen: remove `jazzhand` and review `camera.autofocus` and the `handheld_core_hardware.xml` features. No NFC or LTE feature declarations exist here. Re-check against the real CM11 ZIP.
- Idle services worth trimming: `com.android.music/.MediaPlaybackService`, `com.android.phone/.TelephonyDebugService`, `android/.hardware.location.GeofenceHardwareService`, `LocalTransportService`, `printspooler`. Alarms at idle are few (3 `ELAPSED_WAKEUP` from `com.android.phone`, 1 each from `android`).
- Boot/logcat cleanup (counts of W/E/F per tag): `Resources` 466, `PackageManager` 52, `logwrapper` 29, `DatabaseUtils` 19, `ConnectivityService` 18, `SystemServer` 16, `BluetoothAdapter` 14, `SoundPool` 12, `AudioService` 11. Specific errors: missing `/system/media/audio/ui/Keypress*.ogg`; `Bluetooth binder is null`; `memtrack` module missing; `SQLiteLog: no such column: preferred_network_mode` (read of an unset global setting); slow `NetdConnector bandwidth setiquota`.

### 4.2 Real GT-S5570I CM11 Final queue (M5, not testable in emulator)

- Incoming-call dark screen.
- SIM-PIN entry hang.
- SD-card dependency and `/sd-ext` layout against the roughly 180 MB `/data`.
- Kernel: zram + LZO, swappiness, I/O scheduler, on Broadcom 2.6.35.7.
- ARMv6 + VFP binary verification (no ARMv7, no NEON) for every shipped native file.
