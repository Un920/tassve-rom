[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [ValidateSet('Backup', 'Conscrypt', 'Services')]
    [string[]]$Steps = @('Backup', 'Conscrypt', 'Services'),
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$map = [ordered]@{
    'Backup'    = '00_backup_m3_4a.ps1'
    'Conscrypt' = '01_conscrypt_tls12.ps1'
    'Services'  = '02_services_engine.ps1'
}

Write-Output "=== TassVE M3.4a Core Engine Orchestrator ($AvdName) ==="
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
Write-Output "=== M3.4a Core Engine Orchestrator Complete ==="
