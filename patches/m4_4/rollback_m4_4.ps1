[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_4'
$manifestPath = Join-Path $backupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) {
    throw "Backup manifest missing: $manifestPath"
}
$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json

Enable-SystemRw -Serial $Serial
foreach ($f in $manifest.files) {
    $local = Join-Path $backupDir ($f.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) { throw "Backup file missing: $local" }
    $hash = (Get-FileHash -Path $local -Algorithm SHA256).Hash
    if ($hash -ne $f.sha256) { throw "Backup hash mismatch for $($f.relativePath)" }
    $rem = $f.remotePath
    $tmp = "$rem.rollback"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $fn = Split-Path -Leaf $rem
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$rem' && chmod 0644 '$rem' && chown root:root '$rem' && rm -f /data/dalvik-cache/*$fn@classes.dex"
    Write-Host "[M4.4 Rollback] Restored $rem"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /system/priv-app/TassVEStyle.apk /data/dalvik-cache/*TassVEStyle.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.4 Rollback] Complete (cold reboot required)."
