@echo off
rem Offline checks. If ffmpeg is installed in the app, files in every format are cut and listened to as well.
setlocal
set "JDK=C:\Program Files\Android\Android Studio\jbr"
if not "%JAVA_HOME%"=="" if exist "%JAVA_HOME%\bin\javac.exe" set "JDK=%JAVA_HOME%"
cd /d "%~dp0"
if not exist build\t mkdir build\t
"%JDK%\bin\javac" -encoding UTF-8 --release 21 -d build\t src\mixcarver\*.java tests\mixcarver\*.java || exit /b 1
"%JDK%\bin\java" -cp "build\t;res" mixcarver.SelfTest || exit /b 1
if exist "%USERPROFILE%\.mixcarver\tools\ffmpeg.exe" "%JDK%\bin\java" -cp "build\t;res" mixcarver.FileTest build\files
