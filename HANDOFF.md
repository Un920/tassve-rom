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

M3 is complete (see [PROJECT_STATUS.md](PROJECT_STATUS.md)). Replay: `.\patches\apply_m3_all.ps1`. Benchmark: `.\scripts\bench_rom.ps1`.

## Next Atomic Step

**Milestone 4.1** - begin the UI/UX overhaul on `tassve_kk_mod`: choose the first target (SystemUI/framework-res theming), checkpoint the slot first, patch, benchmark with `bench_rom.ps1`, and document in `docs/`.

Hardware limits: ARMv6 + VFP, 270 MB RAM, 240x320 LDPI.