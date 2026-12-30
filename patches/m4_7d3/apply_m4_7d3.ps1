[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$BackupManifest = Join-Path $ArtifactsDir 'backups_m4_7d3\manifest.json'
if (-not (Test-Path $BackupManifest)) { throw "Pre-M4.7D-3 backup missing: $BackupManifest" }

$deploy = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7d2\out\TassVEPhone.apk');      remote = '/system/priv-app/TassVEPhone.apk'; dex = '*TassVEPhone.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7d2\out\Dialer_m4_7d2.apk');    remote = '/system/priv-app/Dialer.apk';      dex = '*Dialer.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7d3\out\SystemUI_m4_7d3.apk');  remote = '/system/priv-app/SystemUI.apk';    dex = '*SystemUI.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7d3\out\framework-res_m4_7d3.apk'); remote = '/system/framework/framework-res.apk'; dex = '' }
)

foreach ($f in $deploy) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [M4.7D-3] Deploying 4 APKs to $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($f in $deploy) {
    $tmp = "$($f.remote).m4_7d3_new"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $f.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($f.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $rmDex = if ($f.dex) { " && rm -f /data/dalvik-cache/$($f.dex)" } else { '' }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 0644 '$($f.remote)' && chown root:root '$($f.remote)'$rmDex"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $f.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7D-3] DEPLOY COMPLETE (cold reboot next) ==="
