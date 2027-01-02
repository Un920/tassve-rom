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

M3, M4.0, M4.1, M4.2, M4.3, M4.4, M4.5, M4.6A, M4.6B, M4.7A, M4.7B, M4.7C, M4.7C-2, **M4.7D**, **M4.7D-2**, **M4.7D-3**, **M4.7E** (Pixel File Picker, Volume Controller & Power Menu, **Pixel Gallery `TassVEGallery`**), **M4.7F** (Contacts & **System-Wide Pixel Bottom-Sheet Dialog Framework**), **M4.7G** (Settings Expansion & **Pixel Camera `TassVECamera`**), **M4.7H**, **M4.7I**, **M4.7J**, **fix(recents)**, **fix(calc)**, **fix(calendar)**, **fix(ui)**, **fix(ui2)**, **fix(notif)**, **fix(switch)**, **fix(lockscreen)**, **feat(lockscreen)**, **fix(icons)**, and **fix(volume)** are **COMPLETE** (see [PROJECT_STATUS.md](PROJECT_STATUS.md)). Rollbacks: `.\patches\m4_7e\rollback_m4_7e.ps1`, `rollback_m4_7e_volume_power.ps1`, `rollback_m4_7e_gallery.ps1`, `.\patches\m4_7f\rollback_m4_7f_bottom_sheets.ps1`, `.\patches\m4_7g\rollback_m4_7g.ps1` (Camera), `.\patches\m4_7g\rollback_m4_7g_settings.ps1` (Settings), `.\patches\fix_mono_icons\rollback_fix_mono_icons.ps1`, `.\patches\fix_volume_ringer\rollback_fix_volume_ringer.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 5** — Real GT-S5570I Hardware Port / CM11 packaging.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.