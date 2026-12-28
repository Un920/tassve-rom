[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$Items = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7c\framework-res.apk');           remote = '/system/framework/framework-res.apk';   dalvik = '' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVESettings.apk');    remote = '/system/priv-app/TassVESettings.apk';   dalvik = 'TassVESettings.apk' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_4\style_build\TassVEStyle.apk');  remote = '/system/priv-app/TassVEStyle.apk';      dalvik = 'TassVEStyle.apk' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEFiles.apk');       remote = '/system/app/TassVEFiles.apk';           dalvik = 'TassVEFiles.apk' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEMessages.apk');    remote = '/system/priv-app/TassVEMessages.apk';   dalvik = 'TassVEMessages.apk' }
)

foreach ($it in $Items) {
    if (-not (Test-Path $it.local)) { throw "Missing built artifact: $($it.local)" }
}

Write-Host "=== [M4.7C] Deploying 5 patched artifacts to $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($it in $Items) {
    $tmp = "$($it.remote).m4_7c_new"
    Push-GuestFile -Serial $Serial -LocalPath $it.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($it.remote)' && chmod 0644 '$($it.remote)' && chown root:root '$($it.remote)'"
    if ($it.dalvik) {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f /data/dalvik-cache/*$($it.dalvik)@classes.dex"
    }
    $fi = Get-Item $it.local
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $it.remote, $fi.Length)
}
Sync-AndRemountRo -Serial $Serial
Write-Host "=== [M4.7C] DEPLOY COMPLETE (cold reboot next) ==="
