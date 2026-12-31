[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_m4_7h'
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Backup manifest missing: $BackupDir\manifest.json"
}

$SettingsApk = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk'
$SystemUiApk = Join-Path $ArtifactsDir 'work\m4_7h\SystemUI.apk'
$FrameworkJar = Join-Path $ArtifactsDir 'work\m4_7h\framework.jar'
$ServicesJar = Join-Path $ArtifactsDir 'work\m4_7h\services.jar'
foreach ($p in @($SettingsApk, $SystemUiApk, $FrameworkJar, $ServicesJar)) {
    if (-not (Test-Path $p)) { throw "Missing artifact: $p" }
}

Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $FrameworkJar; remote = '/system/framework/framework.jar' },
    @{ local = $ServicesJar;  remote = '/system/framework/services.jar' },
    @{ local = $SystemUiApk;  remote = '/system/priv-app/SystemUI.apk' },
    @{ local = $SettingsApk;  remote = '/system/priv-app/TassVESettings.apk' }
)) {
    $tmp = "$($item.remote).m4_7h_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.remote)' && chmod 0644 '$($item.remote)' && chown root:root '$($item.remote)'"
    Write-Host ("DEPLOYED {0} ({1:N0} B)" -f $item.remote, (Get-Item $item.local).Length)
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*framework*.dex /data/dalvik-cache/*services*.dex /data/dalvik-cache/*SystemUI.apk@classes.dex /data/dalvik-cache/*TassVESettings.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7H] DEPLOY COMPLETE (cold reboot next) ==="
