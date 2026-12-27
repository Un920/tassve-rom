[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module H1: Disable Missing UI Sound Effects (Effect_Tick.ogg loop fix) ($serial) ==="

$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put system sound_effects_enabled 0'
$null = Invoke-GuestSh -Serial $serial -Cmd 'settings put system lockscreen_sounds_enabled 0'

$s1 = (Invoke-GuestSh -Serial $serial -Cmd 'settings get system sound_effects_enabled').Trim()
$s2 = (Invoke-GuestSh -Serial $serial -Cmd 'settings get system lockscreen_sounds_enabled').Trim()
Write-Output "  Set sound_effects_enabled=$s1 lockscreen_sounds_enabled=$s2"

if (-not $NoReboot) {
    Write-Output "[Module H1] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 12 -ForceRestart
    $log = Invoke-GuestSh -Serial $serial -Cmd 'logcat -d -v threadtime'
    $tickHits = @($log -split "`n" | Where-Object { $_ -match 'Effect_Tick\.ogg' }).Count
    Write-Output "  Effect_Tick.ogg errors after reboot: $tickHits"
}
Write-Output "[Module H1] DONE"
