[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('Backup', 'SystemUI', 'Launcher', 'TelephonySettings', 'EssentialUI')]
    [string[]]$Steps = @('Backup', 'SystemUI', 'Launcher', 'TelephonySettings', 'EssentialUI'),
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_4b.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$map = [ordered]@{
    'Backup'            = '00_backup_m3_4b.ps1'
    'SystemUI'          = '03_systemui_opt.ps1'
    'Launcher'          = '04_launcher_opt.ps1'
    'TelephonySettings' = '05_telephony_settings_opt.ps1'
    'EssentialUI'       = '06_essential_ui_apps_opt.ps1'
}

Write-Output "=== TassVE M3.4b UI & Essential Apps Orchestrator ($AvdName) ==="
Write-Output "Steps: $($Steps -join ', ')"

foreach ($step in $Steps) {
    $scriptPath = Join-Path $PSScriptRoot $map[$step]
    Write-Output ""
    Write-Output ">>> Running Step $step ($($map[$step]))..."
    if ($step -eq 'Backup') {
        & $scriptPath -AvdName $AvdName -Port $Port
    } elseif ($NoReboot) {
        & $scriptPath -AvdName $AvdName -Port $Port -NoReboot
    } else {
        & $scriptPath -AvdName $AvdName -Port $Port
    }
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) {
        throw "Step $step failed with exit code $LASTEXITCODE."
    }
}

Write-Output ""
Write-Output "=== M3.4b UI & Essential Apps Orchestrator Complete ==="
