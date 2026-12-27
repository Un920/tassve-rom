[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('inter', 'pjs')]
    [string]$FontFamily = 'pjs'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 5
Write-Host "=== M4.1 Apply on $AvdName ($serial) ==="

& (Join-Path $PSScriptRoot '01_seed_customization_defaults.ps1') -AvdName $AvdName -Serial $serial
& (Join-Path $PSScriptRoot '02_install_pixel_font.ps1') -FontFamily $FontFamily -AvdName $AvdName -Serial $serial
& (Join-Path $PSScriptRoot '03_theme_framework_res.ps1') -AvdName $AvdName -Serial $serial

Write-Host "=== M4.1 Cold Reboot & Health Verification ==="
$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 10 -ForceRestart
$health = Test-M35BootHealth -Serial $serial
if ($health.base.fatal.count -gt 0 -or $health.base.anr.count -gt 0 -or $health.base.sigerr.count -gt 0 -or $health.extra.resNotFnd.count -gt 0) {
    throw "M4.1 boot health check FAILED! Inspect logcat above."
}
Write-Host "=== M4.1 APPLY COMPLETE ==="
