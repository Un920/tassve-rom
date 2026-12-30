[CmdletBinding()]
param(
    [string]$AvdName = 'tassve_kk_mod',
    [string]$Serial = 'emulator-5554'
)

$ErrorActionPreference = 'Stop'

. (Join-Path (Split-Path -Parent $PSScriptRoot) 'm3_5\_common_m3_5.ps1')
Assert-ModSlotAllowed -AvdName $AvdName

$ArtifactsDir = $script:M33ArtifactsDir
$deploy = @(
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEContacts.apk'); remote = '/system/priv-app/TassVEContacts.apk'; dex = '*TassVEContacts.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_6b\out\TassVEMessages.apk'); remote = '/system/priv-app/TassVEMessages.apk'; dex = '*TassVEMessages.apk@classes.dex' },
    @{ local = (Join-Path $ArtifactsDir 'work\m4_7d2\out\TassVEPhone.apk');   remote = '/system/priv-app/TassVEPhone.apk';    dex = '*TassVEPhone.apk@classes.dex' }
)

foreach ($f in $deploy) {
    if (-not (Test-Path $f.local)) { throw "Missing built APK: $($f.local)" }
}

Write-Host "=== [M4.7D-2] Deploying unified ContactEditor (Contacts + Messages + Phone) to $AvdName ==="
Enable-SystemRw -Serial $Serial
foreach ($f in $deploy) {
    $tmp = "$($f.remote).ce_new"
    Push-GuestFile -Serial $Serial -LocalPath $f.local -RemotePath $tmp -Mode '0644' -Owner 'root:root'
    $locSz = (Get-Item $f.local).Length
    $lsLine = (Invoke-GuestSh -Serial $Serial -Cmd "ls -l '$tmp'").Trim()
    $remSz = if ($lsLine -match '\s+(\d+)\s+\d{4}-\d{2}-\d{2}\s+') { $Matches[1] } else { '' }
    if ("$remSz" -ne "$locSz") {
        $null = Invoke-GuestSh -Serial $Serial -Cmd "rm -f '$tmp'"
        throw "$($f.remote) size mismatch: guest=$remSz host=$locSz"
    }
    $null = Invoke-GuestSh -Serial $Serial -Cmd "mv '$tmp' '$($f.remote)' && chmod 644 '$($f.remote)' && chown root:root '$($f.remote)' && rm -f /data/dalvik-cache/$($f.dex)"
    Write-Host ("  DEPLOYED {0} ({1:N0} B)" -f $f.remote, $locSz)
}
Sync-AndRemountRo -Serial $Serial

# Disable stock com.android.contacts editor/launcher activities (keep ContactsProvider 100% intact)
$disable = @(
    'com.android.contacts/.activities.PeopleActivity',
    'com.android.contacts/.activities.ContactEditorActivity',
    'com.android.contacts/.activities.ContactEditorAccountsChangedActivity',
    'com.android.contacts/.activities.ContactDetailActivity',
    'com.android.contacts/.activities.ConfirmAddDetailActivity',
    'com.android.contacts/.activities.ShowOrCreateActivity',
    'com.android.contacts/.activities.ContactSelectionActivity',
    'com.android.contacts/.quickcontact.QuickContactActivity'
)
foreach ($comp in $disable) {
    $out = (Invoke-GuestSh -Serial $Serial -Cmd "pm disable $comp 2>&1").Trim()
    Write-Host "  $comp -> $out"
}
Write-Host "=== [M4.7D-2] CONTACT EDITOR DEPLOY COMPLETE (cold reboot next) ==="
