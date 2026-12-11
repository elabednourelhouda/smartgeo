@echo off
chcp 65001 >nul
title Installation de SmartGeo
rem Double-clic = installation complete de SmartGeo sur ce PC (Java 21 + MySQL 8 necessaires, Java est installe si absent)
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0deploy.ps1" %*
echo.
pause
