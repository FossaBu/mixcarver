@echo off
rem Builds Mixcarver into .\dist (app jar + bundled Java runtime + launcher).
setlocal
set "JDK=C:\Program Files\Android\Android Studio\jbr"
if not "%JAVA_HOME%"=="" if exist "%JAVA_HOME%\bin\javac.exe" set "JDK=%JAVA_HOME%"
cd /d "%~dp0"

if exist build rmdir /s /q build
mkdir build\classes
"%JDK%\bin\javac" -encoding UTF-8 --release 21 -d build\classes src\mixcarver\*.java || goto :fail
(echo Main-Class: mixcarver.App& echo Add-Exports: java.desktop/com.jetbrains.desktop)> build\manifest.txt
if not exist dist mkdir dist
"%JDK%\bin\jar" cfm dist\Mixcarver.jar build\manifest.txt -C build\classes . -C res . || goto :fail

if not exist dist\runtime (
  echo Creating bundled Java runtime...
  "%JDK%\bin\jlink" --add-modules java.desktop,java.net.http,java.prefs --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output dist\runtime 2>nul
  if not exist dist\runtime\bin\javaw.exe (
    echo jlink unavailable for this JDK - copying the full runtime instead...
    robocopy "%JDK%" dist\runtime /E /NFL /NDL /NJH /NJS /NP >nul
    if not exist dist\runtime\bin\javaw.exe goto :fail
  )
)
copy /y launcher\Mixcarver.vbs dist\ >nul
copy /y launcher\Mixcarver.bat dist\ >nul
echo.
echo Built: %~dp0dist  ^(double-click Mixcarver.vbs^)
exit /b 0
:fail
echo BUILD FAILED
exit /b 1
