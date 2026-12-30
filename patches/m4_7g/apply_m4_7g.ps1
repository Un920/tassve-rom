[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupDir = Join-Path $ArtifactsDir 'backups_fix_m4_7g'
if (-not (Test-Path (Join-Path $BackupDir 'manifest.json'))) {
    throw "Backup manifest missing: $BackupDir\manifest.json"
}

$SettingsApk = Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk'
$SystemUiApk = Join-Path $ArtifactsDir 'work\m4_7g\SystemUI.apk'
$KeyguardApk = Join-Path $ArtifactsDir 'work\m4_7g\Keyguard.apk'
foreach ($p in @($SettingsApk, $SystemUiApk, $KeyguardApk)) {
    if (-not (Test-Path $p)) { throw "Missing APK: $p" }
}

Enable-SystemRw -Serial $Serial
foreach ($item in @(
    @{ local = $SettingsApk; remote = '/system/priv-app/TassVESettings.apk'; dex = 'TassVESettings.apk@classes.dex' },
    @{ local = $SystemUiApk; remote = '/system/priv-app/SystemUI.apk'; dex = 'SystemUI.apk@classes.dex' },
    @{ local = $KeyguardApk; remote = '/system/priv-app/Keyguard.apk'; dex = 'Keyguard.apk@classes.dex' }
)) {
    $tmp = "$($item.remote).m4_7g_new"
    Push-GuestFile -Serial $Serial -LocalPath $item.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($item.remote)' && chmod 0644 '$($item.remote)' && chown root:root '$($item.remote)' && rm -f /data/dalvik-cache/*$($item.dex)"
    Write-Host ("DEPLOYED {0} ({1:N0} B)" -f $item.remote, (Get-Item $item.local).Length)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7G] DEPLOY COMPLETE (cold reboot next) ==="
