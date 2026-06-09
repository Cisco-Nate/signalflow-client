@echo off
setlocal

set "SCRIPT_DIR=%~dp0"
set "CONFIG_FILE=%~1"
if "%CONFIG_FILE%"=="" set "CONFIG_FILE=%SCRIPT_DIR%signalflow.properties"
set "JAR_FILE=%SCRIPT_DIR%customer-runner.jar"

if not exist "%JAR_FILE%" (
  echo Missing application jar: %JAR_FILE%
  exit /b 1
)

if not exist "%CONFIG_FILE%" (
  echo Missing configuration file: %CONFIG_FILE%
  exit /b 1
)

java -jar "%JAR_FILE%" "%CONFIG_FILE%"
endlocal
