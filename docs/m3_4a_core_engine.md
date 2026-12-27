# Milestone 3.4a — Boot-Classpath Engine (`conscrypt.jar` + `services.jar`)

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod` (`..\artifacts\avd\tassve_kk_mod.avd\system-qemu.img`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were untouched.

Patch suite (all context-verified, idempotent, PowerShell 5.1, safety-gated to refuse baselines):
- Shared helper: [patches/m3_4/_common.ps1](../patches/m3_4/_common.ps1)
- Backup wrapper: [patches/m3_4/00_backup_m3_4a.ps1](../patches/m3_4/00_backup_m3_4a.ps1)
- Fast rollback: [patches/m3_4/rollback_m3_4a.ps1](../patches/m3_4/rollback_m3_4a.ps1)
- Patch 1 (`conscrypt.jar` TLS 1.2 + modern AEAD ciphers): [patches/m3_4/01_conscrypt_tls12.ps1](../patches/m3_4/01_conscrypt_tls12.ps1)
- Patch 2 (`services.jar` memory engine + boot-stall fixes): [patches/m3_4/02_services_engine.ps1](../patches/m3_4/02_services_engine.ps1)
- Orchestrator: [patches/m3_4/apply_m3_4a.ps1](../patches/m3_4/apply_m3_4a.ps1)
- Live TLS handshake probe: [patches/m3_4/TlsLiveProbe.smali](../patches/m3_4/TlsLiveProbe.smali), [patches/m3_4/TrustAllTm.smali](../patches/m3_4/TrustAllTm.smali)

## 1. Boot-Classpath & ODEX Dependency Audit

### 1.1 Exact `BOOTCLASSPATH` (`/init.environ.rc`, 15 JARs)
1. `core.jar` (`numDeps=0`)
2. **`conscrypt.jar`** (`numDeps=1`: `core.odex`)
3. `okhttp.jar`
4. `core-junit.jar`
5. `bouncycastle.jar`
6. `ext.jar`
7. `framework.jar`
8. `framework2.jar`
9. `telephony-common.jar`
10. `voip-common.jar`
11. `mms-common.jar`
12. `android.policy.jar`
13. **`services.jar`**
14. `apache-xml.jar`
15. `webviewchromium.jar`

### 1.2 Hybrid ODEX Dependency Chain (`dey\n036\0`, `vmBuild=27`)
- Every downstream BCP `.odex` (`okhttp`..`webviewchromium`), all non-BCP `/system/framework/*.odex`, and all `/system/priv-app/*.odex` + `/system/app/*.odex` embed the 20-byte SHA-1 checksum of `conscrypt.odex` (`e8baad463530...`) and (downstream/apps) `services.odex` (`030e4186fa51...`).
- `core.odex` (`numDeps=0`) and `core-libart.odex` (unused by Dalvik) were kept untouched.
- Verified empirically across all **75** `.odex`-paired archives in `/system/{framework,priv-app,app}`: **75/75** contain `classes.dex` (`NO_DEX_HITS=`).
- Removing the **73** dependent `.odex` files freed **35.9 MB** on `/system` (`237.5M -> 201.6M`, `340.3M` free). Dalvik regenerated needed entries into `/data/dalvik-cache` (`PackageManager` runs `ENG build: no pre-dexopt!`), raising `/data` from `15.0M` to `45.3M` / `177.0M` (`131.7M` free).
- Fast rollback backup: `..\artifacts\backups_m3_4a\` holds **75** pre-M3.4a files (`conscrypt.jar`, `services.jar`, and 73 `.odex` files, **`37.25 MB`** total) with SHA-256 `manifest.json` (no duplicated 550 MB `system-qemu.img`).

## 2. Patch 1 — System-Wide TLS 1.2 & Modern AEAD Ciphers (`conscrypt.jar`)

### 2.1 Native `libssl.so` & `libjavacrypto.so` Inspection (No `.so` Patching)
Ghidra MCP was not required in M3.4a; static string inspection of pulled `/system/lib/libssl.so` (`249,652 B`, **OpenSSL `1.0.1e 11 Feb 2013`**) and `/system/lib/libjavacrypto.so` (`77,644 B`) confirmed:
- `libssl.so` natively supports `TLSv1_method`, `TLSv1_1_method`, `TLSv1_2_method`, and **14 modern TLS 1.2 AEAD GCM and SHA-256/SHA-384 cipher suites** omitted from KitKat's `NativeCrypto.<clinit>()`:
  - `ECDHE-ECDSA-AES128-GCM-SHA256`, `ECDHE-RSA-AES128-GCM-SHA256`
  - `ECDHE-ECDSA-AES256-GCM-SHA384`, `ECDHE-RSA-AES256-GCM-SHA384`
  - `DHE-RSA-AES128-GCM-SHA256`, `DHE-RSA-AES256-GCM-SHA384`
  - `AES128-GCM-SHA256`, `AES256-GCM-SHA384`
  - `ECDHE-ECDSA-AES128-SHA256`, `ECDHE-RSA-AES128-SHA256`
  - `ECDHE-ECDSA-AES256-SHA384`, `ECDHE-RSA-AES256-SHA384`
  - `AES128-SHA256`, `AES256-SHA256`
- `OkHttp` (`com.android.okhttp.internal.Platform`) uses default `OpenSSLSocketImpl` protocols on normal routes and explicitly sets `["SSLv3"]` only inside `supportTlsIntolerantServer()`. Keeping `"SSLv3"` in `getSupportedProtocols()` while removing it from `getDefaultProtocols()` eliminates POODLE by default without breaking explicit legacy callers.

### 2.2 Exact Smali Changes (`conscrypt.jar`, `classes.dex` `335,836 B`)
- **`com/android/org/conscrypt/NativeCrypto`:**
  - `<clinit>()`: registered all 14 OpenSSL 1.0.1e GCM/SHA-256/SHA-384 suites via `NativeCrypto.add(standard, openssl)` before `SSL_RSA_WITH_RC4_128_MD5`.
  - `getDefaultProtocols()`: changed from `["SSLv3", "TLSv1"]` to `["TLSv1", "TLSv1.1", "TLSv1.2"]`. `getSupportedProtocols()` remains `["SSLv3", "TLSv1", "TLSv1.1", "TLSv1.2"]`.
  - `getDefaultCipherSuites()`: replaced 35-entry legacy list with 27-entry modern-ordered list prioritizing ECDHE/DHE AES-GCM AEAD and SHA-256/SHA-384 ahead of CBC, 3DES, RC4-SHA, and `TLS_EMPTY_RENEGOTIATION_INFO_SCSV` (dropped `DES`, `EXPORT`, and `RC4-MD5` from defaults).
- **`com/android/org/conscrypt/OpenSSLServerSocketImpl`:**
  - `checkEnabledCipherSuites()`: added null-guard `if-eqz v5, :cond_18` after `CipherSuite.getByName(v1)` so server-mode checks skip suites absent from `CipherSuite` (GCM/SHA256 entries).
- **`com/android/org/conscrypt/OpenSSLSocketImpl`:**
  - `startHandshake()` (server-mode loop): added null-guard `if-eqz v2, :cond_a1` after `CipherSuite.getByName(v21)`.

### 2.3 Empirical Verification (`TlsProbe` + Live Handshakes)
- Boot health: **`fatal=0 anr=0 native=0 dexopt=0`**.
- `TlsProbe`: `ENABLED=[TLSv1, TLSv1.1, TLSv1.2]`, `SUPPORTED=[SSLv3, TLSv1, TLSv1.1, TLSv1.2]`, **`tls12EnabledByDefault=True`**.
- **Probe 1 (`TlsLiveProbe`, default `SSLSocket`):** `DEFAULT_PROTOCOLS=[TLSv1, TLSv1.1, TLSv1.2]`, `DEFAULT_CIPHER_COUNT=27`, top 6 ciphers all ECDHE/DHE AES-GCM.
- **Probe 2 (real public `HttpsURLConnection` -> `https://example.com` using M3.3 CA roots, zero custom TrustManager):** **`HTTP_CODE=200`**, **`HTTPS_CIPHER=TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256`**.
- **Probe 3 (real public `SSLSocket` -> `www.google.com:443`):** **`HANDSHAKE_PROTOCOL=TLSv1.2`**, **`HANDSHAKE_CIPHER=TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256`**.
- **Probe 4 (strict TLS 1.2-only local Python 3.13 server on `10.0.2.2`, `ECDHE-RSA-AES128-GCM-SHA256`):** Client `HANDSHAKE_PROTOCOL=TLSv1.2`, `HANDSHAKE_CIPHER=TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256`; Server `{'version': 'TLSv1.2', 'cipher': ('ECDHE-RSA-AES128-GCM-SHA256', 'TLSv1.2', 128)}`.

## 3. Patch 2 — Deep Optimization of `services.jar` (`classes.dex` `3,135,908 B`)

### 3.1 Exact Smali Changes (Toggleable Sub-Patches)
- **`OomTable` (`com/android/server/am/ProcessList`):**
  - `<init>` `mOomMinFreeLow` (`:array_48`): `[8,12,16,24,28,32] MB` -> `[8,12,16,20,24,32] MB` (`0x2000,0x3000,0x4000,0x5000,0x6000,0x8000` kB = `2048,3072,4096,5120,6144,8192` pages).
  - `updateOomLevels(IIZ)`: `mTotalMemMb - 300` (`0x12c`) -> `mTotalMemMb - 350` (`0x15e`) so 270–350 MB devices clamp `scale = 0.0f` and apply the 270 MB table directly instead of overwriting M3.3 LMK values (`oom 39751 kB -> 32768 kB`, `restore limit 13250 kB -> 10922 kB`).
- **`ProcessCaps` (`com/android/server/am/ProcessList` + `ActivityManagerService`):**
  - `ProcessList`: `MAX_CACHED_APPS` `0x18 (24) -> 0x6 (6)`, `MAX_EMPTY_TIME` `0x1b7740 (30m) -> 0x493e0 (5m)`, `TRIM_CRITICAL_THRESHOLD` `3 -> 1`, `TRIM_LOW_THRESHOLD` `5 -> 2`, `<clinit>()` `computeEmptyProcessLimit(6)` (`MAX_EMPTY_APPS=4`, `TRIM_EMPTY_APPS=2`, `TRIM_CACHED_APPS=1`).
  - `ActivityManagerService` (inlined constants from `ProcessList`): `<init>()` `mProcessLimit` `0x18 -> 0x6`, `setProcessLimit(I)` default `0x18 -> 0x6`, `updateOomAdjLocked()` `oldTime` and `"empty for "` log duration `0x1b7740 -> 0x493e0`, and `memFactor` trim thresholds `3 -> 1` and `5 -> 2`. (`MAX_RECENT_TASKS` register `v1=0xa` in `<clinit>` left untouched because `v1` is reused as index `10` in `DUMP_MEM_OOM_LABEL`.)
- **`LowRamAtlas` (`com/android/server/AssetAtlasService`):**
  - `<init>(Context)`: return early (setting `mVersionName=null`, leaving `mAtlasReady=false`) when `ActivityManager.isLowRamDeviceStatic()` is `true`. Eliminates the `768x768` ARGB_8888 `GraphicBuffer` (**2.25 MB**) leak that previously failed EGL (`Could not find EGL configuration`).
- **`PrintSpoolerFix` (`com/android/server/print/PrintManagerService` + `RemotePrintSpooler`):**
  - `PrintManagerService.systemRuning()`: return early if `com.android.printspooler/.PrintSpoolerService` does not resolve.
  - `RemotePrintSpooler.bindLocked()`: throw `TimeoutException("Cannot get spooler!")` immediately if `bindServiceAsUser()` returns `false`, removing the 10.0s `BackgroundThread` stall (`0x2710`).

### 3.2 Audited & Deferred (No Patch Needed)
- `ActiveServices.mMaxStartingBackground`: already `1` on `low_ram`.
- `WindowManagerService.screenshotApplications()`: already uses `Bitmap.Config.RGB_565`.
- `WallpaperManagerService`: already `442x320`; the `960x800` surface originates from `SystemUI`'s `ImageWallpaper` (queued for **M3.4b**).
- 9 repeated boot error loops (`libEGL`, `logwrapper /system/bin/ip`, `ConnectivityService fwmark`, `BluetoothAdapter`, `memtrack`, `SurfaceFlinger`, `SoundPool Effect_Tick.ogg`): native/emulator/audio artifacts queued for **M3.5**.

### 3.3 Live Verification & 6-App Memory-Pressure Test
- Boot health: **`fatal=0 anr=0 native=0 dexopt=0`**.
- `dumpsys meminfo`: `Tuning: 32 (large 64), oom 32768 kB, restore limit 10922 kB (low-ram)`.
- `/sys/module/lowmemorykiller/parameters/minfree`: `2048,3072,4096,5120,6144,8192`.
- `system_server`: `16,328 kB` PSS (idle benchmark `16,237 kB`).
- Logcat noise removed: `PrintSpooler` hits **`0`**, `AssetAtlas` hits **`1`** (`I SystemServer: Assets Atlas Service` only; zero `GraphicBuffer` / EGL warning).
- **6-app sequential launch (`Settings` -> `Dialer` -> `Calculator` -> `Contacts` -> `Mms` -> `DeskClock` -> `Launcher`):**
  - `CACHED_ACTIVITY_COUNT=0`, `CACHED_EMPTY_COUNT=5`, `CACHED_PLUS_EMPTY=5`, `mLastMemoryLevel=0` (normal; zero false critical-memory storms).
  - Live AMS kills enforced exact limits: `Killing ... empty #5` (x3) and `Killing ... cached #3` (x2).
  - Post-pressure `Used RAM` stayed flat (`108,563 kB -> 108,616 kB`), `STRESS_CRASHES=0`.

## 4. Three-Way Benchmark Comparison (`M3.2` vs `M3.3` vs `M3.4a`)

| Metric | M3.2 Unmodified (`m3_2_kk_unmodified`) | M3.3 Tier 1 (`m3_3_kk_tier1`) | M3.4a Core Engine (`m3_4a_core_engine`) | Delta (M3.4a vs M3.2) |
| --- | --- | --- | --- | --- |
| Cold boot time (`sys.boot_completed=1`) | `52.2 s` | `49.8 s` | **`47.6 s`** | **`-4.6 s (-8.8%)`** |
| Idle ActiveUsed RAM | `77.25 MB` | `74.34 MB` | **`72.22 MB`** | **`-5.03 MB`** |
| Idle Headroom (`270 - ActiveUsed`) | `192.75 MB` | `195.66 MB` | **`197.78 MB`** | **`+5.03 MB`** |
| Idle Total PSS | `107.64 MB` | `105.39 MB` | **`102.56 MB`** | **`-5.08 MB`** |
| Idle Headroom (`270 - TotalPSS`) | `162.36 MB` | `164.61 MB` | **`167.44 MB`** | **`+5.08 MB`** |
| Launch: `Settings` (`am start -W`) | `2,234 ms` | `3,597 ms` | `2,843 ms` | `+609 ms` (single run) |
| Launch: `Dialer` (`am start -W`) | `1,903 ms` | `1,500 ms` | `1,861 ms` | `-42 ms` |
| Launch: `Calculator` (`am start -W`) | `1,546 ms` | `1,202 ms` | `1,300 ms` | `-246 ms` |
| Launch: `Launcher` (`am start -W`) | `0 ms` | `0 ms` | `0 ms` | `0 ms` |
| Post-stress ActiveUsed RAM | `93.66 MB` | `91.07 MB` | **`80.22 MB`** | **`-13.44 MB (-14.3%)`** |
| Post-stress Total PSS | `124.69 MB` | `120.81 MB` | **`109.06 MB`** | **`-15.63 MB (-12.5%)`** |
| LMK kills / Process died | `0` / `0` | `0` / `0` | `0` / `0` | Clean |
| Fatal / ANR / Native / Strict / SystemUI | `0/0/0/4/0` | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| Repeated error loops (`>=5`) | `9` | `9` | `9` | Queued for M3.5 |
| `/system` Used / Free | `261.9M` / `280.0M` | `237.5M` / `304.4M` | **`201.6M` / `340.3M`** | **`-60.3M used`** |
| `/data` Used / Free | `13.4M` / `177.0M` | `15.0M` / `162.0M` | `45.3M` / `131.7M` | `+31.9M` (dalvik-cache) |
| Runtime CheckJNI | `ON` | `OFF` | **`OFF`** | Disabled |
| `dumpsys meminfo` Tuning | `64 (large 64), oom 39751 kB` | `64 (large 64), oom 39751 kB` | **`32 (large 64), oom 32768 kB`** | Aligned to 270 MB |
| CA certs | `156` | `174` | **`174`** | 18 modern roots |
| TLS 1.2 default (`TlsProbe`) | `False` (`[SSLv3, TLSv1]`) | `False` (`[SSLv3, TLSv1]`) | **`True` (`[TLSv1, TLSv1.1, TLSv1.2]`)** | **Live AEAD GCM OK** |

## 5. M5 ARMv6 / Broadcom Native Leads

- Re-verify `libssl.so` cipher support on real CM11 ARMv6 Broadcom binaries (if OpenSSL `1.0.1e` lacks GCM on ARMv6 or performs slowly without NEON, keep `TLS_ECDHE_*_CBC_SHA` / `RC4` fallback ordering or evaluate a static ARMv6 TLS 1.3 local proxy).
- Benchmark `AssetAtlasService` on real VideoCore IV hardware: if EGL succeeds on BCM21553, check whether saving `2.25 MB` RAM outweighs GPU texture atlas gains on a `240x320` display.
- Consider pre-dexopt / `/sd-ext` dalvik-cache offloading when moving to real `~180 MB` `/data` NAND.

## 6. Integrity & Disk Usage

- `ORPHAN_EMU=NONE`
- Stock `legacy-sdk` API 19 `system.img` SHA256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Post-M3.4a hash manifest: `..\artifacts\backups_m3_4a\m3_4a_post_manifest.json`
  - `system-qemu.img`: `3231AEF80DCEABBC4EA5C8781600805B42E115F192D9D88308777251A0389500` (`576,716,800 B`)
  - `conscrypt.jar`: `A77440F58335FD2FBE5A496278DC9478F601BDE7ACEEB104F7D6F41CE8FDC0AE`
  - `services.jar`: `54A6EA1DB13E27BECCF2FCC9C2C8616F5068CC6DAEA4C7D31868C6C58586B89C`
- Temp work dir cleaned (`33.10 MB` removed from `..\artifacts\work\`).
- `..\artifacts\backups_m3_4a\`: **`37.25 MB`** (fast rollback without duplicating `system-qemu.img`).
- `..\artifacts\` total: **`5,372.85 MB (5.247 GB)`**  |  `C:\` free: **`7.75 GB`**
