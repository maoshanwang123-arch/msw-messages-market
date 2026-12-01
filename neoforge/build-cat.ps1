$ErrorActionPreference = 'Continue'
$proj  = "C:\Users\small\Doubao\chats\2026-11-27\new-chat-1\catmarket-mod-neoforge"
$stock = "C:\Users\small\Doubao\chats\2026-11-27\new-chat-1\stockmarket-mod-neoforge"
$bt    = "C:\Users\small\AppData\Local\Doubao\User Data\Default\.doubao\agent_mode\workspace\.sessions\38456936220031490\agents\m_0cwGVyQ4yDF\build-tools"
$env:GRADLE_USER_HOME = "$bt\gradle-home"
$env:JAVA_HOME = "$bt\jdk\jdk-21.0.13.1+2"
$env:PATH = "$env:JAVA_HOME\bin;$env:PATH"
$gradle = "$bt\gradle\gradle-8.10.1\bin\gradle.bat"

# The cat mod compiles against the stock jar, so make sure it exists first.
if (-not (Test-Path "$stock\build\libs\stockmarket-1.2.0.jar")) {
    Write-Output "stock jar missing, building stock first"
    & powershell -NoProfile -ExecutionPolicy Bypass -File "C:\Users\small\Doubao\chats\2026-11-27\new-chat-1\build-stock.ps1"
}

Set-Location $proj
& $gradle --offline build -q 2>&1 | Tee-Object -FilePath "$proj\build-log-round.txt"
Write-Output "GRADLE_EXIT=$LASTEXITCODE"
