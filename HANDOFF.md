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

M3, M4.0, M4.1, M4.2, M4.3, M4.4, M4.5, M4.6A, M4.6B, M4.7A, and **M4.7B** (incl. all 3 follow-up polish passes + SystemUI tint shade / baked-blur Recents) are **COMPLETE** (see [PROJECT_STATUS.md](PROJECT_STATUS.md), [docs/benchmarks.md](docs/benchmarks.md), [docs/m4_7a_shell_shade_recents.md](docs/m4_7a_shell_shade_recents.md), and [docs/m4_7b_launcher_overhaul.md](docs/m4_7b_launcher_overhaul.md)). Replay includes `.\patches\m4_6a\apply_m4_6a.ps1` + `.\patches\m4_6b\apply_m4_6b.ps1` + `.\patches\m4_7a\build_m4_7a.ps1` + `.\patches\m4_7a\apply_m4_7a.ps1` + `.\patches\m4_3\build_launcher.ps1` + `.\patches\m4_4\build_style.ps1` + `.\patches\m4_6b\build_m4_6b_apk.ps1 -App settings` + `.\patches\m4_7b\apply_m4_7b.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**M4.7C** — Settings / Apps polish, then M4.7D and **Milestone 5** Real GT-S5570I Hardware Port / CM11 packaging.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.