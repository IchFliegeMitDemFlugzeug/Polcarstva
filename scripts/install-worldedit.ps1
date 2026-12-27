# Создаём папку plugins, если её ещё нет.
New-Item -ItemType Directory -Force -Path ".\\plugins" | Out-Null

# Задаём официальный URL сборки WorldEdit для Bukkit/Paper и Minecraft 26.3.
$url = "https://ci.enginehub.org/repository/download/bt10/30226:id/worldedit-bukkit-7.4.6-SNAPSHOT-dist.jar?branch=fix/work-around-mc-DFU-bug&guest=1"

# Задаём путь, куда будет сохранён плагин.
$out = ".\\plugins\\worldedit-bukkit.jar"

# Скачиваем плагин.
Invoke-WebRequest -Uri $url -OutFile $out

# Сообщаем об успешной установке.
Write-Host "WorldEdit установлен в $out. Перезапустите Paper-сервер."
