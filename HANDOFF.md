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

M3, M4.0–M4.8 (**AUDITED & LOCKED**), and **M5.1 (GT-S5570I CM11 Base, MTD Recovery & Odin Rescue Sourcing + Deep Audit)** are **COMPLETE** (see [PROJECT_STATUS.md](PROJECT_STATUS.md) and [docs/m5_1_hardware_sourcing_audit.md](docs/m5_1_hardware_sourcing_audit.md)). Hardware artifacts live strictly outside Git in `..\artifacts\m5_hardware\`. Rollbacks: `.\patches\m4_8\rollback_m4_8.ps1` (M4.8 audit/optimizations), `.\patches\m4_7e\rollback_m4_7e*.ps1`, `.\patches\m4_7f\rollback_m4_7f_bottom_sheets.ps1`, `.\patches\m4_7g\rollback_m4_7g.ps1` (Camera), `.\patches\m4_7g\rollback_m4_7g_settings.ps1` (Settings), `.\patches\fix_mono_icons\rollback_fix_mono_icons.ps1`, `.\patches\fix_volume_ringer\rollback_fix_volume_ringer.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 5.2** — Automated GT-S5570I Flashable ZIP Builder (incl. `CWM_6.0.5.3_tassve_MTD_flasher.zip` bridge, `wifi.interface=eth0` + `bcmdhd.ko` check, `sec_key.kl`/`sec_keypad.kl` key `139`, `framework.jar` `63,188/65,535` method budget, and CM11 rebase).

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.