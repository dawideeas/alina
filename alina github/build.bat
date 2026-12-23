@echo off
cd /d "%~dp0"
call gradlew.bat build
if errorlevel 1 (
  echo BUILD FAILED - copy the text above
  pause
  exit /b 1
)
copy /y build\libs\alina-1.0.0.jar alina-1.0.0.jar
echo DONE: alina-1.0.0.jar is in this folder
pause
