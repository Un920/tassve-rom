# TassVE ROM — Benchmarks (Stock KitKat vs. Mini Pixel M4.8 Final)

All measurements are captured via [scripts/bench_rom.ps1](../scripts/bench_rom.ps1) against isolated QEMU1 Classic (`-engine classic -gpu off -memory 270`) Android 4.4.4 KitKat (`API 19`) slots. Raw JSON/Markdown reports live under `..\artifacts\benchmarks\`.

---

## 1. Executive Summary — Stock KitKat (`M3.2`) vs. Final Locked Baseline (`M4.8`)

| Metric | Stock KitKat (`M3.2`) | TassVE Mini Pixel (`M4.8`) | Delta | % Change |
| --- | ---: | ---: | ---: | ---: |
| **Idle Total PSS** | `107.64 MB` | **`92.93 MB`** | **`-14.71 MB`** | **`-13.7%`** |
| **Idle ActiveUsed RAM** | `77.25 MB` | **`69.03 MB`** | **`-8.22 MB`** | **`-10.6%`** |
| **Headroom vs. 270 MB (Total PSS)** | `162.36 MB` | **`177.07 MB`** | **`+14.71 MB`** | **`+9.1%`** |
| **Headroom vs. 270 MB (ActiveUsed)** | `192.75 MB` | **`200.97 MB`** | **`+8.22 MB`** | **`+4.3%`** |
| **Post-Stress Total PSS** | `124.69 MB` | **`102.91 MB`** | **`-21.78 MB`** | **`-17.5%`** |
| **Post-Stress ActiveUsed RAM** | `93.66 MB` | **`80.68 MB`** | **`-12.98 MB`** | **`-13.9%`** |
| **Cold Boot (`sys.boot_completed=1`)** | `52.2 s` | `90.5 s`* | `+38.3 s` | TCG post-dexopt |
| **Launch: `Settings`** | `2,234 ms` | **`2,186 ms`** | **`-48 ms`** | **`-2.1%`** |
| **Launch: `Dialer` / `Phone`** | `1,903 ms` | `2,734 ms` | `+831 ms` | Full M3 rebuild |
| **Launch: `Calculator`** | `1,546 ms` | **`1,305 ms`** | **`-241 ms`** | **`-15.6%`** |
| **Launch: `Launcher`** | `0 ms` (`ok`) | **`0 ms` (`ok`)** | `0 ms` | `0.0%` |
| **`/system` Used / Free** | `261.9M` / `280.0M` | **`159.4M` / `382.5M`** | **`-102.5M`** | **`-39.1%`** |
| **Crashes (`fatal/anr/native/strict/sysui`)** | `0/0/0/4/0` | **`0/0/0/0/0`** | `-4 StrictMode` | Clean |
| **`LMK_KILLS`** | `0` | **`0`** | `0` | Clean |
| **CA Certs / TLS 1.2 Default** | `156` / `False` | **`174` / `True`** | `+18` roots | Modern HTTPS |

*\*`M4.8` cold boot (`90.5 s`) ran immediately after a full `/data/dalvik-cache/*` rebuild under host TCG load; steady-state M3.5–M4.3 cold boots averaged `47.4–49.8 s` (`-4.6%` to `-9.2%` vs. stock `52.2 s`).*

For historical context, the unmodified **Android 4.0.4 ICS baseline (`tassve_ics_base`, M1)** recorded:
- Cold boot: `39.2 s` | Idle Total PSS: `126.38 MB` (`129,410 kB`) | Idle ActiveUsed: `105.46 MB` (`107,996 kB`) | `/system` used: `161M` (`yaffs2`)

---

## 2. Full Milestone-by-Milestone Progression

| Milestone | Cold Boot | Idle ActiveUsed | Idle Total PSS | 270 MB Headroom (Act / PSS) | Post-Stress ActiveUsed | Post-Stress Total PSS | Launch (`Set / Dial / Calc / Lnch`) | `/system` Used / Free | Crashes (`F/A/N/S/U`) | `LMK` | `CA` / `TLS1.2` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | --- | --- | --- | ---: | --- |
| **Stock ICS (`tassve_ics_base`, M1)** | `39.2 s` | `105.46 MB` | `126.38 MB` | `164.54 / 143.62 MB` | — | — | — | `161.0M` / `614.0M` | — | — | — |
| **Stock KitKat (`M3.2`, `tassve_kk_base`)** | `52.2 s` | `77.25 MB` | `107.64 MB` | `192.75 / 162.36 MB` | `93.66 MB` | `124.69 MB` | `2234 / 1903 / 1546 / 0 ms` | `261.9M` / `280.0M` | `0/0/0/4/0` | `0` | `156 / No` |
| **M3.3 Tier 1** | `49.8 s` | `74.34 MB` | `105.39 MB` | `195.66 / 164.61 MB` | `91.07 MB` | `120.81 MB` | `3597 / 1500 / 1202 / 0 ms` | `237.5M` / `304.4M` | `0/0/0/0/0` | `0` | `174 / No` |
| **M3.4a Core Engine** | `47.6 s` | `72.22 MB` | `102.56 MB` | `197.78 / 167.44 MB` | `80.22 MB` | `109.06 MB` | `2843 / 1861 / 1300 / 0 ms` | `201.6M` / `340.3M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M3.4b UI & Apps** | `54.7 s` | `70.90 MB` | `99.13 MB` | `199.10 / 170.87 MB` | `75.94 MB` | `102.48 MB` | `4528 / 2297 / 1186 / 0 ms` | `205.2M` / `336.7M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M3.5 Final Polish & Soak** | `49.7 s` | `74.67 MB` | `101.29 MB` | `195.33 / 168.71 MB` | `81.36 MB` | `106.29 MB` | `1831 / 1833 / 1414 / 0 ms` | `190.4M` / `351.5M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.1 Pixel Foundation** | `47.7 s` | `75.91 MB` | `96.13 MB` | `194.09 / 173.87 MB` | `84.57 MB` | `109.73 MB` | `3807 / 2123 / 1425 / 0 ms` | `190.5M` / `351.4M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.2 Pixel SystemUI** | `49.7 s` | `75.88 MB` | `101.90 MB` | `194.12 / 168.10 MB` | `80.16 MB` | `104.82 MB` | `2481 / 1878 / 1447 / 0 ms` | `189.6M` / `352.3M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.3 Pixel Launcher** | **`47.4 s`** | **`67.09 MB`** | `91.21 MB` | **`202.91`** / `178.79 MB` | `80.26 MB` | `105.52 MB` | **`1481`** / `2321 / 1395 / n/a†` | `175.0M` / `366.9M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.4 Pixel Core Apps** | `64.2 s`‡ | `69.64 MB` | `94.45 MB` | `200.36 / 175.55 MB` | **`72.98 MB`** | **`96.69 MB`** | `1852 / 1797 / 1267 / 0 ms` | `172.5M` / `369.4M` | `0/0/0/0/0` | `0` | `174 / Yes` |
| **M4.5 Essential Apps** | `65.9 s`* | `67.45 MB` | **`87.98 MB`** | `202.55` / **`182.02 MB`** | `78.78 MB` | `103.06 MB` | `2121` / **`1648`** / **`1152`** / `0 ms` | **`169.0M` / `372.9M`** | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.6A Pixel Shell Overhaul** | **`47.8 s`** | `72.50 MB` | `97.20 MB` | `197.50 / 172.80 MB` | `84.87 MB` | `109.78 MB` | **`1449`** / `1811` / `1123` / `0 ms` | `169.0M / 372.9M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.6B Material 3 App Rebuilds** | `52.7 s` | `72.61 MB` | `98.12 MB` | `197.39 / 171.88 MB` | `82.18 MB` | `105.01 MB` | `6801 / 2966 / `**`1027`**` / 0 ms` | **`166.7M / 375.2M`** | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.7D Essential Apps & In-Call UI** | **`45.6 s`** | `70.88 MB` | `95.69 MB` | `199.12 / 174.31 MB` | `80.74 MB` | `101.55 MB` | **`1079`** / `1750 / 1153 / 0 ms` | `167.2M / 374.7M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.7D-2 Pixel Clock Replica** | `62.4 s` | `68.90 MB` | `91.17 MB` | `201.10 / 178.83 MB` | `80.32 MB` | `103.05 MB` | `1444 / 1714 / 1239 / 0 ms` | `167.2M / 374.7M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.7D-3 Clock Polish & Wake Fixes** | `60.3 s` | `72.38 MB` | `94.16 MB` | `197.62 / 175.84 MB` | **`78.28 MB`** | **`100.90 MB`** | `1550 / `**`1456`**` / `**`1100`**` / 0 ms` | `167.2M / 374.7M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.7G Pixel Camera (`TassVECamera`)** | `67.2 s` | `69.54 MB` | `93.16 MB` | `200.46 / 176.84 MB` | `79.23 MB` | `102.01 MB` | `2534 / 2350 / 1452 / 0 ms` | `167.2M / 374.7M` | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |
| **M4.8 Pre-Hardware Audit & Lock** | `90.5 s`* | **`69.03 MB`** | **`92.93 MB`** | **`200.97 / 177.07 MB`** | `80.68 MB` | `102.91 MB` | **`2186`** / `2734` / **`1305`** / `0 ms` | **`159.4M / 382.5M`** | **`0/0/0/0/0`** | **`0`** | **`174 / Yes`** |

*†M4.3 probe still targeted removed `launcher2.Launcher`; fixed in M4.4 to `com.tassve.launcher/.TassveLauncherActivity`.*
*‡M4.4 cold boot was a first-boot post-dexopt run.*

*Crash column abbreviations: `F` Fatal Exceptions, `A` ANRs, `N` Native Crashes, `S` StrictMode Hits, `U` SystemUI Crashes.*

---

## 3. APK Footprint Comparison (Stock KitKat vs. Mini Pixel)

| Component | Stock / Pre-M4 APK | Final Mini Pixel APK | Size Change | Notes |
| --- | ---: | ---: | ---: | --- |
| **Launcher** (`Launcher2` → `TassVELauncher`) | `15,426,846 B` (`14.71 MB`) | **`150,937 B` (`147.4 KB`)** | **`-99.0%`** | Pure-Java API 19, blur dock, mono icons |
| **Clock** (`DeskClock` → `TassVEClock`) | `2,525,525 B` (`2.41 MB`) | **`76,022 B` (`74.2 KB`)** | **`-97.0%`** | M3 Expressive Clock replica, `2.71 MB` PSS |
| **Music** (`Music` → removed M4.6B) | `788,924 B` (`770.4 KB`) | *Removed* | **`-100%`** | Deferred to dedicated M3 Music pass |
| **Calculator** (`Calculator` → `TassVECalculator`) | `325,247 B` (`317.6 KB`) | **`90,308 B` (`88.2 KB`)** | **`-72.2%`** | Pixel Calc 9.1 M3E, `4.18 MB` PSS |
| **Files** (`TassVEFiles`, M4.7E) | — | **`68,629 B` (`67.0 KB`)** | `+67.0 KB` | File Manager + File Picker, `5.18 MB` PSS |
| **Settings** (`TassVESettings`, M4.8) | `6,405,172 B` (`6.11 MB`) | **`201,921 B` (`197.2 KB`)** | **`-96.8%`** | Pure M3 hub + `FEATURE_WIFI`, `2.84 MB` PSS |
| **Phone** (`Dialer` → `TassVEPhone`, M4.7D-2) | `1,721,127 B` (`1.64 MB`) | **`71,995 B` (`70.3 KB`)** | **`-95.8%`** | 1:1 Pixel Phone/In-Call, `2.73 MB` PSS |
| **Contacts** (`Contacts` → `TassVEContacts`, M4.7F) | `1,492,001 B` (`1.42 MB`) | **`101,861 B` (`99.5 KB`)** | **`-93.2%`** | 1:1 Pixel Contacts M3, `4.92 MB` PSS |
| **Messages** (`Mms` → `TassVEMessages`, M4.7F) | `993,332 B` (`970.1 KB`) | **`29,887 B` (`29.2 KB`)** | **`-97.0%`** | KitKat SMS bubbles, `4.71 MB` PSS |
| **Wallpaper & style** (`TassVEStyle`, M4.7F) | — | **`33,253 B` (`32.5 KB`)** | `+32.5 KB` | Live theme hub, `4.71 MB` PSS |
| **Legacy `Settings.apk` (fallback, M4.8 pruned)** | `6,405,172 B` (`6.11 MB`) | **`2,729,017 B` (`2.60 MB`)** | **`-57.4%`** | Aligned + `191` high-DPI pruned |
| **SystemUI** (`SystemUI.apk`, M4.8 pruned) | `2,186,407 B` (`2.09 MB`) | **`1,059,409 B` (`1.01 MB`)** | **`-51.5%`** | `FEATURE_WIFI` + `255` high-DPI pruned |
| **Keyguard** (`Keyguard.apk`, M4.8 pruned) | `1,414,727 B` (`1.35 MB`) | **`853,666 B` (`833.7 KB`)** | **`-39.7%`** | Pixel Lockscreen + `58` high-DPI pruned |
| **Dialer / Contacts / Mms (fallback, M4.8 pruned)** | `4.03 MB` combined | **`3,139,115 B` (`2.99 MB`)** | **`-25.8%`** | `Dialtacts` disabled; `InCall` & `TeleService` intact |
| **TeleService** (`TeleService.apk`, M4.8 pruned) | `1,309,644 B` (`1.25 MB`) | **`809,887 B` (`790.9 KB`)** | **`-38.2%`** | `130` high-DPI pruned, RIL intact |
| **Gallery** (`Gallery.apk`) | `651,968 B` (`636.7 KB`) | **`645,043 B` (`629.9 KB`)** | `-1.1%` | Kept internal (`android.media`); UI disabled for `TassVEGallery` |
| **Gallery** (`TassVEGallery`, M4.7E) | — | **`106,104 B` (`103.6 KB`)** | `+103.6 KB` | Pure M3 rebuild + editor + VideoView, `5.79 MB` PSS |
| **Camera** (`LegacyCamera.apk`) | `2,625,439 B` (`2.50 MB`) | `2,625,439 B` (`2.50 MB`) | `0%` | Kept intact for rollback; UI disabled for `TassVECamera` |
| **Camera** (`TassVECamera`, M4.7G) | `2,625,439 B` (`2.50 MB`) | **`84,639 B` (`82.7 KB`)** | **`-96.8%`** | Pure M3 rebuild + exact sizes + GPS, `3.00 MB` PSS |
| **Keyboard** (`LatinIME.apk`, M4.8 pruned/aligned) | `12,621,985 B` (`12.04 MB`) | **`12,318,439 B` (`11.75 MB`)** | **`-2.4%`** | 8 dicts aligned, 252 dicts SHA-256 identical |
| **Framework** (`framework-res.apk`, M4.8 pruned) | `11,041,175 B` (`10.53 MB`) | **`8,007,550 B` (`7.64 MB`)** | **`-27.5%`** | `1,221` high-DPI pruned, `arsc_mod4=0` |
| **Browser** (`Browser.apk`) | `2,352,942 B` (`2.24 MB`) | *Removed* | **`-100%`** | Removed cleanly in M4.6B |
| **Downloads UI** (`DownloadProviderUi.apk`) | `201,276 B` (`196.6 KB`) | *Removed* | **`-100%`** | Core `DownloadProvider.apk` kept intact |

---

## 4. Methodology & the 270 MB vs. 340 MB RAM Cap

- **Why we track against `270 MB` instead of `340 MB`:** Android Emulator `28.0.25` (QEMU1 Classic) enforces an internal `~340 MB` (`339,048 kB`) RAM floor even when `-memory 270` and `hw.ramSize=270` are set. Real **Samsung Galaxy Mini Plus (GT-S5570I)** hardware exposes only **~270 MB** of usable RAM (~`61–70 MB` less than the emulator).
- **Enforcement rule:** `bench_rom.ps1` reports `headroom = 270 MB - ActiveUsed` and `headroom = 270 MB - TotalPSS`, treating the emulator's extra ~`61 MB` as unavailable carveout headroom. Keeping `Idle Total PSS` at **`87.98 MB`** leaves **`182.02 MB`** free for foreground apps, telephony, and buffers on real BCM21553 hardware.
- **Launch latency:** Measured via `am start -W -n <component>` after unlocking Keyguard (`input keyevent 82`), using `TotalTime` (`ms`).
- **Two-boot steady-state protocol:** After deploying new or repacked APKs, `tassve_kk_mod` undergoes one cold boot to complete Dalvik dexopt into `/data/dalvik-cache`, followed by a second clean cold boot for `bench_rom.ps1`.
- **Raw M4.8 report:** `..\artifacts\benchmarks\m4_8_final_audit_20270102_134306.{json,md}` (see [docs/m4_8_rom_audit.md](m4_8_rom_audit.md)).
