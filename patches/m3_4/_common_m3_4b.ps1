# Shared helpers for M3.4b KitKat app/UI patch scripts (tassve_kk_mod only).

. (Join-Path $PSScriptRoot '_common.ps1')

$script:M34bBackupDir = Join-Path $script:M33ArtifactsDir 'backups_m3_4b'
$script:M34bWorkDir = Join-Path $script:M33ArtifactsDir 'work\m3_4b'
$script:M34bScreenshotsDir = Join-Path $script:M33ArtifactsDir 'screenshots'
$script:M34bFwDir = Join-Path $script:M34bWorkDir 'fw_cache'
$script:M34bApktoolJar = Join-Path $script:M33ToolsDir 'apktool_2.12.1.jar'
$script:M34bBaksmaliJar = Join-Path $script:M33ToolsDir 'baksmali-3.0.10-fat.jar'
$script:M34bSmaliJar = Join-Path $script:M33ToolsDir 'smali-3.0.10-fat.jar'

$script:M34bTargets = [ordered]@{
    'FrameworkRes' = '/system/framework/framework-res.apk'
    'Framework'    = '/system/framework/framework.jar'
    'SystemUI'     = '/system/priv-app/SystemUI.apk'
    'Keyguard'     = '/system/priv-app/Keyguard.apk'
    'Launcher'     = '/system/priv-app/Launcher2.apk'
    'TeleService'  = '/system/priv-app/TeleService.apk'
    'Settings'     = '/system/priv-app/Settings.apk'
    'Dialer'       = '/system/priv-app/Dialer.apk'
    'Contacts'     = '/system/priv-app/Contacts.apk'
    'LatinIME'     = '/system/app/LatinIME.apk'
}

function Get-M34bManifestPath {
    return (Join-Path $script:M34bBackupDir 'manifest.json')
}

function Get-M34bBackupPath {
    param([Parameter(Mandatory = $true)][string]$RemotePath)
    $rel = $RemotePath -replace '^/system/', ''
    return (Join-Path $script:M34bBackupDir ($rel -replace '/', '\'))
}

function Ensure-M34bWorkDir {
    param([string]$SubDir = '')
    $p = if ($SubDir) { Join-Path $script:M34bWorkDir $SubDir } else { $script:M34bWorkDir }
    if (-not (Test-Path $p)) {
        New-Item -ItemType Directory -Force -Path $p | Out-Null
    }
    return $p
}

function Remove-M34bWorkSubdir {
    param([Parameter(Mandatory = $true)][string]$SubDir)
    $p = Join-Path $script:M34bWorkDir $SubDir
    if (Test-Path $p) {
        Remove-Item -Path $p -Recurse -Force -ErrorAction SilentlyContinue
    }
}

function Ensure-M34bApktoolFramework {
    param([string]$FrameworkResPath = '')
    if (-not $FrameworkResPath) {
        $FrameworkResPath = Get-M34bBackupPath -RemotePath '/system/framework/framework-res.apk'
    }
    if (-not (Test-Path $FrameworkResPath)) {
        throw "framework-res.apk not found at $FrameworkResPath"
    }
    $fwCached = Join-Path $script:M34bFwDir '1.apk'
    if (-not (Test-Path $fwCached)) {
        New-Item -ItemType Directory -Force -Path $script:M34bFwDir | Out-Null
        $out = (& java -jar $script:M34bApktoolJar if $FrameworkResPath -p $script:M34bFwDir 2>&1 | Out-String).Trim()
        if ($LASTEXITCODE -ne 0) {
            throw "apktool if failed: $out"
        }
        Write-Output "  [apktool] Installed framework-res.apk to $script:M34bFwDir"
    }
}

function Expand-ApkWithApktool {
    param(
        [Parameter(Mandatory = $true)][string]$ApkPath,
        [Parameter(Mandatory = $true)][string]$OutDir,
        [switch]$NoSources
    )
    Ensure-M34bApktoolFramework
    if (Test-Path $OutDir) {
        Remove-Item -Path $OutDir -Recurse -Force
    }
    $argsList = @('-jar', $script:M34bApktoolJar, 'd', '-f', '-p', $script:M34bFwDir, '-o', $OutDir)
    if ($NoSources) { $argsList += '-s' }
    $argsList += $ApkPath
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = (& java @argsList 2>&1 | Out-String).Trim()
        $rc = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($rc -ne 0) {
        throw "apktool d failed ($ApkPath): $out"
    }
}

function Build-ApkWithApktool {
    param(
        [Parameter(Mandatory = $true)][string]$DecodedDir,
        [Parameter(Mandatory = $true)][string]$OutApk,
        [switch]$CopyOriginal
    )
    Ensure-M34bApktoolFramework
    $parent = Split-Path -Parent $OutApk
    if ($parent -and -not (Test-Path $parent)) {
        New-Item -ItemType Directory -Force -Path $parent | Out-Null
    }
    if (Test-Path $OutApk) {
        Remove-Item -Path $OutApk -Force
    }
    $argsList = @('-jar', $script:M34bApktoolJar, 'b', '-p', $script:M34bFwDir, '-o', $OutApk)
    if ($CopyOriginal) { $argsList += '--copy-original' }
    $argsList += $DecodedDir
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = (& java @argsList 2>&1 | Out-String).Trim()
        $rc = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($rc -ne 0 -or -not (Test-Path $OutApk)) {
        throw "apktool b failed ($DecodedDir): $out"
    }
}

function Expand-DexWithBaksmali {
    param(
        [Parameter(Mandatory = $true)][string]$ArchivePath,
        [Parameter(Mandatory = $true)][string]$OutDir
    )
    if (Test-Path $OutDir) {
        Remove-Item -Path $OutDir -Recurse -Force
    }
    $out = (& java -jar $script:M34bBaksmaliJar d --api 19 -o $OutDir $ArchivePath 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0) {
        throw "baksmali failed ($ArchivePath): $out"
    }
}

function Build-DexWithSmali {
    param(
        [Parameter(Mandatory = $true)][string]$SmaliDir,
        [Parameter(Mandatory = $true)][string]$OutDex
    )
    $parent = Split-Path -Parent $OutDex
    if ($parent -and -not (Test-Path $parent)) {
        New-Item -ItemType Directory -Force -Path $parent | Out-Null
    }
    if (Test-Path $OutDex) {
        Remove-Item -Path $OutDex -Force
    }
    $out = (& java -jar $script:M34bSmaliJar a --api 19 -o $OutDex $SmaliDir 2>&1 | Out-String).Trim()
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $OutDex)) {
        throw "smali failed ($SmaliDir): $out"
    }
}

function Repack-ApkPreservingOriginal {
    param(
        [Parameter(Mandatory = $true)][string]$BaseApk,
        [string]$NewDex = '',
        [string]$NewResourcesApk = '',
        [Parameter(Mandatory = $true)][string]$OutApk
    )
    if (-not (Test-Path $BaseApk)) { throw "Base APK not found: $BaseApk" }
    if ($NewDex -and -not (Test-Path $NewDex)) { throw "New DEX not found: $NewDex" }
    if ($NewResourcesApk -and -not (Test-Path $NewResourcesApk)) { throw "New resources APK not found: $NewResourcesApk" }

    $work = Ensure-M34bWorkDir
    $tmpPy = Join-Path $work '_repack_apk.py'
    $py = @'
import sys, zipfile, struct

base_apk, new_dex, new_res_apk, out_apk = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
new_dex = None if new_dex == '-' else new_dex
new_res_apk = None if new_res_apk == '-' else new_res_apk

dex_bytes = open(new_dex, 'rb').read() if new_dex else None
res_zip = zipfile.ZipFile(new_res_apk, 'r') if new_res_apk else None

def pad_extra_for_4byte_align(fp, filename_bytes, existing_extra):
    # Local file header fixed size = 30 bytes
    cur = fp.tell()
    data_start = cur + 30 + len(filename_bytes) + len(existing_extra)
    rem = data_start % 4
    if rem == 0:
        return existing_extra
    pad = 4 - rem
    return existing_extra + (b'\x00' * pad)

replaced = []
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    src_res_names = set(res_zip.namelist()) if res_zip else set()
    for item in zin.infolist():
        name = item.filename
        if dex_bytes is not None and name == 'classes.dex':
            data = dex_bytes
            compress = item.compress_type
            replaced.append('classes.dex')
        elif res_zip is not None and name in src_res_names and (name == 'resources.arsc' or name.startswith('res/')):
            rinfo = res_zip.getinfo(name)
            data = res_zip.read(name)
            compress = zipfile.ZIP_STORED if name == 'resources.arsc' else rinfo.compress_type
            if name == 'resources.arsc':
                replaced.append('resources.arsc')
        else:
            data = zin.read(name)
            compress = item.compress_type

        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = compress
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if compress == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.so') or name.endswith('.png')):
            zi.extra = pad_extra_for_4byte_align(zout.fp, name.encode('utf-8'), zi.extra)
        zout.writestr(zi, data)

    # Also add any brand new res/ entries created by apktool
    if res_zip is not None:
        base_names = set(zin.namelist())
        for name in res_zip.namelist():
            if name.startswith('res/') and name not in base_names:
                rinfo = res_zip.getinfo(name)
                data = res_zip.read(name)
                zi = zipfile.ZipInfo(filename=name, date_time=rinfo.date_time)
                zi.compress_type = rinfo.compress_type
                zi.external_attr = rinfo.external_attr
                zi.create_system = rinfo.create_system
                zi.flag_bits = rinfo.flag_bits & ~0x8
                if zi.compress_type == zipfile.ZIP_STORED:
                    zi.extra = pad_extra_for_4byte_align(zout.fp, name.encode('utf-8'), b'')
                zout.writestr(zi, data)

if res_zip:
    res_zip.close()

# Verify alignment of resources.arsc if stored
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
    print(f'REPACK_APK_OK entries={len(names)} replaced={replaced} arsc={arsc_align}')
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
    if ($rc -ne 0 -or $out -notmatch 'REPACK_APK_OK') {
        throw "Failed to repack APK ($OutApk): $out"
    }
    Write-Output "  $out"
}

function Save-GuestScreenshot {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$FileName
    )
    if (-not (Test-Path $script:M34bScreenshotsDir)) {
        New-Item -ItemType Directory -Force -Path $script:M34bScreenshotsDir | Out-Null
    }
    $remote = "/sdcard/$FileName"
    $local = Join-Path $script:M34bScreenshotsDir $FileName
    $null = Invoke-GuestSh -Serial $Serial -Cmd "screencap -p '$remote'"
    Pull-GuestFile -Serial $Serial -RemotePath $remote -LocalPath $local
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$remote'"
    $fi = Get-Item -Path $local
    if ($fi.Length -lt 1000) {
        throw "Screenshot $local looks invalid ($($fi.Length) bytes)"
    }
    Write-Output "  [Shot] Saved $local ($($fi.Length) bytes)"
    return $local
}

function Test-M34bBootHealth {
    param([Parameter(Mandatory = $true)][string]$Serial)
    $log = Invoke-GuestSh -Serial $Serial -Cmd 'logcat -d -v threadtime'
    $lines = $log -split "`n"
    $patterns = [ordered]@{
        fatal   = 'FATAL EXCEPTION'
        anr     = 'ANR in '
        native  = '\*\*\* \*\*\* \*\*\*|SIGSEGV|SIGABRT|Fatal signal|tombstone'
        sigerr  = 'INSTALL_PARSE_FAILED_NO_CERTIFICATES|invalid digest|signature.*mismatch|Failed to parse|not signed|Digest.*mismatch|has no signatures|inconsistent certificates'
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
    Write-Output ("[M3.4b Health] fatal={0} anr={1} native={2} sigerr={3} dexopt={4}" -f $res.fatal.count, $res.anr.count, $res.native.count, $res.sigerr.count, $res.dexopt.count)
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

function Get-DalvikCachePatternForApk {
    param([Parameter(Mandatory = $true)][string]$RemotePath)
    $flat = ($RemotePath.TrimStart('/')) -replace '/', '@'
    return "/data/dalvik-cache/${flat}@classes.dex"
}
