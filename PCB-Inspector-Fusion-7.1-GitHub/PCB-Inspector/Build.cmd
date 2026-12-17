@echo off
cd /d "%~dp0"
if not exist build mkdir build
javac -encoding UTF-8 --release 17 -d build src\*.java tests\*.java || exit /b 1
jar --create --file PCB-Inspector.jar --main-class Web -C build . public models
