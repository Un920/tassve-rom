[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)
$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$BackupDir = Join-Path $script:M33ArtifactsDir 'backups_fix_m4_7h'
$manifest = Get-Content (Join-Path $BackupDir 'manifest.json') -Raw | ConvertFrom-Json
Enable-SystemRw -Serial $Serial
foreach ($m in $manifest) {
    $local = Join-Path $BackupDir $m.file
    $tmp = "$($m.remote).rb"
    Push-GuestFile -Serial $Serial -LocalPath $local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($m.remote)' && chmod 0644 '$($m.remote)' && chown root:root '$($m.remote)'"
    Write-Host "RESTORED $($m.remote)"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*framework*.dex /data/dalvik-cache/*services*.dex /data/dalvik-cache/*SystemUI.apk@classes.dex /data/dalvik-cache/*TassVESettings.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7H] ROLLBACK COMPLETE (cold reboot next) ==="
