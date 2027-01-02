# Milestone 5.1 — GT-S5570I (`tassve`) CM11 Base, MTD Recovery & Hardware Rebase Audit

Executed on 2027-01-02. All downloaded binaries and extracted inspection trees reside strictly outside Git under `..\artifacts\m5_hardware\`. Protected baselines (`tassve_ics_base`, `tassve_kk_base`, `tassve_kk_mod`), `..\artifacts\legacy-sdk\`, `..\backups\`, `..\artifacts\downloads\`, and host `Android\Sdk` were untouched. Nothing has been flashed yet.

---

## 1. Verified Hardware Package Inventory

| Artifact | Location (outside Git) | Source | Size (B) | Magic | MD5 | SHA-256 | Target / Status |
| --- | --- | --- | ---: | --- | --- | --- | --- |
| `cm-11.0.0-GT-S5570i-tassve.zip` | `..\artifacts\m5_hardware\` | MediaFire (`9ihk6bmi5uegvfb`, XDA 2780919) | `115,122,093` | `504B0304` | `0f3c8ba781cdb8fd6934e84a327d9ae7` | `7FD284B0668C3A8D519275437BC5129443CC1D89026D2DA27A716B8976276578` | **`tassve` / `GT-S5570i` / `bcm21553`** (`testzip=None`, 1,041 entries) |
| `MTD_ClockWorkMod_Recovery_6_TassVE_4.0_Compatible.zip` | `..\artifacts\m5_hardware\` | Archive.org mirror of AFH `23578570567719980` | `5,083,139` | `504B0304` | `d38d01e57664f418eca6314649efc551` | `EA4476505E6A183EB00ECF315B543DF1578FEF0827AEC387D64531C49F4FA899` | **`tassve` MTD CWM `v6.0.1.2`** (`testzip=None`, see §2 warning!) |
| `CWM_GT-S5570i.zip` *(pre-existing, read-only)* | `..\artifacts\downloads\` | User local copy | `1,418,804` | `504B0304` | `c5bd4d2790801c59a4a5aa3e7d485359` | `B09B5E46B698723FA3363F0E9A8FD8E9499741B8583E95214625EB34C06C2B34` | **BML temp CWM `v5.0.2.6`** (`stl9..11`, Stock Recovery 3e bridge) |
| `Odin3_v1.85.exe` | `..\artifacts\m5_hardware\odin\` | Archive.org (`odin-3-v-1.85`) | `426,496` | `4D5A9000` (`MZ`) | `cdc241a74bba419648260a872a98441f` | `4B6EBDF5FBEE7E6DB95C7E634747F145FF9802C280FA3AD3B0F81FEA1C81ED51` | Legacy BCM21553 Odin3 flasher |
| `Odin3.ini` | `..\artifacts\m5_hardware\odin\` | Archive.org (`odin-3-v-1.85`) | `186` | `5B4F7074` | `b8df0663a46ef7401e1f1f33f80fe86f` | `86D06EFB10B71096CD39DE359AF2D8EB62B822A4DFB811DF47AC7B3FC5DCCB67` | Odin3 v1.85 config |
| `Odin_v3.07.zip` | `..\artifacts\m5_hardware\odin\` | Archive.org (`odin-v-3.07`) | `465,804` | `504B0304` | `9a2a9f67ad96bdc6b454c54f735f943c` | `CAEDFD1B7DD7275241CEA1EB58033F1761448423025FB6B769637AA90346203A` | Alternate Odin3 (`Odin3 v3.07.exe` `MZ=True`, `testzip=None`) |

### Optional Manual Browser Downloads (Not Required to Start M5.2)

User already holds full stock backup, raw `bml1..bml15`/EFS dump, `RESTORE_GUIDE.txt`, and `CWM_GT-S5570i.zip`. The links below are gated by JS/Cloudflare for automated fetch and are listed only as optional references:

| Optional Package | Verified URL | Target Drop Path | Notes |
| --- | --- | --- | --- |
| TWRP 3.0.2-1 touch recovery (`afaneh92`) | `https://www.androidfilehost.com/?fid=24591000424953406` (alt: `24591000424953495`; XDA `3481717`) | `..\artifacts\m5_hardware\TWRP-3.0.2-1-tassve.zip` | Optional touch upgrade *after* MTD CWM v6.0.5.3 is installed |
| Official Samsung Android USB Driver | `https://developer.samsung.com/mobile/android-usb-driver.html` | `..\artifacts\m5_hardware\odin\` | Required on Windows for Odin `ID:COM` detection |
| Stock GT-S5570I Odin firmware (`S5570I*` only, NEVER `S5570`!) | `https://samfw.com/firmware/GT-S5570I` / `https://samfrew.com/model/GT-S5570I/` | `..\artifacts\m5_hardware\rescue_stock_fw\` | SplitFUS 2.11 (`archive.org/details/splitfus`) converts single `.tar.md5` to multi-file if needed |

---

## 2. CRITICAL MTD Recovery Version & Compatibility Finding

Unpacking both `boot.img` images (LZMA-compressed ramdisks, `ANDROID!` magic, page size `4096`, `base_k=0x81608000`) revealed a crucial compatibility trap:

| Image | Size (B) | Kernel (B) | Ramdisk (B) | Embedded Recovery | `set_metadata` Support | `fstab` Layout |
| --- | ---: | ---: | ---: | --- | :---: | --- |
| `MTD_ClockWorkMod_Recovery_6_TassVE_4.0_Compatible.zip` → `boot.img` | `4,239,360` | `2,843,712` | `1,387,172` | **`CWM-based Recovery v6.0.1.2`** | **NO (`False`)** | MTD/YAFFS2 (`system`, `cache`, `userdata`) |
| `cm-11.0.0-GT-S5570i-tassve.zip` → `boot.img` | `4,423,680` | `2,802,100` | `1,610,472` | **`CWM-based Recovery v6.0.5.3`** | **YES (`True`)** | MTD/YAFFS2 (`system`, `cache`, `userdata`, `zram0` 48 MiB) |

**Implication:**
- `cm-11.0.0-GT-S5570i-tassve.zip`'s `META-INF/com/google/android/updater-script` uses KitKat SELinux **`set_metadata(...)`** commands.
- **Do NOT try to flash CM11 from `v6.0.1.2`** (`MTD_ClockWorkMod_Recovery_6_TassVE_4.0_Compatible.zip`) — it lacks `set_metadata` and will abort.
- Because BCM21553 merges kernel + recovery into `/dev/block/bml7`, **CM11's own `boot.img` already embeds the exact `CWM-based Recovery v6.0.5.3` MTD recovery needed for KitKat (`set_metadata=True`).**
- **Action for M5.2:** Emit a tiny companion `CWM_6.0.5.3_tassve_MTD_flasher.zip` packaging CM11's `boot.img` with Alberto96's `bmlunlock` + `busybox dd if=boot.img of=/dev/block/bml7` flasher script. That provides a clean, single-jump upgrade directly from stock `CWM_GT-S5570i.zip` (`v5.0.2.6`) to `CWM v6.0.5.3` MTD.

---

## 3. Pre-Flash Checklist & Odin Rescue Path

*(Nothing flashed in M5.1. Perform only after M5.2 produces the verified `CWM_6.0.5.3_tassve_MTD_flasher.zip` and TassVE CM11 ROM ZIP.)*

### Safe Move: Stock GT-S5570I BML → MTD CWM v6.0.5.3
1. Confirm existing safety backups are intact offline: stock Nandroid, raw `bml1..bml15`/EFS dump, `RESTORE_GUIDE.txt`.
2. Charge battery ≥ 70%. Insert a **FAT32 microSD card** (mandatory: `fstab.bcm21553` specifies `noemulatedsd`).
3. Copy `CWM_GT-S5570i.zip`, `CWM_6.0.5.3_tassve_MTD_flasher.zip` (built in M5.2), and the TassVE CM11 ROM ZIP to the microSD root.
4. Power off. Hold **Volume Up + Home + Power** to enter Samsung Stock Recovery 3e.
5. Select `apply update from sdcard` → `CWM_GT-S5570i.zip` (boots temporary BML CWM `v5.0.2.6`).
6. In temp CWM `v5.0.2.6`, select `install zip from sdcard` → `CWM_6.0.5.3_tassve_MTD_flasher.zip` (writes merged kernel + `CWM v6.0.5.3` MTD to `/dev/block/bml7`).
7. **Reboot into Recovery** (`advanced` → `reboot recovery`, or power off and hold **Vol Up + Home + Power**). Confirm header reads **`CWM-based Recovery v6.0.5.3`**.
8. Run `wipe data/factory reset`, `wipe cache partition`, `mounts and storage` → `format /system`, `format /data`, `format /cache` (now YAFFS2/MTD).
9. *(Optional)* Flash `TWRP-3.0.2-1-tassve.zip` here if touch recovery is desired.
10. Ready to flash the M5.2 TassVE CM11 ROM ZIP (do NOT flash stock CM11 yet unless testing base hardware first).

### Odin3 v1.85 Rescue Path (MTD → Stock Samsung BML)
1. Install Samsung Android USB Driver on Windows.
2. Power off phone. Hold **Volume Down + Home + Power** until Download Mode appears (press Vol Up to confirm).
3. Launch `..\artifacts\m5_hardware\odin\Odin3_v1.85.exe` (fallback: `Odin_v3.07.zip`).
4. Connect USB; confirm `ID:COM` lights up (`Added!`).
5. Load stock **`GT-S5570I`** firmware (multi-file `BOOT` / `PDA` / `MODEM` / `CSC` + `.pit` only if re-partitioning from MTD back to BML per your `RESTORE_GUIDE.txt`; **never** mix `GT-S5570` `tass` files).
6. Click **Start** and wait for green **PASS!** before disconnecting.

---

## 4. Partition Layout & `/system` Storage Budget

Cross-verified from `androidarmv6/android_device_samsung_tassve` (`cm-11.0/BoardConfig.mk`), `boot_ramdisk/fstab.bcm21553`, and unpacked `cm-11.0.0-GT-S5570i-tassve.zip`:

- **Raw MTD `/system` (`mtdblock8`, `yaffs2`):** `241,172,480 B` = **`230.00 MiB`** (`~215.00 MiB` conservative YAFFS2 usable cap after bad-block reserve)
- **Raw MTD `/data` (`mtdblock10`, `yaffs2`):** `206,831,616 B` = **`197.25 MiB`**
- **Raw MTD `/cache` (`mtdblock9`, `yaffs2`):** present in `fstab.bcm21553`
- **Boot+Recovery (`bml7` / `mtd`):** `7,357,568 B` = **`7.02 MiB`** (CM11 `boot.img` is `4.22 MiB` → `2.80 MiB` headroom)
- **Swap:** `zram0` **`48 MiB`** (`zramsize=50331648,swapprio=1`)

### Stock CM11 `/system` Breakdown

| Directory | Bytes | MiB | Files |
| --- | ---: | ---: | ---: |
| `lib` | `53,180,118` | `50.72` | 240 |
| `priv-app` | `35,752,777` | `34.10` | 27 |
| `app` | `30,458,243` | `29.05` | 37 |
| `framework` | `24,382,272` | `23.25` | 36 |
| `usr` (`icu` 18.36, `srec` 1.84, `share` 0.57 MiB) | `21,882,458` | `20.87` | 63 |
| `fonts` | `9,457,888` | `9.02` | 31 |
| `bin` | `7,122,183` | `6.79` | 104 |
| `tts` (`lang_pico`) | `6,457,984` | `6.16` | 12 |
| `media` | `5,443,002` | `5.19` | 188 |
| `xbin` | `2,704,292` | `2.58` | 30 |
| `etc` | `2,468,625` | `2.35` | 244 |
| `vendor` / `addon.d` / `build.prop` | `26,764` | `0.03` | 5 |
| **Total Stock CM11 `/system`** | **`199,336,606`** | **`190.10`** | **1,017** |

### Projected M5.2 TassVE `/system` Budget Math

| Step | Bytes | MiB | Notes |
| --- | ---: | ---: | --- |
| Stock CM11 `/system` | `199,336,606` | `190.10` | `core-libart.jar` already absent |
| Remove replaced/bloat APKs (incl. CM `Settings.apk` `14.08 MiB`)* | `-41,469,575` | `-39.55` | `Trebuchet`, `Settings`, `DeskClock`, `Calculator`, `Gallery2`, `Camera2`, `CMFileManager`, `DocumentsUI`, `Calendar`, `Browser`, `Apollo`, `WhisperPush`, `LiveWallpapers*`, `LockClock`, `DSPManager`, `Term`, `SoundRecorder`, `PrintSpooler`, `Development`, `BasicDreams`, `PicoTts`, `ThemeChooser`, `VoiceDialer`, `WallpaperCropper` |
| Remove `tts/lang_pico` + `usr/srec` | `-8,383,767` | `-8.00` | Unused voice/TTS bloat |
| High-DPI prune on kept APKs (M4.8 dry-run) | `-220,343` | `-0.21` | Only 33 files — CM11 build is already `ldpi`-prefixed |
| Add 11 `TassVE*.apk` (pure Java/DEX, 0 `.so`) | `+1,015,556` | `+0.97` | Measured from latest `..\artifacts\work\` builds |
| Add `GoogleSansFlex-Regular.ttf` | `+4,057,664` | `+3.87` | From `..\artifacts\m4_assets\fonts\` |
| Add ~18 extra modern CA roots (`156 → 174`) | `+86,400` | `+0.08` | Approximate delta over stock 156 certs |
| **Projected Lean (drop CM `Settings.apk`)** | **`154,422,541`** | **`147.27`** | **`+82.73 MiB` vs 230 MiB / `+67.73 MiB` vs 215 MiB** |
| **Projected Safe (keep CM `Settings.apk`)** | **`169,184,837`** | **`161.35`** | **`+68.65 MiB` vs 230 MiB / `+53.65 MiB` vs 215 MiB** |

*\*Keep essential telephony/providers intact: `TeleService.apk`, `InCallUI.apk` (10 KB VT/IMS JNI stub), `Dialer.apk` (contains `InCallActivity`!), `Contacts.apk`, `Mms.apk` (carrier WAP push), `*Provider.apk`, `PackageInstaller.apk`, `DefaultContainerService.apk`.*

---

## 5. ELF ARMv6 Architecture, HALs & `init.d` Verification

Parsed directly from ELF headers and `.ARM.attributes` (`SHT_ARM_ATTRIBUTES = 0x70000003`):

| Binary / Module | Size (B) | Format | CPU Arch | FP Arch | SIMD / NEON |
| --- | ---: | --- | --- | --- | --- |
| `bin/app_process` | `9,556` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `lib/libdvm.so` | `730,764` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `lib/libssl.so` (`OpenSSL 1.0.1e`) | `270,036` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `bin/rild` | `9,556` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `lib/libbrcm_ril.so` | `369,000` | ELF32 EABI5 | `5TE` (ARMv6 compat) | `VFPv2` | None |
| `lib/egl/libGLES_hgl.so` (VideoCore IV) | `1,165,068` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `lib/hw/{gralloc,hwcomposer,camera,audio.primary,lights}.bcm21553.so` | `9.5–18 KB` | ELF32 EABI5 | `ARM v6K` (`v6E-M`) | `VFPv2` | None |
| `lib/hw/{gps.bcm21553,sensors.tassve}.so` | `26–35 KB` | ELF32 EABI5 | `5TE` (ARMv6 compat) | `VFPv2` | None |
| `lib/modules/bcmdhd.ko` (+ 7 other `.ko`) | `316,428` | ELF32 EABI5 | `6K` (`v6E-M`) | — | None |

- **Zero ARMv7/NEON-only binaries** in core runtime, HALs, RIL, or kernel modules.
- **`init.d` verified working:** `boot_ramdisk/init.rc` calls `exec /system/bin/sysinit`, which runs `/system/bin/logwrapper /system/xbin/run-parts /system/etc/init.d`. Existing entries: `00banner`, `90userinit`. Dropping `/system/etc/init.d/99tassve_tune` (`0755 root:root`) will execute natively on boot.

---

## 6. M5.2 Rebase Blueprint (AOSP 4.4.4 Emulator → CM11 4.4.4 `tassve`)

### DEX Method Counts & Smali Anchor Audit

| Target | DEX Size (B) | Methods / `65,535` | Headroom | Key CM11 vs. AOSP Deltas & Rebase Notes |
| --- | ---: | ---: | ---: | --- |
| `framework.jar` | `9,520,544` | **`63,188`** | **`2,347` (TIGHT!)** | Holds `VolumePanel`, `AlertController`, `ThemeUtils`, `ThemeManager`. Keep M4.7E Volume Controller hooks lean; place any new helper classes in `framework2.jar`! |
| `framework2.jar` | `1,553,684` | `10,174` | `55,361` | Holds `AlertController` (`installContent()V` present, **no `ThemeUtils` refs**). M4.7F `PixelAlertSheetHelper` rebases cleanly here. |
| `android.policy.jar` | `264,524` | `1,973` | `63,562` | `GlobalActions.smali` (`76 KB`) includes CM11 reboot/power menu logic. Rebase M4.7E 2×2 Power Menu carefully preserving CM11 reboot-to-recovery action. |
| `services.jar` | `3,379,016` | `16,424` | `49,111` | Contains `ActivityManagerService`, `ProcessList` (`MAX_CACHED_APPS`), `NotificationManagerService`, `LockSettingsService`, `DevicePolicyManagerService`, `WindowManagerService`, plus CM `ThemeService`. Rebase M3.4a/M4.7J/M4.8 patches cleanly. |
| `conscrypt.jar` | `335,616` | `2,436` | `63,099` | **Exact same baseline as emulator (`OpenSSL 1.0.1e`)**: defaults to `["SSLv3","TLSv1"]`, 35 default ciphers, `TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256` missing. **All 3 M3.4a smali anchors match verbatim** (`SSL_RSA_WITH_RC4_128_MD5`, `OpenSSLServerSocketImpl`, `OpenSSLSocketImpl`). |
| `SystemUI.apk` | `655,820` | `5,326` | `60,209` | Contains `PhoneStatusBar`, `QuickSettingsController`, `QuickSettingsContainerView`, `BatteryMeterView`, `BatteryController`, `RecentsActivity`, `RecentsPanelView`, `NotificationPanelView`, plus **127** CM11 `quicksettings/*.smali` files. No `ThemeManager`/`ThemeUtils` refs inside `SystemUI.apk`. |
| `Keyguard.apk` | `390,952` | `3,502` | `62,033` | Contains `KeyguardHostView`, `KeyguardViewMediator`, `KeyguardStatusView`, `KeyguardPINView`, `KeyguardPatternView`, `KeyguardPasswordView`, `KeyguardSelectorView`. Rebase `PixelSecureLockStage` + clock studio directly. |
| `Dialer.apk` | `1,567,700` | `11,528` | `54,007` | **Contains `InCallActivity` & `InCallPresenter`!** (`app/InCallUI.apk` is only a `10,518 B` JNI stub for `libimscamera_jni.so`/`libvt_jni.so` with no DEX). Keep `Dialer.apk` + `InCallUI.apk` intact; disable only `DialtactsActivity`. |
| `TeleService.apk` | `956,308` | `6,859` | `58,676` | Keep intact for BCM21553 RIL (`libbrcm_ril.so`). |
| `Contacts.apk` | `1,417,052` | `10,902` | `54,633` | Keep intact (or disable launcher entry) alongside `TassVEContacts`. |
| `Mms.apk` | `1,248,424` | `9,275` | `56,260` | Keep default for real carrier MMS WAP push. |
| `Settings.apk` | `2,055,492` | `16,352` | `49,183` | `14.08 MiB` APK (includes CM settings/profiles). Verify in M5.2 whether to drop or retain trimmed fallback. |
| `LatinIME.apk` | `938,532` | `6,193` | `59,342` | Only `3` `ZIP_STORED` dicts (`empty.dict`, `main.dict`, `main_en.dict` `1.07 MB`). Apply M4.4 flat dark skin + M4.8 4-byte alignment. |
| `framework-res.apk` | — | — | — | `12.74 MiB` (`13,363,467 B`). Already `ldpi`-prefixed. Rebase M4.1/M4.7F Mini Pixel theme resources directly via `apktool`. |

### Hardware-Specific Quirks to Handle in M5.2

1. **Wi-Fi Interface Name (`eth0`, NOT `wlan0`!):** `cm11_extracted/system/build.prop` defines `wifi.interface=eth0`, `wifi.ap.interface=wl0.1`, and loads **`bcmdhd.ko`** (not `dhd.ko`). Update any `wlan0`-specific assumptions in `PixelShadeView.java`, `NetworkPages.java`, and `ConnectivityPages.java` to read `wifi.interface` / keep `FEATURE_WIFI` fallback.
2. **Hardware Bezel Keylayout (`sec_key.kl` & `sec_keypad.kl`):** Real BCM21553 bezel keys map through **`/system/usr/keylayout/sec_key.kl`** and **`sec_keypad.kl`** (`key 139 MENU`, `key 102 HOME WAKE`, `key 158 BACK`, `key 107 POWER WAKE`, `key 114/115 VOL WAKE`). M5.2 must patch `key 139 MENU → APP_SWITCH` in **`sec_key.kl` and `sec_keypad.kl`** (plus `Generic.kl` and `qwerty.kl`).
3. **`updater-script` Device Assert:** Stock CM11 asserts `tassve` or **`GT-S5570I`** (uppercase `I`). M5.2 should accept `tassve`, `GT-S5570I`, and `gt-s5570i`/`GT-S5570i` so any recovery build flashes cleanly.
4. **Physical microSD Required:** `fstab.bcm21553` specifies `voldmanaged=sdcard0:auto,noemulatedsd`.
5. **Pre-existing Optimal `build.prop`:** CM11 already ships `ro.config.low_ram=true`, `ro.sf.lcd_density=120`, `dalvik.vm.checkjni=false`, `heapstartsize=5m`, `heapsize=32m`, `heaptargetutilization=0.75`, `heapminfree=512k`, `heapmaxfree=2m`, `persist.sys.prefer_16bpp=1`, `ro.hwui.layer_cache_size=0`, `persist.sys.dalvik.multithread=false`, `ro.build.selinux=1`, and `zram0` `48 MiB`. Preserve all Broadcom/CM hardware props intact.
6. **1-Step Recovery Bridge ZIP:** Package CM11's `boot.img` (`CWM v6.0.5.3` MTD, `set_metadata=True`) with Alberto96's `bmlunlock` + `busybox dd if=boot.img of=/dev/block/bml7` into `CWM_6.0.5.3_tassve_MTD_flasher.zip` so the user jumps cleanly from `CWM_GT-S5570i.zip` (`v5.0.2.6`) straight to `CWM v6.0.5.3` MTD.
