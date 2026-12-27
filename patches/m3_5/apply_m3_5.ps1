[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('A', 'B', 'C', 'D', 'E', 'F', 'G', 'H')]
    [string[]]$Modules = @('A', 'B', 'C', 'D', 'E', 'F', 'G', 'H'),
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$map = [ordered]@{
    'A' = '01_deep_debloat_livewp.ps1'
    'B' = '02_fix_unsupported_action.ps1'
    'C' = '03_fix_launcher_widget_clip.ps1'
    'D' = '04_unbind_longpress_home.ps1'
    'E' = '05_purge_unsupported_settings_a11y.ps1'
    'F' = '06_dev_options_defaults_and_trim.ps1'
    'G' = '07_prune_system_locales.ps1'
    'H' = '08_logcat_cleanup.ps1'
}

Write-Output "=== TassVE M3.5 Bug Elimination, Purge & Locale Trim Orchestrator ($AvdName) ==="
Write-Output "Modules: $($Modules -join ', ')"

foreach ($m in $Modules) {
    $scriptPath = Join-Path $PSScriptRoot $map[$m]
    Write-Output ""
    Write-Output ">>> Running Module $m ($($map[$m]))..."
    if ($NoReboot) {
        & $scriptPath -AvdName $AvdName -Port $Port -NoReboot
    } else {
        & $scriptPath -AvdName $AvdName -Port $Port
    }
    if ($LASTEXITCODE -and $LASTEXITCODE -ne 0) {
        throw "Module $m failed with exit code $LASTEXITCODE."
    }
}

Write-Output ""
Write-Output "=== M3.5 Orchestrator Complete ==="
