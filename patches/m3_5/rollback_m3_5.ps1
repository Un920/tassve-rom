[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [string]$Target = 'All',
    [string]$RemotePath = '',
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$manifestPath = Get-M35ManifestPath
if (-not (Test-Path $manifestPath)) {
    throw "M3.5 backup manifest not found: $manifestPath"
}
$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
if ($RemotePath) {
    $selected = @($manifest.files | Where-Object { $_.remotePath -eq $RemotePath })
} elseif ($Target -eq 'All') {
    $selected = @($manifest.files)
} else {
    $selected = @($manifest.files | Where-Object { $_.remotePath -like "*$Target*" })
}
if ($selected.Count -eq 0) {
    throw "No M3.5 backup entries matched Target='$Target' RemotePath='$RemotePath'."
}

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial

$wipeAllDalvik = $false
foreach ($entry in $selected) {
    $local = Join-Path $script:M35BackupDir ($entry.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) { throw "Missing backup file: $local" }
    Push-GuestFile -Serial $serial -LocalPath $local -RemotePath $entry.remotePath -Mode $entry.mode -Owner $entry.owner
    if ($entry.remotePath -like '/system/framework/*') {
        $wipeAllDalvik = $true
    } elseif ($entry.remotePath -like '*.apk') {
        $dc = Get-DalvikCachePatternForApk -RemotePath $entry.remotePath
        $null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dc'"
    }
    Write-Output "  [Restored] $($entry.remotePath)"
}
if ($wipeAllDalvik) {
    $null = Invoke-GuestSh -Serial $serial -Cmd 'rm -rf /data/dalvik-cache/*'
}

Sync-AndRemountRo -Serial $serial
if (-not $NoReboot) {
    Write-Output "[M3.5 Rollback] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 10 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
}
Write-Output "[M3.5 Rollback] Complete (count=$($selected.Count))."
