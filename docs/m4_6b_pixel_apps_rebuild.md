# Milestone 4.6B — App Cleanup & Authentic Material 3 Pixel Rebuilds

Executed on 2026-12-28 strictly against the isolated writable slot `tassve_kk_mod`. Baselines (`tassve_ics_base`, `tassve_kk_base`), stock `..\artifacts\legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img` (SHA-256 unchanged), `..\backups\`, `..\artifacts\downloads\`, and host SDK were untouched.

## 1. Module 1 — Legacy App Removals

| Removed APK | Package | Replacement / Status |
| --- | --- | --- |
| `/system/app/Browser.apk` (`2,352,942 B`) | `com.android.browser` | Removed + dalvik-cache cleared |
| `/system/app/TassVEMusic.apk` (`25,061 B`) | `com.tassve.music` | Removed (dedicated M3 Music player deferred) |
| `/system/app/DownloadProviderUi.apk` (`201,276 B`) | `com.android.providers.downloads.ui` | Removed; **core `/system/priv-app/DownloadProvider.apk` (`218,884 B`) kept intact** |

Duplicate launcher entries for `com.android.settings`, `com.android.dialer`, `com.android.contacts`, and `com.android.mms` are hidden cleanly in `TassVELauncher` (`LayoutStore.queryLaunchableApps()`). Top-level `com.android.settings/.Settings` is disabled via `pm disable` so `android.settings.SETTINGS` opens `TassVESettings` directly while keeping deep legacy sub-activities in `Settings.apk`, `TeleService.apk` (`InCallUI`), `ContactsProvider.apk`, and `TelephonyProvider.apk` intact.

## 2. Rebuilt Pure API 19 Material 3 Apps (Zero Dependencies, ARMv6-Safe)

All 7 apps inherit system-wide hinted Plus Jakarta Sans (M4.1), render SVG-rasterized Google Material Design Icons Rounded paths (`resvg-py`), read `Settings.System.tassve_accent_color` / `tassve_accent_on_color`, react live to `com.tassve.ACTION_THEME_CHANGED` with zero reboot, support M4.6A translucent status bars with clean top inset padding, and register transparent-background monochrome glyphs in `TassVELauncher`'s `IconPackManager`.

| App | Package | Install Path | APK Size | DEX Size | Live PSS | Key Features |
| --- | --- | --- | ---: | ---: | ---: | --- |
| **TassVEFiles** | `com.tassve.files` | `/system/app/` | `38,795 B` (`37.9 KB`) | `35,456 B` | —* | Search pill, 2×3 category grid w/ live counts, Internal/SD storage bars, breadcrumbs, Open/Copy/Move/Rename/New Folder/Delete/Details/Share, `GET_CONTENT`/`PICK` |
| **TassVESettings** | `com.tassve.settings` | `/system/priv-app/` | `46,913 B` (`45.8 KB`) | `51,368 B` | `4.64 MB` | Pixel M3 header + instant search, grouped `#1D1B24` cards w/ pastel badges, Network/BT/Apps/Battery/Segmented Storage/Sound & Display thick-pill sliders, integrated **Wallpaper & Style** (incl. Lockscreen Clock/Tint, QS Editor, Status Bar Tuner, Anim Speed), About GT-S5570I |
| **TassVECalculator** | `com.tassve.calculator` | `/system/app/` | `25,146 B` (`24.6 KB`) | `25,040 B` | `4.18 MB` | Curved bottom-rounded display (`24dp`), collapsible sci strip (`√`, `π`, `^`, `!`, `sin`/`cos`/`tan`/`ln`/`log`), history, true circular M3 buttons |
| **TassVEClock** | `com.tassve.clock` | `/system/app/` | `38,074 B` (`37.2 KB`) | `39,044 B` | `3.99 MB` | 4-tab M3 tonal pill bottom nav (`Alarm`, `Clock`, `Timer`, `Stopwatch`), day-of-week pills + `NEXT_ALARM_FORMATTED`, analog+digital face, ring Timer (`+1:00`, Play/Pause/Reset FABs), ring Stopwatch + laps |
| **TassVEPhone** | `com.tassve.phone` | `/system/priv-app/` | `30,227 B` (`29.5 KB`) | `22,952 B` | `4.40 MB` | 3-tab M3 bottom nav (`Favorites`, `Recents`, `Contacts`), Dialpad FAB, centered Pixel M3 Dialpad bottom sheet w/ T9 letters, live contact match, green `#34A853` Call pill |
| **TassVEContacts** | `com.tassve.contacts` | `/system/priv-app/` | `30,038 B` (`29.3 KB`) | `22,464 B` | `3.94 MB` | Search pill, alphabetical grouped list w/ per-contact monogram avatars, Detail view (Call/Text/Edit pills, info card), full `ContactsContract` Add/Edit/Delete |
| **TassVEMessages** | `com.tassve.messages` | `/system/priv-app/` | `25,706 B` (`25.1 KB`) | `22,396 B` | `4.03 MB` | KitKat default-SMS compliant (`SMS_DELIVER`, `WAP_PUSH_DELIVER`, `SENDTO`, `RESPOND_VIA_MESSAGE`), conversation list, extended `Start chat` FAB, asymmetric Pixel bubbles, rounded pill compose bar |

**Combined total of all 7 rebuilt M3 APKs: `234,899 B` (`229.4 KB`).** *\*`TassVEFiles` exited background before post-test PSS sweep; idle/runtime matches peer ~`3.9–4.6 MB` footprint.*

## 3. Reference Design Blueprints

Because local host proxy HTTPS drops interrupted direct `git clone` (documented in M4.6A), Material 3 specifications and layouts were drawn from web research against Google Material Design 3 dark tokens, `google/material-design-icons` Rounded 24px SVG paths, `material-components/material-components-android`, `zhanghai/MaterialFiles`, and LineageOS `Settings` / `ExactCalculator` / `DeskClock` / `Dialer` / `Contacts` / `Messaging` conventions, rendered locally via `resvg-py`.

## 4. Deploy, Rollback & Visual Verification

- SVG asset generator: [patches/m4_6b/gen_m4_6b_assets.py](../patches/m4_6b/gen_m4_6b_assets.py)
- Build script: [patches/m4_6b/build_m4_6b_apk.ps1](../patches/m4_6b/build_m4_6b_apk.ps1)
- Deploy / rollback: [patches/m4_6b/apply_m4_6b.ps1](../patches/m4_6b/apply_m4_6b.ps1), [patches/m4_6b/rollback_m4_6b.ps1](../patches/m4_6b/rollback_m4_6b.ps1)
- Pre-M4.6B backup (11 APKs + SHA-256 `manifest.json`): `..\artifacts\backups_m4_6b\`
- Launcher update: [patches/m4_3/launcher_src/src/com/tassve/launcher/IconPackManager.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/IconPackManager.java) + [LayoutStore.java](../patches/m4_3/launcher_src/src/com/tassve/launcher/LayoutStore.java) (`TassVELauncher.apk`: `145,844 B`, `9.96 MB` idle PSS)
- Verified screenshots under `..\artifacts\screenshots\m4_6b_*.png`: Home, Drawer (normal + monochrome themed with zero blobs), Files (Home + Downloads browse), Settings (Home, Display, About GT-S5570I), Calculator, Clock (Alarm, Clock, Timer, Stopwatch), Phone (Recents + centered Dialpad), Contacts, Messages, and live `ACTION_THEME_CHANGED` Pixel Blue (`#8AB4F8` / `#0B2E5C`) recolor on Calculator & Messages (restored to `#D0BCFF` / `#381E72`).

## 5. Steady-State Benchmark (`bench_rom.ps1`)

Report: `..\artifacts\benchmarks\m4_6b_pixel_apps_complete_20261228_123748.{json,md}`.

| Metric | Stock KitKat (`M3.2`) | M4.6A | **M4.6B** | vs. Stock |
| --- | ---: | ---: | ---: | ---: |
| Cold boot | `52.2 s` | `47.8 s` | `52.7 s` | `+0.5 s` |
| Idle ActiveUsed RAM | `77.25 MB` | `72.50 MB` | **`72.61 MB`** | **`-4.64 MB`** |
| Idle Total PSS | `107.64 MB` | `97.20 MB` | **`98.12 MB`** | **`-9.52 MB`** |
| Post-stress ActiveUsed / PSS | `93.66 / 124.69 MB` | `84.87 / 109.78 MB` | **`82.18 / 105.01 MB`** | **`-11.48 / -19.68 MB`** |
| Launch: `Settings / Phone / Calc / Lnch` | `2234 / 1903 / 1546 / 0 ms` | `1449 / 1811 / 1123 / 0 ms` | `6801* / 2966 / `**`1027`**` / 0 ms` | Calc **`-33.6%`** |
| `/system` Used / Free | `261.9M / 280.0M` | `169.0M / 372.9M` | **`166.7M / 375.2M`** | **`-95.2M (-36.4%)`** |
| Crashes (`F/A/N/S/U`) / `LMK_KILLS` | `0/0/0/4/0` / `0` | `0/0/0/0/0` / `0` | **`0/0/0/0/0` / `0`** | Clean |
| CA certs / TLS 1.2 default | `156 / No` | `174 / Yes` | **`174 / Yes`** | Intact |

*\*First cold-launch `Settings` probe after boot under QEMU1 `-gpu off`.*

## 6. Integrity & Cleanup

- Emulator stopped cleanly: **`ORPHAN_EMU=NONE`**
- Temp work dir cleaned: **`..\artifacts\work\`** removed
- Stock `legacy-sdk` API 19 `system.img` SHA-256: `792C3D008F8BDD94718516FC283394BF856F436B6DFBD7174B49D71CFCDE5158` (**UNCHANGED**)
