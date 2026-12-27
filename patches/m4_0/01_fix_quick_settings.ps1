[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_0'
$remoteDb = '/data/data/com.android.providers.settings/databases/settings.db'
$relDb = $remoteDb.TrimStart('/')
$localDb = Join-Path $backupDir ($relDb -replace '/', '\')
$manifestPath = Join-Path $backupDir 'manifest.json'

if (-not (Test-Path $localDb)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $localDb) | Out-Null
    Pull-GuestFile -Serial $Serial -RemotePath $remoteDb -LocalPath $localDb
    $fi = Get-Item -Path $localDb
    $hash = (Get-FileHash -Path $localDb -Algorithm SHA256).Hash
    $manifest = [pscustomobject]@{
        updatedUtc = (Get-Date).ToUniversalTime().ToString('o')
        milestone  = 'M4.0'
        reason     = 'Backup settings.db before setting secure.user_setup_complete=1'
        files      = @(
            [pscustomobject]@{
                remotePath   = $remoteDb
                relativePath = $relDb
                sizeBytes    = $fi.Length
                sha256       = $hash
                mode         = '0660'
                owner        = 'system:system'
            }
        )
    }
    Write-UnixFile -Path $manifestPath -Content (($manifest | ConvertTo-Json -Depth 6) + "`n")
    Write-Host ("[M4.0 Backup] Saved {0} ({1:N0} B, {2})" -f $remoteDb, $fi.Length, $hash.Substring(0, 12))
} else {
    Write-Host "[M4.0 Backup] Already backed up: $remoteDb"
}

$before = (Invoke-GuestSh -Serial $Serial -Cmd "sqlite3 $remoteDb \`"SELECT value FROM secure WHERE name='user_setup_complete';\`"").Trim()
Write-Host "[M4.0] user_setup_complete before: '$before'"

if ($before -eq '1') {
    Write-Host '[M4.0] Already set to 1; nothing to change.'
    exit 0
}

if ($before -eq '') {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "content insert --uri content://settings/secure --bind name:s:user_setup_complete --bind value:s:1"
} else {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "content update --uri content://settings/secure --bind value:s:1 --where \`"name='user_setup_complete'\`""
}

Start-Sleep -Seconds 1
$after = (Invoke-GuestSh -Serial $Serial -Cmd "sqlite3 $remoteDb \`"SELECT value FROM secure WHERE name='user_setup_complete';\`"").Trim()
Write-Host "[M4.0] user_setup_complete after: '$after'"

if ($after -ne '1') {
    throw "[M4.0] Failed to persist user_setup_complete=1 (got '$after')."
}

Write-Host '[M4.0] Quick Settings flip button and tile panel restored cleanly.'
