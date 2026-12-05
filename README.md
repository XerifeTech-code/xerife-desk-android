<p align="center">
  <img src="docs/imagens/logo.png" width="128" alt="Logo do Xerife Desk">
</p>

<h1 align="center">Xerife Desk</h1>

<p align="center">
  <b>Use o celular Android como um computador no monitor.</b><br>
  Área de trabalho com janelas, barra de tarefas, Launchpad, widgets, Central de controle e mapa de teclas para jogos.<br>
  Tudo em português e gratuito.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/vers%C3%A3o-0.4.0-8B6CFF?style=for-the-badge" alt="Versão 0.4.0">
  <img src="https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 10 ou mais novo">
  <img src="https://img.shields.io/badge/Windows-10%20%7C%2011-2B2B2B?style=for-the-badge&logo=windows" alt="Windows 10 e 11">
  <img src="https://img.shields.io/badge/idioma-pt--BR-34C759?style=for-the-badge" alt="Português do Brasil">
  <img src="https://img.shields.io/badge/pre%C3%A7o-gr%C3%A1tis-FF9500?style=for-the-badge" alt="Grátis">
</p>

<p align="center">
  <a href="../../releases/latest/download/XerifeDesk-Instalador.exe"><b>⬇ Windows: instalador</b></a> &nbsp;·&nbsp;
  <a href="../../releases/latest/download/XerifeDesk-Portatil.zip"><b>⬇ Windows: portátil</b></a> &nbsp;·&nbsp;
  <a href="../../releases/latest/download/XerifeDesk.apk"><b>⬇ Android: APK</b></a> &nbsp;·&nbsp;
  <a href="https://www.youtube.com/@xerifetech">▶ Canal Xerife Tech</a>
</p>

![Área de trabalho do Xerife Desk no monitor: ícones, widgets de clima, relógio, calendário e monitor, e a barra de tarefas](docs/imagens/01-area-de-trabalho.jpg)

---

## Sumário
- [O que é](#o-que-é)
- [Os dois aplicativos](#os-dois-aplicativos)
- [Download e instalação](#download-e-instalação)
- [Primeira conexão, passo a passo](#primeira-conexão-passo-a-passo)
- [Tour com imagens](#tour-com-imagens)
- [Todos os recursos](#todos-os-recursos)
- [Jogos com teclado e mouse (sem atraso)](#jogos-com-teclado-e-mouse-sem-atraso)
- [Atalhos](#atalhos)
- [Como funciona por dentro](#como-funciona-por-dentro)
- [Compilar a partir do código](#compilar-a-partir-do-código)
- [Segurança e privacidade](#segurança-e-privacidade)
- [Perguntas frequentes](#perguntas-frequentes)
- [Licença e créditos](#licença-e-créditos)

---

## O que é

O **Xerife Desk** transforma o celular Android num **"modo PC"**. Você liga o celular no computador e o monitor mostra uma área de trabalho de verdade, rodando **no celular**:

- **apps em janelas** que você move, redimensiona, maximiza, encaixa nas bordas e coloca em **tela cheia**;
- **barra de tarefas** com botão Iniciar, botões de navegação (voltar, início, recentes), 4 áreas de trabalho e bandeja com Wi-Fi, som, bateria e relógio;
- **Launchpad** com busca e categorias, ou **Menu Iniciar** compacto;
- **widgets** de clima, relógio, calendário, monitor do sistema e armazenamento, além dos widgets dos seus apps;
- **Central de controle** com modos de uso, volume, Wi-Fi, Bluetooth, Não perturbe, Modo escuro, **Modo desempenho** e **escala da tela de 100% a 200%**;
- **mapa de teclas para jogos**: teclado e mouse viram toques na tela, com a mira no mouse.

Funciona com **qualquer celular Android 10 ou mais novo**, inclusive os que **não têm saída de vídeo** no USB-C. Basta o cabo USB (ou o Wi-Fi) e um PC com Windows. O visual, os ícones e os papéis de parede são criações próprias.

---

## Os dois aplicativos

O Xerife Desk tem **duas partes que trabalham juntas**:

| | 🖥️ **Xerife Desk para Windows** | 📱 **Xerife Desk para Android** |
|---|---|---|
| **Arquivo** | `XerifeDesk-Instalador.exe` ou `XerifeDesk-Portatil.zip` | `XerifeDesk.apk` |
| **Onde roda** | No PC | No celular |
| **O que faz** | Conecta no celular (cabo ou Wi-Fi), instala e atualiza o app do celular sozinho, libera as permissões, cria a tela do monitor e mostra o Desk numa janela (ou em tela cheia). Repassa teclado e mouse, e prende os dois no Desk quando você quiser (Ctrl+1). | É a área de trabalho em si: janelas, barra de tarefas, Launchpad, widgets, Central de controle, notificações, arquivos, ferramentas e mapa de teclas. |
| **Precisa do outro?** | Sim, ele mostra o Desk que roda no celular. | Para o monitor do PC, sim. Em celulares com **saída de vídeo** (USB-C/HDMI) ou **tela sem fio** (Miracast), ele abre sozinho na tela externa, sem PC. |

### 🖥️ Xerife Desk para Windows

![Programa do Windows na tela de Primeiros passos](docs/imagens/08-programa-windows.png)

- **Conectar:** mostra os celulares ligados por cabo ou Wi-Fi e abre o Desk com um clique em **Abrir Xerife Desk**.
- **Parear por Wi-Fi:** pareia sem cabo com **QR code** ou código de 6 dígitos (Android 11+). Depois da primeira vez ele lembra o celular.
- **Primeiros passos:** guia ilustrado para ativar a Depuração USB.
- **Opções:**
  - **Qualidade:** Automática (detecta o PC e o celular), Leve, Equilibrada, Máxima e **Jogo (menor atraso)**;
  - resolução, densidade, quadros por segundo e taxa de vídeo manuais;
  - tela cheia no monitor, som do celular no PC, mouse para jogos e **Modo leve**;
  - atalho para **prender mouse e teclado** (padrão **Ctrl+1**) e cursor personalizado.
- **Captura e gravação** da tela do Desk: Ctrl+Alt+S e Ctrl+Alt+R.
- Fica na **bandeja** do Windows enquanto o Desk está aberto.
- Leve: um `.exe` de cerca de 130 KB, que usa o **.NET Framework 4** do próprio Windows. O **scrcpy** já vem junto.

### 📱 Xerife Desk para Android

O app do celular é **instalado sozinho** pelo programa do Windows na primeira conexão, e **atualizado** sozinho quando você usa uma versão nova do programa. O APK separado serve para:
- instalar ou atualizar **direto no celular**;
- usar o Desk **sem PC**, em celulares com saída de vídeo ou com tela sem fio.

No próprio celular, o ícone **Xerife Desk** abre uma tela que mostra o que está liberado (permissões) e abre a área de trabalho numa tela externa. Também dá para usar o celular como **touchpad** e controle de jogo para o Desk.

---

## Download e instalação

| | Arquivo | Para quem |
|---|---|---|
| 🧩 **Windows: instalador** | [`XerifeDesk-Instalador.exe`](../../releases/latest/download/XerifeDesk-Instalador.exe) | Instala só para o seu usuário, **sem pedir administrador**. Cria atalho no Menu Iniciar e na Área de Trabalho, e aparece em **Aplicativos instalados** para desinstalar. |
| 📦 **Windows: portátil** | [`XerifeDesk-Portatil.zip`](../../releases/latest/download/XerifeDesk-Portatil.zip) | Descompacte em qualquer pasta ou pendrive e abra o `XerifeDesk.exe`. As opções ficam na própria pasta. |
| 📱 **Android: APK** | [`XerifeDesk.apk`](../../releases/latest/download/XerifeDesk.apk) | Para instalar o app direto no celular. **Não é obrigatório**: o programa do Windows já leva o APK e instala sozinho. |

**O instalador e a versão portátil já vêm completos**:
- o programa do Windows;
- o app do celular (APK);
- o **scrcpy** com o **adb**.

Não precisa baixar mais nada.

**Requisitos:**
- **PC:** Windows 10 ou 11, 64 bits.
- **Celular:** Android 10 ou mais novo. Recomendado Android 12+, testado no Android 13.
- **Cabo USB** com dados, ou o PC e o celular na **mesma rede Wi-Fi**.

> **Aviso do SmartScreen:** como o programa não tem assinatura digital paga, o Windows pode mostrar "O Windows protegeu o computador". Clique em **Mais informações › Executar assim mesmo**.

> **Instalar o APK no celular:** abra o arquivo baixado e permita "instalar apps desconhecidos" para o navegador ou o gerenciador de arquivos, quando o Android pedir. O Play Protect pode avisar que o app é desconhecido; é só confirmar a instalação.

---

## Primeira conexão, passo a passo

1. **No celular**, ative as **Opções do desenvolvedor**:
   - abra **Configurações › Sobre o telefone**;
   - toque **7 vezes** em **Número da versão**.
2. Em **Configurações › Sistema › Opções do desenvolvedor**, ligue a **Depuração USB**.
3. **Ligue o celular no PC** pelo cabo e aceite o aviso **"Permitir depuração USB"**. Marque "Sempre permitir deste computador".
4. **No PC**, abra o **Xerife Desk**, escolha o celular e clique em **Abrir Xerife Desk**.
   - Na primeira vez, ele instala o app no celular e libera as permissões sozinho.
5. A área de trabalho abre no monitor. Na janela do Desk:
   - o **mouse** e o **teclado** do PC já funcionam;
   - **Ctrl+1** prende os dois no Desk, para os atalhos (Win, Alt+Tab, Alt+F4) irem para o celular.

**Sem cabo, da próxima vez:** depois da primeira conexão pelo cabo, o programa deixa o Wi-Fi pronto. Também dá para parear direto pelo Wi-Fi na aba **Parear por Wi-Fi**: no celular, abra **Depuração sem fio › Parear dispositivo com QR code**.

> **Para jogar com o menor atraso, use o cabo USB.** Pelo Wi-Fi funciona, mas cada quadro demora um pouco mais.

---

## Tour com imagens

### Área de trabalho e widgets
Ícones na mesa e widgets de vidro que você arrasta e organiza: **clima** (sem conta, pelo Open-Meteo), **relógio**, **calendário**, **monitor** de processador e memória, **armazenamento e bateria**. Também aceita os **widgets dos seus apps** (botão direito na mesa › Adicionar widget). No canto fica a marca d'água discreta.

### Launchpad
Todos os apps do celular em grade, com **busca enquanto digita** e **categorias** (Jogos, Social, Vídeo e música, Fotos, Trabalho, Ferramentas). Abre com a tecla **Win** ou no botão do canto. Quem prefere tem o **Menu Iniciar** compacto, com fixados e recentes.

![Launchpad com busca e categorias](docs/imagens/02-launchpad.jpg)

### Central de controle
Ela traz:
- os **modos de uso**:
  - **Área de trabalho:** apps em janelas livres;
  - **Tablet:** apps em tela inteira;
  - **Lado a lado:** duas janelas encaixadas;
  - **Jogo:** tela cheia + mapa de teclas;
- volume;
- interruptores de verdade: Wi-Fi, Bluetooth, Não perturbe, Lanterna, Modo escuro, Economia de bateria, **Tela do celular apagada**, **Modo desempenho** e **Modo leve**;
- captura e gravação de tela;
- **escala da tela**, de 100% a 200%.

![Central de controle](docs/imagens/03-central.jpg)

### Janelas de verdade
Cada app abre numa janela com a pílula de controles:
- **tamanhos prontos:** 1280×720, 1600×900, retrato, metades e quartos;
- minimizar, maximizar e fechar;
- **segurar o maximizar** (ou **F11**) deixa o app em **tela cheia**, e a barra de tarefas some.

Arraste a janela até a borda para **encaixar** na metade ou no quarto da tela.

![Duas janelas lado a lado na área de trabalho](docs/imagens/04-janelas.jpg)

### Recentes e Alt+Tab
O botão **□** da barra (ou **Alt+Tab**) mostra os apps abertos para trocar rápido. Os botões **◁ ○ □** funcionam como a navegação do Android: voltar, início e recentes.

![Recentes](docs/imagens/05-recentes.jpg)

### Menu da área de trabalho
O botão direito na mesa traz:
- Launchpad, Adicionar widget, Ferramentas e Central;
- a troca de **modo** (Área de trabalho, Tablet, Lado a lado, Jogo);
- ocultar widgets.

![Menu do botão direito na área de trabalho](docs/imagens/06-menu.jpg)

### Ferramentas
- **Limpeza:** apaga o cache dos apps e arquivos temporários.
- **Otimizar.**
- **Tarefas:** gerenciador de apps abertos, com botão de fechar.
- **Desempenho:** gráficos ao vivo de CPU, memória, temperatura e **FPS do app em foco**.
- **Arquivos do PC.**

![Ferramentas com gráficos de desempenho ao vivo](docs/imagens/07-ferramentas.jpg)

---

## Todos os recursos

<details open>
<summary><b>Área de trabalho</b></summary>

- **Janelas livres:** mover, redimensionar, minimizar, maximizar, fechar e **tela cheia** (F11 ou segurar o maximizar).
- **Encaixe nas bordas** ao arrastar (metades e quartos), com prévia, e pelo teclado com **Win+setas**.
- **Tamanhos fixos** por app (1280×720, 1600×900, 960×540, 800×600, retrato).
- **4 áreas de trabalho:** Win+Ctrl+setas ou Win+Ctrl+1 a 4 para trocar, Win+Shift+1 a 4 para mover a janela.
- **Alt+Tab** com os apps abertos, e **Recentes** fixo pelo botão □.
- **Protetor de tela** depois de alguns minutos parado.
- **Papéis de parede** originais, as **suas fotos** e troca automática.
- **Cursor** personalizado no PC.
- **Marca d'água** discreta no canto.
</details>

<details>
<summary><b>Barra de tarefas</b></summary>

- **Botão Iniciar:** um clique abre o Launchpad.
- **Navegação do Android:** ◁ voltar, ○ início (segurar abre o Launchpad) e □ recentes. Pode ser desligada.
- Busca, seletor das 4 áreas de trabalho e botão de mostrar a mesa.
- **Apps abertos e fixados**, com indicador do app em foco.
- **Bandeja:** Wi-Fi, volume, bateria, data e hora, avisos e Central de controle.
- **Contador de FPS** (opcional).
</details>

<details>
<summary><b>Launchpad, Menu Iniciar e busca</b></summary>

- **Launchpad** em grade, centralizado, com **categorias automáticas** e busca.
- **Menu Iniciar** compacto: busca, fixados, recentes e todos os apps.
- **Busca** (Win+S) direto no Launchpad.
</details>

<details>
<summary><b>Notificações</b></summary>

- **Balões** no canto da tela quando chega um aviso, com **resposta direta** (WhatsApp, Telegram e outros apps que permitem).
- **Central de avisos** agrupada por app, com "Limpar tudo".
</details>

<details>
<summary><b>Central de controle</b></summary>

- **Modos de uso:** Área de trabalho, Tablet, Lado a lado e Jogo.
- **Volume** e interruptores de verdade: Wi-Fi, Bluetooth, Não perturbe, Lanterna, Modo escuro e Economia de bateria.
- **Tela do celular apagada:** o monitor continua, a tela do celular apaga para poupar bateria.
- **Modo desempenho** (opcional):
  - desempenho fixo do processador, quando o aparelho aceita;
  - sem economia de bateria;
  - a maior taxa de quadros da tela;
  - apps parados em segundo plano fechados;
  - o **modo de jogo do Android** no app da frente.

  O celular esquenta e gasta mais bateria. Desligar volta tudo ao normal.
- **Modo leve:** menos animações e efeitos, para celulares mais simples. Liga sozinho em aparelhos com até 4 GB.
- **Escala da tela de 100% a 200%**, de 10 em 10.
</details>

<details>
<summary><b>Arquivos, ferramentas e extras</b></summary>

- **Explorador de arquivos** feito para mouse e teclado: abas, barra lateral, lista ou grade.
- **Ferramentas:** Limpeza, Otimizar, Tarefas, Desempenho ao vivo (CPU, memória, temperatura, FPS) e Arquivos do PC.
- **Teclado ABNT2** do PC funcionando certo no celular (ç, acentos).
- **Touchpad:** o celular vira touchpad e controle para o Desk.
- **Aviso de versão nova**, uma vez por dia.
- **Tela externa automática:** com HDMI, USB-C com vídeo ou tela sem fio, o Desk abre sozinho nela.
</details>

<details>
<summary><b>Programa do Windows</b></summary>

- **Detecção automática do PC e do celular.** Escolhe a qualidade sozinho; em celulares com até 4 GB limita a tela a 1600×900 para responder mais rápido.
- **Qualidades:** Automática, Leve, Equilibrada, Máxima e **Jogo (menor atraso)**, que usa 1280×720 a 60 fps.
- **Vídeo de baixa latência:** H.264 sem quadros B, codificador do celular em prioridade de tempo real e sem buffer no PC.
- **Pareamento por Wi-Fi** com QR code ou código.
- **Prender mouse e teclado** (Ctrl+1, configurável), com aviso na tela.
- **Captura** (Ctrl+Alt+S) e **gravação** (Ctrl+Alt+R) da tela do Desk.
- **Som do celular no PC** (opcional).
- Ícone na **bandeja** e aviso quando a CPU do celular fica no limite.
</details>

---

## Jogos com teclado e mouse (sem atraso)

Abra o jogo e aperte **Win+K** para montar o **mapa de teclas**. Coloque na tela:
- **botões:** uma tecla vira um toque naquele ponto;
- **direcional:** W, A, S, D movem o analógico;
- **mira:** o mouse move a câmera.

O mapa fica salvo **por jogo** e volta sozinho quando você abre o jogo de novo.

Para o **menor atraso possível**:
1. Use o **cabo USB** e a qualidade **Jogo (menor atraso)** nas Opções do programa.
2. Aperte **Ctrl+1** para **prender mouse e teclado** no Desk.
3. Com o mapa ativo, o programa manda as teclas e o **movimento cru do mouse** direto para o motor no celular. O mapa roda **dentro do motor**, sem passar pelo Android:
   - cada tecla vira toque em poucos milissegundos (cerca de **5 ms** no teste);
   - a mira segue o mouse sem o cursor do Windows no meio.
4. Ligue o **Modo desempenho** na Central de controle para o celular usar tudo o que tem.

**Tecla da mira:** ` (acento grave) ou F1 liga e desliga a mira. Com ela ligada, o clique esquerdo e o direito viram os botões do jogo que você mapeou.

---

## Atalhos

| Atalho | Ação |
|---|---|
| **Win** | Launchpad |
| **Win+S** | Buscar apps |
| **Win+A** | Central de controle |
| **Win+N** | Notificações |
| **Win+E** | Arquivos |
| **Win+D** | Mostrar a área de trabalho |
| **Win+K** | Mapa de teclas do jogo |
| **Win+↑ / ↓** | Maximizar / minimizar |
| **Win+← / →** | Encaixar na metade esquerda / direita |
| **Win+Ctrl+← / →** ou **Win+Ctrl+1…4** | Trocar de área de trabalho |
| **Win+Shift+1…4** | Mover a janela para outra área |
| **Alt+Tab** | Trocar de janela |
| **Alt+F4** | Fechar a janela |
| **F11** | Tela cheia do app |
| **Ctrl+1** (no PC, configurável) | Prender / soltar mouse e teclado no Desk |
| **Ctrl+Alt+S** / **Ctrl+Alt+R** (no PC) | Capturar / gravar a tela do Desk |
| **Ctrl direito+F** (no PC) | Tela cheia / janela no monitor do PC |

> Os atalhos com **Win**, **Alt+Tab** e **Alt+F4** vão para o celular quando o mouse e o teclado estão **presos** (Ctrl+1). Soltos, o Windows fica com eles.

---

## Como funciona por dentro

| Parte | Como funciona |
|---|---|
| **Tela no monitor** | O programa do Windows usa o [scrcpy](https://github.com/Genymobile/scrcpy) para criar uma **tela virtual** no celular (`--new-display`) do tamanho do monitor. O vídeo vem em H.264 de baixa latência, codificado pelo hardware do celular, e o teclado e o mouse vão por UHID, como se estivessem ligados no celular. |
| **Área de trabalho** | Uma Activity Android (`Desk`) que ocupa essa tela virtual. Toda a interface é feita em código (sem XML de layout, sem AndroidX). Barra, menus e balões são janelas sobrepostas de um serviço de acessibilidade, para ficarem por cima dos apps. |
| **Motor de janelas** | Um processo Java pequeno iniciado com a permissão do shell do adb (`app_process`). Ele fala com o `ActivityTaskManager` e o `WindowOrganizer` do Android para listar, mover, redimensionar, minimizar e fechar as janelas dos apps, e com o `InputManager` para injetar toques. Escuta só em `127.0.0.1`, com uma senha nova a cada sessão. |
| **Jogos** | O mapa de teclas roda dentro do motor: a tecla chega do PC e vira toque em multitoque (até 10 dedos), com relógio de 8 ms para o direcional e a mira, e só enquanto há algo ativo. O mouse cru chega por um gancho de mouse do Windows que fica ligado **só enquanto a mira está ligada**. |
| **Programa do Windows** | C# 5 + WinForms sobre o .NET Framework 4, compilado com o `csc.exe` que já vem no Windows. Instala o APK, libera permissões pelo adb, detecta o hardware para escolher a qualidade e repassa os atalhos. |
| **App Android** | Java 8, compilado sem Gradle (aapt2, javac, d8, apksigner). O APK tem menos de 1 MB. |

---

## Compilar a partir do código

### App Android (`XerifeDesk.apk`)
Precisa de:
- **JDK 17+** (variável `JAVA_HOME`);
- **Android SDK** com `build-tools 35.0.0` e `platforms/android-35` (variável `ANDROID_HOME`).

```powershell
powershell -ExecutionPolicy Bypass -File .\compilar.ps1
```

- O APK sai na raiz do projeto.
- Na primeira vez, o script cria uma chave de assinatura própria (`assinatura.jks`). **Guarde essa chave:** sem ela não dá para atualizar o app já instalado.
- `-SoChecar` só confere se o código compila.

### Programa do Windows e os downloads
Precisa de:
- o **scrcpy 5.0.1** para Windows descompactado. Ajuste o caminho `SCRCPY` no topo de `windows\fonte\compilar.bat`;
- o APK já compilado (passo anterior).

```powershell
cd windows\fonte
.\compilar.bat
```

Na pasta `dist\` saem os três downloads:
- `XerifeDesk-Instalador.exe`;
- `XerifeDesk-Portatil.zip`;
- `XerifeDesk.apk`.

O ícone pode ser gerado de novo com `windows\fonte\gerar_icone.py` (Python + Pillow).

### Script PowerShell (alternativa ao programa)
`pc\XerifeDesk.ps1 -Aparelho <serial>` abre o Desk direto pelo PowerShell. É útil para testes e precisa do scrcpy e do APK.

### Estrutura do projeto
```
xerife-desk-android/
├─ src/br/com/xerifetech/desk/   app Android (Java)
│  ├─ Desk.java          área de trabalho, barra, menus, Central
│  ├─ Motor.java         motor de janelas e toques (roda pelo adb shell)
│  ├─ MotorCliente.java  conversa do app com o motor
│  ├─ Janelas.java       pílula, encaixe, Alt+Tab, recentes, áreas de trabalho
│  ├─ Mapa.java          mapa de teclas para jogos
│  ├─ Teclas.java        atalhos de teclado (serviço de acessibilidade)
│  ├─ Widgets.java       widgets da mesa e dos apps
│  ├─ Controles.java     interruptores e escala da Central
│  ├─ Ferramentas.java   limpeza, tarefas, desempenho
│  ├─ Explorador.java    explorador de arquivos
│  └─ …                  Launchpad, Menu Iniciar, balões, protetor, touchpad, papéis
├─ res/, assets/         textos, configuração da acessibilidade, papéis de parede
├─ AndroidManifest.xml
├─ compilar.ps1          compila o APK
├─ windows/fonte/        programa do Windows e instalador (C#)
├─ pc/XerifeDesk.ps1     abre o Desk pelo PowerShell
├─ docs/imagens/         imagens desta página
├─ versao.json           aviso de versão nova do app
└─ LICENCA.txt
```

---

## Segurança e privacidade

- **Sem conta e sem rastreamento:** nada é enviado para servidores do Xerife Desk. As únicas conexões são:
  - a do **widget de clima**: na primeira vez ele consulta o **ipwho.is** para sugerir a sua cidade (você confirma ou escolhe outra), e a previsão vem do **Open-Meteo** só com o nome da cidade. Dá para ocultar o widget;
  - o **aviso de versão nova**, que lê o `versao.json` deste repositório uma vez por dia.
- **O motor só escuta no próprio celular** (`127.0.0.1`) e só aceita quem tem a senha da sessão, que muda a cada conexão.
- **Permissões:** acessibilidade (barra e atalhos sobre os apps), notificações (balões e central de avisos), arquivos (explorador) e calendário (widget). Elas são liberadas pelo programa do Windows via adb, sem root.
- **Modo desempenho e Modo leve são opcionais** e desfazem o que mudaram ao desligar.
- **Desinstalar:**
  - no PC, por **Configurações › Aplicativos instalados › Xerife Desk**, ou apagando a pasta da versão portátil;
  - no celular, como qualquer app.
- **Código aberto** neste repositório, para qualquer um conferir.

---

## Perguntas frequentes

**Meu celular não tem saída de vídeo no USB-C. Funciona?**
Sim, é para isso que ele foi feito: a imagem vai pelo cabo USB comum (ou pelo Wi-Fi) até o PC, que mostra no monitor.

**Precisa de root?**
Não. Só da **Depuração USB** ligada.

**Funciona sem PC?**
Em celulares com saída de vídeo (USB-C/HDMI) ou com tela sem fio (Miracast), o app abre sozinho na tela externa. Os recursos que dependem do motor ficam limitados: minimizar, maximizar e fechar janelas, interruptores da Central e jogos sem atraso. O motor só pode ser iniciado pelo adb, então eles precisam ter passado pelo PC naquela sessão.

**Pesa no celular?**
Em aparelhos com até 4 GB, o **Modo leve** liga sozinho e a tela fica em 1600×900. O motor fica parado quando não há nada para fazer.

**Tem atraso nos jogos?**
Pouco. Use o cabo, a qualidade **Jogo (menor atraso)**, **Ctrl+1** e o **Modo desempenho**. Veja [Jogos com teclado e mouse](#jogos-com-teclado-e-mouse-sem-atraso).

**O Windows bloqueou o programa.**
É o SmartScreen, porque o programa não tem assinatura digital paga. Clique em **Mais informações › Executar assim mesmo**.

**Em qual celular foi testado?**
Num Hotwav T7 (Android 13, Helio P60, 4 GB), um aparelho de entrada e sem saída de vídeo.

---

## Licença e créditos

**Gratuito, com venda proibida.** Pode usar e compartilhar sem modificar, mantendo o crédito. Veja [`LICENCA.txt`](LICENCA.txt).

O download do Windows inclui o [**scrcpy**](https://github.com/Genymobile/scrcpy) da Genymobile (licença Apache 2.0), com o **adb**, o **FFmpeg** e o **SDL** que vêm com ele, cada um sob a própria licença. Android é marca do Google LLC; Windows é marca da Microsoft. O Xerife Desk não é afiliado a nenhuma delas.

<p align="center">
  <img src="docs/imagens/logo.png" width="48" alt=""><br>
  <b>Criado por Xerife Tech</b><br>
  <a href="https://www.youtube.com/@xerifetech">youtube.com/@xerifetech</a>
</p>
