# Shared helpers for M3.3 Tier 1 KitKat patch scripts (tassve_kk_mod only).

$script:M33RepoRoot = Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
$script:M33ArtifactsDir = Join-Path (Split-Path -Parent $script:M33RepoRoot) 'artifacts'
$script:M33SdkRoot = Join-Path $script:M33ArtifactsDir 'legacy-sdk'
$script:M33AvdHome = Join-Path $script:M33ArtifactsDir 'avd'
$script:M33ToolsDir = Join-Path $script:M33ArtifactsDir 'tools'
. (Join-Path $script:M33RepoRoot 'scripts\_emulator_repo.ps1')
$script:M33LaunchScript = Resolve-EmulatorScript -Name 'launch_emu.ps1'
$script:M33StopScript = Resolve-EmulatorScript -Name 'stop_emu.ps1'
$script:M33Utf8NoBom = New-Object System.Text.UTF8Encoding $false

function Assert-ModSlotAllowed {
    param([Parameter(Mandatory = $true)][string]$AvdName)

    if ($AvdName -notmatch '^[A-Za-z0-9._-]+$') {
        throw "Invalid AVD name '$AvdName'."
    }
    $forbidden = @('tassve_ics_base', 'tassve_kk_base')
    if ($forbidden -contains $AvdName) {
        throw "SAFETY BLOCK: Refusing to modify baseline AVD '$AvdName'."
    }
    $sysImg = Join-Path $script:M33AvdHome "$AvdName.avd\system-qemu.img"
    if (-not (Test-Path $sysImg)) {
        throw "SAFETY BLOCK: AVD '$AvdName' does not have a private writable system-qemu.img ($sysImg)."
    }
}

function Get-AdbExe {
    $adb = Join-Path $script:M33SdkRoot 'platform-tools\adb.exe'
    if (Test-Path $adb) { return $adb }
    return 'adb'
}

function Test-TcpPortOpen {
    param([int]$TargetPort)
    $c = New-Object System.Net.Sockets.TcpClient
    try {
        $ar = $c.BeginConnect('127.0.0.1', $TargetPort, $null, $null)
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

function Resolve-ModSerial {
    param(
        [int]$Port = 5554,
        [int]$TimeoutSeconds = 300
    )
    $adb = Get-AdbExe
    $emuSerial = "emulator-$Port"
    $adbPort = $Port + 1
    $tcpSerial = "127.0.0.1:$adbPort"
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $portSeenAt = $null
    $lastConnectAt = $null
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        while ((Get-Date) -lt $deadline) {
            $devs = (& $adb devices 2>$null | Out-String)
            if ($devs -match "(?m)^$([regex]::Escape($emuSerial))\s+device\b") {
                if ($devs -match "(?m)^$([regex]::Escape($tcpSerial))\b") {
                    & $adb disconnect $tcpSerial 2>&1 | Out-Null
                }
                return $emuSerial
            }
            if ($devs -match "(?m)^$([regex]::Escape($emuSerial))\b") {
                Start-Sleep -Seconds 2
                continue
            }
            if ($devs -match "(?m)^$([regex]::Escape($tcpSerial))\s+device\b") {
                return $tcpSerial
            }
            if (Test-TcpPortOpen -TargetPort $adbPort) {
                if (-not $portSeenAt) { $portSeenAt = Get-Date }
                $openFor = ((Get-Date) - $portSeenAt).TotalSeconds
                $sinceTry = if ($lastConnectAt) { ((Get-Date) - $lastConnectAt).TotalSeconds } else { 999 }
                if ($openFor -ge 10 -and $sinceTry -ge 10) {
                    $lastConnectAt = Get-Date
                    & $adb connect $tcpSerial 2>&1 | Out-Null
                    Start-Sleep -Seconds 1
                }
            } else {
                $portSeenAt = $null
            }
            Start-Sleep -Seconds 2
        }
    } finally {
        $ErrorActionPreference = $prev
    }
    return ''
}

function Invoke-GuestSh {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$Cmd
    )
    $adb = Get-AdbExe
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $raw = & $adb -s $Serial shell $Cmd 2>&1 | Out-String
        return ($raw -replace "`r+`n", "`n")
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Wait-ModBoot {
    param(
        [string]$AvdName = 'tassve_kk_mod',
        [int]$Port = 5554,
        [int]$BootTimeoutSeconds = 300,
        [int]$SettleSeconds = 5,
        [switch]$ForceRestart
    )
    Assert-ModSlotAllowed -AvdName $AvdName
    $serial = Resolve-ModSerial -Port $Port -TimeoutSeconds 4
    if ($ForceRestart -or -not $serial) {
        if ($ForceRestart) {
            & $script:M33StopScript -Port $Port | Out-Null
        }
        & $script:M33LaunchScript -AvdName $AvdName -Port $Port | Out-Host
        $serial = Resolve-ModSerial -Port $Port -TimeoutSeconds $BootTimeoutSeconds
        if (-not $serial) {
            throw "Timed out waiting for ADB serial for $AvdName on port $Port."
        }
    }
    $deadline = (Get-Date).AddSeconds($BootTimeoutSeconds)
    $booted = $false
    while ((Get-Date) -lt $deadline) {
        $val = (Invoke-GuestSh -Serial $serial -Cmd 'getprop sys.boot_completed').Trim()
        if ($val -eq '1') {
            $booted = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $booted) {
        throw "Timed out waiting for sys.boot_completed=1 on $serial."
    }
    if ($SettleSeconds -gt 0) {
        Start-Sleep -Seconds $SettleSeconds
    }
    return $serial
}

function Enable-SystemRw {
    param([Parameter(Mandatory = $true)][string]$Serial)
    $null = Invoke-GuestSh -Serial $Serial -Cmd 'mount -o remount,rw /system'
    $mounts = Invoke-GuestSh -Serial $Serial -Cmd 'mount'
    $sysLine = ($mounts -split "`n" | Where-Object { $_ -match '\s/system\s' } | Select-Object -First 1)
    if (-not $sysLine -or $sysLine -notmatch '\brw\b') {
        throw "Failed to remount /system rw. Mount line: $sysLine"
    }
}

function Sync-AndRemountRo {
    param([Parameter(Mandatory = $true)][string]$Serial)
    $null = Invoke-GuestSh -Serial $Serial -Cmd 'sync; sync'
    $null = Invoke-GuestSh -Serial $Serial -Cmd 'mount -o remount,ro /system 2>/dev/null || true'
}

function Write-UnixFile {
    param(
        [Parameter(Mandatory = $true)][string]$Path,
        [Parameter(Mandatory = $true)][string]$Content
    )
    $normalized = ($Content -replace "`r`n", "`n") -replace "`r", "`n"
    [System.IO.File]::WriteAllText($Path, $normalized, $script:M33Utf8NoBom)
}

function Push-GuestFile {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$LocalPath,
        [Parameter(Mandatory = $true)][string]$RemotePath,
        [string]$Mode = '0644',
        [string]$Owner = 'root:root'
    )
    $adb = Get-AdbExe
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = & $adb -s $Serial push $LocalPath $RemotePath 2>&1 | Out-String
        if ($LASTEXITCODE -ne 0) {
            throw "adb push failed ($LocalPath -> $RemotePath): $out"
        }
    } finally {
        $ErrorActionPreference = $prev
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "chmod $Mode '$RemotePath' && chown $Owner '$RemotePath'"
}

function Pull-GuestFile {
    param(
        [Parameter(Mandatory = $true)][string]$Serial,
        [Parameter(Mandatory = $true)][string]$RemotePath,
        [Parameter(Mandatory = $true)][string]$LocalPath
    )
    $adb = Get-AdbExe
    $prev = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    try {
        $out = & $adb -s $Serial pull $RemotePath $LocalPath 2>&1 | Out-String
        if ($LASTEXITCODE -ne 0) {
            throw "adb pull failed ($RemotePath -> $LocalPath): $out"
        }
    } finally {
        $ErrorActionPreference = $prev
    }
}

function Send-QemuConsoleCommands {
    param(
        [int]$Port = 5554,
        [Parameter(Mandatory = $true)][string[]]$Commands
    )
    $tokenPath = Join-Path $env:USERPROFILE '.emulator_console_auth_token'
    $client = $null
    $responses = New-Object System.Collections.Generic.List[string]
    try {
        $client = New-Object System.Net.Sockets.TcpClient
        $client.NoDelay = $true
        $ar = $client.BeginConnect('127.0.0.1', $Port, $null, $null)
        if (-not $ar.AsyncWaitHandle.WaitOne(2000, $false)) {
            throw "Could not connect to QEMU console on 127.0.0.1:$Port"
        }
        $client.EndConnect($ar)
        $stream = $client.GetStream()
        $stream.ReadTimeout = 2000
        $stream.WriteTimeout = 2000
        $reader = New-Object System.IO.StreamReader($stream, [System.Text.Encoding]::ASCII)
        $writer = New-Object System.IO.StreamWriter($stream, [System.Text.Encoding]::ASCII)
        $writer.AutoFlush = $true

        $banner = ''
        while ($true) {
            try {
                $line = $reader.ReadLine()
                if ($null -eq $line) { break }
                $banner += "$line`n"
                if ($line -eq 'OK' -or $line -like '*Authentication required*') { break }
            } catch { break }
        }
        if ($banner -like '*Authentication required*' -and (Test-Path $tokenPath)) {
            $token = (Get-Content -Path $tokenPath -Raw).Trim()
            if ($token) {
                $writer.WriteLine("auth $token")
                while ($true) {
                    $line = $reader.ReadLine()
                    if ($null -eq $line -or $line -eq 'OK' -or $line -like 'KO*') { break }
                }
            }
        }
        foreach ($cmd in $Commands) {
            $writer.WriteLine($cmd)
            $replyLines = @()
            while ($true) {
                $line = $reader.ReadLine()
                if ($null -eq $line) { break }
                $replyLines += $line
                if ($line -eq 'OK' -or $line -like 'KO*') { break }
            }
            $responses.Add("$cmd => $($replyLines -join ' ')")
        }
        return $responses.ToArray()
    } finally {
        if ($client) { $client.Close() }
    }
}
