# TassVE ROM

Modernization of **Android 4.4.4 KitKat** for the **Samsung Galaxy Mini Plus (GT-S5570I, codename `tassve`)**: a Broadcom BCM21553 ARMv6 + VFP phone with a 240x320 LDPI display and roughly 270 MB of usable RAM. All work is developed and benchmarked on an emulated KitKat slot before it ever touches hardware.

> **Companion project:** [**tassve-emulator**](https://github.com/Un920/tassve-emulator) is the Flutter desktop workbench used to boot, observe, test, and benchmark this ROM. The patch and benchmark scripts here call its `launch_emu.ps1` / `stop_emu.ps1` lifecycle scripts.

## Target Hardware (never violate)

- CPU: Broadcom BCM21553, ARMv6 + VFP @ 832 MHz. **No ARMv7, no NEON.**
- RAM: about 270 MB usable
- Display: 240x320 @ 120 dpi (LDPI)
- Storage: 512 MB NAND, about 180 MB `/data`

## Headline Benchmark — Stock KitKat vs. TassVE Mini Pixel (`M4.6B`)

| Metric | Stock KitKat (`M3.2`) | TassVE Mini Pixel (`M4.6B`) | Delta |
| --- | ---: | ---: | ---: |
| **Idle Total PSS** | `107.64 MB` | **`98.12 MB`** | **`-9.52 MB (-8.8%)`** |
| **Idle ActiveUsed RAM** | `77.25 MB` | **`72.61 MB`** | **`-4.64 MB (-6.0%)`** |
| **270 MB Cap Headroom (Total PSS)** | `162.36 MB` | **`171.88 MB`** | **`+9.52 MB (+5.9%)`** |
| **Post-Stress Total PSS** | `124.69 MB` | **`105.01 MB`** | **`-19.68 MB (-15.8%)`** |
| **Launch: `Settings` / `Phone` / `Calculator`** | `2234 / 1903 / 1546 ms` | `6801* / 2966 / `**`1027 ms`** | Calc **`-519 ms (-33.6%)`** |
| **`/system` Used / Free** | `261.9M` / `280.0M` | **`166.7M` / `375.2M`** | **`-95.2M (-36.4%)`** |
| **7 M3 Apps Combined (`Files/Settings/Calc/Clock/Phone/Contacts/Msg`)** | `~13.1 MB` stock | **`229.4 KB` total** | **`-98.3%`** |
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
| M4.6 | Authentic Pixel shell overhaul (M4.6A) & 7 Material 3 app rebuilds (M4.6B) | Complete |
| M5 | Real GT-S5570I hardware, CM11 packaging, kernel tuning | Next |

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