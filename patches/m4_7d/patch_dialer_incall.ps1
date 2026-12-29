[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554',
    [switch]$SkipDeploy
)

$ErrorActionPreference = 'Stop'

$ScriptDir = $PSScriptRoot
$RepoRoot = Split-Path -Parent (Split-Path -Parent $ScriptDir)
$ArtifactsDir = Join-Path (Split-Path -Parent $RepoRoot) 'artifacts'
$ApktoolJar = Join-Path $ArtifactsDir 'tools\apktool_2.12.1.jar'
$FwDir = Join-Path $ArtifactsDir 'work\m4_4\fw'
$WorkDir = Join-Path $ArtifactsDir 'work\m4_7d'
$DecDir = Join-Path $WorkDir 'dec_dialer'
$AssetsDir = Join-Path $WorkDir 'incall_assets'
$ResApk = Join-Path $WorkDir 'dialer_res_m4_7d.apk'
$OutApk = Join-Path $WorkDir 'Dialer_m4_7d.apk'
$BaseApk = Join-Path $ArtifactsDir 'backups_m4_7d\system\priv-app\Dialer.apk'
$GenPy = Join-Path $ScriptDir 'gen_incall_assets.py'
$RepackPy = Join-Path $RepoRoot 'patches\m4_4\repack_preserve.py'

foreach ($p in @($ApktoolJar, $BaseApk, $GenPy, $RepackPy)) {
    if (-not (Test-Path $p)) { throw "Required file missing: $p" }
}

# Re-decode cleanly if needed so this script is 100% idempotent
if (-not (Test-Path (Join-Path $DecDir 'res\layout\incall_screen.xml'))) {
    if (Test-Path $DecDir) { Remove-Item -Path $DecDir -Recurse -Force }
    & java -jar $ApktoolJar d -f -s -p $FwDir -o $DecDir $BaseApk 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "apktool d Dialer.apk failed" }
}

function Write-Utf8Unix {
    param([string]$Path, [string]$Content)
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Path) | Out-Null
    $utf8NoBom = New-Object System.Text.UTF8Encoding $false
    [System.IO.File]::WriteAllText($Path, ($Content -replace "`r`n", "`n"), $utf8NoBom)
}

# 1. Generate crisp Material Symbols Rounded PNG assets via resvg-py
if (Test-Path $AssetsDir) { Remove-Item -Path $AssetsDir -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$gOut = (& python $GenPy $AssetsDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $gOut -notmatch 'INCALL_ASSETS_OK') { throw "gen_incall_assets.py failed: $gOut" }
Write-Host "[M4.7D Dialer] $gOut"

# Copy new tassve_ic_* PNGs into dec_dialer/res/drawable-nodpi so apktool compiles them
$nodpiDst = Join-Path $DecDir 'res\drawable-nodpi'
New-Item -ItemType Directory -Force -Path $nodpiDst | Out-Null
Copy-Item -Path (Join-Path $AssetsDir 'res\drawable-nodpi\*') -Destination $nodpiDst -Force
# Also copy updated PNGs into dec_dialer so apktool uses crisp dimensions
Copy-Item -Path (Join-Path $AssetsDir 'res\drawable-mdpi\*') -Destination (Join-Path $DecDir 'res\drawable-mdpi') -Force
Copy-Item -Path (Join-Path $AssetsDir 'res\drawable-hdpi\*') -Destination (Join-Path $DecDir 'res\drawable-hdpi') -Force
Copy-Item -Path (Join-Path $AssetsDir 'res\drawable-ldrtl-mdpi\*') -Destination (Join-Path $DecDir 'res\drawable-ldrtl-mdpi') -Force
Copy-Item -Path (Join-Path $AssetsDir 'res\drawable-ldrtl-hdpi\*') -Destination (Join-Path $DecDir 'res\drawable-ldrtl-hdpi') -Force

# 2. Update colors.xml for seamless #121116 Pixel dark surface & Pixel Lavender accent
$colorsPath = Join-Path $DecDir 'res\values\colors.xml'
$colors = Get-Content -Path $colorsPath -Raw
$colorMap = [ordered]@{
    'incall_call_banner_background'      = '#ff121116'
    'incall_secondary_info_background'   = '#ff1d1b24'
    'incall_call_banner_text_color'      = '#fff4eff4'
    'button_background'                  = '#ff121116'
    'background_dialpad'                 = '#ff121116'
    'background_dialpad_pressed'         = '#ff2e2b38'
    'dialpad_digits_text_color'          = '#fff4eff4'
    'dialpad_primary_text_color'         = '#fff4eff4'
    'dialpad_secondary_text_color'       = '#ff847f90'
    'dialpad_separator_line_color'       = '#ff24222d'
    'on_hold_dim_effect'                 = '#80121116'
}
foreach ($k in $colorMap.Keys) {
    $colors = $colors -replace "<color name=`"$k`">[^<]+</color>", "<color name=`"$k`">$($colorMap[$k])</color>"
}
Write-Utf8Unix -Path $colorsPath -Content $colors

# 3. Update styles.xml: translucent status bar on Theme.InCallScreen, seamless #121116 bg,
#    crisp M3 DTMF dialpad key typography
$stylesPath = Join-Path $DecDir 'res\values\styles.xml'
$styles = Get-Content -Path $stylesPath -Raw
$newTheme = @'
    <style name="Theme.InCallScreen" parent="@android:style/Theme.Holo.NoActionBar">
        <item name="android:windowBackground">#ff121116</item>
        <item name="android:colorBackground">#ff121116</item>
        <item name="android:windowTranslucentStatus">true</item>
        <item name="android:windowAnimationStyle">@style/InCallAnimationStyle</item>
    </style>
'@
$styles = [regex]::Replace($styles, '\s*<style name="Theme\.InCallScreen"[\s\S]*?</style>', "`n$newTheme")

$newDtmfNum = @'
    <style name="InCallDialpadKeyNumberStyle">
        <item name="android:textSize">14px</item>
        <item name="android:textStyle">bold</item>
        <item name="android:textColor">#fff4eff4</item>
        <item name="android:gravity">center</item>
        <item name="android:includeFontPadding">false</item>
        <item name="android:layout_width">wrap_content</item>
        <item name="android:layout_height">wrap_content</item>
        <item name="android:fontFamily">sans-serif</item>
    </style>
    <style name="InCallDialpadKeyStarPoundStyle">
        <item name="android:textSize">13.5px</item>
        <item name="android:textColor">#fff4eff4</item>
        <item name="android:gravity">center</item>
        <item name="android:includeFontPadding">false</item>
        <item name="android:layout_width">wrap_content</item>
        <item name="android:layout_height">wrap_content</item>
        <item name="android:fontFamily">sans-serif</item>
    </style>
    <style name="InCallDialpadKeyLettersStyle">
        <item name="android:textSize">7px</item>
        <item name="android:textColor">#ff847f90</item>
        <item name="android:gravity">center</item>
        <item name="android:includeFontPadding">false</item>
        <item name="android:layout_width">wrap_content</item>
        <item name="android:layout_height">wrap_content</item>
        <item name="android:fontFamily">sans-serif</item>
    </style>
    <style name="InCallDialpadKeyButtonStyle">
        <item name="android:background">@drawable/tassve_incall_dtmf_key</item>
        <item name="android:focusable">true</item>
        <item name="android:clickable">true</item>
        <item name="android:layout_width">0px</item>
        <item name="android:layout_weight">1.0</item>
        <item name="android:layout_height">fill_parent</item>
        <item name="android:layout_margin">2px</item>
        <item name="android:soundEffectsEnabled">false</item>
    </style>
    <style name="InCallDialpadKeyInternalLayoutStyle">
        <item name="android:orientation">vertical</item>
        <item name="android:gravity">center</item>
        <item name="android:layout_gravity">center</item>
        <item name="android:layout_width">wrap_content</item>
        <item name="android:layout_height">wrap_content</item>
    </style>
'@
$styles = [regex]::Replace($styles, '\s*<style name="InCallDialpadKeyNumberStyle"[\s\S]*?<style name="InCallDialpadKeyInternalLayoutStyle"[\s\S]*?</style>', "`n$newDtmfNum")
Write-Utf8Unix -Path $stylesPath -Content $styles

# 4. Write new Pixel M3 In-Call drawable XMLs
$drw = Join-Path $DecDir 'res\drawable'

# Circular tonal pill background (off=#24222D, pressed=#383546, selected/checked=#D0BCFF)
Write-Utf8Unix -Path (Join-Path $drw 'tassve_incall_circle_bg.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="oval">
    <solid android:color="#ff24222d" />
</shape>
'@

Write-Utf8Unix -Path (Join-Path $drw 'tassve_incall_circle_sel.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true">
        <shape android:shape="oval">
            <solid android:color="#ff383546" />
        </shape>
    </item>
    <item android:drawable="@drawable/tassve_incall_circle_bg" />
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'tassve_incall_dtmf_key.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#ff383546" />
            <corners android:radius="18px" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#ff24222d" />
            <corners android:radius="18px" />
        </shape>
    </item>
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'btn_compound_background.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_checked="true" android:state_pressed="true">
        <shape android:shape="oval">
            <solid android:color="#ffb89ff5" />
        </shape>
    </item>
    <item android:state_pressed="true">
        <shape android:shape="oval">
            <solid android:color="#ff383546" />
        </shape>
    </item>
    <item android:state_checked="true">
        <shape android:shape="oval">
            <solid android:color="#ffd0bcff" />
        </shape>
    </item>
    <item>
        <shape android:shape="oval">
            <solid android:color="#ff24222d" />
        </shape>
    </item>
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'btn_fake_compound_background.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_selected="true" android:state_pressed="true">
        <shape android:shape="oval">
            <solid android:color="#ffb89ff5" />
        </shape>
    </item>
    <item android:state_pressed="true">
        <shape android:shape="oval">
            <solid android:color="#ff383546" />
        </shape>
    </item>
    <item android:state_selected="true">
        <shape android:shape="oval">
            <solid android:color="#ffd0bcff" />
        </shape>
    </item>
    <item>
        <shape android:shape="oval">
            <solid android:color="#ff24222d" />
        </shape>
    </item>
</selector>
'@

# Compound dialpad / mute / hold buttons swap glyph color between #F4EFF4 (off) and #381E72 (on)
Write-Utf8Unix -Path (Join-Path $drw 'btn_compound_dialpad.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_checked="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ffd0bcff" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_dialpad_on" /></item>
        </layer-list>
    </item>
    <item android:state_pressed="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff383546" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_dialpad_off" /></item>
        </layer-list>
    </item>
    <item>
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff24222d" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_dialpad_off" /></item>
        </layer-list>
    </item>
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'btn_fake_compound_mute.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_selected="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ffd0bcff" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_mute_on" /></item>
        </layer-list>
    </item>
    <item android:state_pressed="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff383546" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_mute_off" /></item>
        </layer-list>
    </item>
    <item>
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff24222d" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_mute_off" /></item>
        </layer-list>
    </item>
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'btn_fake_compound_hold.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_selected="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ffd0bcff" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_hold_on" /></item>
        </layer-list>
    </item>
    <item android:state_pressed="true">
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff383546" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_hold_off" /></item>
        </layer-list>
    </item>
    <item>
        <layer-list>
            <item>
                <shape android:shape="oval"><solid android:color="#ff24222d" /></shape>
            </item>
            <item><bitmap android:gravity="center" android:src="@drawable/tassve_ic_hold_off" /></item>
        </layer-list>
    </item>
</selector>
'@

# Hang-up pill (#EA4335 normal, #C5221F pressed, #5C2B29 disabled)
Write-Utf8Unix -Path (Join-Path $drw 'end_call_background.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_enabled="false">
        <shape android:shape="rectangle">
            <solid android:color="#ff5c2b29" />
            <corners android:radius="20px" />
        </shape>
    </item>
    <item android:state_pressed="true">
        <shape android:shape="rectangle">
            <solid android:color="#ffc5221f" />
            <corners android:radius="20px" />
        </shape>
    </item>
    <item>
        <shape android:shape="rectangle">
            <solid android:color="#ffea4335" />
            <corners android:radius="20px" />
        </shape>
    </item>
</selector>
'@

Write-Utf8Unix -Path (Join-Path $drw 'tassve_incall_timer_pill.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
    <solid android:color="#ff1d1b24" />
    <corners android:radius="10px" />
</shape>
'@

# 5. Rebuild In-Call Screen layouts (keeping 100% of IDs & view types intact!)
$lay = Join-Path $DecDir 'res\layout'

Write-Utf8Unix -Path (Join-Path $lay 'incall_screen.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<FrameLayout android:id="@id/main" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <LinearLayout android:orientation="vertical" android:id="@id/in_call_and_button_container" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="fill_parent">
        <RelativeLayout android:id="@id/in_call_card_container" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="0px" android:layout_weight="1.0">
            <fragment android:name="com.android.incallui.CallCardFragment" android:id="@id/callCardFragment" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_alignParentTop="true" android:layout_alignParentStart="true" />
            <fragment android:name="com.android.incallui.DialpadFragment" android:id="@id/dialpadFragment" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_alignParentTop="true" android:layout_alignParentStart="true" />
        </RelativeLayout>
        <fragment android:name="com.android.incallui.CallButtonFragment" android:id="@id/callButtonFragment" android:layout_width="fill_parent" android:layout_height="wrap_content" />
    </LinearLayout>
    <fragment android:name="com.android.incallui.AnswerFragment" android:gravity="top" android:layout_gravity="center|bottom" android:id="@id/answerFragment" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginBottom="@dimen/glowpadview_margin_bottom" android:layout_alignParentBottom="true" android:layout_centerHorizontal="true" />
    <fragment android:name="com.android.incallui.ConferenceManagerFragment" android:id="@id/conferenceManagerFragment" android:layout_width="fill_parent" android:layout_height="fill_parent" android:layout_alignParentTop="true" android:layout_alignParentBottom="true" android:layout_alignParentStart="true" android:layout_alignParentEnd="true" />
</FrameLayout>
'@

Write-Utf8Unix -Path (Join-Path $lay 'call_card.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:orientation="vertical" android:id="@id/call_card" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="fill_parent"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <include android:id="@id/primary_call_info" layout="@layout/primary_call_info" />
    <ViewStub android:id="@id/secondary_call_info" android:layout="@layout/secondary_call_info" android:layout_width="fill_parent" android:layout_height="wrap_content" />
</LinearLayout>
'@

Write-Utf8Unix -Path (Join-Path $lay 'primary_call_info.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:background="#ff121116" android:paddingTop="24px" android:paddingLeft="14px" android:paddingRight="14px" android:paddingBottom="4px" android:layout_width="fill_parent" android:layout_height="0px" android:layout_weight="1.0"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:id="@id/supplementary_info_container" android:background="@android:color/transparent" android:layout_width="fill_parent" android:layout_height="wrap_content" android:animateLayoutChanges="true" style="@style/PrimaryCallInfoSupplementaryInfoContainer">
        <LinearLayout android:gravity="center" android:orientation="horizontal" android:id="@id/providerInfo" android:visibility="gone" android:layout_width="wrap_content" android:layout_height="wrap_content">
            <TextView android:textSize="9px" android:textColor="#ff847f90" android:ellipsize="marquee" android:id="@id/providerLabel" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:fontFamily="sans-serif" />
            <TextView android:textSize="9px" android:textColor="#ff847f90" android:ellipsize="middle" android:id="@id/providerAddress" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:paddingStart="4px" android:fontFamily="sans-serif" />
        </LinearLayout>
        <TextView android:textSize="10px" android:textColor="#ffb5b0c0" android:ellipsize="end" android:gravity="center" android:id="@id/callStateLabel" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:fontFamily="sans-serif" />
    </LinearLayout>

    <View android:layout_width="1px" android:layout_height="0px" android:layout_weight="1.0" />

    <ImageView android:id="@id/photo" android:layout_width="64px" android:layout_height="64px" android:src="@drawable/picture_unknown" android:scaleType="centerCrop" android:contentDescription="@string/contactPhoto" />

    <RelativeLayout android:id="@id/primary_call_banner" android:background="@android:color/transparent" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginTop="8px" style="@style/PrimaryCallInfoPrimaryCallBanner">
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="fill_parent" android:layout_height="wrap_content">
            <TextView android:textSize="19px" android:textStyle="bold" android:textColor="#fff4eff4" android:gravity="center" android:ellipsize="end" android:id="@id/name" android:layout_width="fill_parent" android:layout_height="wrap_content" android:singleLine="true" android:includeFontPadding="false" android:fontFamily="sans-serif" />
            <LinearLayout android:orientation="horizontal" android:gravity="center" android:id="@id/labelAndNumber" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px">
                <TextView android:textSize="10.5px" android:textColor="#ffb5b0c0" android:id="@id/phoneNumber" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:textDirection="ltr" android:fontFamily="sans-serif" />
                <TextView android:textSize="9.5px" android:textColor="#ff847f90" android:id="@id/label" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:layout_marginStart="5px" android:fontFamily="sans-serif" />
            </LinearLayout>
            <TextView android:textSize="11px" android:textStyle="bold" android:textColor="#ffd0bcff" android:id="@id/elapsedTime" android:visibility="invisible" android:background="@drawable/tassve_incall_timer_pill" android:paddingLeft="9px" android:paddingRight="9px" android:paddingTop="2px" android:paddingBottom="2px" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="5px" android:singleLine="true" android:includeFontPadding="false" android:fontFamily="sans-serif" />
            <TextView android:textSize="9px" android:textColor="#ff847f90" android:ellipsize="end" android:id="@id/callTypeLabel" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:maxLines="1" android:fontFamily="sans-serif" />
        </LinearLayout>
    </RelativeLayout>

    <View android:layout_width="1px" android:layout_height="0px" android:layout_weight="0.8" />
</LinearLayout>
'@

Write-Utf8Unix -Path (Join-Path $lay 'secondary_call_info.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<FrameLayout android:background="#ff1d1b24" android:paddingLeft="12px" android:paddingRight="12px" android:layout_width="fill_parent" android:layout_height="34px"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <ImageView android:id="@id/secondaryCallPhoto" android:layout_width="0px" android:layout_height="0px" android:visibility="gone" android:contentDescription="@string/onHold" />
    <View android:id="@id/dim_effect_for_secondary_photo" android:background="@android:color/transparent" android:layout_width="fill_parent" android:layout_height="fill_parent" />
    <LinearLayout android:orientation="horizontal" android:gravity="center_vertical" android:layout_width="fill_parent" android:layout_height="fill_parent">
        <TextView android:textSize="11px" android:textStyle="bold" android:textColor="#fff4eff4" android:ellipsize="end" android:id="@id/secondaryCallName" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content" android:singleLine="true" android:fontFamily="sans-serif" />
        <TextView android:textSize="9px" android:textStyle="bold" android:textColor="#ffd0bcff" android:id="@id/secondaryCallStatus" android:layout_width="wrap_content" android:layout_height="wrap_content" android:text="@string/onHold" android:singleLine="true" android:fontFamily="sans-serif" />
    </LinearLayout>
</FrameLayout>
'@

# Pixel M3 In-Call action pill grid (3 + 2 circular tonal pills with labels) + centered red Hang-up pill (#EA4335)
Write-Utf8Unix -Path (Join-Path $lay 'call_button_fragment.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:id="@id/bottomButtons" android:background="#ff121116" android:paddingLeft="12px" android:paddingRight="12px" android:paddingTop="4px" android:paddingBottom="12px" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_alignParentBottom="true"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <include android:id="@id/extraButtonRow" android:layout_width="fill_parent" android:layout_height="wrap_content" layout="@layout/extra_button_row" />

    <!-- Row 1: Keypad | Mute | Speaker -->
    <LinearLayout android:orientation="horizontal" android:gravity="center" android:layout_width="fill_parent" android:layout_height="wrap_content">
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content">
            <ToggleButton android:id="@id/dialpadButton" android:background="@drawable/btn_compound_dialpad" android:textOn="" android:textOff="" android:layout_width="36px" android:layout_height="36px" android:contentDescription="@string/onscreenShowDialpadText" />
            <TextView android:textSize="8.5px" android:textColor="#ffb5b0c0" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:text="Keypad" android:includeFontPadding="false" android:fontFamily="sans-serif" />
        </LinearLayout>
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content">
            <ImageButton android:id="@id/muteButton" android:background="@drawable/btn_fake_compound_mute" android:layout_width="36px" android:layout_height="36px" android:src="@android:color/transparent" android:contentDescription="@string/onscreenMuteText" />
            <TextView android:textSize="8.5px" android:textColor="#ffb5b0c0" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:text="Mute" android:includeFontPadding="false" android:fontFamily="sans-serif" />
        </LinearLayout>
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content">
            <FrameLayout android:background="@drawable/tassve_incall_circle_bg" android:layout_width="36px" android:layout_height="36px">
                <ImageButton android:id="@id/audioButton" android:background="@drawable/btn_compound_audio" android:layout_width="36px" android:layout_height="36px" android:src="@android:color/transparent" android:contentDescription="@string/onscreenAudioText" />
            </FrameLayout>
            <TextView android:textSize="8.5px" android:textColor="#ffb5b0c0" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:text="Speaker" android:includeFontPadding="false" android:fontFamily="sans-serif" />
        </LinearLayout>
    </LinearLayout>

    <!-- Row 2: Hold/Swap | Add/Merge -->
    <LinearLayout android:orientation="horizontal" android:gravity="center" android:layout_width="160px" android:layout_height="wrap_content" android:layout_marginTop="6px">
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content">
            <LinearLayout android:orientation="horizontal" android:gravity="center" android:layout_width="wrap_content" android:layout_height="wrap_content">
                <ImageButton android:id="@id/holdButton" android:background="@drawable/btn_fake_compound_hold" android:layout_width="36px" android:layout_height="36px" android:src="@android:color/transparent" android:contentDescription="@string/onscreenHoldText" />
                <ImageButton android:id="@id/swapButton" android:visibility="gone" android:background="@drawable/tassve_incall_circle_sel" android:layout_width="36px" android:layout_height="36px" android:src="@drawable/ic_incall_switch_holo_dark" android:scaleType="centerInside" android:contentDescription="@string/onscreenSwapCallsText" />
                <View android:id="@id/holdSwapSpacer" android:visibility="gone" android:layout_width="0px" android:layout_height="0px" />
            </LinearLayout>
            <TextView android:textSize="8.5px" android:textColor="#ffb5b0c0" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:text="Hold" android:includeFontPadding="false" android:fontFamily="sans-serif" />
        </LinearLayout>
        <LinearLayout android:orientation="vertical" android:gravity="center_horizontal" android:layout_width="0px" android:layout_weight="1.0" android:layout_height="wrap_content">
            <LinearLayout android:orientation="horizontal" android:gravity="center" android:layout_width="wrap_content" android:layout_height="wrap_content">
                <ImageButton android:id="@id/addButton" android:visibility="gone" android:background="@drawable/tassve_incall_circle_sel" android:layout_width="36px" android:layout_height="36px" android:src="@drawable/ic_add_contact_holo_dark" android:scaleType="centerInside" android:contentDescription="@string/onscreenAddCallText" />
                <ImageButton android:id="@id/mergeButton" android:visibility="gone" android:background="@drawable/tassve_incall_circle_sel" android:layout_width="36px" android:layout_height="36px" android:src="@drawable/ic_merge_holo_dark" android:scaleType="centerInside" android:contentDescription="@string/onscreenMergeCallsText" />
            </LinearLayout>
            <TextView android:textSize="8.5px" android:textColor="#ffb5b0c0" android:layout_width="wrap_content" android:layout_height="wrap_content" android:layout_marginTop="2px" android:text="Add" android:includeFontPadding="false" android:fontFamily="sans-serif" />
        </LinearLayout>
    </LinearLayout>

    <!-- Centered rounded red Hang-up pill (#EA4335) -->
    <ImageButton android:id="@id/endButton" android:layout_gravity="center_horizontal" android:background="@drawable/end_call_background" android:layout_width="78px" android:layout_height="38px" android:layout_marginTop="10px" android:src="@drawable/ic_in_call_phone_hangup" android:scaleType="centerInside" android:contentDescription="@string/onscreenEndCallText" />
</LinearLayout>
'@

Write-Utf8Unix -Path (Join-Path $lay 'dtmf_twelve_key_dialer_view.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<view android:orientation="vertical" android:id="@id/dtmf_twelve_key_dialer_view" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="fill_parent" class="com.android.incallui.DialpadFragment$DialpadSlidingLinearLayout"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <view android:orientation="vertical" android:background="#ff121116" android:paddingTop="20px" android:paddingLeft="10px" android:paddingRight="10px" android:paddingBottom="2px" android:layout_width="fill_parent" android:layout_height="fill_parent" class="com.android.incallui.DialpadFragment$HoverIgnoringLinearLayout">
        <EditText android:textSize="16px" android:textStyle="bold" android:textColor="#fff4eff4" android:gravity="center" android:id="@id/dtmfDialerField" android:background="@drawable/tassve_incall_timer_pill" android:focusableInTouchMode="false" android:clickable="false" android:layout_width="fill_parent" android:layout_height="24px" android:layout_marginBottom="4px" android:scrollHorizontally="true" android:singleLine="true" android:freezesText="true" android:includeFontPadding="false" android:fontFamily="sans-serif" android:paddingStart="10px" android:paddingEnd="10px" />
        <include layout="@layout/dialpad_incall" />
    </view>
</view>
'@

Write-Utf8Unix -Path (Join-Path $lay 'dialpad_incall.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<TableLayout android:layout_gravity="center_horizontal" android:id="@id/dialpad" android:background="#ff121116" android:layout_width="fill_parent" android:layout_height="0px" android:stretchColumns="*" android:layout_weight="1.0" android:layoutDirection="ltr"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <TableRow style="@style/InCallDialpadTableRowStyle">
        <include android:id="@id/one" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/two" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/three" layout="@layout/dialpad_key_incall" />
    </TableRow>
    <TableRow style="@style/InCallDialpadTableRowStyle">
        <include android:id="@id/four" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/five" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/six" layout="@layout/dialpad_key_incall" />
    </TableRow>
    <TableRow style="@style/InCallDialpadTableRowStyle">
        <include android:id="@id/seven" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/eight" layout="@layout/dialpad_key_incall" />
        <include android:id="@id/nine" layout="@layout/dialpad_key_incall" />
    </TableRow>
    <TableRow style="@style/InCallDialpadTableRowStyle">
        <com.android.dialer.dialpad.DialpadKeyButton android:id="@id/star" style="@style/InCallDialpadKeyButtonStyle">
            <LinearLayout style="@style/InCallDialpadKeyInternalLayoutStyle">
                <TextView android:id="@id/dialpad_key_number" style="@style/InCallDialpadKeyStarPoundStyle" />
            </LinearLayout>
        </com.android.dialer.dialpad.DialpadKeyButton>
        <include android:id="@id/zero" layout="@layout/dialpad_key_incall" />
        <com.android.dialer.dialpad.DialpadKeyButton android:id="@id/pound" style="@style/InCallDialpadKeyButtonStyle">
            <LinearLayout style="@style/InCallDialpadKeyInternalLayoutStyle">
                <TextView android:id="@id/dialpad_key_number" style="@style/InCallDialpadKeyStarPoundStyle" />
            </LinearLayout>
        </com.android.dialer.dialpad.DialpadKeyButton>
    </TableRow>
</TableLayout>
'@

Write-Utf8Unix -Path (Join-Path $lay 'dialpad_key_incall.xml') -Content @'
<?xml version="1.0" encoding="utf-8"?>
<FrameLayout style="@style/InCallDialpadKeyButtonStyle"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <LinearLayout style="@style/InCallDialpadKeyInternalLayoutStyle">
        <TextView android:id="@id/dialpad_key_number" style="@style/InCallDialpadKeyNumberStyle" />
        <TextView android:id="@id/dialpad_key_letters" style="@style/InCallDialpadKeyLettersStyle" />
    </LinearLayout>
</FrameLayout>
'@

# 6. Build resources via apktool b & repack preserving META-INF, AndroidManifest.xml, classes.dex
# Avoid apktool private-bool mismatch on AndroidManifest.xml (repack_preserve.py keeps original AndroidManifest.xml byte-for-byte)
$manifestPath = Join-Path $DecDir 'AndroidManifest.xml'
$manifestTxt = Get-Content -Path $manifestPath -Raw
if ($manifestTxt -match 'config_assistLongPressHomeEnabledDefault') {
    $manifestTxt = $manifestTxt -replace '@android:bool/config_assistLongPressHomeEnabledDefault', 'true'
    Write-Utf8Unix -Path $manifestPath -Content $manifestTxt
}
# Skip unnecessary smali reassembly (repack_preserve.py preserves original classes.dex byte-for-byte)
$smaliDir = Join-Path $DecDir 'smali'
if (Test-Path $smaliDir) { Remove-Item -Path $smaliDir -Recurse -Force }
if (Test-Path $ResApk) { Remove-Item -Path $ResApk -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $ApktoolJar b -p $FwDir -o $ResApk $DecDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $ResApk)) { throw "apktool b Dialer failed: $bOut" }
Write-Host "[M4.7D Dialer] apktool build OK"

$replaceXml = @(
    'res/layout/incall_screen.xml',
    'res/layout/call_card.xml',
    'res/layout/primary_call_info.xml',
    'res/layout/secondary_call_info.xml',
    'res/layout/call_button_fragment.xml',
    'res/layout/dtmf_twelve_key_dialer_view.xml',
    'res/layout/dialpad_incall.xml',
    'res/layout/dialpad_key_incall.xml',
    'res/drawable/btn_compound_background.xml',
    'res/drawable/btn_fake_compound_background.xml',
    'res/drawable/btn_compound_dialpad.xml',
    'res/drawable/btn_fake_compound_mute.xml',
    'res/drawable/btn_fake_compound_hold.xml',
    'res/drawable/end_call_background.xml'
) -join ','

$addNew = @(
    'res/drawable/tassve_incall_circle_bg.xml',
    'res/drawable/tassve_incall_circle_sel.xml',
    'res/drawable/tassve_incall_dtmf_key.xml',
    'res/drawable/tassve_incall_timer_pill.xml',
    'res/drawable-nodpi/tassve_ic_dialpad_on.png',
    'res/drawable-nodpi/tassve_ic_dialpad_off.png',
    'res/drawable-nodpi/tassve_ic_mute_on.png',
    'res/drawable-nodpi/tassve_ic_mute_off.png',
    'res/drawable-nodpi/tassve_ic_hold_on.png',
    'res/drawable-nodpi/tassve_ic_hold_off.png'
) -join ','

$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$rOut = (& python $RepackPy $BaseApk $ResApk $AssetsDir $OutApk "--replace-xml=$replaceXml" "--add-new=$addNew" 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE; $ErrorActionPreference = $prev
if ($rc -ne 0 -or $rOut -notmatch 'REPACK_OK') { throw "Dialer repack failed: $rOut" }
Write-Host "[M4.7D Dialer] $rOut"

if (-not $SkipDeploy) {
    . (Join-Path (Split-Path -Parent $ScriptDir) 'm3_5\_common_m3_5.ps1')
    Assert-ModSlotAllowed -AvdName $AvdName
    Enable-SystemRw -Serial $Serial
    $tmp = '/system/priv-app/Dialer.apk.m4_7d_new'
    Push-GuestFile -Serial $Serial -LocalPath $OutApk -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '/system/priv-app/Dialer.apk' && chmod 0644 '/system/priv-app/Dialer.apk' && chown root:root '/system/priv-app/Dialer.apk' && rm -f /data/dalvik-cache/*Dialer.apk@classes.dex"
    Sync-AndRemountRo -Serial $Serial
    Write-Host "[M4.7D Dialer] Deployed /system/priv-app/Dialer.apk"
}
