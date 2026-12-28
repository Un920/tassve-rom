[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: M4.6A only modifies tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$OutDir = Join-Path $ArtifactsDir 'work\m4_6a\out'

$files = @(
    @{ local = 'framework-res.apk'; remote = '/system/framework/framework-res.apk'; mode = '644' },
    @{ local = 'framework.jar';     remote = '/system/framework/framework.jar';     mode = '644' },
    @{ local = 'services.jar';      remote = '/system/framework/services.jar';      mode = '644' },
    @{ local = 'SystemUI.apk';      remote = '/system/priv-app/SystemUI.apk';       mode = '644' },
    @{ local = 'Keyguard.apk';      remote = '/system/priv-app/Keyguard.apk';       mode = '644' },
    @{ local = 'TassVELauncher.apk'; remote = '/system/priv-app/TassVELauncher.apk'; mode = '644' }
)

Write-Host "=== Pushing M4.6A binaries to $AvdName ($Serial) ==="
& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial remount | Out-Null

# Push framework jars/apks & system apps
foreach ($f in $files) {
    $src = Join-Path $OutDir $f.local
    if (-not (Test-Path $src)) { throw "Missing built artifact: $src" }
    & $Adb -s $Serial push $src $f.remote | Out-Null
    & $Adb -s $Serial shell "chmod $($f.mode) $($f.remote); chown 0:0 $($f.remote)"
    Write-Host "  Pushed $($f.local) -> $($f.remote)"
}

# Remove stale launcher layout.json so the new 4x4 grid + movable widget seeds cleanly
# (keeps prefs/wallpaper untouched)
& $Adb -s $Serial shell "rm -f /data/data/com.tassve.launcher/files/layout.json"

# Seed M4.6A customization keys
& $Adb -s $Serial shell "settings put secure show_ime_with_hard_keyboard 1"
& $Adb -s $Serial shell "settings put system tassve_lock_clock_style stacked"
& $Adb -s $Serial shell "settings put system tassve_lock_tint 0"
& $Adb -s $Serial shell "settings put system tassve_qs_tiles wifi,data,sound,rotate,bt,airplane,battery,settings"

# Clear stale dalvik-cache entries for updated jars/apks
& $Adb -s $Serial shell "rm -f /data/dalvik-cache/system@framework@framework.jar@classes.dex /data/dalvik-cache/system@framework@services.jar@classes.dex /data/dalvik-cache/system@priv-app@SystemUI.apk@classes.dex /data/dalvik-cache/system@priv-app@Keyguard.apk@classes.dex /data/dalvik-cache/system@priv-app@TassVELauncher.apk@classes.dex"
& $Adb -s $Serial shell "sync"

Write-Host "M4_6A_DEPLOY_OK (reboot required)"
