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
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_volume_ringer'
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}

Copy-Item "$BackupDir\src\PixelVolumeController.java" (Join-Path $RepoRoot 'patches\m4_7e\volume_power\fw_src\src\android\view\tassve\PixelVolumeController.java') -Force
Write-Host "[fix_volume_ringer Rollback] Restored PixelVolumeController.java"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    $localFw = "$BackupDir\framework.jar"
    if (-not (Test-Path $localFw)) { throw "Missing backup framework.jar: $localFw" }
    $tmp = '/system/framework/framework.jar.rb'
    Push-GuestFile -Serial $Serial -LocalPath $localFw -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/framework/framework.jar' && chmod 644 '/system/framework/framework.jar' && chown root:root '/system/framework/framework.jar' && rm -f /data/dalvik-cache/*framework.jar*"
    Write-Host "[fix_volume_ringer Rollback] Restored /system/framework/framework.jar"
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[fix_volume_ringer Rollback] COMPLETE"
