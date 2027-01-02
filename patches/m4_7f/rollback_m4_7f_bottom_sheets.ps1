[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'
if ($Serial -eq '52037214fa0114c3' -or $Serial -notmatch '^emulator-\d+$') {
    throw "REFUSED: Serial must be an emulator, got '$Serial'"
}

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7f\bottom_sheets'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }
$manifest = Get-Content $ManifestPath -Raw | ConvertFrom-Json

foreach ($s in $manifest.src_files) {
    $src = Join-Path (Join-Path $BackupDir 'src') $s.rel
    $dst = Join-Path $RepoRoot $s.rel
    if (-not (Test-Path $src)) { throw "Missing source backup: $src" }
    Copy-Item -Path $src -Destination $dst -Force
}
Write-Host "[M4.7F Bottom Sheets Rollback] Restored $($manifest.src_files.Count) source files"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    foreach ($f in $manifest.system_files) {
        $local = Join-Path (Join-Path $BackupDir 'system') $f.name
        if (-not (Test-Path $local)) { throw "Missing system backup: $local" }
        $tmp = "$($f.remote).rb"
        Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $locSz = (Get-Item $local).Length
        $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
        $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
        if ("$remSz" -ne "$locSz") {
            $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
            throw "$($f.remote) rollback size mismatch: guest=$remSz host=$locSz"
        }
        $dexGlob = "*$($f.name)@classes.dex"
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)' && rm -f /data/dalvik-cache/$dexGlob"
        Write-Host ("[M4.7F Bottom Sheets Rollback] Restored {0} ({1:N0} B)" -f $f.remote, $locSz)
    }
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7F Bottom Sheets Rollback] COMPLETE (cold reboot next)"
