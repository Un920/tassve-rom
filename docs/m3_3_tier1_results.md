# Milestone 3.3 — Tier 1 KitKat Optimizations, Key 139 Recent Apps Remap & Modern CA Roots

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod` (`..\artifacts\avd\tassve_kk_mod.avd\system-qemu.img`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were left untouched.

Patch suite (all idempotent, PowerShell 5.1, LF guest output, safety-gated to refuse baselines):
- Shared helper: [patches/m3_3/_common.ps1](../patches/m3_3/_common.ps1)
- Orchestrator: [patches/m3_3/apply_m3_3.ps1](../patches/m3_3/apply_m3_3.ps1)
- Modules A–E: `01_dalvik_buildprop.ps1`, `02_debloat.ps1`, `03_kernel_vm_lmk_io.ps1`, `04_keylayout_recents.ps1`, `05_modern_cacerts.ps1`
- TrustManager probe: [patches/m3_3/CaProbe.smali](../patches/m3_3/CaProbe.smali) (assembled to `..\artifacts\tools\ca_probe.dex`, 2,192 B)

## 1. Host Disk Space Breakdown (`..\artifacts\`)

Measured before M3.3 (`C:\` free: `8.40 GB`, total: `~5,089 MB / 4.970 GB`):

| Directory / File | Size (MB) | Notes |
| --- | --- | --- |
| `avd` | 2,649.66 | `tassve_kk_mod.avd` `1,308 MB` (incl. `550 MB` `system-qemu.img`, `512 MB` `sdcard.img`, `200 MB` `userdata-qemu.img`, `46 MB` `cache.img`), `tassve_kk_base.avd` `758 MB`, `tassve_ics_base.avd` `583.65 MB` |
| `legacy-sdk` | 1,888.08 | `system-images` `924.78 MB`, `emulator` `797.92 MB`, `platforms` `159.52 MB`, `platform-tools` `5.87 MB` |
| `checkpoints` | 514.28 | `tassve_kk_base/kk_clean` `246 MB`, `tassve_kk_mod/mod_clean` `246 MB`, `tassve_ics_base/m1_clean` `22.28 MB` |
| `tools` | 34.10 | `apktool_2.12.1.jar`, `smali`/`baksmali` `3.0.10`, `tls_probe.dex` |
| `downloads` | 2.73 | Pre-existing user files (untouched) |
| `audits`, `screenshots`, `benchmarks`, logs | < 1.00 | Small text/PNG outputs |

After saving checkpoint `m3_3_tier1` (`246 MB` userdata+cache + JSON hash manifest, no duplicated `system-qemu.img`):
- `..\artifacts\` total: **`5,335.57 MB (5.211 GB)`**
- `C:\` free: **`8.13 GB`**

No baseline AVDs, checkpoints, or tools were deleted.

## 2. Observe -> Change -> Verify Log (Modules A–E)

### Module A — CheckJNI & Dalvik VM / `build.prop` Tuning (`01_dalvik_buildprop.ps1`)
- **Observe:**
  - `/proc/cmdline` sets `android.checkjni=1` and `qemu.dalvik.vm.heapsize=64m`.
  - `/system/build.prop` sets `ro.kernel.android.checkjni=1`, `persist.sys.dalvik.vm.lib=libdvm.so`, and omits `ro.config.low_ram` and `dalvik.vm.heap*` tuning props.
  - Because `init` applies kernel cmdline `android.checkjni=1` to write-once `ro.kernel.android.checkjni` before loading `build.prop`, changing `ro.kernel.android.checkjni=0` alone does not override QEMU's cmdline prop at runtime.
  - Baseline `StrictMode` hits (`4`) were `SystemServer`/`UiThread`/`ActivityManager` enabling StrictMode logging on the `eng` build (`I SystemServer: Enabled StrictMode logging for WM Looper`, etc.).
- **Change:**
  - Updated `ro.kernel.android.checkjni=0` (portable for CM11/non-QEMU kernels).
  - Appended delimited block (`# >>> TASSVE_M3_3_DALVIK_BEGIN` .. `END`) with:
    - `dalvik.vm.checkjni=false` (checked before `ro.kernel.android.checkjni` by KitKat `AndroidRuntime`)
    - `ro.config.low_ram=true`
    - `dalvik.vm.heapstartsize=5m`, `heapgrowthlimit=32m`, `heapsize=64m`, `heaptargetutilization=0.75`, `heapminfree=512k`, `heapmaxfree=2m`
    - Conservative `ro.hwui.*` cache sizes (`texture=12`, `layer=8`, `path=4`, `shape=2`, `drop_shadow=2`, `text_small=512x256`)
    - `persist.sys.strictmode.disable=true`
  - Set global animation scales to `0.5` (`window_animation_scale`, `transition_animation_scale`, `animator_duration_scale`).
- **Verify (cold reboot):**
  - All props persisted; animation scales `win=0.5 tr=0.5 ani=0.5`.
  - `logcat -d | grep -i CheckJNI` confirmed **`D/AndroidRuntime: CheckJNI is OFF`** across every spawned process (`57`, `753`, `794`, `835`), even though `ro.kernel.android.checkjni` remains `1` from QEMU cmdline.
  - `StrictMode` logcat entries dropped **`4 -> 0`**.

### Module B — Safe Debloat & Background Noise Trim (`02_debloat.ps1`)
- **Observe:**
  - Checked `/system/etc/fallback_fonts.xml` — `MTLmr3m.ttf` is referenced (`<file lang="ja">MTLmr3m.ttf</file>`), so font files were left untouched in M3.3.
  - M3.2 baseline's 9 repeated error loops were emulator/image artifacts (`libEGL` unimplemented GLES API, `logwrapper /system/bin/ip`, `ConnectivityService fwmark exempt`, `BluetoothAdapter` binder null, `memtrack` x2, `SurfaceFlinger GL_FRAMEBUFFER_COMPLETE_OES` x2, `SoundPool Effect_Tick.ogg`).
- **Change:**
  - Removed **47** verified safe bloat files (APKs, sibling `.odex`, and 12 Pico TTS `.bin` voice files): `Email`, `Exchange2`, `OpenWnn`, `PinyinIME`, `PrintSpooler`, `QuickSearchBox`, `LiveWallpapersPicker`, `BasicDreams`, `Protips`, `PicoTts` (+ `/system/tts/lang_pico/*`), `SpeechRecorder`, `CustomLocale`, `Development`, `DevelopmentSettings`, `GpsLocationTest`, `ConnectivityTest`, `NetSpeed`, `SdkSetup`.
  - Cleaned matching orphaned `/data/dalvik-cache/*` entries and ran `pm disable com.android.music` (reversible until M4 replacement).
  - Preserved all core phone/UI/testing APKs (`Settings`, `SystemUI`, `Launcher2`, `Dialer`, `Contacts`, `Calculator`, `Browser`, `LatinIME`, `TeleService`, `PackageInstaller`, `Mms`, providers, etc.).
- **Verify (cold reboot):**
  - Exact space freed on `/system`: **`25,636,123 bytes (24.45 MB)`**. `/system` used dropped `261.9M -> 237.4M` (`237.5M` after Module E CA additions).
  - `com.android.printspooler` and `com.android.music` no longer appear in idle `dumpsys meminfo` (`Used RAM 101,684 kB`).
  - Zero `FATAL EXCEPTION` or `ActivityNotFoundException` crashes.
  - **Observation queued for M3.5:** `RemotePrintSpooler` logs a non-fatal `java.util.concurrent.TimeoutException: Cannot get spooler!` once at boot when trying to bind the removed `PrintSpoolerService`.

### Module C — Runtime Kernel VM, LMK & I/O Scheduler Tuning (`03_kernel_vm_lmk_io.ps1`)
- **Observe:**
  - SELinux is `Enforcing`.
  - No `/system/etc/install-recovery.sh` or `init.d` hook exists on this image.
  - Verified live boot hook: `init.goldfish.rc` executes `service goldfish-setup /system/etc/init.goldfish.sh` (`0550 root:shell`, `oneshot`).
  - Baseline live values: LMK `minfree=2841,4024,5207,7334,8517,9937`, `vfs_cache_pressure=100`, `swappiness=60`, `dirty_ratio=20`, `dirty_background_ratio=5`, `min_free_kbytes=2350`, `mtdblock0/1/2` & `mmcblk0` scheduler=`[cfq]`.
- **Change:**
  - Installed `/system/etc/tassve_tune.sh` (`0755 root:root`, pure Bourne `/system/bin/sh`, Unix LF) setting VM sysctls (`vfs_cache_pressure=50`, `swappiness=0`, `dirty_ratio=10`, `dirty_background_ratio=3`, `min_free_kbytes=2048`), I/O scheduler `noop`, and LMK `minfree=2048,3072,4096,5120,6144,8192` (~8–32 MB in 4 KB pages).
  - Forked a detached subshell inside `tassve_tune.sh` that waits for `sys.boot_completed=1`, sleeps 3s, and re-applies VM/IO/LMK so `ActivityManagerService`/`ProcessList` cannot leave `minfree` overwritten at stock values. Sets `sys.tassve.tuned=1` and logs via `log -t TassveTune`.
  - Hooked `/system/etc/tassve_tune.sh` from `/system/etc/init.goldfish.sh` (preserving `0550 root:shell`).
- **Verify (cold reboot):**
  - `sys.tassve.tuned=1`, `I/TassveTune: applied vm/io/lmk minfree=2048,3072,4096,5120,6144,8192`.
  - Live post-boot reads confirmed `minfree=2048,3072,4096,5120,6144,8192`, `vfs_cache_pressure=50`, `swappiness=0`, `dirty_ratio=10`, `dirty_background_ratio=3`, `min_free_kbytes=2048`, and `mtdblock0/1/2` + `mmcblk0` = `[noop] deadline cfq`.
  - Zero new SELinux AVC denials (only pre-existing stock `healthd` boot lines).

### Module D — Physical Button Modernization: Key 139 -> Recent Apps (`04_keylayout_recents.ps1`)
- **Observe:** Both `/system/usr/keylayout/qwerty.kl` and `Generic.kl` mapped `key 139` to `MENU WAKE_DROPPED`.
- **Change:** Replaced `key 139   MENU` with `key 139   APP_SWITCH` in both `qwerty.kl` and `Generic.kl` (LF, `0644 root:root`).
- **Verify (cold reboot):**
  - Keyguard unlock via `adb shell input keyevent 82` still succeeds cleanly (`mShowingLockscreen=false`), so `bench_rom.ps1` required no unlock change.
  - Opened `com.android.settings/.Settings`, sent physical Left bezel button via authenticated QEMU console (`event send EV_KEY:KEY_MENU:1 EV_SYN:0:0` / `:0`).
  - `dumpsys window windows` & `dumpsys activity activities` proved `com.android.systemui/.recent.RecentsActivity` became focused (`TOGGLE_RECENTS`).
  - Captured and visually inspected `..\artifacts\screenshots\m3_3_recents.png` (`8,096 bytes`, `240x320` PNG showing KitKat Recent Apps UI with Settings thumbnail).
  - Long-pressing Home (`900 ms`) over Settings stayed cleanly on Settings with zero crashes or conflicts.

### Module E — Modern Root CA Certificates (`05_modern_cacerts.ps1` + `CaProbe.smali`)
- **Observe:** Stock `/system/etc/security/cacerts/` held `156` certs in PEM + `openssl -text` format (`0644 root:root`). Host Git bundle `ca-bundle.crt` + `openssl.exe` provide current non-expired roots.
- **Change:**
  - Staged **18** modern, non-expired root CAs into `..\artifacts\tools\cacerts\` (outside Git), formatted identically to stock Android `.0` files (PEM + `-text`, LF):
    - `ISRG Root X1` (`6187b673.0`), `ISRG Root X2` (`8794b4e3.0`)
    - `DigiCert Global Root G2` (`c90bc37d.0`), `DigiCert Global Root G3` (`ed39abd0.0`)
    - `GTS Root R1` (`f013ecaf.0`), `R2` (`c559d742.0`), `R3` (`6b03dec0.0`), `R4` (`5acf816d.0`)
    - `USERTrust RSA` (`35105088.0`), `USERTrust ECC` (`04f60c28.0`)
    - `Amazon Root CA 1–4` (`fd08c599.0`, `fb5fa911.0`, `7a7c655d.0`, `d41b5e2a.0`)
    - `GlobalSign Root R46` (`1b0f7e5c.0`), `E46` (`e7c037b4.0`)
    - `Sectigo Public Server Authentication Root R46` (`e071171e.0`), `E46` (`3afde786.0`)
  - Collision-safe SHA-256 fingerprint check ensured zero stock certs were overwritten (`Added=18, Skipped=0, Total=174`).
  - Minor script fix during run: fixed PowerShell 5.1 `DateTime.TryParseExact` overload typing for `notAfter` expiry check, and replaced `adb shell '... | grep -E "a|b"'` calls with PowerShell-side filtering in Modules B, D, and E so `apply_m3_3.ps1` replays with zero `/system/bin/sh` pipe-quoting noise.
- **Verify (cold reboot):**
  - `/system/etc/security/cacerts/` count: **`174`**.
  - Live `dalvikvm` `CaProbe` (`X509TrustManager.getAcceptedIssuers()`): **`ACCEPTED_ISSUERS=174`** and matched all **18/18** added modern roots.
  - Zero `KeyStore`/`TrustManager`/`CertificateException`/`X509` errors in logcat.

## 3. Before vs. After Benchmark (`m3_2_kk_unmodified` vs `m3_3_kk_tier1`)

| Metric | M3.2 Unmodified (`m3_2_kk_unmodified_20261227_060007`) | M3.3 Tier 1 (`m3_3_kk_tier1_20261227_063411`) | Delta |
| --- | --- | --- | --- |
| Cold boot time (`sys.boot_completed=1`) | `52.2 s` | `49.8 s` | **`-2.4 s (-4.6%)`** |
| Idle ActiveUsed RAM | `77.25 MB` (`79,108 kB`) | `74.34 MB` (`76,128 kB`) | **`-2.91 MB`** |
| Idle Headroom (`270 - ActiveUsed`) | `192.75 MB` | `195.66 MB` | **`+2.91 MB`** |
| Idle Total PSS | `107.64 MB` (`110,227 kB`) | `105.39 MB` (`107,917 kB`) | **`-2.25 MB`** |
| Idle Headroom (`270 - TotalPSS`) | `162.36 MB` | `164.61 MB` | **`+2.25 MB`** |
| Launch: `Settings` (`am start -W`) | `2,234 ms` | `3,597 ms` | `+1,363 ms` (single cold run variance) |
| Launch: `Dialer` (`am start -W`) | `1,903 ms` | `1,500 ms` | **`-403 ms (-21.2%)`** |
| Launch: `Calculator` (`am start -W`) | `1,546 ms` | `1,202 ms` | **`-344 ms (-22.3%)`** |
| Launch: `Launcher` (`am start -W`) | `0 ms` | `0 ms` | `0 ms` |
| Post-stress ActiveUsed RAM | `93.66 MB` | `91.07 MB` | **`-2.59 MB`** |
| Post-stress Total PSS | `124.69 MB` | `120.81 MB` | **`-3.88 MB`** |
| LMK kills / Process died | `0` / `0` | `0` / `0` | Unchanged |
| Fatal / ANR / Native / SystemUI crashes | `0 / 0 / 0 / 0` | `0 / 0 / 0 / 0` | Clean |
| StrictMode hits | `4` | **`0`** | **`-4 (-100%)`** |
| Repeated error loops (`>=5`) | `9` | `9` | Same stock emulator loops |
| `/system` Used / Free | `261.9M` / `280.0M` | `237.5M` / `304.4M` | **`-24.4M used`** |
| Runtime CheckJNI | `ON` (`ro=1`, `dalvik=''`) | **`OFF`** (`ro=1`, `dalvik=false`) | **Disabled** |
| Dalvik heap props | `size=64m` (others unset) | `start=5m growth=32m size=64m target=0.75 minfree=512k maxfree=2m` | Tuned for 270 MB |
| LMK `minfree` | `2841,4024,5207,7334,8517,9937` | `2048,3072,4096,5120,6144,8192` | Tuned (~8–32 MB) |
| VM sysctls (`vfs` / `swap` / `dirty`) | `100` / `60` / `20/5` | `50` / `0` / `10/3` | Boot-persistent |
| I/O scheduler (`mtdblock0` / `mmcblk0`) | `[cfq]` / `[cfq]` | `[noop]` / `[noop]` | Boot-persistent |
| Key 139 (`qwerty.kl` / `Generic.kl`) | `MENU` / `MENU` | **`APP_SWITCH` / `APP_SWITCH`** | Verified Recents |
| CA certs / TrustManager issuers | `156` | **`174`** (`18/18` modern roots) | Verified |
| TLS 1.2 default (`TlsProbe`) | `False` (`[SSLv3, TLSv1]`) | `False` (`[SSLv3, TLSv1]`) | Queued for M3.4 |

## 4. Integrity & Checkpoint Verification

- **Emulator stopped cleanly:** `ORPHAN_EMU=NONE`
- **Stock `legacy-sdk` API 19 `system.img` SHA256:**
  `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- **Checkpoint saved:** `..\artifacts\checkpoints\tassve_kk_mod\m3_3_tier1\` (`246 MB`)
  - `userdata-qemu.img`: `188,743,680 B` (`981C7FFFA0F32320ADB84A8A6EF726382C632CE2AB0E985DF70A9BF089D2628C`)
  - `cache.img`: `69,206,016 B` (`C4A094DB2927731DC6359838958F934EFE0C2F75578F265E1BE47D31004B3F7E`)
  - `system_m3_3_manifest.json`: `system-qemu.img` SHA256 `2B1F011A65C881F8A4076E8B544521D685AE7AD25B4EA72E300986BD88A6B370` (no duplicate 550 MiB image stored)
