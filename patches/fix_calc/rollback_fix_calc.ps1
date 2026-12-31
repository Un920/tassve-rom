[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_calc'
$BackupApk = Join-Path $BackupDir 'system\app\TassVECalculator.apk'
if (-not (Test-Path $BackupApk)) { throw "Backup APK missing: $BackupApk" }

Write-Host "=== [fix_calc] Rolling back TassVECalculator.apk on $AvdName ==="
Enable-SystemRw -Serial $Serial
$tmp = '/system/app/TassVECalculator.apk.rollback'
Push-GuestFile -Serial $Serial -LocalPath $BackupApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $BackupApk).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "Rollback size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/app/TassVECalculator.apk' && chmod 644 '/system/app/TassVECalculator.apk' && chown root:root '/system/app/TassVECalculator.apk' && rm -f /data/dalvik-cache/*TassVECalculator.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host ("=== [fix_calc] ROLLBACK COMPLETE ({0:N0} B; cold reboot next) ===" -f $locSz)
