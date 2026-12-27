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

M3, M4.0, M4.1, M4.2, M4.3, M4.4, and M4.5 are complete (see [PROJECT_STATUS.md](PROJECT_STATUS.md), [docs/benchmarks.md](docs/benchmarks.md), [docs/m4_0_quick_settings_fix.md](docs/m4_0_quick_settings_fix.md), [docs/m4_1_pixel_foundation.md](docs/m4_1_pixel_foundation.md), [docs/m4_2_pixel_systemui.md](docs/m4_2_pixel_systemui.md), [docs/m4_3_pixel_launcher.md](docs/m4_3_pixel_launcher.md), [docs/m4_4_pixel_core_apps.md](docs/m4_4_pixel_core_apps.md), and [docs/m4_5_pixel_essential_apps.md](docs/m4_5_pixel_essential_apps.md)). Replay: `.\patches\apply_m3_all.ps1` + `.\patches\m4_0\01_fix_quick_settings.ps1` + `.\patches\m4_1\apply_m4_1.ps1` + `.\patches\m4_2\apply_m4_2.ps1` + `.\patches\m4_3\apply_m4_3.ps1` + `.\patches\m4_4\apply_m4_4.ps1` + `.\patches\m4_5\apply_m4_5.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 4.6** - Final Visual Polish, Window Transitions & Bugfix Pass on `tassve_kk_mod` (followed by **M5** Real GT-S5570I Hardware Port): widen `TassVEMusic` `SeekBar` height (`18 -> 26 px`), inspect remaining screens/transitions, checkpoint, benchmark with `bench_rom.ps1`, and document in `docs/`.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.