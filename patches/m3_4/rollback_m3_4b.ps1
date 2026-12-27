[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('All', 'FrameworkRes', 'Framework', 'SystemUI', 'Keyguard', 'Launcher', 'TeleService', 'Settings', 'Essential')]
    [string]$Target = 'All',
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_4b.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$manifestPath = Get-M34bManifestPath
if (-not (Test-Path $manifestPath)) {
    throw "M3.4b backup manifest not found: $manifestPath"
}
$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
$selected = switch ($Target) {
    'All'       { $manifest.files }
    'Essential' { $manifest.files | Where-Object { $_.target -in @('Dialer', 'Contacts', 'LatinIME', 'FrameworkRes', 'Framework') } }
    default     { $manifest.files | Where-Object { $_.target -eq $Target } }
}
if (-not $selected -or @($selected).Count -eq 0) {
    throw "No backup entries matched Target='$Target'."
}

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial

foreach ($entry in $selected) {
    $local = Join-Path $script:M34bBackupDir ($entry.relativePath -replace '/', '\')
    if (-not (Test-Path $local)) { throw "Missing backup file: $local" }
    Push-GuestFile -Serial $serial -LocalPath $local -RemotePath $entry.remotePath -Mode $entry.mode -Owner $entry.owner
    if ($entry.target -in @('FrameworkRes', 'Framework')) {
        $null = Invoke-GuestSh -Serial $serial -Cmd 'rm -rf /data/dalvik-cache/*'
    } else {
        $dc = Get-DalvikCachePatternForApk -RemotePath $entry.remotePath
        $null = Invoke-GuestSh -Serial $serial -Cmd "rm -f '$dc'"
    }
    Write-Output "  [Restored] $($entry.remotePath)"
}

Sync-AndRemountRo -Serial $serial
if (-not $NoReboot) {
    Write-Output "Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 10 -ForceRestart
    $null = Test-M34bBootHealth -Serial $serial
}
Write-Output "[M3.4b Rollback] Complete (Target=$Target)."
