[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_fix_remove_calendar\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Backup manifest missing: $BackupManifest" }

$Apk = Join-Path $ArtifactsDir 'work\fix_remove_calendar\TassVELauncher.apk'
if (-not (Test-Path $Apk)) { throw "Missing built APK: $Apk" }

Write-Host "=== [fix_remove_calendar] Removing Calendar.apk & deploying TassVELauncher.apk to $AvdName ==="
Enable-SystemRw -Serial $Serial

# 1. Remove stock KitKat Calendar.apk, dalvik-cache, and app data
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /system/app/Calendar.apk /system/priv-app/Calendar.apk /data/dalvik-cache/*Calendar.apk@classes.dex && rm -rf /data/data/com.android.calendar"
Write-Host "  REMOVED /system/app/Calendar.apk (+ dalvik-cache & /data/data/com.android.calendar)"

# 2. Verify headless CalendarProvider remains intact
$chk = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -f '/system/priv-app/CalendarProvider.apk' ]; then echo OK; else echo MISSING; fi").Trim()
if ($chk -ne 'OK') { throw "CRITICAL: CalendarProvider.apk missing: /system/priv-app/CalendarProvider.apk" }
Write-Host "  INTACT /system/priv-app/CalendarProvider.apk"

# 3. Deploy updated TassVELauncher.apk atomically with size verification
$tmp = '/system/priv-app/TassVELauncher.apk.fix_rc_new'
Push-GuestFile -Serial $Serial -LocalPath $Apk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $Apk).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "TassVELauncher.apk size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/TassVELauncher.apk' && chmod 644 '/system/priv-app/TassVELauncher.apk' && chown root:root '/system/priv-app/TassVELauncher.apk' && rm -f /data/dalvik-cache/*TassVELauncher.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host ("=== [fix_remove_calendar] DEPLOYED /system/priv-app/TassVELauncher.apk ({0:N0} B; cold reboot next) ===" -f $locSz)
