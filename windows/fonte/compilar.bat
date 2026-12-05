@echo off
rem Compila o Xerife Desk para Windows com o compilador que ja vem no Windows (.NET Framework 4, C# 5).
rem Gera: ..\XerifeDesk\ (pasta pronta), e em ..\..\dist\ os tres downloads:
rem   XerifeDesk-Instalador.exe, XerifeDesk-Portatil.zip e XerifeDesk.apk
rem O APK vem de ..\..\XerifeDesk.apk (rode antes o compilar.ps1 na raiz do projeto).
setlocal
set FONTE=%~dp0
set BASE=%FONTE%..\
set DEST=%BASE%XerifeDesk
set DIST=%BASE%..\dist
set SCRCPY=E:\IA\dev\scrcpy-win64-v5.0.1
set CSC=%WINDIR%\Microsoft.NET\Framework64\v4.0.30319\csc.exe
if not exist "%DEST%" mkdir "%DEST%"
if not exist "%DIST%" mkdir "%DIST%"
"%CSC%" /nologo /codepage:65001 /target:winexe /platform:anycpu /optimize+ /win32icon:"%FONTE%XerifeDesk.ico" ^
  /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.Web.Extensions.dll /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll /r:System.Management.dll ^
  /out:"%DEST%\XerifeDesk.exe" "%FONTE%Versao.cs" "%FONTE%Qr.cs" "%FONTE%Util.cs" "%FONTE%Nativo.cs" "%FONTE%Cursores.cs" "%FONTE%Trava.cs" "%FONTE%Controles.cs" "%FONTE%Perfil.cs" "%FONTE%Programa.cs"
if errorlevel 1 ( echo FALHOU na compilacao & exit /b 1 )
copy /y "%BASE%..\XerifeDesk.apk" "%DEST%\XerifeDesk.apk" >nul
if exist "%SCRCPY%\adb.exe" ( xcopy "%SCRCPY%" "%DEST%\scrcpy\" /E /I /Y /Q >nul ) else echo AVISO: scrcpy nao encontrado em %SCRCPY%

rem versao portatil: copia limpa (sem config.json de quem testou), com leia-me e licenca
powershell -NoProfile -Command ^
  "$t = Join-Path $env:TEMP 'xdesk_portatil'; if (Test-Path $t) { Remove-Item $t -Recurse -Force };" ^
  "$p = New-Item -ItemType Directory (Join-Path $t 'XerifeDesk');" ^
  "Copy-Item (Join-Path $env:DEST '*') $p -Recurse -Exclude 'config.json','*.log';" ^
  "Copy-Item (Join-Path $env:FONTE 'LEIA-ME.txt'),(Join-Path $env:BASE '..\LICENCA.txt') $p;" ^
  "$z = Join-Path $env:DIST 'XerifeDesk-Portatil.zip'; if (Test-Path $z) { Remove-Item $z };" ^
  "Compress-Archive -Path $p -DestinationPath $z -CompressionLevel Optimal"
if errorlevel 1 ( echo FALHOU no zip & exit /b 1 )

rem instalador: leva o zip portatil dentro dele
"%CSC%" /nologo /codepage:65001 /target:winexe /platform:anycpu /optimize+ /win32icon:"%FONTE%XerifeDesk.ico" ^
  /r:System.Windows.Forms.dll /r:System.Drawing.dll /r:System.IO.Compression.dll /r:System.IO.Compression.FileSystem.dll ^
  /resource:"%DIST%\XerifeDesk-Portatil.zip",XerifeDesk-Portatil.zip ^
  /out:"%DIST%\XerifeDesk-Instalador.exe" "%FONTE%Versao.cs" "%FONTE%Instalador.cs"
if errorlevel 1 ( echo FALHOU no instalador & exit /b 1 )
copy /y "%BASE%..\XerifeDesk.apk" "%DIST%\XerifeDesk.apk" >nul
echo OK: %DIST%
endlocal
