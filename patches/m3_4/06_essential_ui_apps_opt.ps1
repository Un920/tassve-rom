[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot,
    [switch]$KeepWork
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common_m3_4b.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$fwBase = Get-M34bBackupPath -RemotePath '/system/framework/framework-res.apk'
if (-not (Test-Path $fwBase)) {
    throw "Pre-M3.4b backup missing: $fwBase. Run 00_backup_m3_4b.ps1 first."
}

$work = Ensure-M34bWorkDir -SubDir 'fw_res_build'
$outApk = Join-Path $work 'framework-res.apk'
$patchPy = Join-Path $work '_patch_fw_arsc.py'

# Patch exact Res_value dimension entries (0x01050001 thumbnail_height=145dp->100dp,
# 0x01050002 thumbnail_width=164dp->120dp) directly inside resources.arsc to avoid
# apktool 2.12.1 / aapt2 failing on API 19 framework-res styles.xml.
$py = @'
import sys, zipfile, struct

base_apk, out_apk = sys.argv[1], sys.argv[2]

def make_dip(v):
    return (int(v) << 8) | (0 << 4) | 1

pat_h_old = struct.pack('<HBBI', 8, 0, 0x05, make_dip(145))
pat_h_new = struct.pack('<HBBI', 8, 0, 0x05, make_dip(100))
pat_w_old = struct.pack('<HBBI', 8, 0, 0x05, make_dip(164))
pat_w_new = struct.pack('<HBBI', 8, 0, 0x05, make_dip(120))

def pad_extra_for_4byte_align(fp, filename_bytes, existing_extra):
    cur = fp.tell()
    data_start = cur + 30 + len(filename_bytes) + len(existing_extra)
    rem = data_start % 4
    return existing_extra if rem == 0 else existing_extra + (b'\x00' * (4 - rem))

with zipfile.ZipFile(base_apk, 'r') as zin:
    arsc = bytearray(zin.read('resources.arsc'))
    h_hits = [i for i in range(len(arsc)) if bytes(arsc[i:i+8]) == pat_h_old]
    w_hits = [i for i in range(len(arsc)) if bytes(arsc[i:i+8]) == pat_w_old]
    if len(h_hits) != 1 or len(w_hits) != 1 or (w_hits[0] - h_hits[0]) != 0x10:
        raise RuntimeError(f'Unexpected resources.arsc layout: h_hits={h_hits} w_hits={w_hits}')
    arsc[h_hits[0]:h_hits[0]+8] = pat_h_new
    arsc[w_hits[0]:w_hits[0]+8] = pat_w_new

    with zipfile.ZipFile(out_apk, 'w') as zout:
        for item in zin.infolist():
            data = bytes(arsc) if item.filename == 'resources.arsc' else zin.read(item.filename)
            zi = zipfile.ZipInfo(filename=item.filename, date_time=item.date_time)
            zi.compress_type = item.compress_type
            zi.external_attr = item.external_attr
            zi.create_system = item.create_system
            zi.flag_bits = item.flag_bits & ~0x8
            zi.extra = b''
            if zi.compress_type == zipfile.ZIP_STORED and (item.filename == 'resources.arsc' or item.filename.endswith('.png')):
                zi.extra = pad_extra_for_4byte_align(zout.fp, item.filename.encode('utf-8'), zi.extra)
            zout.writestr(zi, data)

with zipfile.ZipFile(out_apk, 'r') as zchk:
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fn_len, ex_len = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fn_len + ex_len
    print(f'FW_ARSC_PATCH_OK h_off=0x{h_hits[0]:x} w_off=0x{w_hits[0]:x} entries={len(zchk.namelist())} arsc_mod4={off % 4}')
'@

Write-Output "[framework-res] Patching thumbnail_height (145->100dp) & thumbnail_width (164->120dp) in resources.arsc..."
Write-UnixFile -Path $patchPy -Content $py
$prev = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
try {
    $out = (& python $patchPy $fwBase $outApk 2>&1 | Out-String).Trim()
    $rc = $LASTEXITCODE
} finally {
    $ErrorActionPreference = $prev
}
Remove-Item -Path $patchPy -Force -ErrorAction SilentlyContinue
if ($rc -ne 0 -or $out -notmatch 'FW_ARSC_PATCH_OK') {
    throw "Failed to patch framework-res.apk: $out"
}
Write-Output "  $out"

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $outApk -RemotePath '/system/framework/framework-res.apk' -Mode '0644' -Owner 'root:root'
Sync-AndRemountRo -Serial $serial

if (-not $NoReboot) {
    Write-Output "[framework-res] Cold rebooting $AvdName..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 15 -ForceRestart
    $health = Test-M34bBootHealth -Serial $serial
    $health | Out-Null
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 82'
    Start-Sleep -Seconds 2

    # Live smoke tests for essential apps: Dialer, Contacts, Calculator, LatinIME typing
    foreach ($app in @(
        @{ name = 'Dialer';     pkg = 'com.android.dialer';      cmp = 'com.android.dialer/.DialtactsActivity' },
        @{ name = 'Contacts';   pkg = 'com.android.contacts';    cmp = 'com.android.contacts/.activities.PeopleActivity' },
        @{ name = 'Calculator'; pkg = 'com.android.calculator2'; cmp = 'com.android.calculator2/.Calculator' }
    )) {
        $out = Invoke-GuestSh -Serial $serial -Cmd "am start -W -n $($app.cmp)"
        $st = if ($out -match '(?m)^Status:\s*(.+)$') { $Matches[1].Trim() } else { 'unknown' }
        $tt = if ($out -match '(?m)^TotalTime:\s*(\d+)') { $Matches[1] } else { '?' }
        Write-Output "  [Live] $($app.name): status=$st total=${tt}ms"
        Start-Sleep -Seconds 1
    }

    # Verify LatinIME loads & accepts input text
    $null = Invoke-GuestSh -Serial $serial -Cmd 'am start -W -n com.android.dialer/.DialtactsActivity'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input tap 120 295'
    Start-Sleep -Seconds 1
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input text 5551234'
    Start-Sleep -Seconds 1
    $imeDump = (Invoke-GuestSh -Serial $serial -Cmd 'dumpsys meminfo com.android.inputmethod.latin') -split "`n" | Where-Object { $_ -match 'TOTAL ' } | Select-Object -First 1
    Write-Output "  [Live] LatinIME: $imeDump"

    # Recents screenshot verifying smaller thumbnail
    $null = Send-QemuConsoleCommands -Port $Port -Commands @('event send EV_KEY:KEY_MENU:1 EV_SYN:0:0', 'event send EV_KEY:KEY_MENU:0 EV_SYN:0:0')
    Start-Sleep -Seconds 3
    $null = Save-GuestScreenshot -Serial $serial -FileName 'm3_4b_final_recents.png'
    $null = Invoke-GuestSh -Serial $serial -Cmd 'input keyevent 3'
    Start-Sleep -Seconds 1
}

if (-not $KeepWork) {
    Remove-M34bWorkSubdir -SubDir 'fw_res_build'
    Remove-M34bWorkSubdir -SubDir 'fw_res_dec'
}
Write-Output "[EssentialUI+FrameworkRes] DONE"
