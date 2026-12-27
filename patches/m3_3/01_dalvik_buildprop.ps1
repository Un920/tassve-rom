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
Write-Output "[Module A] Connected to $serial ($AvdName)"

$beforeCheckJniProp = (Invoke-GuestSh $serial 'getprop ro.kernel.android.checkjni').Trim()
$beforeDalvikCheckJni = (Invoke-GuestSh $serial 'getprop dalvik.vm.checkjni').Trim()
Write-Output "[Module A] Before: ro.kernel.android.checkjni='$beforeCheckJniProp', dalvik.vm.checkjni='$beforeDalvikCheckJni'"

$tmpProp = Join-Path $script:M33ArtifactsDir 'work\m3_3_build.prop'
New-Item -ItemType Directory -Force -Path (Split-Path -Parent $tmpProp) | Out-Null
Pull-GuestFile -Serial $serial -RemotePath '/system/build.prop' -LocalPath $tmpProp

$content = [System.IO.File]::ReadAllText($tmpProp) -replace "`r`n", "`n" -replace "`r", "`n"

# Flip ro.kernel.android.checkjni=1 -> 0 for CM11 / non-QEMU portability.
$content = $content -replace '(?m)^ro\.kernel\.android\.checkjni=.*$', 'ro.kernel.android.checkjni=0'

$beginMark = '# >>> TASSVE_M3_3_DALVIK_BEGIN'
$endMark = '# <<< TASSVE_M3_3_DALVIK_END'
$block = @"
$beginMark
# KitKat low-RAM + 270 MB GT-S5570I Dalvik/HWUI/CheckJNI tuning (M3.3)
dalvik.vm.checkjni=false
ro.config.low_ram=true
dalvik.vm.heapstartsize=5m
dalvik.vm.heapgrowthlimit=32m
dalvik.vm.heapsize=64m
dalvik.vm.heaptargetutilization=0.75
dalvik.vm.heapminfree=512k
dalvik.vm.heapmaxfree=2m
ro.hwui.texture_cache_size=12
ro.hwui.layer_cache_size=8
ro.hwui.path_cache_size=4
ro.hwui.shape_cache_size=2
ro.hwui.drop_shadow_cache_size=2
ro.hwui.text_small_cache_width=512
ro.hwui.text_small_cache_height=256
persist.sys.strictmode.disable=true
$endMark
"@ -replace "`r`n", "`n"

$pattern = "(?s)$([regex]::Escape($beginMark)).*?$([regex]::Escape($endMark))"
if ($content -match $pattern) {
    $content = [regex]::Replace($content, $pattern, $block)
} else {
    $content = $content.TrimEnd("`n") + "`n`n" + $block + "`n"
}

Write-UnixFile -Path $tmpProp -Content $content
Enable-SystemRw -Serial $serial
Push-GuestFile -Serial $serial -LocalPath $tmpProp -RemotePath '/system/build.prop' -Mode '0644' -Owner 'root:root'
Remove-Item -Path $tmpProp -Force -ErrorAction SilentlyContinue

# Set conservative snappy animation scales (0.5x preserves transitions cleanly).
$null = Invoke-GuestSh $serial 'settings put global window_animation_scale 0.5'
$null = Invoke-GuestSh $serial 'settings put global transition_animation_scale 0.5'
$null = Invoke-GuestSh $serial 'settings put global animator_duration_scale 0.5'

Sync-AndRemountRo -Serial $serial
Write-Output "[Module A] Applied /system/build.prop tuning and 0.5x animation scales."

if (-not $NoReboot) {
    Write-Output "[Module A] Cold rebooting $AvdName to verify persistence..."
    $serial = Wait-ModBoot -AvdName $AvdName -Port $Port -SettleSeconds 8 -ForceRestart
    $checkProps = @(
        'dalvik.vm.checkjni',
        'ro.kernel.android.checkjni',
        'ro.config.low_ram',
        'dalvik.vm.heapstartsize',
        'dalvik.vm.heapgrowthlimit',
        'dalvik.vm.heapsize',
        'dalvik.vm.heaptargetutilization',
        'dalvik.vm.heapminfree',
        'dalvik.vm.heapmaxfree',
        'ro.hwui.texture_cache_size',
        'ro.hwui.layer_cache_size',
        'persist.sys.strictmode.disable'
    )
    foreach ($p in $checkProps) {
        $v = (Invoke-GuestSh $serial "getprop $p").Trim()
        Write-Output "  $p=$v"
    }
    $anim = (Invoke-GuestSh $serial 'echo "win=$(settings get global window_animation_scale) tr=$(settings get global transition_animation_scale) ani=$(settings get global animator_duration_scale)"').Trim()
    Write-Output "  animation_scales: $anim"
    $jniLog = (Invoke-GuestSh $serial 'logcat -d | grep -i CheckJNI').Trim()
    Write-Output "  logcat CheckJNI:`n$jniLog"
    $strictLog = (Invoke-GuestSh $serial 'logcat -d | grep -i StrictMode').Trim()
    Write-Output "  logcat StrictMode:`n$strictLog"
}
