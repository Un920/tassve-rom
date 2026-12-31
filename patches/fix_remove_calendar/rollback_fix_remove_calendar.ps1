[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_remove_calendar'
$ManifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $ManifestPath)) { throw "Backup manifest missing: $ManifestPath" }

$pairs = @(
    @{ local = (Join-Path $BackupDir 'system\app\Calendar.apk');          remote = '/system/app/Calendar.apk';          dex = '*Calendar.apk@classes.dex' },
    @{ local = (Join-Path $BackupDir 'system\priv-app\TassVELauncher.apk'); remote = '/system/priv-app/TassVELauncher.apk'; dex = '*TassVELauncher.apk@classes.dex' }
)

foreach ($p in $pairs) {
    if (-not (Test-Path $p.local)) { throw "Missing backup APK: $($p.local)" }
}

Write-Host "=== [fix_remove_calendar] Rolling back Calendar.apk & TassVELauncher.apk on $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($p in $pairs) {
    $tmp = "$($p.remote).rollback"
    Push-GuestFile -Serial $Serial -LocalPath $p.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $p.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "Rollback size mismatch for $($p.remote): guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($p.remote)' && chmod 644 '$($p.remote)' && chown root:root '$($p.remote)' && rm -f /data/dalvik-cache/$($p.dex)"
    Write-Host ("  RESTORED {0} ({1:N0} B)" -f $p.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_remove_calendar] ROLLBACK COMPLETE (cold reboot next) ==="
