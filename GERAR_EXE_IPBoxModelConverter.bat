@echo off
rem Atalho para o script de distribuicao (build-dist.ps1).
rem Gera dist\portable\IPBoxModelConverter.exe, o ZIP portatil e, se o WiX estiver instalado, o instalador.
setlocal
cd /d "%~dp0"
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0build-dist.ps1" %*
set "RC=%ERRORLEVEL%"
echo.
pause
exit /b %RC%
