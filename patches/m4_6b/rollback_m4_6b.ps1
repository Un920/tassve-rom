[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: Rollback only modifies tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_6b'
$ManifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $ManifestPath)) { throw "Backup manifest missing: $ManifestPath" }

Write-Host "=== Rolling back M4.6B on $AvdName ($Serial) ==="
& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial remount | Out-Null

# Remove newly added M4.6B APKs
foreach ($rm in @(
    '/system/app/TassVEFiles.apk',
    '/system/priv-app/TassVESettings.apk',
    '/system/priv-app/TassVEPhone.apk',
    '/system/priv-app/TassVEContacts.apk',
    '/system/priv-app/TassVEMessages.apk'
)) {
    & $Adb -s $Serial shell "rm -f $rm"
}

# Restore every backed-up APK verifying SHA-256
$entries = Get-Content $ManifestPath -Raw | ConvertFrom-Json
foreach ($e in $entries) {
    $src = Join-Path $BackupDir $e.name
    if (-not (Test-Path $src)) { throw "Missing backup file: $src" }
    $hash = (Get-FileHash $src -Algorithm SHA256).Hash
    if ($hash -ne $e.sha256) { throw "SHA-256 mismatch for $($e.name)" }
    & $Adb -s $Serial push $src $e.remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $($e.remote); chown 0:0 $($e.remote)"
    Write-Host "  Restored $($e.name) -> $($e.remote)"
}

& $Adb -s $Serial shell "settings put secure sms_default_application com.android.mms"
& $Adb -s $Serial shell "pm enable com.android.settings/.Settings 2>/dev/null || true"
& $Adb -s $Serial shell "rm -f /data/dalvik-cache/*TassVE*classes.dex /data/dalvik-cache/*Browser* /data/dalvik-cache/*DownloadProviderUi*"
& $Adb -s $Serial shell "rm -f /data/data/com.tassve.launcher/files/layout.json"
& $Adb -s $Serial shell "sync"
Write-Host "M4_6B_ROLLBACK_OK (cold reboot required)"
