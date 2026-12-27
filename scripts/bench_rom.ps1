[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Label = 'run',
    [int]$Port = 5554,
    [int]$BootTimeoutSeconds = 300,
    [int]$SettleSeconds = 15,
    [switch]$LeaveRunning,
    [string]$EmulatorRepoDir
)

$ErrorActionPreference = 'Continue'

if ($AvdName -notmatch '^[A-Za-z0-9._-]+$') {
    throw "Invalid AVD name '$AvdName'."
}
$SafeLabel = ($Label -replace '[^A-Za-z0-9._-]+', '_').Trim('_')
if (-not $SafeLabel) { $SafeLabel = 'run' }

$RepoRoot = Split-Path -Parent $PSScriptRoot
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$SdkRoot = Join-Path $ArtifactsDir 'legacy-sdk'
$AdbExe = Join-Path $SdkRoot 'platform-tools\adb.exe'
if (-not (Test-Path $AdbExe)) { $AdbExe = 'adb' }
$ToolsDir = Join-Path $ArtifactsDir 'tools'
$SmaliJar = Join-Path $ToolsDir 'smali-3.0.10-fat.jar'
$ProbeSmali = Join-Path $PSScriptRoot 'TlsProbe.smali'
$ProbeDex = Join-Path $ToolsDir 'tls_probe.dex'
. (Join-Path $PSScriptRoot '_emulator_repo.ps1')
$LaunchScript = Resolve-EmulatorScript -Name 'launch_emu.ps1' -EmulatorRepoDir $EmulatorRepoDir
$StopScript = Resolve-EmulatorScript -Name 'stop_emu.ps1' -EmulatorRepoDir $EmulatorRepoDir
$LaunchTimeFile = Join-Path $ArtifactsDir 'emu_launch_time.txt'
$BenchDir = Join-Path $ArtifactsDir 'benchmarks'
New-Item -ItemType Directory -Force -Path $BenchDir | Out-Null

$EmuSerial = "emulator-$Port"
$AdbPort = $Port + 1
$TcpSerial = "127.0.0.1:$AdbPort"
$Utf8 = New-Object System.Text.UTF8Encoding $false
$RunStamp = Get-Date -Format 'yyyyMMdd_HHmmss'
$RunId = "${SafeLabel}_${RunStamp}"

function Test-TcpPort {
    param([int]$TargetPort)
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $ar = $c.BeginConnect('127.0.0.1', $TargetPort, $null, $null)
        if ($ar.AsyncWaitHandle.WaitOne(400, $false)) { $c.EndConnect($ar); return $true }
        return $false
    } catch { return $false } finally { $c.Close() }
}

function Resolve-EmulatorSerial {
    param([int]$TimeoutSec)
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    $portSeenAt = $null
    $lastConnectAt = $null
    while ((Get-Date) -lt $deadline) {
        $devs = (& $AdbExe devices 2>$null | Out-String)
        if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\s+device\b") {
            if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\b") {
                & $AdbExe disconnect $TcpSerial 2>&1 | Out-Null
            }
            return $EmuSerial
        }
        if ($devs -match "(?m)^$([regex]::Escape($EmuSerial))\b") {
            Start-Sleep -Seconds 2
            continue
        }
        if ($devs -match "(?m)^$([regex]::Escape($TcpSerial))\s+device\b") {
            return $TcpSerial
        }
        if (Test-TcpPort -TargetPort $AdbPort) {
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
    return ''
}

function Sh {
    param([string]$Serial, [string]$Cmd)
    (& $AdbExe -s $Serial shell $Cmd 2>&1 | Out-String) -replace "`r+`n", "`n"
}

function Parse-MemorySnapshot {
    param([string]$ProcMeminfo, [string]$DumpsysMeminfo)
    $vals = @{}
    foreach ($line in ($ProcMeminfo -split "`r?`n")) {
        if ($line -match '^(MemTotal|MemFree|Buffers|Cached|SwapTotal):\s+(\d+)\s+kB') {
            $vals[$Matches[1]] = [int64]$Matches[2]
        }
    }
    $memTotalKb = [int64]($vals['MemTotal'])
    $memFreeKb = [int64]($vals['MemFree'])
    $buffersKb = [int64]($vals['Buffers'])
    $cachedKb = [int64]($vals['Cached'])
    $activeUsedKb = [math]::Max([int64]0, $memTotalKb - $memFreeKb - $buffersKb - $cachedKb)

    $pssRows = New-Object System.Collections.Generic.List[object]
    $inPss = $false
    $dumpsysUsedRamKb = $null
    $dumpsysFreeRamKb = $null
    foreach ($line in ($DumpsysMeminfo -split "`r?`n")) {
        if ($line -match '^Total PSS by process') { $inPss = $true; continue }
        if ($inPss -and $line -match '^(Total PSS by (OOM|category)|Total RAM:)') { $inPss = $false }
        if ($inPss -and $line -match '^\s*([\d,]+)\s+kB:\s+(\S+)\s+\(pid\s+(\d+)') {
            $pssKb = [int64]($Matches[1] -replace ',', '')
            $pssRows.Add([pscustomobject]@{
                process = $Matches[2]
                pid     = [int]$Matches[3]
                pssKb   = $pssKb
                pssMb   = [math]::Round($pssKb / 1024.0, 2)
            })
        }
        if ($line -match '^\s*Used RAM:\s*([\d,]+)\s*kB') {
            $dumpsysUsedRamKb = [int64]($Matches[1] -replace ',', '')
        }
        if ($line -match '^\s*Free RAM:\s*([\d,]+)\s*kB') {
            $dumpsysFreeRamKb = [int64]($Matches[1] -replace ',', '')
        }
    }

    $totalPssKb = [int64]0
    foreach ($r in $pssRows) { $totalPssKb += $r.pssKb }
    $top15 = @($pssRows | Sort-Object pssKb -Descending | Select-Object -First 15)
    $ranked = for ($i = 0; $i -lt $top15.Count; $i++) {
        [pscustomobject]@{
            rank    = $i + 1
            process = $top15[$i].process
            pid     = $top15[$i].pid
            pssKb   = $top15[$i].pssKb
            pssMb   = $top15[$i].pssMb
        }
    }

    $activeUsedMb = [math]::Round($activeUsedKb / 1024.0, 2)
    $totalPssMb = [math]::Round($totalPssKb / 1024.0, 2)
    $capMb = 270.0

    [pscustomobject]@{
        memTotalKb               = $memTotalKb
        memFreeKb                = $memFreeKb
        buffersKb                = $buffersKb
        cachedKb                 = $cachedKb
        activeUsedKb             = $activeUsedKb
        activeUsedMb             = $activeUsedMb
        totalPssKb               = $totalPssKb
        totalPssMb               = $totalPssMb
        dumpsysUsedRamKb         = $dumpsysUsedRamKb
        dumpsysFreeRamKb         = $dumpsysFreeRamKb
        headroomVsActiveUsedMb   = [math]::Round($capMb - $activeUsedMb, 2)
        headroomVsTotalPssMb     = [math]::Round($capMb - $totalPssMb, 2)
        top15Pss                 = @($ranked)
    }
}

function Scan-LogcatHealth {
    param([string]$BootLog, [string]$StressLog)
    $combined = ($BootLog + "`n" + $StressLog) -split "`r?`n"
    $bootLines = $BootLog -split "`r?`n"
    $stressLines = $StressLog -split "`r?`n"

    $patterns = [ordered]@{
        fatalExceptions = 'FATAL EXCEPTION'
        anrs            = 'ANR in '
        nativeCrashes   = '\*\*\* \*\*\* \*\*\*|SIGSEGV|SIGABRT|Fatal signal|tombstone'
        strictMode      = 'StrictMode'
        systemUiCrashes = 'com\.android\.systemui.*(died|crash|FATAL|Exception)|Force finishing.*systemui'
    }

    $result = [ordered]@{}
    foreach ($key in $patterns.Keys) {
        $pat = $patterns[$key]
        $bHits = @($bootLines | Where-Object { $_ -match $pat })
        $sHits = @($stressLines | Where-Object { $_ -match $pat })
        $samples = @($bHits + $sHits | Select-Object -First 5)
        $result[$key] = [pscustomobject]@{
            bootCount   = $bHits.Count
            stressCount = $sHits.Count
            totalCount  = $bHits.Count + $sHits.Count
            samples     = $samples
        }
    }

    $loopGroups = @{}
    foreach ($line in $combined) {
        if ($line -match '^\S+\s+\S+\s+\d+\s+\d+\s+[EF]\s+([^:\s]+)\s*:\s*(.*)$') {
            $tag = $Matches[1].Trim()
            $msg = $Matches[2].Trim()
            $norm = $msg -replace '0x[0-9a-fA-F]+', '<hex>' -replace '\b\d+\b', '<n>'
            $k = "${tag}: $norm"
            if ($loopGroups.ContainsKey($k)) { $loopGroups[$k]++ } else { $loopGroups[$k] = 1 }
        }
    }
    $loops = @($loopGroups.GetEnumerator() | Where-Object { $_.Value -ge 5 } | Sort-Object Value -Descending | Select-Object -First 10 | ForEach-Object {
        [pscustomobject]@{ signature = $_.Key; count = $_.Value }
    })
    $result['repeatedErrorLoops'] = $loops
    [pscustomobject]$result
}

Write-Output "=== Benchmark $RunId ($AvdName) ==="
Write-Output "[1/6] Ensuring clean cold boot..."
& $StopScript -Port $Port | ForEach-Object { Write-Output "  $_" }
& $LaunchScript -AvdName $AvdName -Port $Port | ForEach-Object { Write-Output "  $_" }

$launchUtc = (Get-Date).ToUniversalTime()
if (Test-Path $LaunchTimeFile) {
    try {
        $launchUtc = [DateTime]::Parse((Get-Content $LaunchTimeFile -Raw).Trim()).ToUniversalTime()
    } catch {}
}

$Serial = Resolve-EmulatorSerial -TimeoutSec $BootTimeoutSeconds
if (-not $Serial) { throw "No emulator serial came online within ${BootTimeoutSeconds}s." }

$bootDeadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
$booted = $false
$coldBootSeconds = -1.0
while ((Get-Date) -lt $bootDeadline) {
    $val = (Sh $Serial 'getprop sys.boot_completed').Trim()
    if ($val -eq '1') {
        $coldBootSeconds = [math]::Round(((Get-Date).ToUniversalTime() - $launchUtc).TotalSeconds, 1)
        $booted = $true
        break
    }
    Start-Sleep -Seconds 2
}
if (-not $booted) { throw "Timed out waiting for sys.boot_completed=1 on $Serial." }

Write-Output "  Booted on $Serial in ${coldBootSeconds}s; settling ${SettleSeconds}s..."
if ($SettleSeconds -gt 0) { Start-Sleep -Seconds $SettleSeconds }

Write-Output "[2/6] Capturing idle memory snapshot..."
$idleProcMem = Sh $Serial 'cat /proc/meminfo'
$idleDumpsysMem = Sh $Serial 'dumpsys meminfo'
$idleMem = Parse-MemorySnapshot -ProcMeminfo $idleProcMem -DumpsysMeminfo $idleDumpsysMem

Write-Output "[3/6] Capturing boot logcat and clearing buffer before stress..."
$bootLogcat = Sh $Serial 'logcat -d -v threadtime'
Sh $Serial 'logcat -c' | Out-Null

Write-Output "[4/6] Running multi-app launch-latency micro-benchmark..."
# Unlock Keyguard so am start -W measures real activity draw instead of blocking behind lockscreen.
Sh $Serial 'input keyevent 82' | Out-Null
Start-Sleep -Seconds 2
$activities = @(
    @{ name = 'Settings';   component = 'com.android.settings/.Settings' },
    @{ name = 'Dialer';     component = 'com.android.dialer/.DialtactsActivity' },
    @{ name = 'Calculator'; component = 'com.android.calculator2/.Calculator' },
    @{ name = 'Launcher';   component = 'com.android.launcher/com.android.launcher2.Launcher' }
)
$launchResults = New-Object System.Collections.Generic.List[object]
foreach ($app in $activities) {
    $out = Sh $Serial "am start -W -n $($app.component)"
    $status = if ($out -match '(?m)^Status:\s*(.+)$') { $Matches[1].Trim() } else { 'unknown' }
    $activity = if ($out -match '(?m)^Activity:\s*(.+)$') { $Matches[1].Trim() } else { $app.component }
    $thisTime = if ($out -match '(?m)^ThisTime:\s*(\d+)') { [int]$Matches[1] } else { $null }
    $totalTime = if ($out -match '(?m)^TotalTime:\s*(\d+)') { [int]$Matches[1] } else { $null }
    $waitTime = if ($out -match '(?m)^WaitTime:\s*(\d+)') { [int]$Matches[1] } else { $null }
    $errorLine = if ($out -match '(?m)^(Error:.*)$') { $Matches[1].Trim() } else { $null }
    $launchResults.Add([pscustomobject]@{
        name        = $app.name
        component   = $app.component
        activity    = $activity
        status      = $status
        thisTimeMs  = $thisTime
        totalTimeMs = $totalTime
        waitTimeMs  = $waitTime
        error       = $errorLine
    })
    Write-Output "  $($app.name): status=$status this=${thisTime}ms total=${totalTime}ms"
    Start-Sleep -Seconds 2
}

$stressProcMem = Sh $Serial 'cat /proc/meminfo'
$stressDumpsysMem = Sh $Serial 'dumpsys meminfo'
$stressMem = Parse-MemorySnapshot -ProcMeminfo $stressProcMem -DumpsysMeminfo $stressDumpsysMem
$stressLogcat = Sh $Serial 'logcat -d -v threadtime'
$dmesgLmk = Sh $Serial 'dmesg'
$lmkLines = @($dmesgLmk -split "`r?`n" | Where-Object { $_ -match 'lowmemorykiller|send sigkill|Killing ' })
$diedLines = @($stressLogcat -split "`r?`n" | Where-Object { $_ -match 'Process .* has died' })

Write-Output "[5/6] Scanning crashes and reading config/TLS probes..."
$crashScan = Scan-LogcatHealth -BootLog $bootLogcat -StressLog $stressLogcat

$propNames = @(
    'ro.build.version.release',
    'ro.build.version.sdk',
    'ro.config.low_ram',
    'ro.kernel.android.checkjni',
    'dalvik.vm.checkjni',
    'sys.tassve.tuned',
    'dalvik.vm.heapstartsize',
    'dalvik.vm.heapgrowthlimit',
    'dalvik.vm.heapsize',
    'dalvik.vm.heaptargetutilization',
    'dalvik.vm.heapminfree',
    'dalvik.vm.heapmaxfree',
    'persist.sys.dalvik.vm.lib',
    'ro.telephony.default_network',
    'telephony.lteOnGsmDevice',
    'telephony.lteOnCdmaDevice',
    'gsm.network.type'
)
$propsMap = [ordered]@{}
foreach ($p in $propNames) {
    $propsMap[$p] = (Sh $Serial "getprop $p").Trim()
}
$preferredNetworkMode = (Sh $Serial 'settings get global preferred_network_mode').Trim()
$lmkMinfree = (Sh $Serial 'cat /sys/module/lowmemorykiller/parameters/minfree').Trim()
$lmkAdj = (Sh $Serial 'cat /sys/module/lowmemorykiller/parameters/adj').Trim()
$vfsCachePressure = (Sh $Serial 'cat /proc/sys/vm/vfs_cache_pressure').Trim()
$swappiness = (Sh $Serial 'cat /proc/sys/vm/swappiness').Trim()
$dirtyRatio = (Sh $Serial 'cat /proc/sys/vm/dirty_ratio').Trim()
$dirtyBgRatio = (Sh $Serial 'cat /proc/sys/vm/dirty_background_ratio').Trim()
$schedMtd0 = (Sh $Serial 'cat /sys/block/mtdblock0/queue/scheduler').Trim()
$schedMmc0 = (Sh $Serial 'cat /sys/block/mmcblk0/queue/scheduler').Trim()
$dfSys = (Sh $Serial 'df /system').Trim()
$sysUsed = ''
$sysFree = ''
foreach ($line in ($dfSys -split "`r?`n")) {
    if ($line -match '^/system\s+\S+\s+(\S+)\s+(\S+)') {
        $sysUsed = $Matches[1]
        $sysFree = $Matches[2]
        break
    }
}
$checkJniRuntime = 'unknown'
if ($bootLogcat -match 'CheckJNI is (ON|OFF)') {
    $checkJniRuntime = $Matches[1]
}
$qwerty139 = ((Sh $Serial 'cat /system/usr/keylayout/qwerty.kl') -split "`r?`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '
$generic139 = ((Sh $Serial 'cat /system/usr/keylayout/Generic.kl') -split "`r?`n" | Where-Object { $_ -match '^\s*key\s+139\b' }) -join ' | '

$cacertRaw = Sh $Serial 'ls /system/etc/security/cacerts'
$cacertCount = @($cacertRaw -split "`r?`n" | Where-Object { $_.Trim() -match '^[0-9a-f]{8}\.\d+$' }).Count

if (-not (Test-Path $ProbeDex) -and (Test-Path $SmaliJar) -and (Test-Path $ProbeSmali)) {
    New-Item -ItemType Directory -Force -Path $ToolsDir | Out-Null
    & java -jar $SmaliJar a --api 19 -o $ProbeDex $ProbeSmali 2>&1 | Out-Null
}
$tlsEnabled = @()
$tlsSupported = @()
$tls12Default = $false
$tlsProbeRaw = 'unavailable'
if (Test-Path $ProbeDex) {
    $guestDex = '/data/local/tmp/tls_probe.dex'
    & $AdbExe -s $Serial push $ProbeDex $guestDex 2>&1 | Out-Null
    $tlsProbeRaw = (Sh $Serial "dalvikvm -cp $guestDex TlsProbe").Trim()
    Sh $Serial "rm -f $guestDex" | Out-Null
    if ($tlsProbeRaw -match 'ENABLED=\[([^\]]*)\]') {
        $tlsEnabled = @($Matches[1] -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
        $tls12Default = ($tlsEnabled -contains 'TLSv1.2')
    }
    if ($tlsProbeRaw -match 'SUPPORTED=\[([^\]]*)\]') {
        $tlsSupported = @($Matches[1] -split ',' | ForEach-Object { $_.Trim() } | Where-Object { $_ })
    }
}

Write-Output "[6/6] Writing reports..."
if (-not $LeaveRunning) {
    & $StopScript -Port $Port | ForEach-Object { Write-Output "  $_" }
}

$capturedUtc = (Get-Date).ToUniversalTime().ToString('o')
$report = [pscustomobject]@{
    runId           = $RunId
    label           = $SafeLabel
    avdName         = $AvdName
    serial          = $Serial
    capturedUtc     = $capturedUtc
    coldBootSeconds = $coldBootSeconds
    settleSeconds   = $SettleSeconds
    ramCapMb        = 270
    idleMemory      = $idleMem
    appLaunches     = $launchResults.ToArray()
    postStress      = [pscustomobject]@{
        memory             = $stressMem
        lmkKillCount       = $lmkLines.Count
        lmkSamples         = @($lmkLines | Select-Object -First 5)
        processDiedCount   = $diedLines.Count
        processDiedSamples = @($diedLines | Select-Object -First 5)
    }
    healthScan      = $crashScan
    configProbes    = [pscustomobject]@{
        props                = [pscustomobject]$propsMap
        preferredNetworkMode = $preferredNetworkMode
        lmkMinfree           = $lmkMinfree
        lmkAdj               = $lmkAdj
        vfsCachePressure     = $vfsCachePressure
        swappiness           = $swappiness
        dirtyRatio           = $dirtyRatio
        dirtyBackgroundRatio = $dirtyBgRatio
        ioScheduler          = [pscustomobject]@{
            mtdblock0 = $schedMtd0
            mmcblk0   = $schedMmc0
        }
        systemUsed           = $sysUsed
        systemFree           = $sysFree
        checkJniRuntime      = $checkJniRuntime
        qwertyKey139         = $qwerty139
        genericKey139        = $generic139
        caCertCount          = $cacertCount
        tlsProbe             = [pscustomobject]@{
            enabledProtocols      = $tlsEnabled
            supportedProtocols    = $tlsSupported
            tls12EnabledByDefault = $tls12Default
            rawOutput             = $tlsProbeRaw
        }
    }
}

$jsonPath = Join-Path $BenchDir "${RunId}.json"
$mdPath = Join-Path $BenchDir "${RunId}.md"
[System.IO.File]::WriteAllText($jsonPath, ($report | ConvertTo-Json -Depth 8) + "`n", $Utf8)

$md = New-Object System.Text.StringBuilder
[void]$md.AppendLine("# Benchmark Report - $RunId")
[void]$md.AppendLine("")
[void]$md.AppendLine("- **AVD:** ``$AvdName``  |  **Serial:** ``$Serial``  |  **Captured (UTC):** ``$capturedUtc``")
[void]$md.AppendLine("- **Cold Boot:** ``${coldBootSeconds}s`` (+ ``${SettleSeconds}s`` settle)")
[void]$md.AppendLine("- **Android:** ``$($propsMap['ro.build.version.release'])`` (API ``$($propsMap['ro.build.version.sdk'])``)")
[void]$md.AppendLine("")
[void]$md.AppendLine("## 1. Idle Memory (vs. 270 MB GT-S5570I Cap)")
[void]$md.AppendLine("| Metric | Value |")
[void]$md.AppendLine("| --- | --- |")
[void]$md.AppendLine("| MemTotal / MemFree / Buffers / Cached | $($idleMem.memTotalKb) / $($idleMem.memFreeKb) / $($idleMem.buffersKb) / $($idleMem.cachedKb) kB |")
[void]$md.AppendLine("| ActiveUsed | $($idleMem.activeUsedMb) MB ($($idleMem.activeUsedKb) kB) |")
[void]$md.AppendLine("| Total PSS (sum of procs) | $($idleMem.totalPssMb) MB ($($idleMem.totalPssKb) kB) |")
[void]$md.AppendLine("| Headroom (270 - ActiveUsed) | **$($idleMem.headroomVsActiveUsedMb) MB** |")
[void]$md.AppendLine("| Headroom (270 - TotalPSS) | **$($idleMem.headroomVsTotalPssMb) MB** |")
[void]$md.AppendLine("")
[void]$md.AppendLine("### Top 15 Processes by PSS (Idle)")
[void]$md.AppendLine("| # | Process | PID | PSS (kB) | PSS (MB) |")
[void]$md.AppendLine("| - | --- | --- | --- | --- |")
foreach ($p in $idleMem.top15Pss) {
    [void]$md.AppendLine("| $($p.rank) | ``$($p.process)`` | $($p.pid) | $($p.pssKb) | $($p.pssMb) |")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("## 2. Multi-App Launch Latency & Post-Stress Memory")
[void]$md.AppendLine("| App | Component | Status | ThisTime (ms) | TotalTime (ms) |")
[void]$md.AppendLine("| --- | --- | --- | --- | --- |")
foreach ($a in $launchResults) {
    [void]$md.AppendLine("| $($a.name) | ``$($a.component)`` | $($a.status) | $($a.thisTimeMs) | $($a.totalTimeMs) |")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("- **Post-Stress ActiveUsed:** ``$($stressMem.activeUsedMb) MB`` (headroom ``$($stressMem.headroomVsActiveUsedMb) MB``)")
[void]$md.AppendLine("- **Post-Stress Total PSS:** ``$($stressMem.totalPssMb) MB`` (headroom ``$($stressMem.headroomVsTotalPssMb) MB``)")
[void]$md.AppendLine("- **LMK kills (dmesg):** ``$($lmkLines.Count)``  |  **Process died (logcat):** ``$($diedLines.Count)``")
[void]$md.AppendLine("")
[void]$md.AppendLine("## 3. Crash & Health Scan")
[void]$md.AppendLine("| Check | Boot | Stress | Total |")
[void]$md.AppendLine("| --- | --- | --- | --- |")
foreach ($k in 'fatalExceptions', 'anrs', 'nativeCrashes', 'strictMode', 'systemUiCrashes') {
    $c = $crashScan.$k
    [void]$md.AppendLine("| $k | $($c.bootCount) | $($c.stressCount) | $($c.totalCount) |")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("Repeated error loops (>=5): **$($crashScan.repeatedErrorLoops.Count)**")
foreach ($lp in $crashScan.repeatedErrorLoops) {
    [void]$md.AppendLine("- ``$($lp.count)x`` $($lp.signature)")
}
[void]$md.AppendLine("")
[void]$md.AppendLine("## 4. Key Config & TLS Probes")
[void]$md.AppendLine("- ``ro.config.low_ram`` = ``$($propsMap['ro.config.low_ram'])``")
[void]$md.AppendLine("- ``ro.kernel.android.checkjni`` = ``$($propsMap['ro.kernel.android.checkjni'])``  |  ``dalvik.vm.checkjni`` = ``$($propsMap['dalvik.vm.checkjni'])``  |  runtime CheckJNI: **$checkJniRuntime**")
[void]$md.AppendLine("- Dalvik heap: start=``$($propsMap['dalvik.vm.heapstartsize'])``, growth=``$($propsMap['dalvik.vm.heapgrowthlimit'])``, size=``$($propsMap['dalvik.vm.heapsize'])``, target=``$($propsMap['dalvik.vm.heaptargetutilization'])``, minfree=``$($propsMap['dalvik.vm.heapminfree'])``, maxfree=``$($propsMap['dalvik.vm.heapmaxfree'])``")
[void]$md.AppendLine("- LMK minfree: ``$lmkMinfree``  |  adj: ``$lmkAdj``  |  vfs_cache_pressure: ``$vfsCachePressure``  |  swappiness: ``$swappiness``  |  dirty: ``$dirtyRatio/$dirtyBgRatio``")
[void]$md.AppendLine("- I/O scheduler: ``mtdblock0=$schedMtd0``  |  ``mmcblk0=$schedMmc0``  |  ``sys.tassve.tuned=$($propsMap['sys.tassve.tuned'])``")
[void]$md.AppendLine("- ``/system`` used/free: ``$sysUsed`` / ``$sysFree``")
[void]$md.AppendLine("- ``qwerty.kl`` key 139: ``$qwerty139``")
[void]$md.AppendLine("- ``Generic.kl`` key 139: ``$generic139``")
[void]$md.AppendLine("- Telephony: ``preferred_network_mode=$preferredNetworkMode``, ``ro.telephony.default_network=$($propsMap['ro.telephony.default_network'])``, ``telephony.lteOnGsmDevice=$($propsMap['telephony.lteOnGsmDevice'])``, ``gsm.network.type=$($propsMap['gsm.network.type'])``")
[void]$md.AppendLine("- CA certs in ``/system/etc/security/cacerts/``: **$cacertCount**")
[void]$md.AppendLine("- TLS probe: enabled=``[$($tlsEnabled -join ', ')]``, supported=``[$($tlsSupported -join ', ')]``, **tls12EnabledByDefault=``$tls12Default``**")

[System.IO.File]::WriteAllText($mdPath, $md.ToString(), $Utf8)

Write-Output "=== Summary ==="
Write-Output "COLD_BOOT_S=$coldBootSeconds"
Write-Output "IDLE_ACTIVE_MB=$($idleMem.activeUsedMb) (headroom=$($idleMem.headroomVsActiveUsedMb) MB)"
Write-Output "IDLE_PSS_MB=$($idleMem.totalPssMb) (headroom=$($idleMem.headroomVsTotalPssMb) MB)"
Write-Output "STRESS_ACTIVE_MB=$($stressMem.activeUsedMb) STRESS_PSS_MB=$($stressMem.totalPssMb) LMK_KILLS=$($lmkLines.Count)"
Write-Output "CRASHES: fatal=$($crashScan.fatalExceptions.totalCount) anr=$($crashScan.anrs.totalCount) native=$($crashScan.nativeCrashes.totalCount) strict=$($crashScan.strictMode.totalCount) systemui=$($crashScan.systemUiCrashes.totalCount) loops=$($crashScan.repeatedErrorLoops.Count)"
Write-Output "CACERTS=$cacertCount TLS12_DEFAULT=$tls12Default ENABLED=[$($tlsEnabled -join ', ')]"
Write-Output "JSON=$jsonPath"
Write-Output "MD=$mdPath"
