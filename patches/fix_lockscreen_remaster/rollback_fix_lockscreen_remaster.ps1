[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_lockscreen_remaster'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing manifest: $ManifestPath" }
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')

Assert-ModSlotAllowed -AvdName $AvdName
Enable-SystemRw -Serial $Serial

$items = Get-Content -Raw -Path $ManifestPath | ConvertFrom-Json
foreach ($it in $items) {
    $local = Join-Path $BackupDir ($it.backup -replace '/','\')
    if (-not (Test-Path $local)) { throw "Missing backup file: $local" }
    $tmp = "$($it.remote).rollback"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $dexName = Split-Path -Leaf $it.remote
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($it.remote)' && chmod 644 '$($it.remote)' && chown root:root '$($it.remote)' && rm -f /data/dalvik-cache/*$dexName*"
    Write-Host "  RESTORED $($it.remote)"
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_lockscreen_remaster] ROLLBACK COMPLETE (cold reboot next) ==="
