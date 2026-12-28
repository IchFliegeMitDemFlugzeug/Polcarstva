@echo off
REM Переходим в папку, где лежит этот BAT-файл.
cd /d "%~dp0"

REM Перед запуском проверяем и при необходимости устанавливаем новую версию finalworld.
REM Скрипт пропускает установку, если текущий мир уже имеет актуальный маркер сборки.
if not exist "prepare-finalworld.ps1" (
    echo [ERROR] Не найден prepare-finalworld.ps1.
    pause
    exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -File "prepare-finalworld.ps1"
if errorlevel 1 (
    echo [ERROR] Не удалось установить finalworld.
    pause
    exit /b 1
)

REM Проверяем наличие Java в системном PATH.
where java >nul 2>nul
if errorlevel 1 (
    echo [ERROR] Java не найдена в PATH.
    echo Установите Java 25 или новее и повторите запуск.
    pause
    exit /b 1
)

REM Проверяем наличие Paper-сервера.
if not exist "paper.jar" (
    echo [ERROR] Не найден paper.jar.
    pause
    exit /b 1
)

REM Используем 6 ГБ ОЗУ по умолчанию; значение можно переопределить перед запуском.
if not defined POLCARSTVA_RAM set "POLCARSTVA_RAM=6G"

REM Показываем фактическую версию Java перед запуском.
java -version

REM Запускаем Paper без графического интерфейса.
java -Xms2G -Xmx%POLCARSTVA_RAM% -XX:+UseG1GC -jar paper.jar --world polcarstva-v2 --nogui

REM Оставляем окно открытым, чтобы увидеть причину остановки сервера.
pause
