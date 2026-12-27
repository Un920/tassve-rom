[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 5
Write-Output "[M3.4a Step 1] Connected to $serial ($AvdName)"

$bcp = (Invoke-GuestSh -Serial $serial -Cmd 'cat /init.environ.rc') -split "`n" | Where-Object { $_ -match 'BOOTCLASSPATH' }
Write-Output "[M3.4a Step 1] BOOTCLASSPATH: $($bcp -join ' | ')"

$fwCount = @((Invoke-GuestSh -Serial $serial -Cmd 'ls /system/framework') -split "`n" | Where-Object { $_.Trim() }).Count
Write-Output "[M3.4a Step 1] /system/framework entries: $fwCount"

$manifest = Backup-M34aOriginals -Serial $serial -Force:$Force
$manifestPath = Get-M34aManifestPath
Write-Output ("[M3.4a Step 1] Manifest: {0}" -f $manifestPath)
Write-Output ("[M3.4a Step 1] Kept ODEX: {0}" -f ($manifest.keptOdex -join ', '))
Write-Output ("[M3.4a Step 1] Total backup: {0} files ({1:N2} MB)" -f $manifest.fileCount, ($manifest.totalBytes / 1MB))
