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

M3, M4.0–M4.7G, and **M4.8 (Full ROM Audit, Optimization & Pre-Hardware Readiness Pass)** are **AUDITED & LOCKED** (see [PROJECT_STATUS.md](PROJECT_STATUS.md) and [docs/m4_8_rom_audit.md](docs/m4_8_rom_audit.md)). Rollbacks: `.\patches\m4_8\rollback_m4_8.ps1` (M4.8 audit/optimizations), `.\patches\m4_7e\rollback_m4_7e*.ps1`, `.\patches\m4_7f\rollback_m4_7f_bottom_sheets.ps1`, `.\patches\m4_7g\rollback_m4_7g.ps1` (Camera), `.\patches\m4_7g\rollback_m4_7g_settings.ps1` (Settings), `.\patches\fix_mono_icons\rollback_fix_mono_icons.ps1`, `.\patches\fix_volume_ringer\rollback_fix_volume_ringer.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 5** — Real GT-S5570I Hardware Port / CM11 packaging.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.