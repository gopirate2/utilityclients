@echo off
setlocal enabledelayedexpansion
title UtilityClient injector

rem Double-click this instead of injector.jar.
rem
rem Windows associates .jar with whichever Java was installed last, and on this
rem machine that is a Java 8 JRE, which cannot load a class file built for 21
rem (UnsupportedClassVersionError: 65.0 vs 52.0). This script finds a JDK 21+
rem itself and never asks the shell.

set "JAR=%~dp0injector.jar"
if not exist "%JAR%" set "JAR=%~dp0build\libs\injector.jar"
if not exist "%JAR%" (
    echo injector.jar not found.
    echo Put this script next to injector.jar, or build it with:
    echo     gradlew -p injector jar
    pause
    exit /b 1
)

set "JAVA="
call :try "%JAVA_HOME%\bin\java.exe"
if defined JAVA goto :launch
call :try "C:\Program Files\Common Files\Oracle\Java\javapath\java.exe"
for /d %%D in ("%ProgramFiles%\Java\jdk-*") do call :try "%%~D\bin\java.exe"
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do call :try "%%~D\bin\java.exe"
for /d %%D in ("%ProgramFiles%\Microsoft\jdk-*") do call :try "%%~D\bin\java.exe"
for /d %%D in ("%ProgramFiles%\Amazon Corretto\jdk*") do call :try "%%~D\bin\java.exe"
for /d %%D in ("%ProgramFiles%\Zulu\zulu-*") do call :try "%%~D\bin\java.exe"
for /d %%D in ("%LOCALAPPDATA%\Programs\Eclipse Adoptium\jdk-*") do call :try "%%~D\bin\java.exe"

:launch
if not defined JAVA (
    echo No Java 21 or newer found.
    echo Install a JDK 21+ or point JAVA_HOME at one, then run this again.
    pause
    exit /b 1
)

echo using !JAVA!
echo jar   %JAR%
echo.

rem Deliberately java, not javaw: a stack trace has to land in this window.
"!JAVA!" -jar "%JAR%" %*
set "JAVA_EXIT=!errorlevel!"
if not "!JAVA_EXIT!"=="0" (
    echo.
    echo exit code !JAVA_EXIT!
    pause
)
endlocal & exit /b %JAVA_EXIT%

rem ---- :try <path-to-java> ----
rem Sets JAVA only when that binary reports major version 21 or higher.
rem The version is read through a temp file rather than a piped for/f: a quoted
rem path inside for/f single quotes is parsed by cmd as a new command and breaks
rem on the space in "C:\Program Files".
:try
if defined JAVA exit /b 0
if not exist "%~1" exit /b 0
set "VERFILE=%TEMP%\utilityclient-injector-ver.txt"
set "LINE="
set "VER="
set "MAJOR="
"%~1" -version 2>"%VERFILE%"
if not exist "%VERFILE%" exit /b 0
<"%VERFILE%" set /p LINE=
del "%VERFILE%" >nul 2>&1
if not defined LINE exit /b 0
for /f "tokens=3" %%v in ("!LINE!") do set "VER=%%~v"
if not defined VER exit /b 0
for /f "tokens=1 delims=." %%m in ("!VER!") do set "MAJOR=%%m"
if not defined MAJOR exit /b 0
if !MAJOR! GEQ 21 set "JAVA=%~1"
exit /b 0
