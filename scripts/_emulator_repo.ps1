# Resolves emulator lifecycle scripts (launch_emu.ps1, stop_emu.ps1, checkpoint_avd.ps1) from the
# companion repo https://github.com/Un920/tassve-emulator checked out as a sibling directory.
# Search order: -EmulatorRepoDir / $env:TASSVE_EMULATOR_REPO, ..\tassve-emulator, ..\tassve-workbench.

function Resolve-EmulatorScript {
    param(
        [Parameter(Mandatory = $true)][string]$Name,
        [string]$EmulatorRepoDir
    )

    $romRoot = Split-Path -Parent $PSScriptRoot
    $parent = Split-Path -Parent $romRoot
    $roots = @()
    if ($EmulatorRepoDir) { $roots += $EmulatorRepoDir }
    if ($env:TASSVE_EMULATOR_REPO) { $roots += $env:TASSVE_EMULATOR_REPO }
    $roots += (Join-Path $parent 'tassve-emulator')
    $roots += (Join-Path $parent 'tassve-workbench')

    foreach ($root in $roots) {
        $candidate = Join-Path $root "scripts\$Name"
        if (Test-Path -LiteralPath $candidate) { return (Resolve-Path -LiteralPath $candidate).Path }
    }
    throw "Cannot find emulator script '$Name'. Clone https://github.com/Un920/tassve-emulator next to this repo or pass -EmulatorRepoDir."
}