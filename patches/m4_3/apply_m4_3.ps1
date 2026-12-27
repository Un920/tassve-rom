[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

Write-Host "=== M4.3 Build TassVELauncher.apk ==="
& (Join-Path $PSScriptRoot 'build_launcher.ps1')

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 5
Write-Host "=== M4.3 Apply on $AvdName ($serial) ==="
& (Join-Path $PSScriptRoot '01_install_pixel_launcher.ps1') -AvdName $AvdName -Serial $serial

Write-Host "=== M4.3 Cold Reboot & Health Verification ==="
$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 12 -ForceRestart
$health = Test-M35BootHealth -Serial $serial
if ($health.base.fatal.count -gt 0 -or $health.base.anr.count -gt 0 -or $health.base.sigerr.count -gt 0 -or $health.extra.resNotFnd.count -gt 0) {
    throw "M4.3 boot health check FAILED! Inspect logcat above."
}
Write-Host "=== M4.3 APPLY COMPLETE ==="
