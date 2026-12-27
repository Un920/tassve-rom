[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$backupApk = Join-Path $script:M33ArtifactsDir 'backups_m4_2\system\priv-app\SystemUI.apk'
if (-not (Test-Path $backupApk)) {
    throw "Pre-M4.2 SystemUI.apk backup missing at $backupApk"
}
$fwApk = Join-Path $script:M33ArtifactsDir 'backups_m4_1\system\framework\framework-res.apk'
if (-not (Test-Path $fwApk)) {
    throw "framework-res.apk backup missing at $fwApk"
}

$work = Join-Path $script:M33ArtifactsDir 'work\m4_2'
$fwDir = Join-Path $work 'fw'
$decDir = Join-Path $work 'dec_sysui'
$smaliDir = Join-Path $work 'smali_sysui'
$assetsSysui = Join-Path $work 'assets_sysui'
$assetsKg = Join-Path $work 'assets_kg'

New-Item -ItemType Directory -Force -Path $fwDir | Out-Null
if (-not (Test-Path (Join-Path $fwDir '1.apk'))) {
    & java -jar $script:M34bApktoolJar if $fwApk -p $fwDir 2>&1 | Out-Null
}

# 1. Generate Material Symbols & 9-patch assets deterministically
$genPy = Join-Path $PSScriptRoot 'gen_pixel_systemui_assets.py'
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$genOut = (& python $genPy $assetsSysui $assetsKg 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0 -or $genOut -notmatch 'GEN_M42_ASSETS_OK') {
    throw "M4.2 asset generation failed: $genOut"
}
Write-Host "[M4.2 SysUI] $genOut"

# 2. Fresh decode of live SystemUI.apk backup (preserves M3.4b optimizations & M4.0 compatibility)
if (Test-Path $decDir) { Remove-Item -Path $decDir -Recurse -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$dOut = (& java -jar $script:M34bApktoolJar d -f -s -p $fwDir -o $decDir $backupApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0) { throw "apktool d SystemUI.apk failed: $dOut" }

if (Test-Path $smaliDir) { Remove-Item -Path $smaliDir -Recurse -Force }
Expand-DexWithBaksmali -ArchivePath $backupApk -OutDir $smaliDir

# Copy new non-.9.png mp_ic_* icons into dec_sysui so apktool assigns resource IDs cleanly
$newIconSrc = Join-Path $assetsSysui 'res\drawable-mdpi'
$decMdpi = Join-Path $decDir 'res\drawable-mdpi'
Get-ChildItem $newIconSrc -Filter 'mp_ic_*.png' | ForEach-Object {
    Copy-Item -Path $_.FullName -Destination (Join-Path $decMdpi $_.Name) -Force
}

# 4. Add custom IDs (mp_qs_host, mp_footer_host)
$idsPath = Join-Path $decDir 'res\values\ids.xml'
$idsTxt = Get-Content -Path $idsPath -Raw
if ($idsTxt -notmatch 'mp_qs_host') {
    $idsTxt = $idsTxt -replace '</resources>', "    <item type=`"id`" name=`"mp_qs_host`" />`n    <item type=`"id`" name=`"mp_footer_host`" />`n</resources>"
    Write-UnixFile -Path $idsPath -Content $idsTxt
}

# 5. Add crisp rounded XML shape cards + selector for notifications & Recents (resolution-independent, zero black borders!)
$cardNormalXml = @'
<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="6.0dip" android:right="6.0dip" android:top="2.0dip" android:bottom="2.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff1d1b24" />
            <corners android:radius="14.0dip" />
            <stroke android:width="1.0dip" android:color="#ff3a3746" />
        </shape>
    </item>
</layer-list>
'@
$cardPressedXml = @'
<?xml version="1.0" encoding="utf-8"?>
<layer-list xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:left="6.0dip" android:right="6.0dip" android:top="2.0dip" android:bottom="2.0dip">
        <shape android:shape="rectangle">
            <solid android:color="#ff2b2933" />
            <corners android:radius="14.0dip" />
            <stroke android:width="1.0dip" android:color="#ffd0bcff" />
        </shape>
    </item>
</layer-list>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\drawable\mp_notif_card.xml') -Content $cardNormalXml
Write-UnixFile -Path (Join-Path $decDir 'res\drawable\mp_notif_card_pressed.xml') -Content $cardPressedXml
$selXml = @'
<?xml version="1.0" encoding="utf-8"?>
<selector xmlns:android="http://schemas.android.com/apk/res/android">
    <item android:state_pressed="true" android:drawable="@drawable/mp_notif_card_pressed" />
    <item android:drawable="@drawable/mp_notif_card" />
</selector>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\drawable\mp_notif_card_sel.xml') -Content $selXml
Write-UnixFile -Path (Join-Path $decDir 'res\drawable\notification_row_legacy_bg.xml') -Content $selXml

# 6. Patch status_bar_expanded.xml (pure OLED #000000, compact header, mp_qs_host, rounded notifications, mp_footer_host)
$expandedXml = @'
<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.phone.NotificationPanelView android:id="@id/notification_panel" android:background="#ff000000" android:paddingTop="@dimen/notification_panel_padding_top" android:layout_width="0.0dip" android:layout_height="wrap_content" android:layout_marginStart="@dimen/notification_panel_margin_left"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <View android:id="@id/handle" android:background="@drawable/status_bar_close" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="@dimen/close_handle_height" />
    <include android:layout_gravity="bottom" android:layout_width="fill_parent" android:layout_height="1.0dip" android:visibility="gone" layout="@layout/carrier_label" />
    <LinearLayout android:orientation="vertical" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginBottom="@dimen/close_handle_underlap" android:animateLayoutChanges="false">
        <include android:layout_width="fill_parent" android:layout_height="@dimen/notification_panel_header_height" layout="@layout/status_bar_expanded_header" />
        <TextView android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Network.EmergencyOnly" android:gravity="center" android:id="@id/emergency_calls_only" android:padding="4.0dip" android:visibility="gone" android:layout_width="fill_parent" android:layout_height="wrap_content" />
        <LinearLayout android:orientation="vertical" android:id="@id/mp_qs_host" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="wrap_content" />
        <FrameLayout android:layout_width="fill_parent" android:layout_height="0.0dip" android:layout_weight="1.0">
            <ViewStub android:id="@id/flip_settings_stub" android:visibility="gone" android:layout="@layout/flip_settings" android:layout_width="fill_parent" android:layout_height="wrap_content" />
            <ScrollView android:id="@id/scroll" android:fadingEdge="none" android:layout_width="fill_parent" android:layout_height="wrap_content" android:overScrollMode="ifContentScrolls">
                <com.android.systemui.statusbar.policy.NotificationRowLayout android:id="@id/latestItems" android:paddingTop="2.0dip" android:paddingBottom="4.0dip" android:layout_width="fill_parent" android:layout_height="wrap_content" systemui:rowHeight="@dimen/notification_row_min_height" />
            </ScrollView>
        </FrameLayout>
        <LinearLayout android:orientation="horizontal" android:id="@id/mp_footer_host" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="wrap_content" />
    </LinearLayout>
</com.android.systemui.statusbar.phone.NotificationPanelView>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\layout\status_bar_expanded.xml') -Content $expandedXml

# 7. Patch status_bar_expanded_header.xml (compact 40dp OLED header, crisp Plus Jakarta Sans clock + date; keep stock IDs GONE to avoid NPE)
$headerXml = @'
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout android:gravity="center_vertical" android:orientation="horizontal" android:id="@id/header" android:background="#ff000000" android:layout_width="fill_parent" android:layout_height="@dimen/notification_panel_header_height" android:baselineAligned="false" android:paddingStart="12.0dip" android:paddingEnd="10.0dip"
  xmlns:android="http://schemas.android.com/apk/res/android"
  xmlns:systemui="http://schemas.android.com/apk/res/com.android.systemui">
    <RelativeLayout android:enabled="false" android:id="@id/datetime" android:layout_width="wrap_content" android:layout_height="fill_parent">
        <com.android.systemui.statusbar.policy.Clock android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Clock" android:id="@id/clock" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:layout_centerVertical="true" android:layout_marginEnd="8.0dip" />
        <com.android.systemui.statusbar.policy.DateView android:textAppearance="@style/TextAppearance.StatusBar.Expanded.Date" android:id="@id/date" android:layout_width="wrap_content" android:layout_height="wrap_content" android:singleLine="true" android:layout_alignBaseline="@id/clock" android:layout_toEndOf="@id/clock" />
    </RelativeLayout>
    <Space android:layout_width="0.0dip" android:layout_height="0.0dip" android:layout_weight="1.0" />
    <TextView android:textSize="10.0dip" android:textColor="#ff847f90" android:layout_gravity="center_vertical" android:id="@id/header_debug_info" android:visibility="gone" android:layout_width="wrap_content" android:layout_height="wrap_content" />
    <ImageView android:id="@id/clear_all_button" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notify_clear" android:contentDescription="@string/accessibility_clear_all" />
    <FrameLayout android:id="@id/settings_button_holder" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip">
        <ImageView android:id="@id/settings_button" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notify_settings" android:contentDescription="@string/accessibility_desc_quick_settings" />
        <ImageView android:id="@id/notification_button" android:visibility="gone" android:layout_width="1.0dip" android:layout_height="1.0dip" android:src="@drawable/ic_notifications" android:contentDescription="@string/accessibility_notifications_button" />
    </FrameLayout>
</LinearLayout>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\layout\status_bar_expanded_header.xml') -Content $headerXml

# 8. Rounded notification cards + clear adaptive wrapper background
$rowXml = @'
<?xml version="1.0" encoding="utf-8"?>
<com.android.systemui.statusbar.ExpandableNotificationRow android:layout_width="fill_parent" android:layout_height="wrap_content"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <View android:layout_gravity="center|top" android:id="@id/top_glow" android:background="@drawable/top_divider_glow" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="2.0dip" android:alpha="0.0" />
    <Button android:gravity="end" android:id="@id/veto" android:background="@null" android:layout_width="48.0dip" android:layout_height="fill_parent" android:paddingStart="8.0dip" android:paddingEnd="8.0dip" android:layout_marginEnd="-80.0dip" />
    <com.android.systemui.statusbar.LatestItemView android:id="@id/content" android:background="@drawable/mp_notif_card_sel" android:focusable="true" android:clickable="true" android:layout_width="fill_parent" android:layout_height="wrap_content" android:layout_marginTop="3.0dip" android:layout_marginBottom="3.0dip">
        <com.android.internal.widget.SizeAdaptiveLayout android:id="@id/adaptive" android:layout_width="fill_parent" android:layout_height="wrap_content" />
    </com.android.systemui.statusbar.LatestItemView>
    <View android:layout_gravity="center|bottom" android:id="@id/bottom_glow" android:background="@drawable/bottom_divider_glow" android:visibility="invisible" android:layout_width="fill_parent" android:layout_height="2.0dip" android:alpha="0.0" />
    <TextView android:textSize="9.0dip" android:textStyle="bold" android:textColor="#ff00a040" android:layout_gravity="end|bottom" android:id="@id/debug_info" android:padding="2.0dip" android:visibility="invisible" android:layout_width="wrap_content" android:layout_height="wrap_content" android:fontFamily="sans-serif-condensed" />
</com.android.systemui.statusbar.ExpandableNotificationRow>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\layout\status_bar_notification_row.xml') -Content $rowXml

$adaptPath = Join-Path $decDir 'res\layout\notification_adaptive_wrapper.xml'
$adaptTxt = (Get-Content -Path $adaptPath -Raw) -replace 'android:background="@android:color/background_dark"', 'android:background="@null"'
Write-UnixFile -Path $adaptPath -Content $adaptTxt

# 9. Restyle Recents (dark scrim + rounded card framing; STRICTLY preserves M3.4b 120x100dp thumbnails!)
$recBgXml = @'
<?xml version="1.0" encoding="utf-8"?>
<shape xmlns:android="http://schemas.android.com/apk/res/android">
    <solid android:color="#d808080c" />
</shape>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\drawable\status_bar_recents_background.xml') -Content $recBgXml

$recItemXml = @'
<?xml version="1.0" encoding="utf-8"?>
<FrameLayout android:paddingTop="4.0dip" android:paddingBottom="4.0dip" android:paddingStart="8.0dip" android:paddingEnd="8.0dip" android:clipChildren="false" android:layout_width="fill_parent" android:layout_height="wrap_content" android:importantForAccessibility="no"
  xmlns:android="http://schemas.android.com/apk/res/android">
    <RelativeLayout android:layout_gravity="center_horizontal" android:id="@id/recent_item" android:background="@drawable/mp_notif_card_sel" android:padding="12.0dip" android:clipChildren="false" android:layout_width="fill_parent" android:layout_height="wrap_content">
        <ImageView android:id="@id/app_icon" android:visibility="invisible" android:layout_width="32.0dip" android:layout_height="32.0dip" android:scaleType="centerInside" android:adjustViewBounds="true" android:maxWidth="32.0dip" android:maxHeight="32.0dip" android:layout_alignParentStart="true" android:layout_alignParentTop="true" android:layout_marginStart="4.0dip" android:layout_marginTop="4.0dip" />
        <TextView android:textSize="13.0dip" android:textStyle="bold" android:textColor="#fff4eff4" android:ellipsize="marquee" android:id="@id/app_label" android:fadingEdge="horizontal" android:fadingEdgeLength="@dimen/status_bar_recents_text_fading_edge_length" android:layout_width="112.0dip" android:layout_height="wrap_content" android:scrollHorizontally="true" android:singleLine="true" android:layout_below="@id/app_icon" android:importantForAccessibility="no" android:textAlignment="viewStart" android:layout_marginTop="6.0dip" android:layout_marginStart="4.0dip" android:layout_alignParentStart="true" />
        <View android:id="@id/recents_callout_line" android:background="#ff3a3746" android:layout_width="112.0dip" android:layout_height="1.0dip" android:layout_marginTop="4.0dip" android:layout_below="@id/app_label" android:layout_marginStart="4.0dip" android:layout_alignParentStart="true" />
        <TextView android:textSize="10.0dip" android:textColor="#ffb5b0c0" android:ellipsize="marquee" android:id="@id/app_description" android:fadingEdge="horizontal" android:fadingEdgeLength="@dimen/status_bar_recents_text_fading_edge_length" android:layout_width="112.0dip" android:layout_height="wrap_content" android:layout_marginTop="3.0dip" android:scrollHorizontally="true" android:singleLine="true" android:layout_below="@id/recents_callout_line" android:textAlignment="viewStart" android:layout_marginStart="4.0dip" android:layout_alignParentStart="true" />
        <FrameLayout android:id="@id/app_thumbnail" android:background="@drawable/recents_thumbnail_bg" android:visibility="invisible" android:layout_width="wrap_content" android:layout_height="wrap_content" android:foreground="@drawable/recents_thumbnail_fg" android:layout_alignParentTop="true" android:layout_alignParentEnd="true" android:layout_marginEnd="2.0dip">
            <ImageView android:id="@id/app_thumbnail_image" android:layout_width="@dimen/status_bar_recents_thumbnail_width" android:layout_height="@dimen/status_bar_recents_thumbnail_height" />
        </FrameLayout>
    </RelativeLayout>
</FrameLayout>
'@
Write-UnixFile -Path (Join-Path $decDir 'res\layout\status_bar_recent_item.xml') -Content $recItemXml

# 10. Tune dimens, colors, and styles (compact 40dp header, 6dp card gap, crisp Plus Jakarta Sans sizes)
$dimPath = Join-Path $decDir 'res\values\dimens.xml'
$dimTxt = Get-Content -Path $dimPath -Raw
$dimTxt = $dimTxt -replace '<dimen name="notification_panel_header_height">48.0dip</dimen>', '<dimen name="notification_panel_header_height">40.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="notification_divider_height">3.0dip</dimen>', '<dimen name="notification_divider_height">6.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="close_handle_underlap">32.0dip</dimen>', '<dimen name="close_handle_underlap">24.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="close_handle_height">36.0dip</dimen>', '<dimen name="close_handle_height">26.0dip</dimen>'
$dimTxt = $dimTxt -replace '<dimen name="status_bar_recents_item_padding">0.0dip</dimen>', '<dimen name="status_bar_recents_item_padding">4.0dip</dimen>'
Write-UnixFile -Path $dimPath -Content $dimTxt

$colPath = Join-Path $decDir 'res\values\colors.xml'
$colTxt = Get-Content -Path $colPath -Raw
$colTxt = $colTxt -replace '<color name="notification_panel_scrim_color">#[0-9a-fA-F]+</color>', '<color name="notification_panel_scrim_color">#cc000000</color>'
$colTxt = $colTxt -replace '<color name="status_bar_recents_app_label_color">#[0-9a-fA-F]+</color>', '<color name="status_bar_recents_app_label_color">#fff4eff4</color>'
$colTxt = $colTxt -replace '<color name="batterymeter_frame_color">#[0-9a-fA-F]+</color>', '<color name="batterymeter_frame_color">#70ffffff</color>'
Write-UnixFile -Path $colPath -Content $colTxt

$styPath = Join-Path $decDir 'res\values\styles.xml'
$styTxt = Get-Content -Path $styPath -Raw
$styTxt = $styTxt -replace '(?s)(<style name="TextAppearance\.StatusBar\.Expanded\.Clock".*?<item name="android:textSize">)32\.0dip(</item>.*?<item name="android:textStyle">)normal(</item>.*?<item name="android:fontFamily">)sans-serif-light(</item>)', '${1}22.0dip${2}bold${3}sans-serif${4}'
$styTxt = $styTxt -replace '(?s)(<style name="TextAppearance\.StatusBar\.Expanded\.Date".*?<item name="android:textSize">)12\.0dip(</item>.*?<item name="android:textColor">)#ffcccccc(</item>)', '${1}11.0dip${2}#ffb5b0c0${3}'
$styTxt = $styTxt -replace '(?s)(<style name="TextAppearance\.StatusBar\.Clock".*?<item name="android:textSize">)16\.0dip(</item>)', '${1}14.0dip${2}'
Write-UnixFile -Path $styPath -Content $styTxt

# 11. Patch PhoneStatusBar.smali (4 minimal clean hooks -> MiniPixelController)
$psbPath = Join-Path $smaliDir 'com\android\systemui\statusbar\phone\PhoneStatusBar.smali'
$psbTxt = Get-Content -Path $psbPath -Raw

# Hook 0: make mNotificationPanel & mClearButton public for com.android.systemui.tassve.MiniPixelController
$psbTxt = $psbTxt -replace '\.field mNotificationPanel:', '.field public mNotificationPanel:'
$psbTxt = $psbTxt -replace '\.field mClearButton:', '.field public mClearButton:'

# Hook A: attach() in makeStatusBarView() right before returning mStatusBarView
$hookA_target = "    invoke-direct {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->resetUserSetupObserver()V`r`n`r`n    .line 651"
if ($psbTxt -notmatch 'resetUserSetupObserver\(\)V\s+\.line 651') {
    throw "Hook A anchor not found in PhoneStatusBar.smali"
}
$psbTxt = $psbTxt -replace '(invoke-direct \{p0\}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->resetUserSetupObserver\(\)V\s+)(\.line 651)', "`$1invoke-static {p0}, Lcom/android/systemui/tassve/MiniPixelController;->attach(Lcom/android/systemui/statusbar/phone/PhoneStatusBar;)V`n`n    `$2"

# Hook B: animateExpandSettingsPanel() expands panel + Stage 2
$psbTxt = $psbTxt -replace '(?s)(\.method public animateExpandSettingsPanel\(\)V\s+\.registers 2\s+).*?(\.end method)', @'
.method public animateExpandSettingsPanel()V
    .registers 2
    invoke-virtual {p0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->panelsEnabled()Z
    move-result v0
    if-eqz v0, :cond_ret
    iget-object v0, p0, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->mNotificationPanel:Lcom/android/systemui/statusbar/phone/NotificationPanelView;
    if-eqz v0, :cond_ret
    invoke-virtual {v0}, Lcom/android/systemui/statusbar/phone/NotificationPanelView;->expand()V
    const/4 v0, 0x1
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V
    :cond_ret
    return-void
.end method
'@

# Hook C: flipToSettings() & switchToSettings() toggle/expand Stage 2 instead of legacy 3x3 grid
$psbTxt = $psbTxt -replace '(?s)(\.method public flipToSettings\(\)V\s+\.registers \d+\s+).*?(\.end method)', @'
.method public flipToSettings()V
    .registers 2
    const/4 v0, 0x1
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V
    return-void
.end method
'@
$psbTxt = $psbTxt -replace '(?s)(\.method public switchToSettings\(\)V\s+\.registers \d+\s+).*?(\.end method)', @'
.method public switchToSettings()V
    .registers 2
    const/4 v0, 0x1
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V
    return-void
.end method
'@

# Hook D: animateCollapsePanels() resets Stage 2 -> Stage 1
$psbTxt = $psbTxt -replace '(?s)\.method public animateCollapsePanels\(\)V\s+\.registers 2.*?\.end method', @'
.method public animateCollapsePanels()V
    .registers 2
    const/4 v0, 0x0
    invoke-static {v0}, Lcom/android/systemui/tassve/MiniPixelController;->setExpanded(Z)V
    const/4 v0, 0x0
    invoke-virtual {p0, v0}, Lcom/android/systemui/statusbar/phone/PhoneStatusBar;->animateCollapsePanels(I)V
    return-void
.end method
'@

Write-UnixFile -Path $psbPath -Content $psbTxt

# 12. Copy MiniPixel* Smali classes into smali_sysui
$dstPkg = Join-Path $smaliDir 'com\android\systemui\tassve'
New-Item -ItemType Directory -Force -Path $dstPkg | Out-Null
Copy-Item -Path (Join-Path $PSScriptRoot 'smali_src\com\android\systemui\tassve\*.smali') -Destination $dstPkg -Force

# 13. Build classes.dex + resources APK
$newDex = Join-Path $work 'sysui_classes.dex'
Build-DexWithSmali -SmaliDir $smaliDir -OutDex $newDex

$resApk = Join-Path $work 'sysui_res.apk'
if (Test-Path $resApk) { Remove-Item -Path $resApk -Force }
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$bOut = (& java -jar $script:M34bApktoolJar b -p $fwDir -o $resApk $decDir 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0 -or -not (Test-Path $resApk)) {
    throw "apktool b SystemUI failed: $bOut"
}
Write-Host "[M4.2 SysUI] apktool b OK"

# 14. Clean-repack preserving original META-INF + AndroidManifest.xml + ZIP_STORED 4B-aligned resources.arsc
$cleanApk = Join-Path $work 'SystemUI_clean.apk'
Repack-M35ApkClean -BaseApk $backupApk -NewDex $newDex -NewResourcesApk $resApk -OutApk $cleanApk | Out-Host

# 15. Inject compiled binary .9.png + refreshed status bar PNGs directly (preserves exact npTc chunks!)
$finalApk = Join-Path $work 'SystemUI_m4_2.apk'
$injectPy = Join-Path $work '_inject_sysui.py'
$pyCode = @'
import os, struct, sys, zipfile
base_apk, assets_dir, out_apk = sys.argv[1], sys.argv[2], sys.argv[3]
repl = {}
for root, _, files in os.walk(assets_dir):
    for fn in files:
        full = os.path.join(root, fn)
        rel = os.path.relpath(full, assets_dir).replace(os.sep, '/')
        if fn in ('mp_notif_card.9.png', 'mp_notif_card_pressed.9.png'):
            continue
        repl[rel] = open(full, 'rb').read()

def pad4(fp, nb):
    rem = (fp.tell() + 30 + len(nb)) % 4
    return b'' if rem == 0 else b'\x00' * (4 - rem)

replaced = 0
with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(out_apk, 'w') as zout:
    for item in zin.infolist():
        name = item.filename
        data = repl[name] if name in repl else zin.read(name)
        if name in repl: replaced += 1
        zi = zipfile.ZipInfo(filename=name, date_time=item.date_time)
        zi.compress_type = zipfile.ZIP_STORED if (name == 'resources.arsc' or item.compress_type == zipfile.ZIP_STORED) else item.compress_type
        zi.external_attr = item.external_attr
        zi.create_system = item.create_system
        zi.flag_bits = item.flag_bits & ~0x8
        zi.extra = b''
        if zi.compress_type == zipfile.ZIP_STORED and (name == 'resources.arsc' or name.endswith('.png')):
            zi.extra = pad4(zout.fp, name.encode('utf-8'))
        zout.writestr(zi, data)

with zipfile.ZipFile(out_apk, 'r') as zchk:
    info = zchk.getinfo('resources.arsc')
    with open(out_apk, 'rb') as fp:
        fp.seek(info.header_offset + 26)
        fl, el = struct.unpack('<HH', fp.read(4))
        off = info.header_offset + 30 + fl + el
    assert info.compress_type == zipfile.ZIP_STORED and off % 4 == 0
    print(f'SYSUI_INJECT_OK replaced={replaced}/{len(repl)} size_b={os.path.getsize(out_apk)} arsc_mod4={off%4}')
'@
Write-UnixFile -Path $injectPy -Content $pyCode
$prev = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
$iOut = (& python $injectPy $cleanApk $assetsSysui $finalApk 2>&1 | Out-String).Trim()
$rc = $LASTEXITCODE
$ErrorActionPreference = $prev
if ($rc -ne 0 -or $iOut -notmatch 'SYSUI_INJECT_OK') { throw "SystemUI PNG injection failed: $iOut" }
Write-Host "[M4.2 SysUI] $iOut"

# 16. Deploy atomically + clear SystemUI dalvik-cache entry
Enable-SystemRw -Serial $Serial
$tmpRemote = '/system/priv-app/SystemUI.apk.m4_2_new'
$targetRemote = '/system/priv-app/SystemUI.apk'
Push-GuestFile -Serial $Serial -LocalPath $finalApk -RemotePath $tmpRemote -Mode '0644' -Owner 'root:root'
$lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmpRemote'").Trim()
$remoteSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
$localSz = (Get-Item -Path $finalApk).Length
if ("$remoteSz" -ne "$localSz") {
    $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmpRemote'"
    throw "SystemUI size mismatch: guest=$remoteSz host=$localSz"
}
$null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmpRemote' '$targetRemote' && chmod 0644 '$targetRemote' && chown root:root '$targetRemote' && rm -f /data/dalvik-cache/*SystemUI.apk@classes.dex"
Sync-AndRemountRo -Serial $Serial
Write-Host "[M4.2 SysUI] Deployed SystemUI.apk ($localSz B). Cold reboot required."
