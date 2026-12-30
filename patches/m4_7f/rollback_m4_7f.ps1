[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7f'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }

# Restore backed-up source files
Copy-Item "$BackupDir\src\contacts_src\*" (Join-Path $RepoRoot 'patches\m4_6b\contacts_src') -Recurse -Force
Copy-Item "$BackupDir\src\gen_m4_6b_assets.py" (Join-Path $RepoRoot 'patches\m4_6b\gen_m4_6b_assets.py') -Force
Copy-Item "$BackupDir\src\build_m4_6b_apk.ps1" (Join-Path $RepoRoot 'patches\m4_6b\build_m4_6b_apk.ps1') -Force
Copy-Item "$BackupDir\src\PhoneActivity.java" (Join-Path $RepoRoot 'patches\m4_6b\phone_src\src\com\tassve\phone\PhoneActivity.java') -Force
# Remove new M4.7F Java classes if present
foreach ($newJava in @('ContactsPrefs.java', 'VCardCodec.java', 'M3Switch.java', 'ContactsSettingsActivity.java')) {
    $p = Join-Path $RepoRoot "patches\m4_6b\contacts_src\src\com\tassve\contacts\$newJava"
    if (Test-Path $p) { Remove-Item $p -Force }
}
Write-Host "[M4.7F Rollback] Restored source files from $BackupDir\src"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    foreach ($pair in @(
        @{ local = "$BackupDir\apks\TassVEContacts.apk"; remote = '/system/priv-app/TassVEContacts.apk'; dex = '*TassVEContacts.apk@classes.dex' },
        @{ local = "$BackupDir\apks\TassVEPhone.apk";    remote = '/system/priv-app/TassVEPhone.apk';    dex = '*TassVEPhone.apk@classes.dex' }
    )) {
        if (-not (Test-Path $pair.local)) { throw "Missing backup APK: $($pair.local)" }
        $tmp = "$($pair.remote).rb"
        Push-GuestFile -Serial $Serial -LocalPath $pair.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($pair.remote)' && chmod 644 '$($pair.remote)' && chown root:root '$($pair.remote)' && rm -f /data/dalvik-cache/$($pair.dex)"
        Write-Host "[M4.7F Rollback] Restored $($pair.remote)"
    }
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7F Rollback] COMPLETE"
