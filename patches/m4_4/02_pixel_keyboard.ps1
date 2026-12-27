[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'
. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupApk = Join-Path $script:M33ArtifactsDir 'backups_m4_4\system\app\LatinIME.apk'
if (-not (Test-Path $backupApk)) { throw "Backup missing: $backupApk" }

$work = Join-Path $script:M33ArtifactsDir 'work\m4_4'
$assetsDir = Join-Path $work 'assets\latinime'
$arscApk = Join-Path $work 'latinime_arsc.apk'
$finalApk = Join-Path $work 'LatinIME_m4_4.apk'
New-Item -ItemType Directory -Force -Path $work | Out-Null

# 1. Generate compiled binary npTc 9-patch flat dark Gboard skin assets
$genPy = Join-Path $PSScriptRoot 'gen_m4_4_assets.py'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $genPy latinime $backupApk $assetsDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'GEN_LATINIME_OK') { throw "LatinIME assets failed: $gOut" }
Write-Host "[M4.4 LatinIME] $gOut"

# 2. Patch binary resources.arsc colors DIRECTLY (zero apktool b! preserves @string/authority,
#    all 241 XML layouts, all 11 raw dictionaries, classes.dex, AndroidManifest, and META-INF!)
$arscPy = Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\patch_arsc_values.py'
$colorSpecs = @(
    '0x7f0a000d:0x1c:0xff33b5e5:0xffd0bcff', # highlight_color_ics
    '0x7f0a000e:0x1c:0xd833b5e5:0xffd0bcff', # typed_word_color_ics
    '0x7f0a000f:0x1c:0xb233b5e5:0xe6d0bcff', # suggested_word_color_ics
    '0x7f0a0010:0x1c:0x9933b5e5:0x66d0bcff', # highlight_translucent_color_ics
    '0x7f0a0014:0x1c:0xa0ffffff:0xa0b5b0c0', # key_hint_label_color_holo
    '0x7f0a0017:0x1c:0xffc0c0c0:0xb0b5b0c0', # spacebar_text_color_holo
    '0x7f0a001a:0x1c:0xfff0f0f0:0xffd0bcff', # highlight_color_klp
    '0x7f0a001b:0x1c:0xd8f0f0f0:0xffd0bcff', # typed_word_color_klp
    '0x7f0a001c:0x1c:0xb2f0f0f0:0xe6d0bcff', # suggested_word_color_klp
    '0x7f0a001d:0x1c:0x99e0e0e0:0x66d0bcff', # highlight_translucent_color_klp
    '0x7f0a0023:0x1c:0xff000000:0xff121116'  # emoji_category_page_id_view_background
)
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$aOut = (& python $arscPy $backupApk $arscApk @colorSpecs 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $aOut -notmatch 'ARSC_PATCH_OK') { throw "LatinIME ARSC patch failed: $aOut" }
Write-Host "[M4.4 LatinIME] ARSC patched cleanly"

# 3. Inject 59 compiled binary npTc 9-patch/PNG assets preserving original entry names + verifying raw SHA-256
$injPy = Join-Path $work '_inject_latinime.py'
$pyCode = @'
import hashlib, os, struct, sys, zipfile
base_apk, assets_dir, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
repl = {}
for root, _, files in os.walk(assets_dir):
    for fn in files:
        full = os.path.join(root, fn)
        rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
        repl[rel] = open(full, 'rb').read()

def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)

raw_before = {}
replaced = 0
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    for item in zin.infolist():
        name = item.filename
        if name.startswith('res/raw/') or name.startswith('res/xml/'):
            raw_before[name] = hashlib.sha256(zin.read(name)).hexdigest()
        data = repl[name] if name in repl else zin.read(name)
        if name in repl:
            replaced += 1
        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = zipfile.ZIP_STORED if (name == 'resources.arsc' or item.compress_type == zipfile.ZIP_STORED) else item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png') or name.endswith('.so')):
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)

with zipfile.ZipFile(out_apk, 'r') as zchk:
    names = zchk.namelist()
    assert len(names) == len(set(names)), 'Duplicate zip entries'
    for rn, h0 in raw_before.items():
        assert hashlib.sha256(zchk.read(rn)).hexdigest() == h0, f'Modified: {rn}'
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fl + el
    assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0
    print(f'LATINIME_INJECT_OK replaced={replaced}/{len(repl)} verified_raw_xml={len(raw_before)} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}')
'@
Write-UnixFile -Path $injPy -Content $pyCode
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$iOut = (& python $injPy $arscApk $assetsDir $finalApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $iOut -notmatch 'LATINIME_INJECT_OK') { throw "LatinIME inject failed: $iOut" }
Write-Host "[M4.4 LatinIME] $iOut"

# 4. Deploy atomically + clear dalvik-cache
Enable-SystemRw -Serial $Serial
$tmp = '/system/app/LatinIME.apk.m4_4_new'
$dst = '/system/app/LatinIME.apk'
Push-GuestFile -Serial $Serial -LocalPath $finalApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
$remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
$locSz = (Get-Item $finalApk).Length
if ("$remSz" -ne "$locSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
    throw "LatinIME size mismatch: guest=$remSz host=$locSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$dst' && chmod 0644 '$dst' && chown root:root '$dst' && rm -f /data/dalvik-cache/*LatinIME.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.4 LatinIME] Deployed LatinIME.apk ($locSz B)"
