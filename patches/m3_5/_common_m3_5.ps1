# Shared helpers for M3.5 KitKat bug-elimination & polish scripts (tassve_kk_mod only).

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_4\_common_m3_4b.ps1')

$script:M35BackupDir = Join-Path $script:M33ArtifactsDir 'backups_m3_5'
$script:M35WorkDir = Join-Path $script:M33ArtifactsDir 'work\m3_5'
$script:M35ScreenshotsDir = Join-Path $script:M33ArtifactsDir 'screenshots'

function Get-M35ManifestPath {
    return (Join-Path $script:M35BackupDir 'manifest.json')
}

function Ensure-M35WorkDir {
    param([string]$SubDir = '')
    $p = if ($SubDir) { Join-Path $script:M35WorkDir $SubDir } else { $script:M35WorkDir }
    if (-not (Test-Path $p)) {
        New-Item -ItemType Directory -Force -Path $p | Out-Null
    }
    return $p
}

function Remove-M35WorkSubdir {
    param([Parameter(Mandatory = $true)][string]$SubDir)
    $p = Join-Path $script:M35WorkDir $SubDir
    if (Test-Path $p) {
        Remove-Item -Path $p -Recurse -Force -ErrorAction SilentlyContinue
    }
}

function Backup-M35FileIfNeeded {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$RemotePath,
        [string]$Mode = '0644',
        [string]$Owner = 'root:root'
    )
    if (-not (Test-Path $script:M35BackupDir)) {
        New-Item -ItemType Directory -Force -Path $script:M35BackupDir | Out-Null
    }
    $rel = $RemotePath.TrimStart('/')
    $local = Join-Path $script:M35BackupDir ($rel -replace '/', '\')
    $manifestPath = Get-M35ManifestPath

    $files = New-Object System.Collections.Generic.List[object]
    if (Test-Path $manifestPath) {
        $existing = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
        if ($existing.files) {
            foreach ($f in $existing.files) { $files.Add($f) }
        }
    }

    $already = $files | Where-Object { $_.remotePath -eq $RemotePath } | Select-Object -First 1
    if ($already -and (Test-Path $local)) {
        Write-Host "  [M3.5 Backup] Already backed up: $RemotePath"
        return $local
    }

    $exists = (Invoke-GuestSh -Serial $Serial -Cmd "if [ -e '$RemotePath' ]; then echo YES; else echo NO; fi").Trim()
    if ($exists -ne 'YES') {
        Write-Host "  [M3.5 Backup] Skip (not on guest): $RemotePath"
        return ''
    }

    $parent = Split-Path -Parent $local
    if (-not (Test-Path $parent)) {
        New-Item -ItemType Directory -Force -Path $parent | Out-Null
    }
    Pull-GuestFile -Serial $Serial -RemotePath $RemotePath -LocalPath $local
    $fi = Get-Item -Path $local
    $hash = (Get-FileHash -Path $local -Algorithm SHA256).Hash

    $files = New-Object System.Collections.Generic.List[object]
    if (Test-Path $manifestPath) {
        $existing = Get-Content -Path $manifestPath -Raw | ConvertFrom-Json
        if ($existing.files) {
            foreach ($f in $existing.files) {
                if ($f.remotePath -ne $RemotePath) { $files.Add($f) }
            }
        }
    }
    $files.Add([pscustomobject]@{
        remotePath   = $RemotePath
        relativePath = $rel
        sizeBytes    = $fi.Length
        sha256       = $hash
        mode         = $Mode
        owner        = $Owner
    })

    [int64]$totalBytes = 0
    foreach ($f in $files) { $totalBytes += [int64]$f.sizeBytes }

    $manifest = [pscustomobject]@{
        updatedUtc = (Get-Date).ToUniversalTime().ToString('o')
        fileCount  = $files.Count
        totalBytes = $totalBytes
        files      = $files.ToArray()
    }
    Write-UnixFile -Path $manifestPath -Content (($manifest | ConvertTo-Json -Depth 6) + "`n")
    Write-Host ("  [M3.5 Backup] Saved {0} ({1:N0} B, {2})" -f $RemotePath, $fi.Length, $hash.Substring(0, 12))
    return $local
}

function Test-M35BootHealth {
    param([Parameter(Mandatory = $true)][string]$Serial)
    $base = Test-M34bBootHealth -Serial $Serial
    $log = Invoke-GuestSh -Serial $Serial -Cmd 'logcat -d -v threadtime'
    $lines = $log -split "`n"
    $extraPatterns = [ordered]@{
        npe       = 'NullPointerException'
        resNotFnd = 'Resources\$NotFoundException'
        actNotFnd = 'ActivityNotFoundException'
    }
    $extra = [ordered]@{}
    foreach ($k in $extraPatterns.Keys) {
        $hits = @($lines | Where-Object { $_ -match $extraPatterns[$k] })
        $extra[$k] = [pscustomobject]@{
            count   = $hits.Count
            samples = @($hits | Select-Object -First 8)
        }
    }
    Write-Host ("[M3.5 Health] fatal={0} anr={1} native={2} sigerr={3} dexopt={4} npe={5} resNotFnd={6} actNotFnd={7}" -f $base.fatal.count, $base.anr.count, $base.native.count, $base.sigerr.count, $base.dexopt.count, $extra.npe.count, $extra.resNotFnd.count, $extra.actNotFnd.count)
    foreach ($k in $extraPatterns.Keys) {
        if ($extra[$k].count -gt 0) {
            Write-Host "  [$k samples]:"
            foreach ($s in $extra[$k].samples) {
                Write-Host "    $s"
            }
        }
    }
    return [pscustomobject]@{
        base  = $base
        extra = [pscustomobject]$extra
    }
}

function Get-GuestDiskLine {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [string]$Mount = '/system'
    )
    $out = (Invoke-GuestSh -Serial $Serial -Cmd "df $Mount").Trim()
    return (($out -split "`n" | Where-Object { $_ -match "^$([regex]::Escape($Mount))\s" } | Select-Object -First 1) -replace '\s+', ' ')
}

function Save-M35Screenshot {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$FileName
    )
    return (Save-GuestScreenshot -Serial $Serial -FileName $FileName)
}

function Repack-M35ApkClean {
    param(
        [Parameter(Mandatory = $true)][string]$BaseApk,
        [string]$NewDex = '',
        [string]$NewResourcesApk = '',
        [Parameter(Mandatory = $true)][string]$OutApk
    )
    if (-not (Test-Path $BaseApk)) { throw "Base APK not found: $BaseApk" }
    if ($NewDex -and -not (Test-Path $NewDex)) { throw "New DEX not found: $NewDex" }
    if ($NewResourcesApk -and -not (Test-Path $NewResourcesApk)) { throw "New resources APK not found: $NewResourcesApk" }

    $work = Ensure-M35WorkDir
    $tmpPy = Join-Path $work '_repack_m35_clean.py'
    $py = @'
import sys, zipfile, struct

base_apk, new_dex, new_res_apk, out_apk = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
new_dex = None if new_dex == '-' else new_dex
new_res_apk = None if new_res_apk == '-' else new_res_apk

dex_bytes = open(new_dex, 'rb').read() if new_dex else None
res_zip = zipfile.ZipFile(new_res_apk, 'r') if new_res_apk else None

def pad_extra_for_4byte_align(fp, filename_bytes, existing_extra=b''):
    cur = fp.tell()
    data_start = cur + 30 + len(filename_bytes) + len(existing_extra)
    rem = data_start % 4
    return existing_extra if rem == 0 else existing_extra + (b'\x00' * (4 - rem))

with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    # Copy non-resource entries from base APK (preserving META-INF, AndroidManifest.xml, assets, classes.dex)
    for item in zin.infolist():
        name = item.filename
        if res_zip is not None and (name == 'resources.arsc' or name.startswith('res/')):
            continue
        if dex_bytes is not None and name == 'classes.dex':
            data = dex_bytes
        else:
            data = zin.read(name)
        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.so') or name.endswith('.png')):
            zi.extra = pad_extra_for_4byte_align(zout.fp, name.encode('utf-8'), b'')
        zout.writestr(zi, data)

    # Copy resources.arsc + all res/* strictly from rebuilt resources APK (avoids duplicate -v4/-v13 entries)
    if res_zip is not None:
        for rinfo in res_zip.infolist():
            name = rinfo.filename
            if not (name == 'resources.arsc' or name.startswith('res/')):
                continue
            data = res_zip.read(name)
            zi = zipfile.ZipInfo(filename=name, date_time=rinfo.date_time)
            zi.compress_type = zipfile.ZIP_STORED if name == 'resources.arsc' else rinfo.compress_type
            zi.external_attr = rinfo.external_attr
            zi.create_system = rinfo.create_system
            zi.flag_bits = rinfo.flag_bits & ~0x8
            zi.extra = b''
            if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png')):
                zi.extra = pad_extra_for_4byte_align(zout.fp, name.encode('utf-8'), b'')
            zout.writestr(zi, data)

if res_zip:
    res_zip.close()

with zipfile.ZipFile(out_apk, 'r') as zchk:
    names = zchk.namelist()
    arsc_align = 'n/a'
    if 'resources.arsc' in names:
        info = zchk.getinfo('resources.arsc')
        with open(out_apk, 'rb') as fp:
            fp.seek(info.header_offset + 26)
            fn_len, ex_len = struct.unpack('<HH', fp.read(4))
            data_off = info.header_offset + 30 + fn_len + ex_len
            arsc_align = f'{info.compress_type}:off={data_off}:mod4={data_off % 4}'
    print(f'REPACK_CLEAN_OK entries={len(names)} size_b={__import__("os").path.getsize(out_apk)} arsc={arsc_align}')
'@
    Write-UnixFile -Path $tmpPy -Content $py
    $dexArg = if ($NewDex) { $NewDex } else { '-' }
    $resArg = if ($NewResourcesApk) { $NewResourcesApk } else { '-' }
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = (& python $tmpPy $BaseApk $dexArg $resArg $OutApk 2>&1 | Out-String).Trim()
        $rc = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    Remove-Item -Path $tmpPy -Force -ErrorAction SilentlyContinue
    if ($rc -ne 0 -or $out -notmatch 'REPACK_CLEAN_OK') {
        throw "Failed to clean-repack APK ($OutApk): $out"
    }
    Write-Output "  $out"
}
