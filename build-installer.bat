@echo off
rem Builds the app (build.bat), generates icons, then compiles release\Mixcarver-Setup-<ver>.exe with Inno Setup.
setlocal
cd /d "%~dp0"
call "%~dp0build.bat" || exit /b 1

set "JDK=C:\Program Files\Android\Android Studio\jbr"
if not "%JAVA_HOME%"=="" if exist "%JAVA_HOME%\bin\java.exe" set "JDK=%JAVA_HOME%"
"%JDK%\bin\java" -cp dist\Mixcarver.jar mixcarver.MakeIcon build\icons || goto :fail

set "ISCC=%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe"
if not exist "%ISCC%" set "ISCC=%ProgramFiles(x86)%\Inno Setup 6\ISCC.exe"
if not exist "%ISCC%" set "ISCC=%ProgramFiles%\Inno Setup 6\ISCC.exe"
if not exist "%ISCC%" ( echo Inno Setup 6 not found. Install it: winget install JRSoftware.InnoSetup & goto :fail )
"%ISCC%" /Q installer\Mixcarver.iss || goto :fail
echo.
echo Installer: %~dp0release
exit /b 0
:fail
echo INSTALLER BUILD FAILED
exit /b 1
