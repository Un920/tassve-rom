[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_fix_calc\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Backup manifest missing: $BackupManifest" }

$Apk = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVECalculator.apk'
if (-not (Test-Path $Apk)) { throw "Missing built APK: $Apk" }

Write-Host "=== [fix_calc] Deploying TassVECalculator.apk to $AvdName ==="
Enable-SystemRw -Serial $Serial
$tmp = '/system/app/TassVECalculator.apk.fix_calc_new'
Push-GuestFile -Serial $Serial -LocalPath $Apk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$locSz = (Get-Item $Apk).Length
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "TassVECalculator.apk size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/app/TassVECalculator.apk' && chmod 644 '/system/app/TassVECalculator.apk' && chown root:root '/system/app/TassVECalculator.apk' && rm -f /data/dalvik-cache/*TassVECalculator.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host ("=== [fix_calc] DEPLOYED /system/app/TassVECalculator.apk ({0:N0} B; cold reboot next) ===" -f $locSz)
