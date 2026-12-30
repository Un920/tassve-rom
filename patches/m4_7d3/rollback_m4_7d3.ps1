[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName
$b = Join-Path $script:M33ArtifactsDir 'backups_m4_7d3'
if (-not (Test-Path "$b\manifest.json")) { throw "Missing backup manifest: $b\manifest.json" }

Enable-SystemRw -Serial $Serial
foreach ($p in @(
    @{ local = "$b\TassVEPhone.apk";   remote = '/system/priv-app/TassVEPhone.apk'; dex = '*TassVEPhone.apk@classes.dex' },
    @{ local = "$b\Dialer_m4_7d2.apk"; remote = '/system/priv-app/Dialer.apk';      dex = '*Dialer.apk@classes.dex' },
    @{ local = "$b\SystemUI.apk";      remote = '/system/priv-app/SystemUI.apk';    dex = '*SystemUI.apk@classes.dex' },
    @{ local = "$b\framework-res.apk"; remote = '/system/framework/framework-res.apk'; dex = '' }
)) {
    $tmp = "$($p.remote).rb"
    Push-GuestFile -Serial $Serial -LocalPath $p.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $rmDex = if ($p.dex) { " && rm -f /data/dalvik-cache/$($p.dex)" } else { '' }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($p.remote)' && chmod 0644 '$($p.remote)' && chown root:root '$($p.remote)'$rmDex"
    Write-Host "[Rollback M4.7D-3] Restored $($p.remote)"
}
Sync-AndRemountRo -Serial $Serial
Write-Host "[Rollback M4.7D-3] COMPLETE"
