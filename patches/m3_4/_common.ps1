# Shared helpers for M3.4a KitKat boot-classpath patch scripts (tassve_kk_mod only).

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_3\_common.ps1')

$script:M34BackupDir = Join-Path $script:M33ArtifactsDir 'backups_m3_4a'
$script:M34WorkDir = Join-Path $script:M33ArtifactsDir 'work\m3_4a'
$script:M34BaksmaliJar = Join-Path $script:M33ToolsDir 'baksmali-3.0.10-fat.jar'
$script:M34SmaliJar = Join-Path $script:M33ToolsDir 'smali-3.0.10-fat.jar'
$script:M34KeptOdex = @(
    '/system/framework/core.odex',
    '/system/framework/core-libart.odex'
)

function Get-M34aManifestPath {
    return (Join-Path $script:M34BackupDir 'manifest.json')
}

function Backup-M34aOriginals {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [switch]$Force
    )

    $manifestPath = Get-M34aManifestPath
    if ((Test-Path $manifestPath) -and -not $Force) {
        $existing = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
        $missing = @()
        foreach ($entry in $existing.files) {
            $local = Join-Path $script:M34BackupDir ($entry.relativePath -replace '/', '\')
            if (-not (Test-Path $local)) {
                $missing += $entry.relativePath
            }
        }
        if ($missing.Count -eq 0) {
            Write-Output ("[M3.4a Backup] Validated existing backup ({0} files, {1:N2} MB) at {2}" -f $existing.files.Count, ($existing.totalBytes / 1MB), $script:M34BackupDir)
            return $existing
        }
        Write-Warning "[M3.4a Backup] Existing backup missing $($missing.Count) file(s); re-pulling."
    }

    if (Test-Path $script:M34BackupDir) {
        Remove-Item -Path $script:M34BackupDir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $script:M34BackupDir | Out-Null

    $targets = New-Object System.Collections.Generic.List[string]
    $targets.Add('/system/framework/conscrypt.jar')
    $targets.Add('/system/framework/services.jar')

    $odexDirs = @('/system/framework', '/system/priv-app', '/system/app')
    foreach ($dir in $odexDirs) {
        $raw = Invoke-GuestSh -Serial $Serial -Cmd "ls $dir/*.odex 2>/dev/null"
        foreach ($line in ($raw -split "`n")) {
            $p = $line.Trim()
            if (-not $p -or $p -notmatch '^/system/(framework|priv-app|app)/[^/]+\.odex$') {
                continue
            }
            if ($script:M34KeptOdex -contains $p) {
                continue
            }
            $targets.Add($p)
        }
    }

    $entries = New-Object System.Collections.Generic.List[object]
    [int64]$totalBytes = 0
    foreach ($remote in $targets) {
        $rel = $remote -replace '^/system/', ''
        $local = Join-Path $script:M34BackupDir ($rel -replace '/', '\')
        $localParent = Split-Path -Parent $local
        if (-not (Test-Path $localParent)) {
            New-Item -ItemType Directory -Force -Path $localParent | Out-Null
        }
        Pull-GuestFile -Serial $Serial -RemotePath $remote -LocalPath $local
        $fi = Get-Item -Path $local
        $hash = (Get-FileHash -Path $local -Algorithm SHA256).Hash
        $totalBytes += $fi.Length
        $entries.Add([pscustomobject]@{
            remotePath   = $remote
            relativePath = $rel
            sizeBytes    = $fi.Length
            sha256       = $hash
            mode         = '0644'
            owner        = 'root:root'
        })
    }

    $manifest = [pscustomobject]@{
        createdUtc = (Get-Date).ToUniversalTime().ToString('o')
        keptOdex   = $script:M34KeptOdex
        totalBytes = $totalBytes
        fileCount  = $entries.Count
        files      = $entries.ToArray()
    }
    Write-UnixFile -Path $manifestPath -Content (($manifest | ConvertTo-Json -Depth 6) + "`n")
    Write-Output ("[M3.4a Backup] Saved {0} files ({1:N2} MB) to {2}" -f $entries.Count, ($totalBytes / 1MB), $script:M34BackupDir)
    return $manifest
}

function Repack-JarWithDex {
    param(
        [Parameter(Mandatory = $true)][string]$BaseJar,
        [Parameter(Mandatory = $true)][string]$NewDex,
        [Parameter(Mandatory = $true)][string]$OutJar
    )
    if (-not (Test-Path $BaseJar)) { throw "Base JAR not found: $BaseJar" }
    if (-not (Test-Path $NewDex)) { throw "New DEX not found: $NewDex" }
    $outParent = Split-Path -Parent $OutJar
    if ($outParent -and -not (Test-Path $outParent)) {
        New-Item -ItemType Directory -Force -Path $outParent | Out-Null
    }

    $pyScript = @'
import sys, zipfile

base_jar, new_dex, out_jar = sys.argv[1], sys.argv[2], sys.argv[3]
dex_bytes = open(new_dex, 'rb').read()
if len(dex_bytes) == 0:
    raise RuntimeError('New classes.dex is empty')

dex_info = None
with zipfile.ZipFile(base_jar, 'r') as zin, zipfile.ZipFile(out_jar, 'w') as zout:
    for item in zin.infolist():
        if item.filename == 'classes.dex':
            dex_info = item
            continue
        zi = zipfile.ZipInfo(filename=item.filename, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zout.writestr(zi, zin.read(item.filename))
    out_zi = zipfile.ZipInfo(filename='classes.dex', date_time=dex_info.date_time if dex_info else (2015, 2, 18, 21, 27, 0))
    out_zi.compress_type = dex_info.compress_type if dex_info else zipfile.ZIP_DEFLATED
    out_zi.external_attr = dex_info.external_attr if dex_info else (0o100644 << 16)
    out_zi.create_system = dex_info.create_system if dex_info else 3
    zout.writestr(out_zi, dex_bytes)

with zipfile.ZipFile(out_jar, 'r') as zchk:
    names = zchk.namelist()
    assert 'classes.dex' in names, 'classes.dex missing in output JAR'
    info = zchk.getinfo('classes.dex')
    assert info.file_size == len(dex_bytes), f'classes.dex size mismatch: {info.file_size} != {len(dex_bytes)}'
    print(f'REPACK_OK entries={len(names)} dex_bytes={info.file_size} compress={info.compress_type}')
'@

    $tmpPy = Join-Path $script:M34WorkDir '_repack_jar.py'
    if (-not (Test-Path $script:M34WorkDir)) {
        New-Item -ItemType Directory -Force -Path $script:M34WorkDir | Out-Null
    }
    Write-UnixFile -Path $tmpPy -Content $pyScript
    $out = (& python $tmpPy $BaseJar $NewDex $OutJar 2>&1 | Out-String).Trim()
    $rc = $LASTEXITCODE
    Remove-Item -Path $tmpPy -Force -ErrorAction SilentlyContinue
    if ($rc -ne 0 -or $out -notmatch 'REPACK_OK') {
        throw "Failed to repack JAR ($OutJar): $out"
    }
    Write-Output "  $out"
}

function Remove-M34aDependentOdex {
    param([Parameter(Mandatory = $true)][string]$Serial)

    $manifestPath = Get-M34aManifestPath
    if (-not (Test-Path $manifestPath)) {
        throw "Backup manifest not found: $manifestPath. Run 00_backup_m3_4a.ps1 first."
    }
    $manifest = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
    $odexPaths = @($manifest.files | Where-Object { $_.remotePath -like '*.odex' } | ForEach-Object { $_.remotePath })
    if ($odexPaths.Count -eq 0) {
        throw "No .odex entries found in $manifestPath"
    }

    # Delete in small batches to avoid shell command length limits.
    $batchSize = 20
    for ($i = 0; $i -lt $odexPaths.Count; $i += $batchSize) {
        $end = [math]::Min($i + $batchSize - 1, $odexPaths.Count - 1)
        $chunk = ($odexPaths[$i..$end] | ForEach-Object { "'$_'" }) -join ' '
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f $chunk"
    }

    # Verify none of the dependent .odex files remain.
    $remaining = @()
    foreach ($dir in @('/system/framework', '/system/priv-app', '/system/app')) {
        $raw = Invoke-GuestSh -Serial $Serial -Cmd "ls $dir/*.odex 2>/dev/null"
        foreach ($line in ($raw -split "`n")) {
            $p = $line.Trim()
            if ($p -and $p -match '^/system/(framework|priv-app|app)/[^/]+\.odex$') {
                if ($script:M34KeptOdex -notcontains $p) {
                    $remaining += $p
                }
            }
        }
    }
    if ($remaining.Count -gt 0) {
        throw "Failed to remove $($remaining.Count) dependent .odex file(s): $($remaining -join ', ')"
    }

    $null = Invoke-GuestSh -Serial $Serial -Cmd 'rm -rf /data/dalvik-cache/*'
    Write-Output "[M3.4a ODEX] Removed $($odexPaths.Count) dependent .odex file(s) (kept core.odex, core-libart.odex) and wiped /data/dalvik-cache/*"
}

function Test-M34aBootHealth {
    param([Parameter(Mandatory = $true)][string]$Serial)

    $log = Invoke-GuestSh -Serial $Serial -Cmd 'logcat -d -v threadtime'
    $lines = $log -split "`n"

    $patterns = [ordered]@{
        fatal   = 'FATAL EXCEPTION'
        anr     = 'ANR in '
        native  = '\*\*\* \*\*\* \*\*\*|SIGSEGV|SIGABRT|Fatal signal|tombstone'
        dexopt  = 'DexOpt.*fail|VerifyError|NoClassDefFoundError|Unable to match class|stale or bad|ClassNotFoundException'
    }

    $res = [ordered]@{}
    foreach ($k in $patterns.Keys) {
        $hits = @($lines | Where-Object { $_ -match $patterns[$k] })
        $res[$k] = [pscustomobject]@{
            count   = $hits.Count
            samples = @($hits | Select-Object -First 10)
        }
    }

    Write-Output ("[M3.4a Health] fatal={0} anr={1} native={2} dexopt={3}" -f $res.fatal.count, $res.anr.count, $res.native.count, $res.dexopt.count)
    foreach ($k in $patterns.Keys) {
        if ($res[$k].count -gt 0) {
            Write-Output "  [$k samples]:"
            foreach ($s in $res[$k].samples) {
                Write-Output "    $s"
            }
        }
    }
    return [pscustomobject]$res
}
