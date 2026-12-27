[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_5'
$manifestPath = Join-Path $backupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) { throw "Missing backup manifest: $manifestPath" }

$entries = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
Enable-SystemRw -Serial $Serial
foreach ($e in $entries) {
    $local = Join-Path $backupDir $e.relative
    $sha = (Get-FileHash -Path $local -Algorithm SHA256).Hash
    if ($sha -ne $e.sha256) { throw "SHA256 mismatch on backup $($e.relative)" }
    $tmp = "$($e.remote).rollback"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($e.remote)' && chmod 0644 '$($e.remote)' && chown root:root '$($e.remote)'"
    Write-Host "[M4.5 Rollback] Restored $($e.remote)"
}
foreach ($newApk in @('/system/app/TassVECalculator.apk', '/system/app/TassVEClock.apk', '/system/app/TassVEMusic.apk')) {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$newApk'"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*Calculator* /data/dalvik-cache/*DeskClock* /data/dalvik-cache/*Clock* /data/dalvik-cache/*Music* /data/dalvik-cache/*Mms* /data/dalvik-cache/*Gallery*"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.5 Rollback] Complete (cold reboot required)."
