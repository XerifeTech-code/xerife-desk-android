# Xerife Desk - abre a área de trabalho do Android no monitor do PC.
# Liga tudo pela depuração (USB ou Wi-Fi): instala/atualiza o app, libera as permissões, sobe o motor de
# janelas e abre o scrcpy com uma tela virtual própria (som, mouse, teclado e joystick vão pelo scrcpy).
#
# Uso:  powershell -ExecutionPolicy Bypass -File XerifeDesk.ps1 [-Aparelho SERIAL|IP:PORTA] [-Resolucao 1920x1080]
#                [-Dpi 160] [-Janela] [-SomNoCelular] [-TecladoSimples] [-Fps 60]
param(
  [string]$Aparelho = '',
  [string]$Resolucao = '',
  [int]$Dpi = 0,
  [switch]$Janela,
  [switch]$SomNoCelular,
  [switch]$TecladoSimples,
  [int]$Fps = 60
)
$ErrorActionPreference = 'Continue'
$aqui = $PSScriptRoot
$raiz = Split-Path $aqui -Parent
$cfgArq = Join-Path $aqui 'config.json'
$cfg = if (Test-Path $cfgArq) { Get-Content $cfgArq -Raw | ConvertFrom-Json } else { [pscustomobject]@{} }
function Cfg($nome, $padrao) { if ($cfg.PSObject.Properties.Name -contains $nome -and $cfg.$nome) { $cfg.$nome } else { $padrao } }

$adb = Cfg 'adb' 'E:\IA\dev\android-sdk\platform-tools\adb.exe'
$scrcpy = Cfg 'scrcpy' 'E:\IA\dev\scrcpy-win64-v5.0.1\scrcpy.exe'
if (-not (Test-Path $adb)) { Write-Host "adb nao encontrado em $adb (o HD E: esta conectado?)" -ForegroundColor Red; Read-Host 'Enter para sair'; exit 1 }
if (-not (Test-Path $scrcpy)) { Write-Host "scrcpy nao encontrado em $scrcpy" -ForegroundColor Red; Read-Host 'Enter para sair'; exit 1 }
if (-not $Resolucao) { $Resolucao = Cfg 'resolucao' '1920x1080' }
if (-not $Dpi) { $Dpi = [int](Cfg 'dpi' 160) }
$pacote = 'br.com.xerifetech.desk'

function Passo($t) { Write-Host "  > $t" -ForegroundColor Cyan }
function Adb { & $adb -s $script:serial @args }

Write-Host ''
Write-Host '  XERIFE DESK  -  modo PC para Android' -ForegroundColor Magenta
Write-Host ''

# ---------- 1. achar o celular ----------
Passo 'Procurando o celular...'
$ultimo = Cfg 'ultimo_ip' ''
if (-not $Aparelho -and $ultimo) { & $adb connect $ultimo 2>&1 | Out-Null }
$lista = & $adb devices | Select-String '\tdevice$' | ForEach-Object { ($_ -split "`t")[0] }
# ignora o Tab S8 (ele tem DeX proprio) a menos que seja pedido
$lista = @($lista | Where-Object { $_ -and ($Aparelho -or -not ((& $adb -s $_ shell getprop ro.product.model 2>$null) -match 'SM-X')) })
if ($Aparelho) { if ($Aparelho -match ':') { & $adb connect $Aparelho | Out-Null }; $serial = $Aparelho }
elseif ($lista.Count -eq 0) { Write-Host '  Nenhum celular com depuracao ligada. Conecte o cabo USB ou ligue a depuracao sem fio.' -ForegroundColor Red; Read-Host 'Enter para sair'; exit 1 }
else {
  $usb = $lista | Where-Object { $_ -notmatch ':' } | Select-Object -First 1
  $serial = if ($usb) { $usb } else { $lista[0] }
}
$modelo = (Adb shell getprop ro.product.model).Trim()
$android = (Adb shell getprop ro.build.version.release).Trim()
Write-Host "    $modelo  (Android $android)  [$serial]"

# deixa a depuracao por Wi-Fi pronta para a proxima vez (assim da para tirar o cabo)
if ($serial -notmatch ':') {
  $ip = (Adb shell "ip -4 addr show wlan0 | grep -o 'inet [0-9.]*' | cut -d' ' -f2").Trim()
  if ($ip) {
    Adb tcpip 5555 | Out-Null; Start-Sleep 2
    & $adb connect "${ip}:5555" | Out-Null
    $cfg | Add-Member -NotePropertyName ultimo_ip -NotePropertyValue "${ip}:5555" -Force
    $cfg | ConvertTo-Json | Set-Content $cfgArq -Encoding UTF8
    Write-Host "    Wi-Fi pronto em ${ip}:5555 (pode tirar o cabo na proxima)"
  }
}

# ---------- 2. instalar / atualizar ----------
$apk = Join-Path $raiz 'XerifeDesk.apk'
$local = ''
if (Test-Path $apk) {
  $aapt = Get-ChildItem 'E:\IA\dev\android-sdk\build-tools' -Recurse -Filter aapt2.exe -ErrorAction SilentlyContinue | Select-Object -First 1
  if ($aapt) { $ml = & $aapt.FullName dump badging $apk 2>$null | Select-String "versionCode='(\d+)'"; if ($ml) { $local = $ml.Matches[0].Groups[1].Value } }
}
$instalada = ''
$mv = Adb shell "dumpsys package $pacote | grep versionCode" | Select-String 'versionCode=(\d+)'
if ($mv) { $instalada = $mv.Matches[0].Groups[1].Value }
if (-not $instalada -or ($local -and [int]$local -gt [int]$instalada) -or $env:XD_REINSTALAR) {
  Passo 'Instalando o Xerife Desk no celular...'
  $tmp = Join-Path $env:TEMP 'XerifeDesk.apk'
  Copy-Item $apk $tmp -Force
  Adb install -r -g $tmp
}

# ---------- 3. permissoes e modo desktop ----------
Passo 'Liberando permissoes...'
Adb shell "appops set $pacote SYSTEM_ALERT_WINDOW allow" | Out-Null
Adb shell "cmd notification allow_listener $pacote/$pacote.Avisos" 2>$null | Out-Null
# arquivos, agenda, fotos, avisos, widgets de apps e nao perturbe (cada um pode faltar em aparelho antigo)
Adb shell "appops set $pacote MANAGE_EXTERNAL_STORAGE allow" 2>$null | Out-Null
foreach ($perm in 'READ_CALENDAR', 'READ_MEDIA_IMAGES', 'READ_MEDIA_VIDEO', 'READ_EXTERNAL_STORAGE', 'POST_NOTIFICATIONS', 'BLUETOOTH_CONNECT') {
  Adb shell "pm grant $pacote android.permission.$perm" 2>$null | Out-Null
}
Adb shell "cmd notification allow_dnd $pacote" 2>$null | Out-Null
Adb shell "appwidget grantbind --package $pacote --user 0" 2>$null | Out-Null
$serv = "$pacote/$pacote.Teclas"
$ativos = (Adb shell settings get secure enabled_accessibility_services).Trim()
if ($ativos -notmatch [regex]::Escape($serv)) {
  $novo = if ($ativos -and $ativos -ne 'null') { "${ativos}:$serv" } else { $serv }
  Adb shell settings put secure enabled_accessibility_services "$novo" | Out-Null
  Adb shell settings put secure accessibility_enabled 1 | Out-Null
}
$precisaReiniciar = $false
foreach ($c in 'enable_freeform_support', 'force_resizable_activities', 'force_desktop_mode_on_external_displays') {
  if ((Adb shell settings get global $c).Trim() -ne '1') { Adb shell settings put global $c 1 | Out-Null; $precisaReiniciar = $true }
}
Adb shell settings put global enable_non_resizable_multi_window 1 | Out-Null
if ($precisaReiniciar) {
  Write-Host '    Primeira vez neste celular: o modo janela do Android so vale depois de reiniciar.' -ForegroundColor Yellow
  $r = Read-Host '    Reiniciar o celular agora? (S/n)'
  if ($r -notmatch '^[nN]') {
    Adb reboot; Start-Sleep 5
    if ($serial -match ':') { for ($i = 0; $i -lt 60; $i++) { Start-Sleep 3; & $adb connect $serial 2>&1 | Out-Null; if ((& $adb -s $serial shell getprop sys.boot_completed 2>$null) -match '1') { break } } }
    else { & $adb -s $serial wait-for-device; while (-not ((Adb shell getprop sys.boot_completed) -match '1')) { Start-Sleep 2 } }
    Start-Sleep 4
  }
}

# ---------- 4. motor de janelas ----------
Passo 'Ligando o motor de janelas...'
$token = -join ((48..57) + (97..122) | Get-Random -Count 20 | ForEach-Object { [char]$_ })
Adb shell "pkill -f $pacote.Motor" 2>$null | Out-Null
$caminho = ((Adb shell pm path $pacote) -replace 'package:', '').Trim()
$motorLog = Join-Path $env:TEMP 'xerife_desk_motor.log'
$motor = Start-Process -FilePath $adb -ArgumentList @('-s', $serial, 'shell', "CLASSPATH=$caminho app_process / $pacote.Motor $token") `
  -RedirectStandardOutput $motorLog -RedirectStandardError "$motorLog.err" -WindowStyle Hidden -PassThru
for ($i = 0; $i -lt 20; $i++) { Start-Sleep -Milliseconds 300; if ((Get-Content $motorLog -ErrorAction SilentlyContinue) -match 'MOTOR_PRONTO') { break } }
if ((Get-Content $motorLog -ErrorAction SilentlyContinue) -match 'MOTOR_PRONTO') { Write-Host '    motor pronto' }
else { Write-Host '    o motor nao respondeu (janelas sem minimizar/fechar por enquanto):' -ForegroundColor Yellow; Get-Content "$motorLog.err" -ErrorAction SilentlyContinue | Select-Object -First 5 }

# ---------- 5. tela virtual ----------
Passo "Abrindo a tela $Resolucao ($Dpi dpi)..."
$log = Join-Path $env:TEMP 'xerife_desk_scrcpy.log'
# celular com ate ~4 GB: menos pixels para codificar = menos atraso (so quando a resolucao nao foi pedida)
$taxa = '16M'
if (-not $PSBoundParameters.ContainsKey('Resolucao')) {
  $mem = [long](((Adb shell cat /proc/meminfo) | Select-String 'MemTotal:\s+(\d+)').Matches[0].Groups[1].Value)
  if ($mem -gt 0 -and $mem -le 4700000 -and [int]($Resolucao -split 'x')[1] -gt 900) {
    $Resolucao = '1600x900'; $Dpi = 140; $taxa = '10M'
    Write-Host "    celular com $([math]::Round($mem/1024)) MB: tela 1600x900 para responder mais rapido"
  }
}
$args2 = @('-s', $serial, "--new-display=$Resolucao/$Dpi", '--no-vd-system-decorations', '--window-title="Xerife Desk"',
  '--mouse-bind=++++:bhsn', '--shortcut-mod=rctrl', '--stay-awake', '--gamepad=uhid', "--max-fps=$Fps",
  '--video-codec=h264', "--video-bit-rate=$taxa", '--video-codec-options=latency:int=0,priority:int=0,max-bframes:int=0',
  '--video-buffer=0', '--audio-buffer=40', '--render-driver=direct3d', '--display-ime-policy=local')
if (-not $Janela) { $args2 += '--fullscreen' }
if ($SomNoCelular) { $args2 += '--audio-dup' }
if (-not $TecladoSimples) { $args2 += '--keyboard=uhid' }
$sc = Start-Process -FilePath $scrcpy -ArgumentList $args2 -RedirectStandardOutput $log -RedirectStandardError "$log.err" -PassThru -NoNewWindow
$tela = $null
for ($i = 0; $i -lt 60 -and -not $tela; $i++) {
  Start-Sleep -Milliseconds 250
  $m = (Get-Content $log, "$log.err" -ErrorAction SilentlyContinue | Select-String 'New display.*id=(\d+)')
  if ($m) { $tela = $m[-1].Matches.Groups[1].Value }
  if ($sc.HasExited) { break }
}
if (-not $tela) {
  Write-Host '  A tela virtual nao abriu. Saida do scrcpy:' -ForegroundColor Red
  Get-Content $log, "$log.err" -ErrorAction SilentlyContinue | Select-Object -Last 15
  if ($motor -and -not $motor.HasExited) { Stop-Process $motor -Force }
  Read-Host 'Enter para sair'; exit 1
}
Adb shell "am start --display $tela --windowingMode 1 -n $pacote/.Desk --es token $token" | Out-Null
Write-Host ''
Write-Host "  Pronto! Area de trabalho na tela $tela." -ForegroundColor Green
Write-Host '  Win = Launchpad | Win+setas = encaixar | Alt+Tab | Alt+F4 | Win+D = area de trabalho | Win+K = mapa de teclas'
Write-Host '  Ctrl direito + F = sair da tela cheia | feche a janela do scrcpy para encerrar.'
$sc.WaitForExit()
if ($motor -and -not $motor.HasExited) { Stop-Process $motor -Force -ErrorAction SilentlyContinue }
Adb shell "pkill -f $pacote.Motor" 2>$null | Out-Null
Write-Host '  Xerife Desk encerrado.'
