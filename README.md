# TassVE ROM

Modernization of **Android 4.4.4 KitKat** for the **Samsung Galaxy Mini Plus (GT-S5570I, codename `tassve`)**: a Broadcom BCM21553 ARMv6 + VFP phone with a 240x320 LDPI display and roughly 270 MB of usable RAM. All work is developed and benchmarked on an emulated KitKat slot before it ever touches hardware.

> **Companion project:** [**tassve-emulator**](https://github.com/Un920/tassve-emulator) is the Flutter desktop workbench used to boot, observe, test, and benchmark this ROM. The patch and benchmark scripts here call its `launch_emu.ps1` / `stop_emu.ps1` lifecycle scripts.

## Target Hardware (never violate)

- CPU: Broadcom BCM21553, ARMv6 + VFP @ 832 MHz. **No ARMv7, no NEON.**
- RAM: about 270 MB usable
- Display: 240x320 @ 120 dpi (LDPI)
- Storage: 512 MB NAND, about 180 MB `/data`

## Headline Benchmark — Stock KitKat vs. TassVE Mini Pixel (`M4.5`)

| Metric | Stock KitKat (`M3.2`) | TassVE Mini Pixel (`M4.5`) | Delta |
| --- | ---: | ---: | ---: |
| **Idle Total PSS** | `107.64 MB` | **`87.98 MB`** | **`-19.66 MB (-18.3%)`** |
| **Idle ActiveUsed RAM** | `77.25 MB` | **`67.45 MB`** | **`-9.80 MB (-12.7%)`** |
| **270 MB Cap Headroom (Total PSS)** | `162.36 MB` | **`182.02 MB`** | **`+19.66 MB (+12.1%)`** |
| **Post-Stress Total PSS** | `124.69 MB` | **`103.06 MB`** | **`-21.63 MB (-17.3%)`** |
| **Launch: `Settings` / `Dialer` / `Calculator`** | `2234 / 1903 / 1546 ms` | `2121` / **`1648`** / **`1152 ms`** | `-113 / -255 / -394 ms` |
| **`/system` Used / Free** | `261.9M` / `280.0M` | **`169.0M` / `372.9M`** | **`-92.9M (-35.5%)`** |
| **Launcher / Clock / Calc / Music APK** | `14.7M / 2.4M / 318K / 770K` | **`111K / 33K / 21K / 25K`** | **`-93%` to `-99%`** |
| **CA Certs / TLS 1.2 Default** | `156` / No | **`174` / Yes** | Modern HTTPS works |
| **Crashes (`fatal/anr/native/strict/sysui`)** | `0/0/0/4/0` | **`0/0/0/0/0`** | Clean |

Full milestone-by-milestone tables, APK footprints, and 270 MB hardware-cap methodology: **[docs/benchmarks.md](docs/benchmarks.md)**.

## Milestone Tracker

| Milestone | Scope | Status |
| --- | --- | --- |
| M3.1 | KitKat audit (read-only) | Complete |
| M3.2 | Unmodified KitKat benchmark baseline | Complete |
| M3.3 | Tier 1: Dalvik/build.prop, debloat, kernel VM/LMK/IO tuning, key layout, modern CA roots | Complete |
| M3.4 | Core engine (Conscrypt TLS 1.2, services.jar memory engine) and UI/apps optimization | Complete |
| M3.5 | Bug elimination, unsupported-feature purge, locale pruning, soak test | Complete |
| M4.0 | Pre-M4 repo-bridge verification & Quick Settings fix | Complete |
| M4.1 | Mini Pixel design system, hinted Plus Jakarta Sans LDPI font & `framework-res` theme | Complete |
| M4.2 | Mini Pixel 2-stage shade, Material Symbols icons, Recents & Lockscreen | Complete |
| M4.3 | Custom ultra-lean `TassVELauncher` (`111 KB`) & native Pixel widgets | Complete |
| M4.4 | `TassVEStyle` hub, Mini Pixel `Settings`, `Dialer`/`Contacts` & flat dark `LatinIME` | Complete |
| M4.5 | Essential apps overhaul (`TassVECalculator`, `TassVEClock`, `TassVEMusic`, `Mms`, `Gallery`) & benchmarks | Complete |
| M4.6 | Final visual polish, window transitions & bugfix pass | Next |
| M5 | Real GT-S5570I hardware, CM11 packaging, kernel tuning | Upcoming |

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