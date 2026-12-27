[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('All', 'Conscrypt', 'Services')]
    [string]$Target = 'All',
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$manifestPath = Get-M34aManifestPath
if (-not (Test-Path $manifestPath)) {
    throw "Backup manifest not found: $manifestPath"
}
$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json

# Select files to restore and verify SHA256 before writing anything to guest.
$toRestore = New-Object System.Collections.Generic.List[object]
foreach ($entry in $manifest.files) {
    $include = $false
    switch ($Target) {
        'All'       { $include = $true }
        'Conscrypt' { $include = ($entry.remotePath -eq '/system/framework/conscrypt.jar') }
        'Services'  { $include = ($entry.remotePath -eq '/system/framework/services.jar') }
    }
    if (-not $include) { continue }

    $local = Join-Path $script:M34BackupDir ($entry.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) {
        throw "Backup file missing: $local"
    }
    $actualHash = (Get-FileHash -Path $local -Algorithm SHA256).Hash
    if ($actualHash -ne $entry.sha256) {
        throw "SHA256 mismatch on backup file $local (expected $($entry.sha256), got $actualHash)"
    }
    $toRestore.Add([pscustomobject]@{
        local  = $local
        remote = $entry.remotePath
        mode   = $entry.mode
        owner  = $entry.owner
    })
}

Write-Output "[M3.4a Rollback] Verified $($toRestore.Count) backup file(s) for Target=$Target."
$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial

foreach ($f in $toRestore) {
    Push-GuestFile -Serial $serial -LocalPath $f.local -RemotePath $f.remote -Mode $f.mode -Owner $f.owner
}

$null = Invoke-GuestSh -Serial $serial -Cmd 'rm -rf /data/dalvik-cache/*'
Sync-AndRemountRo -Serial $serial
Write-Output "[M3.4a Rollback] Restored $($toRestore.Count) file(s) and wiped /data/dalvik-cache/*"

if (-not $NoReboot) {
    Write-Output "[M3.4a Rollback] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 360 -SettleSeconds 10 -ForceRestart
    $null = Test-M34aBootHealth -Serial $serial
}
