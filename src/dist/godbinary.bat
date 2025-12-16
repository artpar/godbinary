@echo off
REM
REM GOD BINARY - Self-modifying AI agent launcher (Windows)
REM
REM Requirements:
REM   - JDK 21+ (not JRE - runtime compilation requires javac)
REM   - ANTHROPIC_API_KEY environment variable
REM

setlocal

set SCRIPT_DIR=%~dp0
set JAR=%SCRIPT_DIR%godbinary.jar

REM Check JAR exists
if not exist "%JAR%" (
    echo Error: godbinary.jar not found in %SCRIPT_DIR%
    exit /b 1
)

REM Check for JDK (not JRE) - we need javac for runtime compilation
where javac >nul 2>&1
if %ERRORLEVEL% neq 0 (
    echo Error: JDK 21+ required (javac not found)
    echo GOD BINARY requires runtime Java compilation.
    echo Install a JDK, not just a JRE.
    exit /b 1
)

REM Check for API key
if "%ANTHROPIC_API_KEY%"=="" (
    echo Warning: ANTHROPIC_API_KEY not set
)

REM Run GOD BINARY
java --add-opens=java.base/java.lang=ALL-UNNAMED -jar "%JAR%" %*
