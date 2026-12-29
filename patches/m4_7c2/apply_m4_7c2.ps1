[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$ApkLocal = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7c2'

if (-not (Test-Path $ApkLocal)) { throw "Missing built APK: $ApkLocal" }
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Pre-M4.7C-2 backup manifest missing: $BackupDir\manifest.json"
}

$LegacyActivities = @(
    'com.android.settings/.Settings',
    'com.android.settings/.Settings$WifiSettingsActivity',
    'com.android.settings/.Settings$WirelessSettingsActivity',
    'com.android.settings/.Settings$BluetoothSettingsActivity',
    'com.android.settings/.Settings$DisplaySettingsActivity',
    'com.android.settings/.Settings$SoundSettingsActivity',
    'com.android.settings/.Settings$ManageApplicationsActivity',
    'com.android.settings/.applications.InstalledAppDetails',
    'com.android.settings/.Settings$SecuritySettingsActivity',
    'com.android.settings/.Settings$DateTimeSettingsActivity',
    'com.android.settings/.Settings$LocalePickerActivity',
    'com.android.settings/.Settings$InputMethodAndLanguageSettingsActivity',
    'com.android.settings/.Settings$DeviceInfoSettingsActivity',
    'com.android.settings/.Settings$StorageSettingsActivity',
    'com.android.settings/.Settings$DevelopmentSettingsActivity',
    'com.android.settings/.Settings$PowerUsageSummaryActivity'
)

Write-Host "=== [M4.7C-2] Deploying TassVESettings.apk to $AvdName ==="
Enable-SystemRw -Serial $Serial
$tmp = '/system/priv-app/TassVESettings.apk.m4_7c2_new'
Push-GuestFile -Serial $Serial -LocalPath $ApkLocal -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/TassVESettings.apk' && chmod 0644 '/system/priv-app/TassVESettings.apk' && chown root:root '/system/priv-app/TassVESettings.apk' && rm -f /data/dalvik-cache/*TassVESettings.apk@classes.dex"
$fi = Get-Item $ApkLocal
Write-Host ("  DEPLOYED /system/priv-app/TassVESettings.apk ({0:N0} B)" -f $fi.Length)
Sync-AndRemountRo -Serial $Serial

Write-Host "=== [M4.7C-2] Disabling competing legacy com.android.settings UI activities ==="
[System.IO.File]::WriteAllLines((Join-Path $BackupDir 'disabled_settings_activities.txt'), $LegacyActivities, (New-Object System.Text.UTF8Encoding $false))
foreach ($c in $LegacyActivities) {
    $out = (Invoke-GuestSh -Serial $Serial -Cmd "pm disable '$c'").Trim()
    Write-Host "  $out"
}

Write-Host "=== [M4.7C-2] DEPLOY COMPLETE (cold reboot next) ==="
