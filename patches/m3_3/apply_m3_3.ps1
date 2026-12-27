[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('A', 'B', 'C', 'D', 'E')]
    [string[]]$Modules = @('A', 'B', 'C', 'D', 'E'),
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$map = [ordered]@{
    'A' = '01_dalvik_buildprop.ps1'
    'B' = '02_debloat.ps1'
    'C' = '03_kernel_vm_lmk_io.ps1'
    'D' = '04_keylayout_recents.ps1'
    'E' = '05_modern_cacerts.ps1'
}

Write-Output "=== TassVE M3.3 Tier 1 Orchestrator ($AvdName) ==="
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
Write-Output "=== M3.3 Tier 1 Orchestrator Complete ==="
