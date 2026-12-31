[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_fix_switch_clip\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Backup manifest missing: $BackupManifest" }

$OutDir = Join-Path $ArtifactsDir 'work\fix_switch_clip\out'
$deployList = @(
    @{ local = (Join-Path $OutDir 'TassVEStyle.apk');    remote = '/system/priv-app/TassVEStyle.apk';    dex = '*TassVEStyle.apk@classes.dex' },
    @{ local = (Join-Path $OutDir 'TassVESettings.apk'); remote = '/system/priv-app/TassVESettings.apk'; dex = '*TassVESettings.apk@classes.dex' },
    @{ local = (Join-Path $OutDir 'TassVEClock.apk');    remote = '/system/app/TassVEClock.apk';         dex = '*TassVEClock.apk@classes.dex' },
    @{ local = (Join-Path $OutDir 'TassVEContacts.apk'); remote = '/system/priv-app/TassVEContacts.apk'; dex = '*TassVEContacts.apk@classes.dex' },
    @{ local = (Join-Path $OutDir 'TassVEPhone.apk');    remote = '/system/priv-app/TassVEPhone.apk';    dex = '*TassVEPhone.apk@classes.dex' }
)
foreach ($f in $deployList) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [fix_switch_clip] Deploying 5 APKs to $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($f in $deployList) {
    $tmp = "$($f.remote).fix_sc_new"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $f.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($f.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)' && rm -f /data/dalvik-cache/$($f.dex)"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $f.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [fix_switch_clip] DEPLOY COMPLETE (cold reboot next) ==="
