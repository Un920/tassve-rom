[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: M4.7A-Fix only modifies tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$OutDir = Join-Path $ArtifactsDir 'work\m4_7a_fix\out'

& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial remount | Out-Null

foreach ($b in @(
    @{ local='services.jar';      remote='/system/framework/services.jar' },
    @{ local='framework-res.apk'; remote='/system/framework/framework-res.apk' },
    @{ local='SystemUI.apk';      remote='/system/priv-app/SystemUI.apk' },
    @{ local='TassVELauncher.apk'; remote='/system/priv-app/TassVELauncher.apk' }
)) {
    $src = Join-Path $OutDir $b.local
    if (-not (Test-Path $src)) { throw "Missing: $src" }
    & $Adb -s $Serial push $src $b.remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $($b.remote); chown 0:0 $($b.remote)"
    Write-Host "  Pushed $($b.local) -> $($b.remote) ($((Get-Item $src).Length) B)"
}

# Ensure 1.0x animation scale so real M3 300-350ms curves play smoothly!
& $Adb -s $Serial shell "settings put global window_animation_scale 1.0; settings put global transition_animation_scale 1.0; settings put global animator_duration_scale 1.0; settings put system tassve_anim_scale 1.0"
& $Adb -s $Serial shell "rm -f /data/dalvik-cache/system@framework@services.jar@classes.dex /data/dalvik-cache/system@priv-app@SystemUI.apk@classes.dex /data/dalvik-cache/system@priv-app@TassVELauncher.apk@classes.dex; sync"
Write-Host "M4_7A_FIX_DEPLOY_OK (cold reboot required)"
