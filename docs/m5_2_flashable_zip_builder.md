# Milestone 5.2 — Automated GT-S5570I (`tassve`) Flashable ROM ZIP & CWM 6.0.5.3 MTD Builder

Executed on 2027-01-02 using read-only CM11 base `..\artifacts\m5_hardware\cm-11.0.0-GT-S5570i-tassve.zip`. All build intermediates live in `..\artifacts\work\m5_2\` and both verified, ready-to-flash ZIPs live strictly outside Git in `..\artifacts\m5_hardware\out\`. Protected baselines (`tassve_ics_base`, `tassve_kk_base`, `tassve_kk_mod`), `..\artifacts\legacy-sdk\`, `..\backups\`, `..\artifacts\downloads\`, and host `Android\Sdk` were untouched.

---

## 1. Output Artifacts (`..\artifacts\m5_hardware\out\`)

| Artifact | Size (B) | Size (MiB) | SHA-256 | Signing |
| --- | ---: | ---: | --- | --- |
| `CWM_6.0.5.3_tassve_MTD_flasher.zip` | `5,227,976` | `4.99` | `F67F87287F45950A0B9028B9256D127EB7D6DBA82565E670330B8FD8E07D8D6C` | `jarsigner` (`SHA256withRSA` / `SHA-256`, 2048-bit RSA) |
| `TassVE_MiniPixel_KK444_GT-S5570I.zip` | `92,213,179` | `87.94` | `9BDB07272B2BED005A629DA27173AC1884EFBA4BC608147094CC24E002948A12` | `jarsigner` (`SHA256withRSA` / `SHA-256`, 2048-bit RSA) |

`SHA256SUMS.txt` is written alongside both ZIPs in `..\artifacts\m5_hardware\out\`.

---

## 2. Unpacked `/system` Size & Headroom

- **Unpacked `/system`:** `165,465,069 B` = **`157.80 MiB`** (`995` files)
- **Raw MTD `/system` (`mtdblock8`):** `230.00 MiB` → **`+72.20 MiB` headroom**
- **Conservative YAFFS2 usable cap:** `215.00 MiB` → **`+57.20 MiB` headroom**
- **11 pure-DEX `TassVE*.apk` apps:** `1,015,556 B` (`991.8 KB`, `0` `.so` libs, `zipalign -c 4` OK, `jarsigner -verify` OK)

### CM `Settings.apk` Decision
**Kept `system/priv-app/Settings.apk`** (`14,731,364 B` after high-DPI prune & 4-byte alignment) because CM11 system packages bind directly to it (`Bluetooth`/`BluetoothExt` → `BluetoothPermissionRequest`, `CertInstaller` → `CredentialStorage`, `PackageInstaller` → `DeviceAdminSettingsActivity`, `Keyguard` → `ChooseLockGeneric`, `TeleService` → `BlacklistSettingsActivity`, `SystemUI`/`services.jar` → `TetherSettings`/`UsbSettings`/`DataUsageSummaryActivity`/`MONITORING_CERT_INFO`, plus CM `BootReceiver`/`SuReceiver`/`LtoService`). Its launcher entry and 15 competing legacy UI activities are disabled automatically on first boot inside `/system/etc/init.d/99tassve_tune`, keeping `TassVESettings.apk` as the default Settings experience while leaving `+57.20 MiB` headroom vs the `215.00 MiB` safe YAFFS2 cap.

---

## 3. Reproducible Pipeline (`patches/m5_2/`)

| Script | Role |
| --- | --- |
| `build_tassve_rom.ps1` | Master orchestrator running all 7 stages end-to-end |
| `build_cwm_flasher.py` | Packages CM11 `boot.img` (`4,423,680 B`, `CWM v6.0.5.3` MTD, `set_metadata=True`) + `bmlunlock` + `busybox` + BML-compatible `update-binary` |
| `rebase_conscrypt.py` | Applies M3.4a TLS 1.2 default (`["TLSv1","TLSv1.1","TLSv1.2"]`), 14 modern AEAD/SHA-256/384 cipher suites, 27-entry default order, null-guards |
| `rebase_framework_res.py` | Dynamically resolves CM11 resource IDs (`0x0102026e..0x01020279`, `0x0106004d`, etc.); applies M4.1 colors/drawables, M4.7A motion anims, M4.7F bottom-sheet XMLs/9-patches, M4.7D3 missed-call icons; preserves CM11 manifest/cert; 4B aligns |
| `rebase_framework_jars.py` | Places ALL new framework helpers (`PixelAlertSheetHelper*`, `PixelVolumeController*`) into `framework2.jar` to spare `framework.jar`; keeps `framework.jar` to minimal hooks only (`+5` methods); rebases `android.policy.jar` (`PixelPowerMenu`, `PixelPowerBridge`) |
| `rebase_services.py` | Rebases `ProcessList`, `AssetAtlasService`, `PrintManagerService`/`RemotePrintSpooler`, `WMS.screenshot` (`IS_QEMU` latch), `AppTransition`, `ActivityStack`/`TaskRecord` thumbnail fallbacks, `NotificationManagerService` AppOps fix, `LockSettingsService` perms + `passwordToHash` identity wrappers, `DevicePolicyManagerService` |
| `rebase_systemui.py` | Rebases OLED `#000000` `status_bar_expanded.xml` (keeping CM11 `carrier_label_container` & `@layout/ribbon_settings` stub `gone`), `status_bar_expanded_header.xml`, top-left Google Sans clock, 26×14dp pill battery, `eth0`-aware `PixelShadeView`, `CallChromeBridge`, `PhoneStatusBar$32`/`$8` guards, pulse-free Recents (`0x7f05000c`/`0x7f05000d`), 152 recentered signal/wifi PNGs |
| `rebase_keyguard.py` | Rebases `PixelLockOverlay`/`PixelLockSecurityOverlay`, `ViewManagerHost.drawHostBackgroundTint`, 5 Material Symbols PNGs |
| `rebase_dialer.py` | Rebases M4.7D2 Pixel M3 In-Call UI (`InCallActivity` `invoke-virtual`, `CallCardFragment` `ZI` CM11 signature, `StatusBarNotifier` `v2`/`v3` registers) while keeping CM11 RIL/audio & `InCallUI.apk` JNI stub intact |
| `rebase_latinime.py` | Dynamically resolves CM11 `0x7f0bxxxx` colors, applies flat dark skin (59/59 assets), keeps all `res/raw/*.dict` SHA-256 bit-identical & 4B aligned |
| `assemble_rom_zip.py` | Extracts CM11, debloats 25 stock APKs + `tts/lang_pico` + `usr/srec`, injects rebased stack + 11 `TassVE*.apk` + 14 static Google Sans Flex TTFs + `system_fonts.xml` + 174 CA roots + keylayouts (`key 139 MENU → APP_SWITCH`) + `/system/etc/init.d/99tassve_tune` + `build.prop`, updates `updater-script`, signs |
| `inspect_mtd_repartition.py` | Decompresses CM11 LZMA `zImage` and checks embedded `/proc/config.gz` + `vmlinux` strings for `CONFIG_MTD_CMDLINE_PARTS` |
| `validate_m5_2.py` | Automated 36-check static validator emitting `SHA256SUMS.txt` |

### Key CM11 Rebase Notes
- **`framework.jar` DEX budget preserved:** `63,188 → 63,193 / 65,535` (`+5` methods only). `PixelAlertSheetHelper*` and `PixelVolumeController*` live in `framework2.jar` (`10,639 / 65,535`, loaded on the same `BOOTCLASSPATH`).
- **`PackageParser` system signature rule:** Every patched CM11 stock APK preserves original `AndroidManifest.xml` and `META-INF/CERT.RSA` byte-for-byte.
- **Wi-Fi portability:** `PixelShadeView.java`, `NetworkPages.java`, and `ConnectivityPages.java` now read `wifi.interface` (`eth0` on CM11) via `SystemProperties`, fall back across `wlan0`/`eth0`/`FEATURE_WIFI`, and remove hardcoded `"No wlan0"` messages.
- **Physical bezel key:** `sec_key.kl`, `sec_keypad.kl`, `Generic.kl`, and `qwerty.kl` remap `key 139` (`MENU → APP_SWITCH`) so the left capacitive key opens Pixel Recents natively.
- **Boot tuning & first-boot init:** `/system/etc/init.d/99tassve_tune` (`0755`, idempotent via `sys.tassve.tuned=1`) sets VM/LMK/I/O tuning (`swappiness=40` when `/dev/block/zram0` is present) and runs one-time `pm disable` for `DialtactsActivity`, `PeopleActivity`, and 16 competing CM `Settings.apk` UI activities plus Mini Pixel default settings (`sms_default_application=com.android.mms`, `1.0x` animation scales).

---

## 4. Static Validation Report (`VALIDATION_ALL_PASS checks=36`)

| Category | Check | Result |
| --- | --- | --- |
| CWM Flasher ZIP | `testzip()`, `jarsigner -verify`, contents (`update-binary`, `updater-script`, `bmlunlock`, `busybox`, `boot.img` `4,423,680 B` SHA `6FE4A6A1CC66`), Edify writes `/dev/block/bml7`, ARMv5/v6 ELFs | **PASS (11/11)** |
| ROM ZIP & Budget | `testzip()`, `jarsigner -verify`, unpacked `/system` `157.80 MiB < 215.00 MiB`, zero `goldfish*`, `Trebuchet.apk` absent, `99tassve_tune` present | **PASS (6/6)** |
| Architecture | Zero ARMv7-only ELFs across `348` checked `/system` binaries/`.so`/`.ko`; `0` `.so` libs inside all 11 `TassVE*.apk` | **PASS** |
| APKs & Signatures | All `9` CM11 + `11` `TassVE*.apk`: `aapt dump xmltree` OK, `zipalign -c 4` OK, `arsc_mod4=0`, CM11 `AndroidManifest.xml` & `CERT.RSA` SHA-256 identical, `LatinIME` dicts bit-identical, single HOME launcher (`TassVELauncher.apk`, excluding `Settings.apk` `CryptKeeper`) | **PASS** |
| DEX & Method Counts | `conscrypt.jar` `2,436`, `framework.jar` `63,193`, `framework2.jar` `10,639`, `android.policy.jar` `2,212`, `services.jar` `16,474`, `SystemUI.apk` `6,119`, `Keyguard.apk` `3,916`, `Dialer.apk` `11,787` (all `<= 65,535`, full `baksmali d -a 19` OK) | **PASS (8/8)** |
| Content & Packaging | Zero `"No wlan0"` strings, `sans-serif-medium` + 14 static Google Sans Flex TTFs (no `fvar`), `174` CA roots, `key 139 → APP_SWITCH` in all 4 `.kl`, `build.prop` props preserved, `updater-script` syntax & `set_metadata` paths valid | **PASS (6/6)** |

---

## 5. Deliverable 3 — MTD Repartition Feasibility (Prep for M5.4)

`inspect_mtd_repartition.py` unpacked CM11's `boot.img` (`4,423,680 B`, `ksize=2,802,100 B`, `rsize=1,610,472 B`, `pagesz=4096`, header `cmdline=''`), decompressed the LZMA `zImage` (`vmlinux=8,713,568 B`), and inspected embedded `/proc/config.gz` (`IKCFG_ST..IKCFG_ED`):

- `CONFIG_CMDLINE="androidboot.selinux=enforcing"`
- **`CONFIG_CMDLINE_EXTEND=y`**
- `CONFIG_MTD_PARTITIONS=y`
- **`CONFIG_MTD_CMDLINE_PARTS=y`**
- `CONFIG_MTD_ONENAND_BCM_XBOARD=y`, `CONFIG_MTD_NAND_BRCM_NVSRAM=y`
- `CONFIG_YAFFS_FS=y`, `CONFIG_YAFFS_YAFFS2=y`
- `vmlinux` strings contain `mtdparts=` and `cmdlinepart`; zero hardcoded `0x0e600000` (`230 MiB`) or `0x0c540000` (`197.25 MiB`) u32 constants.

**Verdict: `CONFIG_MTD_CMDLINE_PARTS=SUPPORTED`.**
Because `CONFIG_CMDLINE_EXTEND=y` appends the `boot.img` header `cmdline` to the kernel cmdline, **M5.4 can safely repartition MTD via `mtdparts=<mtd-id>:...` in `boot.img` after M5.3 verifies first boot and reads the exact `/proc/mtd` & `/proc/cmdline` on device.** With unpacked `/system` at **`157.80 MiB`**, shrinking `/system` from `230 MiB` to **`170 MiB`** retains `~12.2 MiB` YAFFS2 bad-block/growth reserve and reclaims **`+60 MiB` for `/data`** (`197.25 MiB → 257.25 MiB`).

---

## 6. M5.3 Copy-to-SD Flashing Instructions

1. Ensure battery ≥ 70%, offline safety backups (`bml1..bml15`/EFS dump, stock Nandroid, `RESTORE_GUIDE.txt`) are intact, and a FAT32 microSD card is inserted (`noemulatedsd`).
2. Copy to the microSD root:
   - `..\artifacts\downloads\CWM_GT-S5570i.zip` (temp BML CWM `v5.0.2.6`)
   - `..\artifacts\m5_hardware\out\CWM_6.0.5.3_tassve_MTD_flasher.zip`
   - `..\artifacts\m5_hardware\out\TassVE_MiniPixel_KK444_GT-S5570I.zip`
3. Boot Stock Recovery 3e (**Vol Up + Home + Power**) → `apply update from sdcard` → `CWM_GT-S5570i.zip`.
4. In temp CWM `v5.0.2.6` → `install zip from sdcard` (signature verification **OFF**) → `CWM_6.0.5.3_tassve_MTD_flasher.zip`.
5. **Reboot into Recovery** (`advanced` → `reboot recovery`, or **Vol Up + Home + Power**). Verify header reads **`CWM-based Recovery v6.0.5.3`**.
6. Run `wipe data/factory reset`, `wipe cache partition`, and under `mounts and storage` format `/system`, `/data`, `/cache`.
7. Select `install zip from sdcard` → `TassVE_MiniPixel_KK444_GT-S5570I.zip` → confirm.
8. Reboot system (first boot builds Dalvik cache; allow 2–3 minutes). Keep `Odin3_v1.85.exe` ready as rescue path.
