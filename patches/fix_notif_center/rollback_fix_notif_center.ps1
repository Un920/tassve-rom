[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$BackupDir = Join-Path $script:M33ArtifactsDir 'backups_fix_notif_center'
$BackupApk = Join-Path $BackupDir 'system\priv-app\SystemUI.apk'
if (-not (Test-Path $BackupApk)) { throw "Backup APK missing: $BackupApk" }

Write-Host "=== [fix_notif_center] Rolling back SystemUI.apk on $AvdName ==="
Enable-SystemRw -Serial $Serial
$tmp = '/system/priv-app/SystemUI.apk.rollback'
Push-GuestFile -Serial $Serial -LocalPath $BackupApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $BackupApk).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "Rollback size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/SystemUI.apk' && chmod 644 '/system/priv-app/SystemUI.apk' && chown root:root '/system/priv-app/SystemUI.apk' && rm -f /data/dalvik-cache/*SystemUI.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host ("=== [fix_notif_center] ROLLBACK COMPLETE ({0:N0} B; cold reboot next) ===" -f $locSz)
