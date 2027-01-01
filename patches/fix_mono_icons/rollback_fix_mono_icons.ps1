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
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_mono_icons'
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Missing backup manifest: $BackupDir\manifest.json"
}

Copy-Item "$BackupDir\src\PixelRecentsView.java" (Join-Path $RepoRoot 'patches\m4_7a\sysui_src\src\com\android\systemui\tassve\PixelRecentsView.java') -Force
Copy-Item "$BackupDir\src\DevicePages.java" (Join-Path $RepoRoot 'patches\m4_6b\settings_src\src\com\tassve\settings\DevicePages.java') -Force
Copy-Item "$BackupDir\src\LocationA11yPages.java" (Join-Path $RepoRoot 'patches\m4_6b\settings_src\src\com\tassve\settings\LocationA11yPages.java') -Force
Write-Host "[fix_mono_icons Rollback] Restored source files"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    foreach ($pair in @(
        @{ local = "$BackupDir\apks\SystemUI.apk";       remote = '/system/priv-app/SystemUI.apk';       dex = '*SystemUI.apk@classes.dex' },
        @{ local = "$BackupDir\apks\TassVESettings.apk"; remote = '/system/priv-app/TassVESettings.apk'; dex = '*TassVESettings.apk@classes.dex' }
    )) {
        if (-not (Test-Path $pair.local)) { throw "Missing backup APK: $($pair.local)" }
        $tmp = "$($pair.remote).rb"
        Push-GuestFile -Serial $Serial -LocalPath $pair.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($pair.remote)' && chmod 644 '$($pair.remote)' && chown root:root '$($pair.remote)' && rm -f /data/dalvik-cache/$($pair.dex)"
        Write-Host "[fix_mono_icons Rollback] Restored $($pair.remote)"
    }
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[fix_mono_icons Rollback] COMPLETE"
