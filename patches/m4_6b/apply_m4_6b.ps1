[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
if ($AvdName -ne 'tassve_kk_mod') {
    throw "SAFETY: M4.6B only modifies tassve_kk_mod (got '$AvdName')."
}

$RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$Adb = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
$OutDir = Join-Path $ArtifactsDir 'work\m4_6b\out'

$backupManifest = Join-Path $ArtifactsDir 'backups_m4_6b\manifest.json'
if (-not (Test-Path $backupManifest)) {
    throw "Pre-M4.6B backup manifest missing: $backupManifest"
}

Write-Host "=== [M4.6B] Preparing $AvdName ($Serial) ==="
& $Adb -s $Serial wait-for-device | Out-Null
& $Adb -s $Serial root | Out-Null
Start-Sleep -Seconds 2
& $Adb -s $Serial wait-for-device | Out-Null
& $Adb -s $Serial remount | Out-Null

# Module 1: Remove Browser.apk, TassVEMusic.apk, DownloadProviderUi.apk (KEEP DownloadProvider.apk!)
Write-Host "=== [M4.6B 1/3] Removing Browser, Music, DownloadProviderUi ==="
foreach ($rm in @(
    @{ apk = '/system/app/Browser.apk';             dex = '/data/dalvik-cache/system@app@Browser.apk@classes.dex' },
    @{ apk = '/system/app/TassVEMusic.apk';         dex = '/data/dalvik-cache/system@app@TassVEMusic.apk@classes.dex' },
    @{ apk = '/system/app/DownloadProviderUi.apk';  dex = '/data/dalvik-cache/system@app@DownloadProviderUi.apk@classes.dex' }
)) {
    & $Adb -s $Serial shell "rm -f $($rm.apk) $($rm.dex)"
    Write-Host "  Removed $($rm.apk)"
}

# Modules 2-4 + Launcher icon pack: Deploy 7 rebuilt M3 apps + updated TassVELauncher
Write-Host "=== [M4.6B 2/3] Deploying 7 Material 3 APKs + updated TassVELauncher ==="
$deploy = @(
    @{ local = 'TassVEFiles.apk';      remote = '/system/app/TassVEFiles.apk';            dex = 'system@app@TassVEFiles.apk@classes.dex' },
    @{ local = 'TassVECalculator.apk'; remote = '/system/app/TassVECalculator.apk';       dex = 'system@app@TassVECalculator.apk@classes.dex' },
    @{ local = 'TassVEClock.apk';      remote = '/system/app/TassVEClock.apk';            dex = 'system@app@TassVEClock.apk@classes.dex' },
    @{ local = 'TassVESettings.apk';   remote = '/system/priv-app/TassVESettings.apk';    dex = 'system@priv-app@TassVESettings.apk@classes.dex' },
    @{ local = 'TassVEPhone.apk';      remote = '/system/priv-app/TassVEPhone.apk';       dex = 'system@priv-app@TassVEPhone.apk@classes.dex' },
    @{ local = 'TassVEContacts.apk';   remote = '/system/priv-app/TassVEContacts.apk';    dex = 'system@priv-app@TassVEContacts.apk@classes.dex' },
    @{ local = 'TassVEMessages.apk';   remote = '/system/priv-app/TassVEMessages.apk';    dex = 'system@priv-app@TassVEMessages.apk@classes.dex' },
    @{ local = 'TassVELauncher.apk';   remote = '/system/priv-app/TassVELauncher.apk';    dex = 'system@priv-app@TassVELauncher.apk@classes.dex' }
)
foreach ($f in $deploy) {
    $src = Join-Path $OutDir $f.local
    if (-not (Test-Path $src)) { throw "Missing artifact: $src" }
    & $Adb -s $Serial push $src $f.remote | Out-Null
    & $Adb -s $Serial shell "chmod 644 $($f.remote); chown 0:0 $($f.remote); rm -f /data/dalvik-cache/$($f.dex)"
    Write-Host "  Installed $($f.local) -> $($f.remote)"
}

# Set TassVEMessages as default SMS app (KitKat), route SETTINGS directly to TassVESettings, reseed launcher
& $Adb -s $Serial shell "settings put secure sms_default_application com.tassve.messages"
& $Adb -s $Serial shell "pm disable com.android.settings/.Settings 2>/dev/null || true"
& $Adb -s $Serial shell "rm -f /data/data/com.tassve.launcher/files/layout.json"

# Disable duplicate legacy launcher icons? Launcher already hides them; leave Settings/Dialer/Contacts/Mms
# packages intact so deep Android fallback intents and providers continue working cleanly!
# Also verify DownloadProvider.apk is still intact.
Write-Host "=== [M4.6B 3/3] Syncing filesystem ==="
& $Adb -s $Serial shell "ls -l /system/priv-app/DownloadProvider.apk"
& $Adb -s $Serial shell "sync"
Write-Host "M4_6B_DEPLOY_OK (cold reboot twice for dexopt + steady-state bench)"
