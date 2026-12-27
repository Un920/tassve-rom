[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [int]$Port = 5554,
    [switch]$NoReboot
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '_common.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 3
Write-Output "[Module C] Connected to $serial ($AvdName)"

$tuneScript = @'
#!/system/bin/sh
# TassVE M3.3 boot-persistent kernel VM, LMK, and I/O scheduler tuning.
# Pure Bourne syntax for Android KitKat /system/bin/sh (mksh).

LMK_MINFREE="2048,3072,4096,5120,6144,8192"

apply_vm_io() {
    echo 50 > /proc/sys/vm/vfs_cache_pressure 2>/dev/null
    echo 0 > /proc/sys/vm/swappiness 2>/dev/null
    echo 10 > /proc/sys/vm/dirty_ratio 2>/dev/null
    echo 3 > /proc/sys/vm/dirty_background_ratio 2>/dev/null
    echo 2048 > /proc/sys/vm/min_free_kbytes 2>/dev/null

    for dev in /sys/block/mtdblock*/queue/scheduler /sys/block/mmcblk*/queue/scheduler; do
        if [ -f "$dev" ]; then
            case "$(cat "$dev" 2>/dev/null)" in
                *noop*) echo noop > "$dev" 2>/dev/null ;;
                *deadline*) echo deadline > "$dev" 2>/dev/null ;;
            esac
        fi
    done
}

apply_lmk() {
    if [ -f /sys/module/lowmemorykiller/parameters/minfree ]; then
        echo "$LMK_MINFREE" > /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null
    fi
}

apply_vm_io
apply_lmk

# Re-apply LMK after ActivityManagerService/ProcessList finishes boot,
# because ProcessList overwrites /sys/module/lowmemorykiller/parameters/minfree.
(
    i=0
    while [ "$i" -lt 90 ]; do
        bc="$(getprop sys.boot_completed 2>/dev/null)"
        case "$bc" in
            1) break ;;
        esac
        sleep 2
        i=$((i + 1))
    done
    sleep 3
    apply_vm_io
    apply_lmk
    cur="$(cat /sys/module/lowmemorykiller/parameters/minfree 2>/dev/null)"
    setprop sys.tassve.tuned 1
    log -t TassveTune "applied vm/io/lmk minfree=$cur"
) >/dev/null 2>&1 </dev/null &
'@

$workDir = Join-Path $script:M33ArtifactsDir 'work'
New-Item -ItemType Directory -Force -Path $workDir | Out-Null

$localTune = Join-Path $workDir 'm3_3_tassve_tune.sh'
Write-UnixFile -Path $localTune -Content ($tuneScript + "`n")

$localGoldfish = Join-Path $workDir 'm3_3_init.goldfish.sh'
Pull-GuestFile -Serial $serial -RemotePath '/system/etc/init.goldfish.sh' -LocalPath $localGoldfish
$gfText = [System.IO.File]::ReadAllText($localGoldfish) -replace "`r`n", "`n" -replace "`r", "`n"

$beginMark = '# >>> TASSVE_M3_3_TUNE_HOOK_BEGIN'
$endMark = '# <<< TASSVE_M3_3_TUNE_HOOK_END'
$hookBlock = @"
$beginMark
if [ -x /system/etc/tassve_tune.sh ]; then
    /system/etc/tassve_tune.sh
fi
$endMark
"@ -replace "`r`n", "`n"

$pattern = "(?s)$([regex]::Escape($beginMark)).*?$([regex]::Escape($endMark))"
if ($gfText -match $pattern) {
    $gfText = [regex]::Replace($gfText, $pattern, $hookBlock)
} else {
    $gfText = $gfText.TrimEnd("`n") + "`n`n" + $hookBlock + "`n"
}
Write-UnixFile -Path $localGoldfish -Content $gfText

Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $localTune -RemotePath '/system/etc/tassve_tune.sh' -Mode '0755' -Owner 'root:root'
# Keep original init.goldfish.sh mode (0550 root:shell) as observed on live KitKat image.
Push-GuestFile -Serial $serial -LocalPath $localGoldfish -RemotePath '/system/etc/init.goldfish.sh' -Mode '0550' -Owner 'root:shell'
Remove-Item -Path $localTune, $localGoldfish -Force -ErrorAction SilentlyContinue

Sync-AndRemountRo -Serial $serial
Write-Output "[Module C] Installed /system/etc/tassve_tune.sh and wired hook in /system/etc/init.goldfish.sh."

if (-not $NoReboot) {
    Write-Output "[Module C] Cold rebooting $AvdName to verify boot-persistent tuning..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 10 -ForceRestart
    $verify = Invoke-GuestSh $serial 'for f in /sys/module/lowmemorykiller/parameters/minfree /sys/module/lowmemorykiller/parameters/adj /proc/sys/vm/vfs_cache_pressure /proc/sys/vm/swappiness /proc/sys/vm/dirty_ratio /proc/sys/vm/dirty_background_ratio /proc/sys/vm/min_free_kbytes /sys/block/mtdblock0/queue/scheduler /sys/block/mtdblock1/queue/scheduler /sys/block/mtdblock2/queue/scheduler /sys/block/mmcblk0/queue/scheduler; do echo "$f=$(cat $f 2>&1)"; done; echo "sys.tassve.tuned=$(getprop sys.tassve.tuned)"'
    Write-Output "[Module C] Post-boot values:`n$verify"
    $tuneLog = (Invoke-GuestSh $serial 'logcat -d -s TassveTune').Trim()
    Write-Output "[Module C] TassveTune logcat:`n$tuneLog"
    $avcLog = (Invoke-GuestSh $serial 'dmesg | grep -i "avc:"').Trim()
    Write-Output "[Module C] dmesg avc lines:`n$avcLog"
}
