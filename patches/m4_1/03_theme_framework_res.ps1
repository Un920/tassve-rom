[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$baseApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'
if (-not (Test-Path $baseApk)) {
    throw "Backup framework-res.apk not found at $baseApk"
}

$workDir = Join-Path $script:M33ArtifactsDir 'work\m4_1\fw_patch'
$assetsDir = Join-Path $workDir 'assets'
$arscApk = Join-Path $workDir 'framework-res_arsc.apk'
$outApk = Join-Path $workDir 'framework-res_pixel.apk'
if (Test-Path $workDir) {
    Remove-Item -Path $workDir -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $assetsDir | Out-Null

function Invoke-PyChecked {
    param([string[]]$PyArgs, [string]$ExpectPattern, [string]$Label)
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = (& python @PyArgs 2>&1 | Out-String).Trim()
        $rc = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $prev
    }
    if ($rc -ne 0 -or $out -notmatch $ExpectPattern) {
        throw "$Label failed (rc=$rc): $out"
    }
    return $out
}

# 1. Generate compiled binary .9.png + .png assets (4x supersampled, npTc CRC verified)
$genPy = Join-Path $PSScriptRoot 'gen_pixel_framework_assets.py'
$genOut = Invoke-PyChecked -PyArgs @($genPy, $baseApk, $assetsDir) -ExpectPattern 'GEN_ASSETS_OK' -Label 'Asset generation'
Write-Host "[M4.1 Theme] $genOut"

# 2. Patch binary resources.arsc color tokens (exact verified M3.4b/M3.5 IDs from arsc_dump.json)
$arscPy = Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\patch_arsc_values.py'
$colorSpecs = @(
    # Holo blue -> Pixel Lavender (#D0BCFF) & tonal container (#4F378B)
    '0x01060012:0x1c:0xff33b5e5:0xffd0bcff', # holo_blue_light
    '0x0106001b:0x1c:0xff00ddff:0xffd0bcff', # holo_blue_bright
    '0x01060013:0x1c:0xff0099cc:0xff4f378b', # holo_blue_dark
    # OLED / deep dark surfaces (#121116)
    '0x0106000e:0x1c:0xff000000:0xff121116', # background_dark
    '0x0106004b:0x1c:0xff000000:0xff121116', # background_holo_dark
    # Selection highlight & links -> Pixel Lavender
    '0x0106005d:0x1c:0x6633b5e5:0x66d0bcff', # highlighted_text_holo_dark
    '0x0106002d:0x1c:0x9983cc39:0x66d0bcff', # highlighted_text_dark
    '0x0106005f:0x1d:0xff5c5cff:0xffd0bcff', # link_text_holo_dark
    '0x0106002f:0x1d:0xff5c5cff:0xffd0bcff', # link_text_dark
    # Dialog button pressed/focused highlights
    '0x01060061:0x1c:0x46c5c1ff:0x46d0bcff', # group_button_dialog_pressed_holo_dark
    '0x01060062:0x1c:0x2699cc00:0x26d0bcff', # group_button_dialog_focused_holo_dark
    # Secondary / hint / disabled inks
    '0x01060023:0x1d:0xffbebebe:0xffb5b0c0', # dim_foreground_dark
    '0x01060024:0x1c:0x80bebebe:0x80b5b0c0', # dim_foreground_dark_disabled
    '0x01060053:0x1d:0xffbebebe:0xffb5b0c0', # dim_foreground_holo_dark
    '0x01060054:0x1c:0x80bebebe:0x80b5b0c0', # dim_foreground_disabled_holo_dark
    '0x01060027:0x1d:0xff808080:0xff847f90', # hint_foreground_dark
    '0x01060057:0x1d:0xff808080:0xff847f90', # hint_foreground_holo_dark
    '0x0106004f:0x1c:0xff4c4c4c:0xff6e697a', # bright_foreground_disabled_holo_dark
    '0x0106001f:0x1c:0x80ffffff:0x80f4eff4'  # bright_foreground_dark_disabled
)
$arscOut = Invoke-PyChecked -PyArgs (@($arscPy, $baseApk, $arscApk) + $colorSpecs) -ExpectPattern 'ARSC_PATCH_OK' -Label 'resources.arsc color patch'
Write-Host "[M4.1 Theme] resources.arsc patched:"
Write-Host $arscOut

# 3. Clean repack replacing ONLY generated drawable PNGs (preserving META-INF, AndroidManifest.xml, ZIP_STORED + 4B align)
$injectPy = Join-Path $workDir '_inject_assets.py'
$pyCode = @'
import os, struct, sys, zipfile

base_apk, assets_dir, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]

replacements = {}
for root, _, files in os.walk(assets_dir):
    for fn in files:
        full = os.path.join(root, fn)
        rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
        replacements[rel] = open(full, 'rb').read()

def pad_extra_4(fp, name_bytes):
    data_start = fp.tell() + 30 + len(name_bytes)
    rem = data_start % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)

seen = set()
replaced_count = 0
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    for item in zin.infolist():
        name = item.filename
        if name in seen:
            raise RuntimeError(f'Duplicate entry in base APK: {name}')
        seen.add(name)
        if name in replacements:
            data = replacements[name]
            replaced_count += 1
        else:
            data = zin.read(name)
        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = zipfile.ZIP_STORED if (name == 'resources.arsc' or item.compress_type == zipfile.ZIP_STORED) else item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png') or name.endswith('.so')):
            zi.extra = pad_extra_4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)

assert replaced_count == len(replacements), f'Only replaced {replaced_count}/{len(replacements)}'
with zipfile.ZipFile(out_apk, 'r') as zchk:
    names = zchk.namelist()
    assert len(names) == len(set(names)), 'Duplicate entries in output APK!'
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fn_len, ex_len = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fn_len + ex_len
    assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0, f'Bad resources.arsc align: ct={info.compress_type} off={off}'
    base_sz = os.path.getsize(base_apk)
    out_sz = os.path.getsize(out_apk)
    print(f'INJECT_OK replaced={replaced_count} entries={len(names)} base_b={base_sz} out_b={out_sz} delta_b={out_sz-base_sz} arsc_mod4={off%4}')
'@
Write-UnixFile -Path $injectPy -Content $pyCode
$injOut = Invoke-PyChecked -PyArgs @($injectPy, $arscApk, $assetsDir, $outApk) -ExpectPattern 'INJECT_OK' -Label 'Drawable injection'
Write-Host "[M4.1 Theme] $injOut"

# 4. Push to /system/framework/framework-res.apk atomically (push temp -> chmod -> mv)
Enable-SystemRw -Serial $Serial
$tmpRemote = '/system/framework/framework-res.apk.m4_1_new'
$targetRemote = '/system/framework/framework-res.apk'
Push-GuestFile -Serial $Serial -LocalPath $outApk -RemotePath $tmpRemote -Mode '0644' -Owner 'root:root'
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmpRemote'").Trim()
$remoteSize = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
$localSize = (Get-Item -Path $outApk).Length
if ("$remoteSize" -ne "$localSize") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmpRemote'"
    throw "Size mismatch after push: guest=$remoteSize host=$localSize"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmpRemote' '$targetRemote' && chmod 0644 '$targetRemote' && chown root:root '$targetRemote'"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.1 Theme] Deployed framework-res.apk ($localSize B). Cold reboot required."
