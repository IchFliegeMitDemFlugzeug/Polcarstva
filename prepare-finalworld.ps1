# Этот файл вызывается start.bat перед запуском сервера.
# Он собирает архив мира из небольших частей GitHub и устанавливает его
# только если в текущей папке ещё нет именно этой версии мира.
$ErrorActionPreference = 'Stop'

$Root = Split-Path -Parent $MyInvocation.MyCommand.Path
$Target = Join-Path $Root 'finalworld'
$ExpectedBuild = '2026-12-28-v1'
$Marker = Join-Path $Target '.polcarstva_build'

if (Test-Path -LiteralPath $Marker) {
    $CurrentBuild = (Get-Content -LiteralPath $Marker -Raw).Trim()
    if ($CurrentBuild -eq $ExpectedBuild) {
        Write-Host "Мир Polcarstva уже установлен: $ExpectedBuild"
        exit 0
    }
}

$PartsDirectory = Join-Path $Root 'world-package'
$PartFiles = @(Get-ChildItem -LiteralPath $PartsDirectory -Filter '*.part*' -File | Sort-Object Name)
if ($PartFiles.Count -eq 0) {
    throw "Не найдены части архива мира: $PartsDirectory"
}

$Archive = Join-Path $Root '.polcarstva-final-world.zip'
$OutputStream = [System.IO.File]::Create($Archive)
try {
    foreach ($Part in $PartFiles) {
        $Bytes = [System.IO.File]::ReadAllBytes($Part.FullName)
        $OutputStream.Write($Bytes, 0, $Bytes.Length)
    }
}
finally {
    $OutputStream.Dispose()
}

$Staging = Join-Path $Root '.polcarstva-world-staging'
if (Test-Path -LiteralPath $Staging) {
    Remove-Item -LiteralPath $Staging -Recurse -Force
}
Expand-Archive -LiteralPath $Archive -DestinationPath $Staging -Force
$NewWorld = Join-Path $Staging 'finalworld'
if (-not (Test-Path -LiteralPath (Join-Path $NewWorld 'level.dat'))) {
    throw "В собранном архиве отсутствует finalworld/level.dat"
}

if (Test-Path -LiteralPath $Target) {
    Remove-Item -LiteralPath $Target -Recurse -Force
}
Move-Item -LiteralPath $NewWorld -Destination $Target
Remove-Item -LiteralPath $Staging -Recurse -Force
Remove-Item -LiteralPath $Archive -Force
Write-Host "Установлен новый мир Polcarstva: $ExpectedBuild"
