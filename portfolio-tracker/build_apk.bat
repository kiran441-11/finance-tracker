@echo off
rem Rebuilds PortfolioTracker.apk after you change the app.
cd /d "%~dp0android"
call ..\.build-tools\gradle-8.10.2\bin\gradle.bat --no-daemon assembleRelease || exit /b 1
copy /y app\build\outputs\apk\release\app-release.apk ..\PortfolioTracker.apk
echo Done: PortfolioTracker.apk
