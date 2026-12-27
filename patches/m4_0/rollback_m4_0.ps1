[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_0'
$manifestPath = Join-Path $backupDir 'manifest.json'
if (-not (Test-Path $manifestPath)) {
    throw "[M4.0 Rollback] Manifest not found: $manifestPath"
}

$manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
$remoteDb = '/data/data/com.android.providers.settings/databases/settings.db'
$null = Invoke-GuestSh -Serial $Serial -Cmd "content update --uri content://settings/secure --bind value:s:0 --where \`"name='user_setup_complete'\`""
Start-Sleep -Seconds 1
$val = (Invoke-GuestSh -Serial $Serial -Cmd "sqlite3 $remoteDb \`"SELECT value FROM secure WHERE name='user_setup_complete';\`"").Trim()
Write-Host ("[M4.0 Rollback] user_setup_complete restored to '{0}' (manifest updated {1})." -f $val, $manifest.updatedUtc)
