[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$Force
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_4b.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$manifestPath = Get-M34bManifestPath
if ((Test-Path $manifestPath) -and -not $Force) {
    $existing = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
    $missing = @()
    foreach ($entry in $existing.files) {
        $local = Join-Path $script:M34bBackupDir ($entry.relativePath -replace '/', '\')
        if (-not (Test-Path $local)) { $missing += $entry.relativePath }
    }
    if ($missing.Count -eq 0) {
        Write-Output ("[M3.4b Backup] Validated existing backup ({0} files, {1:N2} MB) at {2}" -f $existing.fileCount, ($existing.totalBytes / 1MB), $script:M34bBackupDir)
        exit 0
    }
    Write-Warning "[M3.4b Backup] Missing $($missing.Count) file(s); re-pulling."
}

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3

if (Test-Path $script:M34bBackupDir) {
    Remove-Item -Path $script:M34bBackupDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $script:M34bBackupDir | Out-Null

$entries = New-Object System.Collections.Generic.List[object]
[int64]$totalBytes = 0
foreach ($key in $script:M34bTargets.Keys) {
    $remote = $script:M34bTargets[$key]
    $exists = (Invoke-GuestSh -Serial $serial -Cmd "if [ -f '$remote' ]; then echo YES; else echo NO; fi").Trim()
    if ($exists -ne 'YES') {
        Write-Output "  [Skip] Missing on guest: $remote"
        continue
    }
    $rel = $remote -replace '^/system/', ''
    $local = Join-Path $script:M34bBackupDir ($rel -replace '/', '\')
    $parent = Split-Path -Parent $local
    if (-not (Test-Path $parent)) { New-Item -ItemType Directory -Force -Path $parent | Out-Null }
    Pull-GuestFile -Serial $serial -RemotePath $remote -LocalPath $local
    $fi = Get-Item -Path $local
    $hash = (Get-FileHash -Path $local -Algorithm SHA256).Hash
    $totalBytes += $fi.Length
    $entries.Add([pscustomobject]@{
        target       = $key
        remotePath   = $remote
        relativePath = $rel
        sizeBytes    = $fi.Length
        sha256       = $hash
        mode         = '0644'
        owner        = 'root:root'
    })
    Write-Output ("  [Saved] {0,-12} {1,10:N0} B  {2}" -f $key, $fi.Length, $hash.Substring(0, 16))
}

$manifest = [pscustomobject]@{
    createdUtc = (Get-Date).ToUniversalTime().ToString('o')
    totalBytes = $totalBytes
    fileCount  = $entries.Count
    files      = $entries.ToArray()
}
Write-UnixFile -Path $manifestPath -Content (($manifest | ConvertTo-Json -Depth 6) + "`n")
Write-Output ("[M3.4b Backup] Done: {0} files ({1:N2} MB) -> {2}" -f $entries.Count, ($totalBytes / 1MB), $script:M34bBackupDir)
