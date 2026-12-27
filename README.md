# TassVE ROM

Modernization of **Android 4.4.4 KitKat** for the **Samsung Galaxy Mini Plus (GT-S5570I, codename `tassve`)**: a Broadcom BCM21553 ARMv6 + VFP phone with a 240x320 LDPI display and roughly 270 MB of usable RAM. All work is developed and benchmarked on an emulated KitKat slot before it ever touches hardware.

> **Companion project:** [**tassve-emulator**](https://github.com/Un920/tassve-emulator) is the Flutter desktop workbench used to boot, observe, test, and benchmark this ROM. The patch and benchmark scripts here call its `launch_emu.ps1` / `stop_emu.ps1` lifecycle scripts.

## Target Hardware (never violate)

- CPU: Broadcom BCM21553, ARMv6 + VFP @ 832 MHz. **No ARMv7, no NEON.**
- RAM: about 270 MB usable
- Display: 240x320 @ 120 dpi (LDPI)
- Storage: 512 MB NAND, about 180 MB `/data`

## Milestone Tracker

| Milestone | Scope | Status |
| --- | --- | --- |
| M3.1 | KitKat audit (read-only) | Complete |
| M3.2 | Unmodified KitKat benchmark baseline | Complete |
| M3.3 | Tier 1: Dalvik/build.prop, debloat, kernel VM/LMK/IO tuning, key layout, modern CA roots | Complete |
| M3.4 | Core engine (Conscrypt TLS 1.2, services.jar memory engine) and UI/apps optimization | Complete |
| M3.5 | Bug elimination, unsupported-feature purge, locale pruning, soak test | Complete |
| M4 | UI/UX overhaul and lean replacement system apps | Upcoming |
| M5 | Real GT-S5570I hardware, CM11 packaging, kernel tuning | Upcoming |

### Headline Results (M3.2 unmodified vs M3.5 final, emulated KitKat slot)

| Metric | Before (M3.2) | After (M3.5) | Delta |
| --- | --- | --- | --- |
| Cold boot | 52.2 s | 49.7 s | -2.5 s (-4.8%) |
| Idle ActiveUsed RAM | 77.25 MB | 74.67 MB | -2.58 MB |
| Idle Total PSS | 107.64 MB | 101.29 MB | -6.35 MB (-5.9%) |
| Post-stress Total PSS | 124.69 MB | 106.29 MB | -18.40 MB (-14.8%) |
| Launch: Settings | 2,234 ms | 1,831 ms | -403 ms (-18.0%) |
| `/system` used | 261.9 MB | 190.4 MB | -71.5 MB (-27.3%) |
| CA certificates / TLS 1.2 default | 156 / no | 174 / yes | Modern HTTPS works |
| Crashes (fatal/anr/native/strict/sysui) | 0/0/0/4/0 | 0/0/0/0/0 | Clean |

Full tables: [docs/m3_5_bugfix_soak_results.md](docs/m3_5_bugfix_soak_results.md).

## Directory Layout

```
patches/            ROM patch replay scripts
  apply_m3_all.ps1  Runs M3.3 -> M3.4a -> M3.4b -> M3.5
  m3_3/ m3_4/ m3_5/ Per-milestone modules, rollbacks, smali and Python helpers
scripts/            Audit, benchmark, and tool-check scripts, TlsProbe.smali,
                    _emulator_repo.ps1 (locates the emulator repo scripts)
docs/               Audit, baseline, and per-milestone result reports
```

## Workspace Layout

Clone both repos and keep the shared `artifacts` folder as siblings:

```
GT-S5570I/
  tassve-emulator/   https://github.com/Un920/tassve-emulator
  tassve-rom/        this repo
  artifacts/         legacy SDK, AVDs, tools, benchmarks (not in Git)
```

Scripts find the emulator scripts in `..\tassve-emulator\scripts` first, then `..\tassve-workbench\scripts`. Override with `-EmulatorRepoDir <path>` or `$env:TASSVE_EMULATOR_REPO`.

## Replaying the Patches

Patches only modify private writable slots (default `tassve_kk_mod`). Baseline slots are refused.

```powershell
# Full M3 replay on a cloned KitKat mod slot
.\patches\apply_m3_all.ps1 -AvdName tassve_kk_mod

# One stage only
.\patches\apply_m3_all.ps1 -Stages M3_5

# Custom emulator repo location
.\patches\apply_m3_all.ps1 -EmulatorRepoDir D:\src\tassve-emulator

# Benchmark the slot
.\scripts\bench_rom.ps1 -AvdName tassve_kk_mod -Label m3_5_final
```

Each milestone has a `rollback_*.ps1` where noted. Needed tools (apktool, smali/baksmali) live in `..\artifacts\tools\`; run `.\scripts\tools_check.ps1` to verify.

## Safety

Never commit APKs, JARs, images, dumps, screenshots, or ROM ZIPs. Never touch `..\backups\` (stock NAND/EFS dumps).