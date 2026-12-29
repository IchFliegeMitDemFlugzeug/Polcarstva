# Проверка актуальной сборки. Запускать из каталога репозитория.
$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
java -version
if ($LASTEXITCODE -ne 0) { throw 'Java 25 is required.' }
foreach ($File in @('paper.jar','setup.ps1','polcarstva-v2.zip','plugins/PolcarstvaSky.jar')) {
    if (-not (Test-Path -LiteralPath $File -PathType Leaf)) { throw "Missing $File" }
}
for ($i=0; $i -lt 51; $i++) {
    $File = Join-Path 'v3-package' ('v3.zip.part{0:D3}' -f $i)
    if (-not (Test-Path -LiteralPath $File -PathType Leaf)) { throw "Missing $File" }
}
Write-Host 'v3 package present. start.bat will validate the archive and install the world if necessary.'
