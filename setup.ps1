# The server always starts an installed save without replacing player progress.
$ErrorActionPreference = 'Stop'
$Name = 'polcarstva-v3'
$World = Join-Path $PSScriptRoot $Name
$Package = Join-Path $PSScriptRoot 'v3-package'
function Test-QuestWorld([string]$Path) {
    foreach ($Part in @('.polcarstva_build','level.dat','dimensions/minecraft/overworld/data/minecraft/world_gen_settings.dat','dimensions/minecraft/overworld/region/r.-1.-1.mca','dimensions/minecraft/overworld/region/r.0.5.mca')) {
        if (-not (Test-Path -LiteralPath (Join-Path $Path $Part) -PathType Leaf)) { throw "Missing $Part. Existing save left intact." }
    }
    if ((Get-Content -LiteralPath (Join-Path $Path '.polcarstva_build') -Raw).Trim() -ne $Name) { throw 'Unexpected world version.' }
}
if (-not (Test-Path -LiteralPath (Join-Path $PSScriptRoot 'plugins/PolcarstvaSky.jar') -PathType Leaf)) { throw 'Missing sky plugin. Finish GitHub Desktop sync.' }
if (Test-Path -LiteralPath $World) {
    Test-QuestWorld $World
    exit 0
}
# Assemble the release locally. No external downloads are needed.
$Stage = Join-Path $PSScriptRoot ('.v3-install-' + [guid]::NewGuid().ToString('N'))
[void][System.IO.Directory]::CreateDirectory($Stage)
try {
    $Zip = Join-Path $Stage 'release.zip'
    $Stream = [System.IO.File]::Open($Zip,[System.IO.FileMode]::CreateNew)
    try {
        for ($i=0; $i -lt 51; $i++) {
            $File = Join-Path $Package ('v3.zip.part{0:D3}' -f $i)
            $InputFile = [System.IO.File]::OpenRead($File)
            try { $InputFile.CopyTo($Stream) } finally { $InputFile.Dispose() }
        }
    } finally { $Stream.Dispose() }
    if ((Get-FileHash -LiteralPath $Zip -Algorithm SHA256).Hash -ne '857e0112574000f4c5b1020875f4da51878b50efef27c0676f7cd99e468a469c') { throw 'Invalid release. Finish GitHub Desktop sync.' }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::ExtractToDirectory($Zip,$Stage)
    $Ready = Join-Path $Stage $Name
    # Recover unchanged city chunks locally from the archive already used by v2.
    $OldZip = Join-Path $PSScriptRoot 'polcarstva-v2.zip'
    if ((Get-FileHash -LiteralPath $OldZip -Algorithm SHA256).Hash -ne '51c0ac866c3e45054a26645e225559adac871216d3a4dcef683731bd7bb88d71') { throw 'Check the original polcarstva-v2.zip in the repository.' }
    $Old = Join-Path $Stage 'original'
    [System.IO.Compression.ZipFile]::ExtractToDirectory($OldZip,$Old)
    $Plan = Get-Content -LiteralPath (Join-Path $Stage 'restore.json') -Raw | ConvertFrom-Json
    foreach ($Region in $Plan) {
        $Relative = 'dimensions/minecraft/overworld/' + $Region.path
        $FilePath = Join-Path $Ready $Relative
        $Prior = [System.IO.File]::ReadAllBytes((Join-Path (Join-Path $Old 'finalworld') $Relative))
        $Updated = [System.IO.File]::ReadAllBytes($FilePath)
        foreach ($Chunk in $Region.copies) {
            [System.Buffer]::BlockCopy($Prior, [int]$Chunk[0], $Updated, [int]$Chunk[1], [int]$Chunk[2])
        }
        [System.IO.File]::WriteAllBytes($FilePath,$Updated)
        if ((Get-FileHash -LiteralPath $FilePath -Algorithm SHA256).Hash -ne $Region.sha) { throw "Region check failed: $Relative" }
    }
    Test-QuestWorld $Ready
    [System.IO.Directory]::Move($Ready,$World)
    Write-Host 'Polcarstva v3 installed.'
} finally {
    # Never remove either world. Only this invocation's temporary folder is used.
    if ([System.IO.Directory]::Exists($Stage)) { [System.IO.Directory]::Delete($Stage,$true) }
}
