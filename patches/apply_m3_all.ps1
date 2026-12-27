# Top-level Milestone 3 replay runner for tassve_kk_mod (or future cloned KitKat mod slots).
# Exact replay order: M3.3 (Tier 1) -> M3.4a (Core Engine) -> M3.4b (UI & Apps) -> M3.5 (Bugs/Purge/Locales).
#
# Portability notes for real CM11 4.4.4 GT-S5570I (tassve) hardware (Milestone 5):
# - Direct ports (smali/XML/script): Dalvik/heap/low_ram build.prop, CA roots, conscrypt TLS 1.2,
#   services.jar OOM/ProcessList/PrintSpooler, SystemUI ImageWallpaper + 3G icon + Recents caps,
#   Launcher2 cell geometry + IconCache + wallpaper dim, TeleService 2G/3G arrays, Settings
#   Display/Accessibility/DevOptions trim, framework-res longPressOnHome/Dreams/thumbnails,
#   binary resources.arsc locale pruning (skipping LatinIME.apk), Fallback.apk removal.
# - Real-hardware verification required (M5): zram/LZO + swappiness + I/O scheduler on Broadcom
#   2.6.35.7 kernel, VideoCore IV HWUI / persist.sys.ui.hw, AssetAtlasService EGL, OpenSSL ARMv6
#   GCM throughput (no NEON), real hardware .kl keylayout, /sd-ext dalvik-cache offload, and
#   strict ARMv6+VFP instruction verification on every shipped native binary/library.

[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('M3_3', 'M3_4a', 'M3_4b', 'M3_5')]
    [string[]]$Stages = @('M3_3', 'M3_4a', 'M3_4b', 'M3_5'),
    [switch]$NoReboot,
    [string]$EmulatorRepoDir
)

$ErrorActionPreference = 'Stop'
if ($EmulatorRepoDir) { $env:TASSVE_EMULATOR_REPO = $EmulatorRepoDir }
. (Join-Path $PSScriptRoot 'm3_3\_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$runners = [ordered]@{
    'M3_3'  = (Join-Path $PSScriptRoot 'm3_3\apply_m3_3.ps1')
    'M3_4a' = (Join-Path $PSScriptRoot 'm3_4\apply_m3_4a.ps1')
    'M3_4b' = (Join-Path $PSScriptRoot 'm3_4\apply_m3_4b.ps1')
    'M3_5'  = (Join-Path $PSScriptRoot 'm3_5\apply_m3_5.ps1')
}

Write-Output "=== TassVE Milestone 3 Full Replay Orchestrator ($AvdName) ==="
Write-Output "Stages: $($Stages -join ' -> ')"

foreach ($s in $Stages) {
    Write-Output ""
    Write-Output "====== Stage $s ($($runners[$s])) ======"
    if ($NoReboot) {
        & $runners[$s] -AvdName $AvdName -Port $Port -NoReboot
    } else {
        & $runners[$s] -AvdName $AvdName -Port $Port
    }
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) {
        throw "Stage $s failed with exit code $LASTEXITCODE."
    }
}

Write-Output ""
Write-Output "=== Milestone 3 Full Replay Complete ==="
