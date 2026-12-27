[CmdletBinding()]
param(
    [int]$Port = 5554,
    [string]$Serial = '',
    [int]$BootTimeoutSeconds = 300,
    [int]$SettleSeconds = 15,
    [string]$OutDir = ''
)

# STRICTLY READ-ONLY audit of a running KitKat (API 19) emulator. No remount, no write, no install.
$ErrorActionPreference = 'Continue'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
if (-not $OutDir) { $OutDir = Join-Path $ArtifactsDir 'audits\m3_1_raw' }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
$AdbExe = Join-Path $ArtifactsDir 'legacy-sdk\platform-tools\adb.exe'
if (-not (Test-Path $AdbExe)) { $AdbExe = 'adb' }
$SystemImg = Join-Path $ArtifactsDir 'legacy-sdk\system-images\android-19\default\armeabi-v7a\system.img'
$DownloadsDir = Join-Path $ArtifactsDir 'downloads'
$EmuSerial = "emulator-$Port"
$TcpSerial = "127.0.0.1:$($Port + 1)"
$Utf8 = New-Object System.Text.UTF8Encoding $false

function Test-TcpPort {
    param([int]$TargetPort)
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $ar = $c.BeginConnect('127.0.0.1', $TargetPort, $null, $null)
        if ($ar.AsyncWaitHandle.WaitOne(400, $false)) { $c.EndConnect($ar); return $true }
        return $false
    } catch { return $false } finally { $c.Close() }
}

# ---- Serial resolution (prefer emulator-<port>; never create dual transports) ----
$deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
$portSeenAt = $null
$lastConnectAt = $null
while (-not $Serial -and (Get-Date) -lt $deadline) {
    $devs = (& $AdbExe devices 2>$null | Out-String)
    if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\s+device\b") {
        if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\b") {
            & $AdbExe disconnect $TcpSerial 2>&1 | Out-Null
        }
        $Serial = $EmuSerial
        break
    }
    if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\b") {
        # Wait for emulator-<port> to transition from offline/unauthorized; never add TCP duplicate.
        Start-Sleep -Seconds 2
        continue
    }
    if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\s+device\b") {
        $Serial = $TcpSerial
        break
    }
    if (Test-TcpPort -TargetPort ($Port + 1)) {
        if (-not $portSeenAt) { $portSeenAt = Get-Date }
        $openFor = ((Get-Date) - $portSeenAt).TotalSeconds
        $sinceTry = if ($lastConnectAt) { ((Get-Date) - $lastConnectAt).TotalSeconds } else { 999 }
        if ($openFor -ge 10 -and $sinceTry -ge 10) {
            $lastConnectAt = Get-Date
            & $AdbExe connect $TcpSerial 2>&1 | Out-Null
            Start-Sleep -Seconds 1
        }
    } else {
        $portSeenAt = $null
    }
    Start-Sleep -Seconds 2
}
if (-not $Serial) { throw "No emulator serial ready within ${BootTimeoutSeconds}s." }

function Sh {
    param([string]$Cmd)
    (& $AdbExe -s $Serial shell $Cmd 2>&1 | Out-String) -replace "`r+`n", "`n"
}
function Save {
    param([string]$Name, [string]$Text)
    [System.IO.File]::WriteAllText((Join-Path $OutDir $Name), $Text, $Utf8)
}
$script:buf = New-Object System.Text.StringBuilder
function Sec {
    param([string]$Title, [string]$Body)
    [void]$script:buf.AppendLine("=== $Title ===")
    [void]$script:buf.AppendLine($Body.TrimEnd())
    [void]$script:buf.AppendLine('')
}
function Flush {
    param([string]$Name)
    Save $Name $script:buf.ToString()
    [void]$script:buf.Clear()
}
function Filter-Lines {
    param([string]$Text, [string]$Pattern)
    (($Text -split "`r?`n") | Where-Object { $_ -match $Pattern }) -join "`n"
}
# Parse toolbox "ls -l" lines: returns objects {Size, Name}
function Parse-Ls {
    param([string]$Text)
    foreach ($l in ($Text -split "`r?`n")) {
        if ($l -match '^[-dlrwxsStT]{10}\s+\S+\s+\S+\s+(\d+)\s+\d{4}-\d\d-\d\d\s+\d\d:\d\d\s+(.+)$') {
            [pscustomobject]@{ Size = [int64]$Matches[1]; Name = $Matches[2].Trim() }
        }
    }
}
function Sorted-Listing {
    param([string]$Dir, [switch]$Recursive)
    $raw = Sh "ls -l $Dir"
    $rows = @(Parse-Ls $raw | Sort-Object Size -Descending)
    $out = "dir=$Dir entries=$($rows.Count)`n"
    $out += ($rows | ForEach-Object { '{0,12} B {1,9:N1} KB  {2}' -f $_.Size, ($_.Size / 1024), $_.Name }) -join "`n"
    if ($Recursive) {
        $dirs = (($raw -split "`r?`n") | Where-Object { $_ -match '^d' } | ForEach-Object { ($_ -split '\s+')[-1] })
        foreach ($d in $dirs) {
            $r2 = @(Parse-Ls (Sh "ls -l $Dir/$d") | Sort-Object Size -Descending)
            $out += "`n-- $Dir/$d (entries=$($r2.Count))`n"
            $out += ($r2 | ForEach-Object { '{0,12} B {1,9:N1} KB  {2}' -f $_.Size, ($_.Size / 1024), $_.Name }) -join "`n"
        }
    }
    $out
}

# ---- 00 env verify ----
$idOut = (Sh 'id').Trim()
$deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
while ((Get-Date) -lt $deadline) {
    if ((Sh 'getprop sys.boot_completed').Trim() -eq '1') { break }
    Start-Sleep -Seconds 2
}
Start-Sleep -Seconds $SettleSeconds
$idOut = (Sh 'id').Trim()
$sdk = (Sh 'getprop ro.build.version.sdk').Trim()
Sec 'ENV' @"
serial=$Serial
captured_utc=$((Get-Date).ToUniversalTime().ToString('o'))
id=$idOut
ro.build.version.sdk=$sdk
ro.build.version.release=$((Sh 'getprop ro.build.version.release').Trim())
ro.build.fingerprint=$((Sh 'getprop ro.build.fingerprint').Trim())
sys.boot_completed=$((Sh 'getprop sys.boot_completed').Trim())
settle_seconds=$SettleSeconds
"@
Sec 'ADB DEVICES' ((& $AdbExe devices 2>&1 | Out-String))
Flush '00_env_verify.txt'
if ($idOut -notmatch 'uid=0' -or $sdk -ne '19') { Write-Warning "ENV CHECK FAILED: id=$idOut sdk=$sdk" }

# ---- 01 memory / processes ----
$meminfo = Sh 'dumpsys meminfo'
Sec 'PROC MEMINFO' (Sh 'cat /proc/meminfo')
Sec 'DUMPSYS MEMINFO (full)' $meminfo
$pssRows = @()
$inPss = $false
foreach ($l in ($meminfo -split "`r?`n")) {
    if ($l -match '^Total PSS by process') { $inPss = $true; continue }
    if ($inPss -and $l -match '^\s*$') { $inPss = $false }
    if ($inPss -and $l -match '^\s*([\d,]+)\s+kB:\s+(\S+)\s+\(pid\s+(\d+)') {
        $pssRows += [pscustomobject]@{ Pss = [int]($Matches[1] -replace ',', ''); Proc = $Matches[2]; Pid = $Matches[3] }
    }
}
$top15 = $pssRows | Sort-Object Pss -Descending | Select-Object -First 15
Sec 'TOP 15 BY PSS (host-parsed)' (($top15 | ForEach-Object { '{0,8} kB  pid {1,-5} {2}' -f $_.Pss, $_.Pid, $_.Proc }) -join "`n")
Sec 'PS' (Sh 'ps')
Sec 'TOP' (Sh 'top -n 1 -m 20')
$ps = Sh 'dumpsys procstats --hours 1'
if ($ps -match 'Unknown|Error|Bad') { $ps += "`n--- fallback ---`n" + (Sh 'dumpsys procstats') }
Sec 'DUMPSYS PROCSTATS' $ps
Sec 'DUMPSYS ACTIVITY SERVICES' (Sh 'dumpsys activity services')
Sec 'DUMPSYS ACTIVITY BROADCASTS' (Sh 'dumpsys activity broadcasts')
Sec 'DUMPSYS ALARM' (Sh 'dumpsys alarm')
Flush '01_memory_processes.txt'

# ---- 02 props ----
$props = Sh 'getprop'
Sec 'GETPROP (full)' $props
Sec 'BUILD.PROP' (Sh 'cat /system/build.prop')
Sec 'DEFAULT.PROP' (Sh 'cat /default.prop')
$groups = [ordered]@{
    'low_ram'          = '\[ro\.config\.'
    'dalvik.vm.*'      = '\[dalvik\.vm\.'
    'persist.*'        = '\[persist\.'
    'ro.hwui.*'        = '\[ro\.hwui\.'
    'debug.*'          = '\[debug\.'
    'telephony'        = '\[(ro\.telephony\.|telephony\.|gsm\.|ril\.|ro\.ril)'
    'characteristics'  = '\[ro\.build\.characteristics'
    'qemu/emulator'    = '\[(qemu\.|ro\.kernel\.|ro\.hardware|ro\.product\.(model|device|name))'
}
foreach ($k in $groups.Keys) { Sec "GROUP $k" (Filter-Lines $props $groups[$k]) }
Flush '02_props_svelte_dalvik.txt'

# ---- 03 kernel / vm / lmk ----
foreach ($f in 'version', 'cmdline', 'cpuinfo', 'swaps', 'filesystems') { Sec "/proc/$f" (Sh "cat /proc/$f") }
Sec 'ls /proc/sys/vm' (Sh 'ls -l /proc/sys/vm')
foreach ($v in 'swappiness', 'vfs_cache_pressure', 'dirty_ratio', 'dirty_background_ratio', 'min_free_kbytes', 'overcommit_memory', 'overcommit_ratio', 'page-cluster', 'extra_free_kbytes', 'dirty_expire_centisecs', 'dirty_writeback_centisecs', 'laptop_mode') {
    Sec "vm/$v" (Sh "cat /proc/sys/vm/$v")
}
Sec 'drop_caches (ls only, never written)' (Sh 'ls -l /proc/sys/vm/drop_caches')
Sec 'lowmemorykiller params' (Sh 'ls -l /sys/module/lowmemorykiller/parameters')
foreach ($v in 'minfree', 'adj', 'cost', 'debug_level') { Sec "lmk/$v" (Sh "cat /sys/module/lowmemorykiller/parameters/$v") }
$blocks = (Sh 'ls /sys/block') -split "`r?`n" | Where-Object { $_.Trim() }
foreach ($b in $blocks) { $b = $b.Trim(); Sec "block/$b/queue/scheduler" (Sh "cat /sys/block/$b/queue/scheduler") }
Sec 'zram / swap support' ((Sh 'ls -l /dev/block') + "`n" + (Sh 'ls /sys/block/zram0') + "`n" + (Sh 'ls -l /proc/config.gz') + "`n" + (Sh 'cat /proc/swaps'))
Sec 'init.rc (filtered)' (Filter-Lines (Sh 'cat /init.rc') 'lowmemorykiller|minfree|adj|swappiness|dalvik|vm\.|zram|oom|^service ')
Sec 'init.goldfish.rc (filtered)' (Filter-Lines (Sh 'cat /init.goldfish.rc') 'lowmemorykiller|minfree|swap|dalvik|vm\.|zram|oom|^service ')
Flush '03_kernel_vm_lmk.txt'

# ---- 04 storage / bloat ----
Sec 'MOUNT' (Sh 'mount')
Sec 'DF' (Sh 'df')
Sec 'du -s /system/* (API 19 toolbox du = 512-byte blocks; divide by 2048 for MiB)' (Sh 'du -s /system/*')
foreach ($d in '/system/app', '/system/priv-app', '/system/fonts') { Sec "SIZE-SORTED $d" (Sorted-Listing $d) }
foreach ($d in '/system/media', '/system/tts', '/system/usr/srec') { Sec "SIZE-SORTED $d (recursive 1 level)" (Sorted-Listing $d -Recursive) }
Sec 'du -s media/tts/srec/lib/bin/framework/app/priv-app/fonts' (Sh 'du -s /system/media /system/tts /system/usr/srec /system/lib /system/bin /system/xbin /system/framework /system/app /system/priv-app /system/fonts /system/etc /system/usr')
if (Test-Path $SystemImg) {
    $fi = Get-Item $SystemImg
    $fs = [IO.File]::OpenRead($SystemImg)
    $hdr = New-Object byte[] 4096
    [void]$fs.Read($hdr, 0, 4096)
    $fs.Close()
    $sparse = [BitConverter]::ToUInt32($hdr, 0)
    $magic = [BitConverter]::ToUInt16($hdr, 1024 + 0x38)
    $logBs = [BitConverter]::ToUInt32($hdr, 1024 + 0x18)
    $compat = [BitConverter]::ToUInt32($hdr, 1024 + 0x5C)
    $incompat = [BitConverter]::ToUInt32($hdr, 1024 + 0x60)
    $rocompat = [BitConverter]::ToUInt32($hdr, 1024 + 0x64)
    $blocks = [BitConverter]::ToUInt32($hdr, 1024 + 0x04)
    $fsKind = if ($incompat -band 0x40 -or $rocompat -band 0x40) { 'ext4 (extents/huge_file)' } elseif ($compat -band 0x4) { 'ext3 (journal)' } else { 'ext2' }
    Sec 'HOST system.img' @"
path=$SystemImg
length_bytes=$($fi.Length)
length_mib=$([math]::Round($fi.Length / 1MB, 2))
first_u32=0x$($sparse.ToString('X8')) (Android sparse magic is 0xED26FF3A -> sparse=$($sparse -eq 0xED26FF3A))
ext_magic=0x$($magic.ToString('X4')) (valid=$($magic -eq 0xEF53))
block_size=$(1024 -shl [int]$logBs)
fs_blocks=$blocks
s_feature_compat=0x$($compat.ToString('X'))
s_feature_incompat=0x$($incompat.ToString('X'))
s_feature_ro_compat=0x$($rocompat.ToString('X'))
detected=$fsKind
"@
} else { Sec 'HOST system.img' "MISSING: $SystemImg" }
Flush '04_storage_bloat.txt'

# ---- 05 hardware / telephony / keys / TLS ----
Sec 'telephony props (getprop)' (Filter-Lines $props 'telephony|lteOn|ril\.|gsm\.|network')
Sec 'telephony props (build.prop)' (Filter-Lines (Sh 'cat /system/build.prop') 'telephony|lteOn|ril|network')
Sec 'phone/settings APK paths' ((Sh 'ls -l /system/priv-app') + "`n" + (Sh 'ls -l /system/app') | Out-String) 
Sec 'settings preferred_network_mode' (Sh 'settings get global preferred_network_mode')
# API 19 'settings' has only get/put; dump tables via content query.
Sec 'settings table global' (Sh 'content query --uri content://settings/global')
Sec 'settings table secure' (Sh 'content query --uri content://settings/secure')
Sec 'settings table system' (Sh 'content query --uri content://settings/system')
$permList = Sh 'ls -l /system/etc/permissions'
Sec 'ls /system/etc/permissions' $permList
$permFiles = Parse-Ls $permList | ForEach-Object { $_.Name }
$featLines = foreach ($f in $permFiles) {
    $body = Sh "cat /system/etc/permissions/$f"
    foreach ($l in ($body -split "`r?`n")) { if ($l -match '<feature|<library|<permission name|<assign-permission') { "${f}: $($l.Trim())" } }
}
Sec 'permissions xml feature/library lines' ($featLines -join "`n")
Sec 'pm list features' (Sh 'pm list features')
Sec 'ls /system/usr/keylayout' (Sh 'ls -l /system/usr/keylayout')
foreach ($kl in 'Generic.kl', 'qwerty.kl', 'Vendor_0000_Product_0000.kl') { Sec "keylayout $kl" (Sh "cat /system/usr/keylayout/$kl") }
$di = Sh 'dumpsys input'
Sec 'dumpsys input (KeyLayout/Device lines)' (Filter-Lines $di 'KeyLayout|KeyCharacterMap|Device|Name:|Classes:|Path:')
Sec 'idc files' ((Sh 'ls -l /system/usr/idc') + "`n" + (Sh 'ls -l /system/usr/keychars'))
$certs = Sh 'ls /system/etc/security/cacerts'
$certCount = @($certs -split "`r?`n" | Where-Object { $_.Trim() -match '\.\d+$|^[0-9a-f]{8}' }).Count
Sec 'cacerts count' "cacerts_files=$certCount`n--- also ls /system/etc/security ---`n$(Sh 'ls -l /system/etc/security')"
Sec 'TLS libs' ((Sh 'ls -l /system/framework') -split "`r?`n" | Where-Object { $_ -match 'conscrypt|core|okhttp|bouncycastle|ext\.jar' } | Out-String)
Sec 'native TLS libs' ((Sh 'ls -l /system/lib') -split "`r?`n" | Where-Object { $_ -match 'libssl|libcrypto|libjavacore|libjavacrypto' } | Out-String)
Sec 'logcat -d *:E' (Sh 'logcat -d -v threadtime *:E')
$warn = Sh 'logcat -d -v threadtime *:W'
$tags = $warn -split "`r?`n" | ForEach-Object { if ($_ -match '^\S+\s+\S+\s+\d+\s+\d+\s+[WEF]\s+(\S+?)\s*:') { $Matches[1] } } | Group-Object | Sort-Object Count -Descending | Select-Object -First 15
Sec 'logcat top 15 W/E/F tags' (($tags | ForEach-Object { '{0,6} {1}' -f $_.Count, $_.Name }) -join "`n")
Sec 'logcat -d *:W (raw)' $warn
Flush '05_hw_telephony_keys_tls.txt'

# ---- 06 framework odex recon ----
$fw = Sh 'ls -l /system/framework'
Sec 'SIZE-SORTED /system/framework' (Sorted-Listing '/system/framework')
$odexAll = foreach ($d in '/system/framework', '/system/priv-app', '/system/app') {
    foreach ($r in (Parse-Ls (Sh "ls -l $d"))) { if ($r.Name -match '\.odex$') { "$d/$($r.Name) $($r.Size)" } }
}
Sec "ODEX files (count=$(@($odexAll).Count))" ($odexAll -join "`n")
$tmp = Join-Path $OutDir '_probe_tmp'
New-Item -ItemType Directory -Force -Path $tmp | Out-Null
$targets = @(
    '/system/framework/framework.jar', '/system/framework/services.jar', '/system/framework/core.jar', '/system/framework/conscrypt.jar',
    '/system/framework/okhttp.jar', '/system/framework/framework2.jar', '/system/framework/telephony-common.jar',
    '/system/priv-app/SystemUI.apk', '/system/priv-app/TeleService.apk', '/system/priv-app/Settings.apk',
    '/system/app/Phone.apk', '/system/priv-app/Phone.apk', '/system/priv-app/Launcher2.apk', '/system/app/Launcher2.apk'
)
foreach ($t in $targets) { & $AdbExe -s $Serial pull $t $tmp 2>&1 | Out-Null }
$py = Join-Path $tmp 'probe.py'
@'
import sys, os, zipfile
d = sys.argv[1]
for n in sorted(os.listdir(d)):
    if not n.endswith(('.jar', '.apk')): continue
    p = os.path.join(d, n)
    try:
        z = zipfile.ZipFile(p)
        names = z.namelist()
        dex = [(i.filename, i.file_size) for i in z.infolist() if i.filename.endswith('.dex')]
        print(f'{n}: size={os.path.getsize(p)} entries={len(names)} dex={dex} resources_arsc={"resources.arsc" in names}')
        cls = [x for x in names if x.endswith('.class')]
        if cls: print(f'   java .class entries={len(cls)}')
    except Exception as e:
        print(f'{n}: ERR {e}')
'@ | Set-Content -Path $py -Encoding ASCII
$probe = (& python $py $tmp 2>&1 | Out-String)
Sec 'ZIP probe of key archives (classes.dex present => deodexed)' $probe
Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
$dl = if (Test-Path $DownloadsDir) { (Get-ChildItem -Name $DownloadsDir) -join "`n" } else { 'downloads dir missing' }
$cm11 = if ($dl -match '(?i)cm-?11|cm_tassve|4\.4\.4') { 'CM11 ZIP PRESENT' } else { 'No CM11 4.4.4 GT-S5570I ZIP present' }
Sec 'downloads filename listing (read-only)' "$dl`n--> $cm11"
Flush '06_framework_odex_recon.txt'

Write-Output "SERIAL=$Serial"
Write-Output "ID=$idOut"
Write-Output "SDK=$sdk"
Write-Output "OUT=$OutDir"
Get-ChildItem $OutDir | ForEach-Object { Write-Output ('{0} {1}' -f $_.Name, $_.Length) }
