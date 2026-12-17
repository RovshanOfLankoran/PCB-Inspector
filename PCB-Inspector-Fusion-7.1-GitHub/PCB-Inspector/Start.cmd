@echo off
setlocal
pushd "%~dp0" || exit /b 1
echo PCB Inspector Fusion 7.1 - checking Java 17+.
echo If missing, Temurin 21 will be installed for this user only.
"%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe" -NoLogo -NoProfile -NonInteractive -ExecutionPolicy RemoteSigned -File ".\Start.ps1"
set "rc=%errorlevel%"
if not "%rc%"=="0" (
  echo See docs\Installation.docx for troubleshooting.
  echo With Java 17+ installed, run: java -jar PCB-Inspector.jar
  pause
)
popd
exit /b %rc%
