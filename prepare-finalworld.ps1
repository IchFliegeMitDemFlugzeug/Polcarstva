# Install the private build separately so the previous world stays intact.
$ErrorActionPreference = 'Stop'
$Build = 'polcarstva-v2'
$Target = Join-Path $PSScriptRoot $Build
function Confirm-Map($Folder) {
    # Never overwrite saves on a missing or unexpected marker.
    if ((Get-Content -LiteralPath (Join-Path $Folder '.polcarstva_build') -Raw).Trim() -ne $Build) { throw 'Unexpected world version' }
    foreach ($File in @('level.dat','dimensions/minecraft/overworld/data/minecraft/world_gen_settings.dat','dimensions/minecraft/overworld/region/r.0.0.mca')) {
        if (!(Test-Path -LiteralPath (Join-Path $Folder $File) -PathType Leaf)) { throw "Missing $File" }
    }
}
if (Test-Path -LiteralPath $Target) {
    Confirm-Map $Target
    exit 0
}
# Accept the original archive beside start.bat or in Downloads.
$Zip = Join-Path $PSScriptRoot "$Build.zip"
if (!(Test-Path -LiteralPath $Zip)) { $Zip = Join-Path $env:USERPROFILE "Downloads\$Build.zip" }
if (!(Test-Path -LiteralPath $Zip)) { throw 'Place polcarstva-v2.zip next to start.bat. See docs/MAP_LAYOUT.md' }
if ((Get-FileHash -LiteralPath $Zip -Algorithm SHA256).Hash -ne '51c0ac866c3e45054a26645e225559adac871216d3a4dcef683731bd7bb88d71') { throw 'Wrong or damaged archive' }
# Validate before moving into the server folder.
$Stage = Join-Path $PSScriptRoot ('.map-' + [guid]::NewGuid().ToString())
Expand-Archive -LiteralPath $Zip -DestinationPath $Stage
$Source = Join-Path $Stage 'finalworld'
Confirm-Map $Source
[IO.Directory]::Move($Source,$Target)
[IO.Directory]::Delete($Stage)
Write-Host "Installed $Build"
