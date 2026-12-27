[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_3'
$manifestPath = Join-Path $backupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) {
    throw "M4.3 backup manifest not found: $manifestPath"
}
$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 5
Enable-SystemRw -Serial $serial

foreach ($entry in $manifest.files) {
    $local = Join-Path $backupDir ($entry.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) { throw "Backup missing: $local" }
    $hash = (Get-FileHash -Path $local -Algorithm SHA256).Hash
    if ($hash -ne $entry.sha256) { throw "SHA-256 mismatch on backup $local" }
    $tmp = "$($entry.remotePath).m4_3_rb"
    Push-GuestFile -Serial $serial -LocalPath $local -RemotePath $tmp -Mode $entry.mode -Owner $entry.owner
    $null = Invoke-GuestSh -Serial $serial -Cmd "mv '$tmp' '$($entry.remotePath)' && chmod $($entry.mode) '$($entry.remotePath)' && chown $($entry.owner) '$($entry.remotePath)'"
    Write-Host "  [Rollback] Restored $($entry.remotePath)"
}

$null = Invoke-GuestSh -Serial $serial -Cmd 'rm -f /system/priv-app/TassVELauncher.apk /data/dalvik-cache/*TassVELauncher.apk@classes.dex /data/dalvik-cache/*Launcher2.apk@classes.dex'
$null = Invoke-GuestSh -Serial $serial -Cmd 'rm -rf /data/data/com.tassve.launcher'
Sync-AndRemountRo -Serial $serial

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 12 -ForceRestart
$null = Test-M35BootHealth -Serial $serial
Write-Host "=== M4.3 ROLLBACK COMPLETE ==="
