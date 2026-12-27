[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$ForceOverwrite
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$defaults = [ordered]@{
    'tassve_accent_color'       = '#D0BCFF'
    'tassve_accent_on_color'    = '#381E72'
    'tassve_icon_shape'         = 'squircle'
    'tassve_themed_icons'       = '0'
    'tassve_show_search_bar'    = '0'
    'tassve_drawer_blur'        = '1'
    'tassve_clock_widget_style' = 'stacked'
    'tassve_qs_compact_tiles'   = '4'
    'tassve_anim_scale'         = '0.5'
}

$remoteDb = '/data/data/com.android.providers.settings/databases/settings.db'
$backupDir = Join-Path $script:M33ArtifactsDir 'backups_m4_1'
$settingsBackup = Join-Path $backupDir 'data\data\com.android.providers.settings\databases\settings.db'
if (-not (Test-Path $settingsBackup)) {
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $settingsBackup) | Out-Null
    Pull-GuestFile -Serial $Serial -RemotePath $remoteDb -LocalPath $settingsBackup
    Write-Host "[M4.1 Seed] Backed up settings.db to $settingsBackup"
}

foreach ($key in $defaults.Keys) {
    $val = $defaults[$key]
    $cur = (Invoke-GuestSh -Serial $Serial -Cmd "sqlite3 $remoteDb \`"SELECT value FROM system WHERE name='$key';\`"").Trim()
    if ($cur -eq '' -or $ForceOverwrite) {
        if ($cur -eq '') {
            $null = Invoke-GuestSh -Serial $Serial -Cmd "content insert --uri content://settings/system --bind name:s:$key --bind value:s:'$val'"
        } else {
            $null = Invoke-GuestSh -Serial $Serial -Cmd "content update --uri content://settings/system --bind value:s:'$val' --where \`"name='$key'\`""
        }
        Write-Host "[M4.1 Seed] SET $key = $val"
    } else {
        Write-Host "[M4.1 Seed] KEEP $key = $cur"
    }
}

$null = Invoke-GuestSh -Serial $Serial -Cmd 'am broadcast -a com.tassve.ACTION_THEME_CHANGED'
$verify = Invoke-GuestSh -Serial $Serial -Cmd "sqlite3 $remoteDb \`"SELECT name, value FROM system WHERE name LIKE 'tassve_%' ORDER BY name;\`""
Write-Host "[M4.1 Seed] Verified keys:"
Write-Host $verify.Trim()
