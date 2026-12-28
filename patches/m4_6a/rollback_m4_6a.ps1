[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: rollback_m4_6a only targets tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$BakDir = Join-Path $ArtifactsDir 'backups_m4_6a'
$ManifestPath = Join-Path $BakDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Backup manifest missing: $ManifestPath" }
$manifest = Get-Content $ManifestPath -Raw | ConvertFrom-Json

& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial remount | Out-Null

foreach ($entry in $manifest) {
    $src = Join-Path $BakDir $entry.file
    if (-not (Test-Path $src)) { throw "Backup file missing: $src" }
    & $Adb -s $Serial push $src $entry.remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $($entry.remote); chown 0:0 $($entry.remote)"
    Write-Host "  Restored $($entry.file) -> $($entry.remote)"
}

& $Adb -s $Serial shell "rm -f /data/dalvik-cache/system@framework@framework.jar@classes.dex /data/dalvik-cache/system@framework@services.jar@classes.dex /data/dalvik-cache/system@priv-app@SystemUI.apk@classes.dex /data/dalvik-cache/system@priv-app@Keyguard.apk@classes.dex /data/dalvik-cache/system@priv-app@TassVELauncher.apk@classes.dex; sync"
Write-Host "M4_6A_ROLLBACK_OK (reboot required)"
