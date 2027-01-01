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
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_7e\volume_power_menu'
$ManifestPath = Join-Path $BackupDir 'manifest.json'

if (-not (Test-Path $ManifestPath)) { throw "Missing backup manifest: $ManifestPath" }

$SrcBak = Join-Path $BackupDir 'PixelShadeView.java'
$SrcDst = Join-Path $RepoRoot 'patches\m4_7a\sysui_src\src\com\android\systemui\tassve\PixelShadeView.java'
if (Test-Path $SrcBak) {
    Copy-Item $SrcBak $SrcDst -Force
    Write-Host "[M4.7E Volume/Power Rollback] Restored PixelShadeView.java"
}

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    foreach ($pair in @(
        @{ local = "$BackupDir\framework.jar";      remote = '/system/framework/framework.jar';      dex = '*framework.jar@classes.dex' },
        @{ local = "$BackupDir\android.policy.jar"; remote = '/system/framework/android.policy.jar'; dex = '*android.policy.jar@classes.dex' },
        @{ local = "$BackupDir\SystemUI.apk";       remote = '/system/priv-app/SystemUI.apk';        dex = '*SystemUI.apk@classes.dex' }
    )) {
        if (-not (Test-Path $pair.local)) { throw "Missing backup file: $($pair.local)" }
        $tmp = "$($pair.remote).rb_vp"
        Push-GuestFile -Serial $Serial -LocalPath $pair.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
        $locSz = (Get-Item $pair.local).Length
        $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
        $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
        if ("$remSz" -ne "$locSz") {
            $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
            throw "$($pair.remote) size mismatch: guest=$remSz host=$locSz"
        }
        $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($pair.remote)' && chmod 0644 '$($pair.remote)' && chown root:root '$($pair.remote)' && rm -f /data/dalvik-cache/$($pair.dex)"
        Write-Host ("[M4.7E Volume/Power Rollback] Restored {0} ({1:N0} B)" -f $pair.remote, $locSz)
    }
    Sync-AndRemountRo -Serial $Serial
}
Write-Host "[M4.7E Volume/Power Rollback] COMPLETE (cold reboot required)"
