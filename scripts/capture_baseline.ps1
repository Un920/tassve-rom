[CmdletBinding()]
param(
    [int]$Port = 5554,
    [int]$BootTimeoutSeconds = 300,
    [int]$SettleSeconds = 10,
    [string]$OutDir = ''
)

$ErrorActionPreference = 'Continue'

$RepoRoot = Split-Path -Parent $PSScriptRoot
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
if (-not $OutDir) { $OutDir = $ArtifactsDir }
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$SdkRoot = Join-Path $ArtifactsDir 'legacy-sdk'
$AdbExe = Join-Path $SdkRoot 'platform-tools\adb.exe'
if (-not (Test-Path $AdbExe)) { $AdbExe = 'adb' }

$EmuSerial = "emulator-$Port"
$AdbPort = $Port + 1
$TcpSerial = "127.0.0.1:$AdbPort"
$LaunchTimeFile = Join-Path $ArtifactsDir 'emu_launch_time.txt'
$ReportFile = Join-Path $OutDir 'm1_baseline_report.txt'
$PngLocal = Join-Path $OutDir 'm1_baseline.png'

function Test-TcpPort {
    param([string]$HostName, [int]$TargetPort)
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $ar = $c.BeginConnect($HostName, $TargetPort, $null, $null)
        if ($ar.AsyncWaitHandle.WaitOne(400, $false)) {
            $c.EndConnect($ar)
            return $true
        }
        return $false
    } catch {
        return $false
    } finally {
        $c.Close()
    }
}

$scriptStart = (Get-Date).ToUniversalTime()
$bootStart = $scriptStart
if (Test-Path $LaunchTimeFile) {
    try {
        $parsed = [DateTime]::Parse((Get-Content $LaunchTimeFile -Raw).Trim()).ToUniversalTime()
        if (($scriptStart - $parsed).TotalMinutes -lt 15 -and $parsed -le $scriptStart) {
            $bootStart = $parsed
        }
    } catch {}
}

# 1. Resolve active emulator serial once (emulator-<port> first, then 127.0.0.1:<port+1> fallback).
$Serial = ''
$SerialMode = ''
$deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
$portSeenAt = $null
$lastConnectAt = $null

while ((Get-Date) -lt $deadline) {
    $devs = (& $AdbExe devices 2>$null | Out-String)
    if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\s+device\b") {
        if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\b") {
            & $AdbExe disconnect $TcpSerial 2>&1 | Out-Null
        }
        $Serial = $EmuSerial
        $SerialMode = 'auto-detected'
        break
    }
    if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\b") {
        Start-Sleep -Seconds 2
        continue
    }
    if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\s+device\b") {
        $Serial = $TcpSerial
        $SerialMode = 'tcp-fallback'
        break
    }
    if (Test-TcpPort -HostName '127.0.0.1' -TargetPort $AdbPort) {
        if (-not $portSeenAt) { $portSeenAt = Get-Date }
        $openFor = ((Get-Date) - $portSeenAt).TotalSeconds
        $sinceTry = if ($lastConnectAt) { ((Get-Date) - $lastConnectAt).TotalSeconds } else { 999 }
        if ($openFor -ge 10 -and $sinceTry -ge 10) {
            $lastConnectAt = Get-Date
            & $AdbExe connect $TcpSerial 2>&1 | Out-Null
            Start-Sleep -Seconds 1
            $devs2 = (& $AdbExe devices 2>$null | Out-String)
            if ($devs2 -match "(?m)^$([regex]::Escape($EmuSerial))\s+device\b") {
                if ($devs2 -match "(?m)^$([regex]::Escape($TcpSerial))\b") {
                    & $AdbExe disconnect $TcpSerial 2>&1 | Out-Null
                }
                $Serial = $EmuSerial
                $SerialMode = 'auto-detected'
                break
            }
            if ($devs2 -match "(?m)^$([regex]::Escape($TcpSerial))\s+device\b") {
                $Serial = $TcpSerial
                $SerialMode = 'tcp-fallback'
                break
            }
        }
    } else {
        $portSeenAt = $null
    }
    Start-Sleep -Seconds 2
}

if (-not $Serial) {
    throw "No emulator device became ready on $EmuSerial or $TcpSerial within ${BootTimeoutSeconds}s."
}

# 2. Wait for sys.boot_completed=1
$booted = $false
$coldBootSeconds = -1
while ((Get-Date) -lt $deadline) {
    $val = (& $AdbExe -s $Serial shell getprop sys.boot_completed 2>$null | Out-String).Trim()
    if ($val -eq '1') {
        $coldBootSeconds = [math]::Round(((Get-Date).ToUniversalTime() - $bootStart).TotalSeconds, 1)
        $booted = $true
        break
    }
    Start-Sleep -Seconds 2
}

if (-not $booted) {
    throw "Timed out waiting for sys.boot_completed=1 on $Serial."
}

if ($SettleSeconds -gt 0) {
    Start-Sleep -Seconds $SettleSeconds
}

# 3. Gather telemetry
$lines = New-Object System.Collections.Generic.List[string]
function Add-Section {
    param([string]$Title, [string]$Body)
    $lines.Add("=== $Title ===")
    $lines.Add($Body.TrimEnd())
    $lines.Add('')
}

Add-Section 'SERIAL & BOOT' @"
serial=$Serial
serial_mode=$SerialMode
cold_boot_seconds=$coldBootSeconds
settle_seconds=$SettleSeconds
captured_utc=$((Get-Date).ToUniversalTime().ToString('o'))
"@

Add-Section 'ADB DEVICES' ((& $AdbExe devices 2>&1 | Out-String))

$props = @(
    'ro.build.version.sdk',
    'ro.build.version.release',
    'ro.product.model',
    'ro.product.cpu.abi',
    'qemu.sf.lcd_density',
    'ro.sf.lcd_density',
    'dalvik.vm.heapstartsize',
    'dalvik.vm.heapgrowthlimit',
    'dalvik.vm.heapsize'
)
$propOut = foreach ($p in $props) {
    $v = (& $AdbExe -s $Serial shell getprop $p 2>$null | Out-String).Trim()
    "$p=$v"
}
Add-Section 'PROPERTIES' ($propOut -join "`n")

Add-Section 'ID' ((& $AdbExe -s $Serial shell id 2>&1 | Out-String))
Add-Section 'PROC MEMINFO' ((& $AdbExe -s $Serial shell cat /proc/meminfo 2>&1 | Out-String))
Add-Section 'FREE' ((& $AdbExe -s $Serial shell free 2>&1 | Out-String))
Add-Section 'DUMPSYS MEMINFO' ((& $AdbExe -s $Serial shell dumpsys meminfo 2>&1 | Out-String))

# Two /proc/stat samples 1 second apart
$stat1 = (& $AdbExe -s $Serial shell "cat /proc/stat" 2>$null | Out-String) -split "`r?`n" | Select-Object -First 1
Start-Sleep -Seconds 1
$stat2 = (& $AdbExe -s $Serial shell "cat /proc/stat" 2>$null | Out-String) -split "`r?`n" | Select-Object -First 1
$cpuSummary = "stat1=$stat1`nstat2=$stat2"
try {
    $p1 = ($stat1 -split '\s+') | Where-Object { $_ -ne '' } | Select-Object -Skip 1 | ForEach-Object { [int64]$_ }
    $p2 = ($stat2 -split '\s+') | Where-Object { $_ -ne '' } | Select-Object -Skip 1 | ForEach-Object { [int64]$_ }
    $tot1 = ($p1 | Measure-Object -Sum).Sum
    $tot2 = ($p2 | Measure-Object -Sum).Sum
    $dTot = $tot2 - $tot1
    $dIdle = ($p2[3] - $p1[3]) + ($(if ($p2.Count -gt 4 -and $p1.Count -gt 4) { $p2[4] - $p1[4] } else { 0 }))
    if ($dTot -gt 0) {
        $busyPct = [math]::Round((($dTot - $dIdle) / $dTot) * 100.0, 2)
        $idlePct = [math]::Round(($dIdle / $dTot) * 100.0, 2)
        $cpuSummary += "`ncpu_delta_total=$dTot`ncpu_delta_idle=$dIdle`ncpu_busy_pct=$busyPct`ncpu_idle_pct=$idlePct"
    }
} catch {}
Add-Section 'PROC STAT CPU' $cpuSummary

Add-Section 'TOP' ((& $AdbExe -s $Serial shell "top -n 1 -m 15" 2>&1 | Out-String))
Add-Section 'PS' ((& $AdbExe -s $Serial shell ps 2>&1 | Out-String))
Add-Section 'DF' ((& $AdbExe -s $Serial shell df 2>&1 | Out-String))
Add-Section 'MOUNT' ((& $AdbExe -s $Serial shell mount 2>&1 | Out-String))
Add-Section 'VOLD FSTAB' ((& $AdbExe -s $Serial shell cat /etc/vold.fstab 2>&1 | Out-String))

$winDump = (& $AdbExe -s $Serial shell dumpsys window 2>&1 | Out-String)
$winFiltered = ($winDump -split "`r?`n" | Select-String -Pattern 'Display:|mCurConfiguration|mFocusedApp|init=|cur=|app=|raw=|density|mCur=') -join "`n"
Add-Section 'DUMPSYS WINDOW FILTERED' $winFiltered

# 4. Screenshot capture without exec-out
$guestPng = '/sdcard/m1_baseline.png'
$screencapOut = (& $AdbExe -s $Serial shell "screencap -p $guestPng && ls -l $guestPng" 2>&1 | Out-String)
if ($screencapOut -notmatch 'm1_baseline\.png' -or $screencapOut -match 'Error|No such|Read-only|Permission|not found') {
    $guestPng = '/data/local/tmp/m1_baseline.png'
    $screencapOut = (& $AdbExe -s $Serial shell "screencap -p $guestPng && ls -l $guestPng" 2>&1 | Out-String)
}
if (Test-Path $PngLocal) { Remove-Item $PngLocal -Force }
$pullOut = (& $AdbExe -s $Serial pull $guestPng $PngLocal 2>&1 | Out-String)
& $AdbExe -s $Serial shell rm $guestPng 2>$null | Out-Null

$pngCheck = ''
if (Test-Path $PngLocal) {
    $pngCheck = (& python -c @"
import struct, zlib, sys
p = r'$PngLocal'
with open(p, 'rb') as f:
    data = f.read()
sig = data[:8]
assert sig == b'\x89PNG\r\n\x1a\n', f'Bad PNG signature: {sig!r}'
pos = 8
ihdr = None
idat = bytearray()
while pos < len(data):
    ln = struct.unpack('>I', data[pos:pos+4])[0]
    ctype = data[pos+4:pos+8]
    cdata = data[pos+8:pos+8+ln]
    pos += 12 + ln
    if ctype == b'IHDR':
        ihdr = struct.unpack('>IIBBBBB', cdata)
    elif ctype == b'IDAT':
        idat.extend(cdata)
    elif ctype == b'IEND':
        break
w, h, bit_depth, color_type, comp, filt, interlace = ihdr
raw = zlib.decompress(bytes(idat))
non_zero = sum(1 for b in raw if b != 0)
bpp_map = {0: 1, 2: 3, 4: 2, 6: 4}
bpp = bpp_map.get(color_type, 4) * (bit_depth // 8)
print(f'size_bytes={len(data)} width={w} height={h} bit_depth={bit_depth} color_type={color_type} raw_len={len(raw)} non_zero_bytes={non_zero} non_zero_pct={non_zero*100.0/max(1,len(raw)):.1f}% expected_bpp={bpp}')
assert w == 240 and h == 320, f'Unexpected dimensions: {w}x{h}'
"@ 2>&1 | Out-String)
} else {
    $pngCheck = "MISSING_LOCAL_PNG"
}

Add-Section 'SCREENSHOT' @"
guest_path=$guestPng
local_path=$PngLocal
screencap_cmd=$screencapOut
pull_cmd=$pullOut
validation=$pngCheck
"@

[System.IO.File]::WriteAllText($ReportFile, ($lines -join "`n") + "`n", (New-Object System.Text.UTF8Encoding $false))

Write-Output "SERIAL=$Serial ($SerialMode)"
Write-Output "COLD_BOOT_SECONDS=$coldBootSeconds"
Write-Output "CPU: $cpuSummary"
Write-Output "SCREENSHOT_PATH=$guestPng -> $PngLocal"
Write-Output "PNG_VALIDATION=$pngCheck"
Write-Output "REPORT=$ReportFile"
