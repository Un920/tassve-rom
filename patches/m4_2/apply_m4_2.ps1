[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 5
Write-Host "=== M4.2 Apply on $AvdName ($serial) ==="

& (Join-Path $PSScriptRoot '01_pixel_notification_shade.ps1') -AvdName $AvdName -Serial $serial
& (Join-Path $PSScriptRoot '02_pixel_recents_lockscreen.ps1') -AvdName $AvdName -Serial $serial

Write-Host "=== M4.2 Cold Reboot & Health Verification ==="
$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 300 -SettleSeconds 10 -ForceRestart
$health = Test-M35BootHealth -Serial $serial
if ($health.base.fatal.count -gt 0 -or $health.base.anr.count -gt 0 -or $health.base.sigerr.count -gt 0 -or $health.extra.resNotFnd.count -gt 0) {
    throw "M4.2 boot health check FAILED! Inspect logcat above."
}
Write-Host "=== M4.2 APPLY COMPLETE ==="
