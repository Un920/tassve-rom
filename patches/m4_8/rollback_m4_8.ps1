[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'

if ($Serial -eq '52037214fa0114c3' -or $Serial -notmatch '^emulator-\d+$') {
    throw "REFUSED: Serial must be an emulator, got '$Serial'"
}

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
. (Join-Path $RepoRoot 'patches\m3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$BackupDir = Join-Path $ArtifactsDir 'backups_m4_8'
$ManifestPath = Join-Path $BackupDir 'manifest.json'
if (-not (Test-Path $ManifestPath)) {
    throw "Backup manifest not found: $ManifestPath"
}

$manifest = Get-Content -Path $ManifestPath -Raw | ConvertFrom-Json
foreach ($f in $manifest.files) {
    if (-not (Test-Path $f.local)) {
        throw "Backup file missing: $($f.local)"
    }
    $hash = (Get-FileHash $f.local -Algorithm SHA256).Hash
    if ($hash -ne $f.sha256) {
        throw "Backup SHA-256 mismatch for $($f.name): expected $($f.sha256), got $hash"
    }
}

$Serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 5
Enable-SystemRw -Serial $Serial

foreach ($f in $manifest.files) {
    $tmp = "$($f.remote).m4_8_rb"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$($f.bytes)") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "Rollback size mismatch for $($f.name): guest=$remSz expected=$($f.bytes)"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)'"
    Write-Host "  RESTORED $($f.remote) ($($f.bytes) B)"
}

$null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -f /system/etc/init.d/99tassve_tune'
$null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -rf /data/dalvik-cache/*'
Sync-AndRemountRo -Serial $Serial

$enOut = (Invoke-GuestSh -Serial $Serial -Cmd 'pm enable com.android.dialer/com.android.dialer.DialtactsActivity').Trim()
Write-Host "  $enOut"

if (-not $NoReboot) {
    $Serial = Wait-ModBoot -AvdName $AvdName -Port $Port -BootTimeoutSeconds 420 -SettleSeconds 15 -ForceRestart
    Write-Host "  Rollback cold reboot OK on $Serial"
}
Write-Host "M4_8_ROLLBACK_OK"
