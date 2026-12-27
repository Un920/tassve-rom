[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$DryRunOnly,
    [switch]$NoReboot,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

# Explicit high-value APK set (each verified >= 100 KB saved & VERIFY=OK).
# STRICTLY excludes /system/app/LatinIME.apk so keyboard languages stay 100% untouched.
$targetApks = @(
    '/system/framework/framework-res.apk',
    '/system/priv-app/Settings.apk',
    '/system/priv-app/TeleService.apk',
    '/system/priv-app/Dialer.apk',
    '/system/priv-app/Contacts.apk',
    '/system/app/Browser.apk',
    '/system/priv-app/Mms.apk',
    '/system/priv-app/SystemUI.apk',
    '/system/priv-app/Keyguard.apk',
    '/system/priv-app/DownloadProvider.apk'
)

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "=== Module G: System Locale Audit & Safe Pruning (KEEP en* + default, SKIP LatinIME.apk) ==="
Write-Output ("  Before /system: " + (Get-GuestDiskLine -Serial $serial -Mount '/system'))

$work = Ensure-M35WorkDir -SubDir 'locales'
$pullDir = Join-Path $work 'pulled'
$outDir = Join-Path $work 'pruned'
New-Item -ItemType Directory -Force -Path $pullDir, $outDir | Out-Null

$latinBefore = (Invoke-GuestSh -Serial $serial -Cmd 'md5 /system/app/LatinIME.apk').Trim()
Write-Output "  [LatinIME Guard] Before: $latinBefore"

$prunePy = Join-Path $PSScriptRoot 'prune_arsc_locales.py'
[int64]$actualSavedBytes = 0
$prunedList = New-Object System.Collections.Generic.List[object]

foreach ($remote in $targetApks) {
    $name = Split-Path -Leaf $remote
    if ($name -eq 'LatinIME.apk') { continue }
    $local = Join-Path $pullDir $name
    $outApk = Join-Path $outDir $name
    $null = Backup-M35FileIfNeeded -Serial $serial -RemotePath $remote -Mode '0644' -Owner 'root:root'
    Pull-GuestFile -Serial $serial -RemotePath $remote -LocalPath $local

    $modeArgs = if ($DryRunOnly) { @('--dry-run', $local) } else { @($local, $outApk) }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $res = (& python $prunePy @modeArgs 2>&1 | Out-String).Trim()
        $rc = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($rc -ne 0 -or $res -notmatch 'VERIFY=OK') {
        throw "Locale pruning failed for ${name}: $res"
    }
    Write-Output "  $res"
    if (-not $DryRunOnly) {
        $actualSavedBytes += ((Get-Item $local).Length - (Get-Item $outApk).Length)
        $prunedList.Add([pscustomobject]@{ remote = $remote; localOut = $outApk; name = $name })
    }
}

if ($DryRunOnly) {
    if (-not $KeepWork) { Remove-M35WorkSubdir -SubDir 'locales' }
    Write-Output "[Module G] DRY-RUN COMPLETE"
    exit 0
}

Enable-SystemRw -Serial $serial
foreach ($p in $prunedList) {
    Push-GuestFile -Serial $serial -LocalPath $p.localOut -RemotePath $p.remote -Mode '0644' -Owner 'root:root'
}
Sync-AndRemountRo -Serial $serial
Write-Output ("  [Pushed] {0} pruned APKs, actual size delta = {1:N0} B ({2:N2} MB)" -f $prunedList.Count, $actualSavedBytes, ($actualSavedBytes / 1MB))

if (-not $NoReboot) {
    Write-Output "[Module G] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $null = Test-M35BootHealth -Serial $serial
    Write-Output ("  After /system: " + (Get-GuestDiskLine -Serial $serial -Mount '/system'))
    $latinAfter = (Invoke-GuestSh -Serial $serial -Cmd 'md5 /system/app/LatinIME.apk').Trim()
    Write-Output "  [LatinIME Guard] After:  $latinAfter"
    if ($latinBefore -ne $latinAfter) {
        throw "SAFETY VIOLATION: LatinIME.apk changed!"
    }
}

if (-not $KeepWork) { Remove-M35WorkSubdir -SubDir 'locales' }
Write-Output "[Module G] DONE"
