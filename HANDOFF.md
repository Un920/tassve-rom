# Handoff - TassVE ROM

Read this, then [PROJECT_STATUS.md](PROJECT_STATUS.md).

## Workspace

- ROM repo: `C:\Users\Un9\Desktop\GT-S5570I\tassve-rom` (`https://github.com/Un920/tassve-rom.git`, branch `main`)
- Emulator repo (sibling, provides launch/stop/checkpoint scripts): `..\tassve-emulator` (`https://github.com/Un920/tassve-emulator.git`)
- Shared external artifacts (not in Git): `..\artifacts\` (legacy-sdk, avd, checkpoints, tools, benchmarks)

## Safety Rules

- Never read, list, modify, or delete `..\backups\`.
- Never modify `..\artifacts\avd\`, `legacy-sdk\`, `checkpoints\`, `tools\`, `downloads\` baseline content, or the host Android SDK.
- Never print or commit `%USERPROFILE%\.emulator_console_auth_token`.
- Never commit APKs, JARs, images, screenshots, or ZIPs.
- Patch only private mod slots (`tassve_kk_mod`); baselines `tassve_ics_base` and `tassve_kk_base` are protected.

## State

M3, M4.0, M4.1, M4.2, M4.3, M4.4, M4.5, M4.6A, M4.6B, M4.7A, M4.7B, M4.7C, M4.7C-2, **M4.7D**, **M4.7D-2** (Pixel Clock Expressive replica + **APK-inspected 1:1 Google Phone v250 `TassVEPhone.apk` `70.3 KB` & `Dialer.apk` In-Call/Incoming UI** + **unified full-screen Pixel M3 `ContactEditorActivity` in `TassVEContacts.apk` `54.1 KB`** with legacy `com.android.contacts` editor/launcher activities disabled and Phone/Messages wired to it; `0` crashes), and **M4.7D-3** (live M3 Timer notification, wheel picker, in-place alarm expand, screen-off wakeup) are **COMPLETE** (see [PROJECT_STATUS.md](PROJECT_STATUS.md), [docs/m4_7d_essential_apps.md](docs/m4_7d_essential_apps.md), and [docs/m4_7d2_pixel_phone.md](docs/m4_7d2_pixel_phone.md)). Replay includes `.\patches\m4_7d2\build_phone.ps1`, `.\patches\m4_7d2\patch_dialer_m4_7d2.ps1`, `.\patches\m4_7d2\apply_m4_7d2.ps1`, `.\patches\m4_7d2\apply_contact_editor.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 5** — Real GT-S5570I Hardware Port / CM11 packaging.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.