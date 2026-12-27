# Проверяем наличие Java в PATH.
java -version

# Проверяем наличие основного Paper-файла.
if (-not (Test-Path ".\\paper.jar")) {
    Write-Error "Не найден paper.jar. Запустите скрипт из корня Polcarstva."
    exit 1
}

# Проверяем наличие мира, который указан в server.properties.
if (-not (Test-Path ".\\testworld\\level.dat")) {
    Write-Error "Не найден testworld/level.dat."
    exit 1
}

# Выводим итоговое сообщение после успешной проверки.
Write-Host "Установка выглядит готовой. Можно запускать start.bat."
