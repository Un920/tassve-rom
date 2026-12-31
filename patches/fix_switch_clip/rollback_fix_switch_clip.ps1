[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_switch_clip'
$ManifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $ManifestPath)) { throw "Backup manifest missing: $ManifestPath" }
$manifest = Get-Content $ManifestPath -Raw | ConvertFrom-Json

Write-Host "=== [fix_switch_clip] Rolling back $($manifest.fileCount) APKs on $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($f in $manifest.files) {
    $local = Join-Path $BackupDir ($f.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) { throw "Missing backup file: $local" }
    $tmp = "$($f.remotePath).rollback"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "Rollback size mismatch for $($f.remotePath): guest=$remSz host=$locSz"
    }
    $leaf = Split-Path -Leaf $f.remotePath
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remotePath)' && chmod 644 '$($f.remotePath)' && chown root:root '$($f.remotePath)' && rm -f /data/dalvik-cache/*$leaf@classes.dex"
    Write-Host ("  RESTORED {0} ({1:N0} B)" -f $f.remotePath, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_switch_clip] ROLLBACK COMPLETE (cold reboot next) ==="
