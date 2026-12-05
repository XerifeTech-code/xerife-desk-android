# Compila o Xerife Desk sem Gradle: aapt2 + javac + d8 + zipalign + apksigner.
# Uso: powershell -ExecutionPolicy Bypass -File compilar.ps1     (gera XerifeDesk.apk ao lado deste script)
#      -SoChecar: so roda o javac (confere erros) e nao gera nem troca o APK
param([string]$Trabalho = 'D:\xdesk_build', [switch]$SoChecar)
$ErrorActionPreference = 'Continue'   # as ferramentas escrevem avisos no stderr; cada etapa confere o proprio codigo de saida
$aqui = $PSScriptRoot
$sdk = $env:ANDROID_HOME; if (-not $sdk -or -not (Test-Path $sdk)) { $sdk = 'E:\IA\dev\android-sdk' }
$bt = Join-Path $sdk 'build-tools\35.0.0'
$jar = Join-Path $sdk 'platforms\android-35\android.jar'
$java = $env:JAVA_HOME
if (-not $java -or -not (Test-Path "$java\bin\javac.exe")) { throw 'JAVA_HOME nao aponta para um JDK' }

# o caminho do projeto tem acento; compila numa pasta de trabalho sem acento
Remove-Item $Trabalho -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory -Force "$Trabalho\res\mipmap-xxxhdpi", "$Trabalho\classes", "$Trabalho\dex" | Out-Null
Copy-Item "$aqui\AndroidManifest.xml" $Trabalho
if (Test-Path "$aqui\res") { Copy-Item "$aqui\res\*" "$Trabalho\res" -Recurse -Force }
Copy-Item "$aqui\src" "$Trabalho\src" -Recurse
if (Test-Path "$aqui\assets") { Copy-Item "$aqui\assets" "$Trabalho\assets" -Recurse }

# icone proprio: monitor com degrade violeta/azul e uma barra de tarefas
Add-Type -AssemblyName System.Drawing
function Caixa($g, $pincel, $x, $y, $w, $h, $r) {
  $p = New-Object System.Drawing.Drawing2D.GraphicsPath
  $p.AddArc($x, $y, $r, $r, 180, 90); $p.AddArc($x + $w - $r, $y, $r, $r, 270, 90)
  $p.AddArc($x + $w - $r, $y + $h - $r, $r, $r, 0, 90); $p.AddArc($x, $y + $h - $r, $r, $r, 90, 90); $p.CloseFigure()
  $g.FillPath($pincel, $p)
}
function Cor($a, $r, $gg, $b) { New-Object System.Drawing.SolidBrush ([System.Drawing.Color]::FromArgb($a, $r, $gg, $b)) }
$bmp = New-Object System.Drawing.Bitmap 192, 192
$g = [System.Drawing.Graphics]::FromImage($bmp); $g.SmoothingMode = 'AntiAlias'
$g.Clear([System.Drawing.Color]::Transparent)
Caixa $g (Cor 255 16 14 30) 8 8 176 176 56
$grad = New-Object System.Drawing.Drawing2D.LinearGradientBrush ((New-Object System.Drawing.Point 30, 40), (New-Object System.Drawing.Point 162, 140), ([System.Drawing.Color]::FromArgb(255, 139, 108, 255)), ([System.Drawing.Color]::FromArgb(255, 63, 169, 245)))
Caixa $g $grad 30 40 132 92 18
Caixa $g (Cor 150 10 10 20) 30 114 132 18 8
Caixa $g (Cor 255 255 255 255) 38 118 10 10 4
Caixa $g (Cor 200 255 255 255) 56 120 8 6 3
Caixa $g (Cor 200 255 255 255) 70 120 8 6 3
Caixa $g (Cor 255 255 255 255) 82 132 28 16 2
Caixa $g (Cor 230 255 255 255) 58 146 76 10 5
$g.Dispose(); $bmp.Save("$Trabalho\res\mipmap-xxxhdpi\ic_launcher.png", [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose()
# arte propria: se existir icone.png ao lado deste script, ele substitui o icone desenhado acima
$arte = Join-Path $aqui 'icone.png'
if (Test-Path $arte) {
  $orig = [System.Drawing.Image]::FromFile($arte)
  $bmp = New-Object System.Drawing.Bitmap 192, 192
  $g = [System.Drawing.Graphics]::FromImage($bmp); $g.InterpolationMode = 'HighQualityBicubic'
  $g.Clear([System.Drawing.Color]::Transparent); $g.DrawImage($orig, 0, 0, 192, 192)
  $g.Dispose(); $orig.Dispose()
  $bmp.Save("$Trabalho\res\mipmap-xxxhdpi\ic_launcher.png", [System.Drawing.Imaging.ImageFormat]::Png); $bmp.Dispose()
}

& "$bt\aapt2.exe" compile --dir "$Trabalho\res" -o "$Trabalho\res.zip"; if ($LASTEXITCODE) { throw 'aapt2 compile falhou' }
& "$bt\aapt2.exe" link -o "$Trabalho\base.apk" -I $jar --manifest "$Trabalho\AndroidManifest.xml" -A "$Trabalho\assets" "$Trabalho\res.zip"; if ($LASTEXITCODE) { throw 'aapt2 link falhou' }
$fontes = Get-ChildItem "$Trabalho\src" -Recurse -Filter *.java | ForEach-Object FullName
& "$java\bin\javac.exe" -nowarn --release 8 -encoding UTF-8 -classpath $jar -d "$Trabalho\classes" $fontes 2>&1 | Where-Object { "$_" -notmatch 'warning|aviso|^\s*$' }
if ($LASTEXITCODE) { Remove-Item $Trabalho -Recurse -Force -ErrorAction SilentlyContinue; throw 'javac acusou erro' }
if ($SoChecar) { Remove-Item $Trabalho -Recurse -Force -ErrorAction SilentlyContinue; 'JAVAC OK (sem APK)'; return }
$classes = Get-ChildItem "$Trabalho\classes" -Recurse -Filter *.class | ForEach-Object FullName
if (-not $classes) { throw 'javac nao gerou classes' }
# as classes vao num .jar: passadas uma a uma, a linha de comando do d8 estoura o limite do Windows
Add-Type -AssemblyName System.IO.Compression, System.IO.Compression.FileSystem
[System.IO.Compression.ZipFile]::CreateFromDirectory("$Trabalho\classes", "$Trabalho\classes.jar")
& "$bt\d8.bat" --lib $jar --min-api 26 --output "$Trabalho\dex" "$Trabalho\classes.jar"; if ($LASTEXITCODE) { throw 'd8 falhou' }

$zip = [System.IO.Compression.ZipFile]::Open("$Trabalho\base.apk", 'Update')
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$Trabalho\dex\classes.dex", 'classes.dex') | Out-Null
$zip.Dispose()

& "$bt\zipalign.exe" -f 4 "$Trabalho\base.apk" "$Trabalho\alinhado.apk"; if ($LASTEXITCODE) { throw 'zipalign falhou' }

# chave de assinatura propria (guardada ao lado deste script; sem ela nao da para atualizar o app instalado)
$ks = Join-Path $aqui 'assinatura.jks'; $segredo = Join-Path $aqui 'assinatura.senha.txt'
if (-not (Test-Path $ks)) {
  $senha = -join ((48..57) + (97..122) | Get-Random -Count 24 | ForEach-Object { [char]$_ })
  Set-Content -Path $segredo -Value $senha -Encoding ascii -NoNewline
  & "$java\bin\keytool.exe" -genkeypair -keystore $ks -storepass $senha -keypass $senha -alias desk -keyalg RSA -keysize 2048 -validity 10950 -dname 'CN=Xerife Desk' 2>&1 | Out-Null
}
$senha = Get-Content $segredo -Raw
$apk = "$Trabalho\XerifeDesk.apk"
& "$bt\apksigner.bat" sign --ks $ks --ks-pass "pass:$senha" --key-pass "pass:$senha" --ks-key-alias desk --out $apk "$Trabalho\alinhado.apk"; if ($LASTEXITCODE) { throw 'apksigner falhou' }
& "$bt\apksigner.bat" verify $apk; if ($LASTEXITCODE) { throw 'assinatura invalida' }
Copy-Item $apk (Join-Path $aqui 'XerifeDesk.apk') -Force
"APK pronto: $(Join-Path $aqui 'XerifeDesk.apk') ($([math]::Round((Get-Item $apk).Length/1KB)) KB)"
Remove-Item $Trabalho -Recurse -Force -ErrorAction SilentlyContinue
