# Milestone 3.4b — UI Layer & Essential System Apps (`SystemUI`, `Launcher2`, `TeleService`, `Settings`, `framework-res`)

Executed on 2026-12-27 strictly against the isolated writable slot `tassve_kk_mod` (`..\artifacts\avd\tassve_kk_mod.avd\system-qemu.img`). Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img`, `..\backups\`, `..\artifacts\downloads\`, and `C:\Users\Un9\AppData\Local\Android\Sdk` were untouched.

Patch suite (context-verified, idempotent, PowerShell 5.1, safety-gated via `Assert-ModSlotAllowed`):
- Shared helpers: [patches/m3_4/_common_m3_4b.ps1](../patches/m3_4/_common_m3_4b.ps1)
- Backup: [patches/m3_4/00_backup_m3_4b.ps1](../patches/m3_4/00_backup_m3_4b.ps1)
- Fast rollback: [patches/m3_4/rollback_m3_4b.ps1](../patches/m3_4/rollback_m3_4b.ps1)
- Pass 1 (`SystemUI.apk`): [patches/m3_4/03_systemui_opt.ps1](../patches/m3_4/03_systemui_opt.ps1)
- Pass 2 (`Launcher2.apk`): [patches/m3_4/04_launcher_opt.ps1](../patches/m3_4/04_launcher_opt.ps1)
- Pass 3 (`TeleService.apk` + `Settings.apk` + `build.prop`): [patches/m3_4/05_telephony_settings_opt.ps1](../patches/m3_4/05_telephony_settings_opt.ps1)
- Pass 4 (`framework-res.apk` + essential apps smoke test): [patches/m3_4/06_essential_ui_apps_opt.ps1](../patches/m3_4/06_essential_ui_apps_opt.ps1)
- Orchestrator: [patches/m3_4/apply_m3_4b.ps1](../patches/m3_4/apply_m3_4b.ps1)

## 1. Empirical KitKat System-APK Repackaging & Signing Verification

All pre-M3.4b targets (10 files, incl. separate `/system/priv-app/Keyguard.apk`) were backed up to `..\artifacts\backups_m3_4b\` (**`64.33 MB`**, SHA-256 `manifest.json`, no duplicated 550 MB `system-qemu.img`).

- **Repackaging strategy (`Repack-ApkPreservingOriginal`):** inject rebuilt `classes.dex` and/or `resources.arsc` into the original APK while preserving original `META-INF/{MANIFEST.MF,CERT.SF,CERT.RSA}` and `AndroidManifest.xml`, forcing `ZIP_STORED` and 4-byte alignment on `resources.arsc` (`mod4=0`).
- **Empirical result on `tassve_kk_mod` (`sharedUserId="android.uid.system"` / `"android.uid.phone"`):**
  - `SystemUI.apk`: `REPACK_APK_OK entries=1442 replaced=['classes.dex', 'resources.arsc'] arsc=0:off=1124492:mod4=0` -> **`fatal=0 anr=0 sigerr=0 dexopt=0`**.
  - `Launcher2.apk`: `REPACK_APK_OK entries=381 replaced=['classes.dex'] arsc=0:off=15120476:mod4=0` -> clean boot, zero signature errors.
  - `TeleService.apk`: `REPACK_APK_OK entries=423 replaced=['resources.arsc'] arsc=0:off=745576:mod4=0` -> clean boot, zero signature errors.
  - `Settings.apk`: `REPACK_APK_OK entries=1493 replaced=['resources.arsc'] arsc=0:off=3502352:mod4=0` -> clean boot, zero signature errors.
  - `framework-res.apk`: patched directly at binary `resources.arsc` level (`FW_ARSC_PATCH_OK h_off=0x521674 w_off=0x521684 entries=5370 arsc_mod4=0`) because `apktool 2.12.1` (`aapt2`) fails compiling API 19 `framework-res/res/values/styles.xml:2901` (`invalid resource type 'attr' for parent of style`). Zero signature errors or boot issues.

## 2. Exact Disassembly Findings & Surgical Changes

### 2.1 Pass 1 — `SystemUI.apk` (`03_systemui_opt.ps1`)
- **Live baseline:** `SurfaceFlinger` showed `com.android.systemui.ImageWallpaper` `format=2 activeBuffer=[960x800:960, 2]` (**3.07 MB** per buffer). `com.android.systemui` idle PSS: `14,821 kB` (Dalvik `5,090 kB`, **Ashmem `2,430 kB`**, Private Dirty `1,800 kB`). Status bar displayed bogus **`4G`** icon from emulator RIL.
- **Changes:**
  - `ImageWallpaper$DrawableEngine.updateSurfaceSize()`: clamped surface from `Math.max(display, bg)` (`960x800`) to `display.x x display.y` (`240x320`) and called `SurfaceHolder.setFormat(4)` (`PixelFormat.RGB_565` -> **153.6 kB**, **20x smaller**).
  - `ImageWallpaper$DrawableEngine.drawFrame()`: removed `1.0f` floor in `mScale` calculation (`move v1, v15`) to allow center-crop downscaling below `1.0f`; skipped `availwUnscaled`/`availhUnscaled` offset shift (`goto :cond_104`) after diagnosing that `mXOffset=0.0f` pushed the center-cropped wallpaper off-screen (`x = +288 > 240`, causing black background).
  - `NetworkController.updateDataNetType()`: routed `DATA_4G` / `DATA_LTE` directly to `:cond_1c8` (`DATA_3G`) for hardware-accurate 2G/3G status-bar display.
  - `RecentTasksLoader$3.doInBackground()`: capped `getRecentTasks()` and loop limit from `0x15 (21)` to `0x8 (8)`.
  - `res/values/dimens.xml`: shrunk `status_bar_recents_thumbnail_width` (`164.0dip -> 120.0dip`) and `status_bar_recents_thumbnail_height` (`145.0dip -> 100.0dip`).
- **Verified:**
  - `SurfaceFlinger`: `ImageWallpaper` `format=4 activeBuffer=[240x320:240, 4]`.
  - `com.android.systemui` idle PSS: `14,821 -> 12,513 kB` (**`-2,308 kB / -15.6%`**), Ashmem **`2,430 -> 106 kB (-95.6%)`**, Private Dirty `9,880 -> 8,004 kB`.
  - Visual screenshots confirmed center-cropped bokeh wallpaper, crisp `3G` status-bar icon, clean Recents cards (`m3_4b_systemui_launcher.png`, `m3_4b_systemui_shade.png`, `m3_4b_systemui_recents.png`).

### 2.2 Pass 2 — `Launcher2.apk` (`04_launcher_opt.ps1`)
- **Live baseline:** `9,622 kB` idle PSS (`15.47 MB` APK, of which `12.5 MB` is unused `sw720dp`/`sw600dp`/`xhdpi` drawables). `Workspace.setWallpaperDimension()` requested `2.0f * minScreen` (`480x320`), `IconCache.<init>()` called `getLauncherLargeIconDensity()` (`160 dpi` MDPI on a `120 dpi` LDPI display), and `AppsCustomizePagedView` allocated offscreen `LAYER_TYPE_HARDWARE` layers.
- **Changes:**
  - `Workspace.setWallpaperDimension()`: `2.0f -> 1.0f` (`0x40000000 -> 0x3f800000`).
  - `IconCache.<init>()`: replaced `activityManager.getLauncherLargeIconDensity()` with native `p1.getResources().getDisplayMetrics().densityDpi` (`120 dpi` LDPI, ~44% smaller icon bitmaps).
  - `AppsCustomizePagedView`: kept `LAYER_TYPE_NONE` (`v8`) instead of `LAYER_TYPE_HARDWARE` (`v9`).
- **Verified:**
  - `com.android.launcher` PSS: idle `9,622 -> 8,787 kB` (**`-835 kB / -8.7%`**), post-drawer **`8,568 kB`** (**`-1,054 kB / -11.0%`**), Dalvik `1,981 -> 1,564 kB (-21.0%)`, `AppContexts` `15 -> 4`.
  - Visual check (`m3_4b_launcher_home.png`, `m3_4b_launcher_drawer.png`): sharp native 120 dpi LDPI icons, zero glitches.

### 2.3 Pass 3 — `TeleService.apk`, `Settings.apk` & `build.prop` (`05_telephony_settings_opt.ps1`)
- **`TeleService.apk` (`res/values/arrays.xml`):** stripped ALL 4G/LTE/CDMA/EvDo/Global options from `preferred_network_mode_choices`/`_values` (kept `WCDMA only=2`, `GSM only=1`, `GSM/WCDMA preferred=0`), `enabled_networks_choices`/`_4g_choices`/`_values` (kept `3G=0`, `2G=1`), `enabled_networks_except_gsm_*` (kept `3G=0`), and `enabled_networks_cdma_*` (removed `LTE=8`, `Global=10`).
- **`/system/build.prop`:** added delimited block `# >>> TASSVE_M3_4B_TELEPHONY_BEGIN..END`: `ro.telephony.default_network=0`, `telephony.lteOnGsmDevice=0`, `telephony.lteOnCdmaDevice=0`.
- **`Settings.apk` (`res/xml/settings_headers.xml`):** removed dead `print_settings` (`Printing`) header (exposed on Settings page 3 after `PrintSpooler` was removed in M3.3).
- **Verified:**
  - `Printing visible: False` (`m3_4b_settings_bottom.png`).
  - Preferred network type dialog shows only `3G`, `2G`, `Cancel` (`m3_4b_preferred_net.png`).
  - Live mode switch test: `2G -> preferred_network_mode=1`, `3G -> preferred_network_mode=0`.
  - Props verified: `ro.telephony.default_network=0`, `telephony.lteOnGsmDevice=0`, `telephony.lteOnCdmaDevice=0`.

### 2.4 Pass 4 — `framework-res.apk` & Essential Apps (`06_essential_ui_apps_opt.ps1`)
- **`framework-res.apk` (`resources.arsc` binary patch):** matched unique `Res_value` entries at `0x521674` (`thumbnail_height`: `145dp -> 100dp`) and `0x521684` (`thumbnail_width`: `164dp -> 120dp`, separated by `0x10` bytes), shrinking `ActivityManager.getTaskTopThumbnail()` bitmaps by ~49% to match SystemUI.
- **Essential apps audited:** `LatinIME.apk` (`12.62 MB`, of which `9.97 MB` is `res/raw` dictionaries), `Dialer`, `Contacts`, `Calculator`.
- **Live smoke test:** Dialer (`status=ok 1494ms`), Contacts (`status=ok 3080ms`), Calculator (`status=ok 1297ms`), LatinIME typing (`input text 5551234`), Recents (`m3_4b_final_recents.png` showing compact `People`, `Calculator`, `Phone` cards over bokeh wallpaper).

## 3. Four-Way Benchmark Comparison (`M3.2` vs `M3.3` vs `M3.4a` vs `M3.4b`)

| Metric | M3.2 Unmodified | M3.3 Tier 1 | M3.4a Core Engine | M3.4b UI & Apps | Delta (M3.4b vs M3.2) |
| --- | --- | --- | --- | --- | --- |
| Cold boot time (`sys.boot_completed=1`) | `52.2 s` | `49.8 s` | **`47.6 s`** | `54.7 s` | `+2.5 s` (1st post-patch run) |
| Idle ActiveUsed RAM | `77.25 MB` | `74.34 MB` | `72.22 MB` | **`70.90 MB`** | **`-6.35 MB (-8.2%)`** |
| Idle Headroom (`270 - ActiveUsed`) | `192.75 MB` | `195.66 MB` | `197.78 MB` | **`199.10 MB`** | **`+6.35 MB`** |
| Idle Total PSS | `107.64 MB` | `105.39 MB` | `102.56 MB` | **`99.13 MB`** | **`-8.51 MB (-7.9%)`** |
| Idle Headroom (`270 - TotalPSS`) | `162.36 MB` | `164.61 MB` | `167.44 MB` | **`170.87 MB`** | **`+8.51 MB`** |
| Post-stress ActiveUsed RAM | `93.66 MB` | `91.07 MB` | `80.22 MB` | **`75.94 MB`** | **`-17.72 MB (-18.9%)`** |
| Post-stress Total PSS | `124.69 MB` | `120.81 MB` | `109.06 MB` | **`102.48 MB`** | **`-22.21 MB (-17.8%)`** |
| `com.android.systemui` PSS (idle bench) | `15,895 kB` | `15,027 kB` | `15,107 kB` | **`13,032 kB`** | **`-2,863 kB (-18.0%)`** |
| `com.android.launcher` PSS (idle bench) | `9,846 kB` | `9,459 kB` | `9,640 kB` | `9,658 kB` (`7,790 kB` final) | `-188 kB` (`-2,056 kB` final) |
| `com.android.phone` PSS (idle bench) | `7,633 kB` | `7,524 kB` | `7,682 kB` | `7,775 kB` (`7,507 kB` final) | `+142 kB` (`-126 kB` final) |
| `com.android.settings` PSS (idle bench) | `3,630 kB` | `3,632 kB` | `3,891 kB` | **Not resident** (`6,383 kB` active) | **Freed ~3.9 MB idle** |
| `com.android.inputmethod.latin` PSS | `6,115 kB` | `6,026 kB` | `6,211 kB` | `6,290 kB` (`6,084 kB` final) | `+175 kB` (`-31 kB` final) |
| Launch: `Calculator` (`am start -W`) | `1,546 ms` | `1,202 ms` | `1,300 ms` | **`1,186 ms`** | **`-360 ms (-23.3%)`** |
| Launch: `Settings` (3-run warm avg) | `1,724 ms` (M3.4a) | — | — | `1,939 ms` `[1797,2203,1818]` | `+215 ms` |
| Launch: `Dialer` (3-run warm avg) | `1,648 ms` (M3.4a) | — | — | `2,044 ms` `[2578,1756,1799]` | `+396 ms` |
| Launch: `Calculator` (3-run warm avg) | `1,090 ms` (M3.4a) | — | — | `1,142 ms` `[1083,1280,1064]` | `+52 ms` |
| Crashes (fatal/anr/native/strict/sysui) | `0/0/0/4/0` | `0/0/0/0/0` | `0/0/0/0/0` | **`0/0/0/0/0`** | Clean |
| Repeated error loops (`>=5`) | `9` | `9` | `9` | `9` | Queued for M3.5 |
| `/system` Used / Free | `261.9M` / `280.0M` | `237.5M` / `304.4M` | `201.6M` / `340.3M` | `205.2M` / `336.7M` | **`-56.7M used`** |
| `cacerts` / TLS 1.2 default | `156` / `False` | `174` / `False` | `174` / `True` | **`174` / `True`** | Modern HTTPS OK |
| `telephony.lteOnGsmDevice` | unset | unset | unset | **`0`** | 2G/3G-only |

Note: `bench_rom.ps1` `Settings` (`4528 ms`) and `Dialer` (`2297 ms`) were single cold runs right after boot; the 3-run averages above reflect warm dalvik-cache launch performance.

## 4. Integrity & Disk Usage

- `ORPHAN_EMU=NONE`
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
- Temp work directory cleaned (`..\artifacts\work\` removed).
- `..\artifacts\backups_m3_4b\`: **`64.33 MB`** (10 pre-M3.4b APKs/JARs + SHA-256 `manifest.json`).
- `..\artifacts\` total: **`5,437.51 MB (5.310 GB)`**  |  `C:\` free: **`7.62 GB`**
