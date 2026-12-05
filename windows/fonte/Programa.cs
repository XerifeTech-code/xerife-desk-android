// Xerife Desk - programa Windows (1 clique) que liga o modo PC do Android.
// Equivale ao XerifeDesk.ps1: acha o celular, instala/atualiza o app, libera permissoes, sobe o motor
// de janelas e abre o scrcpy com uma tela virtual. Compila com o csc do .NET Framework 4 (C# 5): ver compilar.bat.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.IO;
using System.Security.Cryptography;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows.Forms;

namespace XerifeDesk
{
    public class Opc
    {
        public Param P; public bool Cheia, Som, MouseJogo; public int Cursor; public string Atalho; public string PerfilTxt;
    }

    static class Programa
    {
        public static string ArqLog = Path.Combine(Path.GetTempPath(), "xerife_desk_win.log");

        [STAThread]
        static int Main(string[] args)
        {
            try
            {
                if (args.Length >= 3 && args[0] == "--qr")
                {
                    bool[,] m = Qr.Codificar(args[1]);
                    int esc = args.Length > 3 ? int.Parse(args[3]) : 8;
                    using (Bitmap b = Qr.ParaBitmap(m, esc)) b.Save(args[2], System.Drawing.Imaging.ImageFormat.Png);
                    return 0;
                }
                string pasta = AppDomain.CurrentDomain.BaseDirectory;
                string sc = Path.Combine(pasta, "scrcpy");
                string adb = Path.Combine(sc, "adb.exe");
                Adb.Exe = File.Exists(adb) ? adb : "adb";
                if (Directory.Exists(sc))
                {
                    Environment.SetEnvironmentVariable("PATH", sc + ";" + Environment.GetEnvironmentVariable("PATH"));
                    if (File.Exists(adb)) Environment.SetEnvironmentVariable("ADB", adb);
                }
                if (File.Exists(adb)) Janela.FecharOutrosAdb(adb);
                if (args.Length >= 2 && args[0] == "--listar")
                {
                    StringBuilder sb = new StringBuilder();
                    foreach (Dispositivo d in Adb.Dispositivos()) sb.AppendLine(d.Modelo + " | Android " + d.Android + " | " + d.Tipo + " | " + d.Estado + " | " + d.Serial);
                    File.WriteAllText(args[1], sb.ToString(), Encoding.UTF8);
                    return 0;
                }
            }
            catch (Exception ex) { try { File.WriteAllText(Path.Combine(Path.GetTempPath(), "xerife_desk_erro.txt"), ex.ToString()); } catch { } return 1; }

            try { Process.GetCurrentProcess().PriorityClass = ProcessPriorityClass.BelowNormal; } catch { }
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Cursores.Restaurar();
            AppDomain.CurrentDomain.ProcessExit += delegate { Cursores.Restaurar(); };
            Application.ThreadException += delegate(object s, ThreadExceptionEventArgs e) { Cursores.Restaurar(); Janela.Registrar("ERRO: " + e.Exception); };
            AppDomain.CurrentDomain.UnhandledException += delegate(object s, UnhandledExceptionEventArgs e) { Cursores.Restaurar(); Janela.Registrar("ERRO: " + e.ExceptionObject); };
            try { Application.Run(new Janela(args)); }
            finally { Cursores.Restaurar(); }
            return 0;
        }
    }

    public class Janela : Form
    {
        const string PAC = "br.com.xerifetech.desk";
        Config cfg; string pasta; string[] args;
        Panel lateral, area, pgConectar, pgParear, pgUso, pgPassos;
        BotaoG navConectar, navParear, navPassos;
        ListBox lista; Label lblVazio, lblStatus; BotaoG btnAbrir, btnAtualizar;
        Escolha cbQual, cbRes, cbDpi, cbFps, cbTaxa, cbCursor; Label lblPerfilCon, lblPerfilOp, lblPerfilPasso; BotaoG btnDetectar, navOpcoes; Panel pgOpcoes; Perfil perfil; Alternador tCheia, tSom, tMouse, tLeve; TextBox txAtalho;
        PictureBox pbQr; Label lblQrStatus, lblCodStatus; BotaoG btnQr, btnQrCancel; TextBox txIp, txCod, txManual;
        volatile bool cancelaQr, pareando;
        Label lblUsoCel, lblUsoMotor, lblUsoTela, lblUsoMouse; TextBox txLog; BotaoG btnEncerrar, btnTrava;
        Ilustracao ilu; Label lblPassoTit, lblPassoTxt, lblPassoNum; BotaoG btnVoltar, btnProx; int passo;
        volatile bool ocupado, emUso;
        Process scr, motor; Trava trava; NotifyIcon bandeja; Thread sessao;
        string autoSerial; int encerrarApos; string capturaArq, capturaPg; bool autoFeito;
        Dispositivo atual; Process rec; string recArq, telaAtual, serialAtual, pastaBalao; volatile bool parandoRec; ContextMenuStrip menuBandeja; ToolStripMenuItem miGravar;

        // outro programa com um adb de versão diferente (Android Studio, outros espelhadores) derruba a conexão do nosso a cada
        // comando ("server version doesn't match"): fecha esses adb antes de começar
        public static void FecharOutrosAdb(string nosso)
        {
            try
            {
                foreach (Process p in Process.GetProcessesByName("adb"))
                {
                    string caminho = null;
                    try { caminho = p.MainModule.FileName; } catch { }
                    if (caminho != null && string.Equals(Path.GetFullPath(caminho), Path.GetFullPath(nosso), StringComparison.OrdinalIgnoreCase)) continue;
                    try { p.Kill(); p.WaitForExit(3000); Registrar("Fechei outro adb que atrapalhava a conexão: " + (caminho ?? "pid " + p.Id)); } catch { }
                }
            }
            catch { }
        }

        static readonly object trLog = new object();
        public static void Registrar(string t)
        {
            try { lock (trLog) File.AppendAllText(Programa.ArqLog, DateTime.Now.ToString("HH:mm:ss") + " " + t + "\r\n", Encoding.UTF8); } catch { }
        }

        // ---------- fabrica de controles ----------
        static Label Rot(Control pai, string t, int x, int y, int w, int h, float tam, Color cor, bool neg)
        {
            Label l = new Label(); l.Text = t; l.SetBounds(x, y, w, h); l.Font = Desenho.Fonte(tam, neg); l.ForeColor = cor;
            l.BackColor = pai.BackColor; l.AutoSize = false; pai.Controls.Add(l); return l;
        }
        static BotaoG Bot(Control pai, string t, int x, int y, int w, int h, EstiloBotao e)
        {
            BotaoG b = new BotaoG(); b.Text = t; b.SetBounds(x, y, w, h); b.Estilo = e; b.BackColor = pai.BackColor; pai.Controls.Add(b); return b;
        }
        static Escolha Combo(Control pai, int x, int y, int w, params string[] itens)
        {
            Escolha c = new Escolha(itens); c.BackColor = pai.BackColor; c.SetBounds(x, y, w, 30); pai.Controls.Add(c); return c;
        }
        static Alternador Alt(Control pai, string t, int x, int y, int w)
        {
            Alternador a = new Alternador(); a.Text = t; a.SetBounds(x, y, w, 28); a.BackColor = pai.BackColor; pai.Controls.Add(a); return a;
        }
        static TextBox Caixa(Control pai, int x, int y, int w)
        {
            TextBox t = new TextBox(); t.BorderStyle = BorderStyle.FixedSingle; t.BackColor = Cor.Cartao2; t.ForeColor = Cor.Texto;
            t.Font = Desenho.Fonte(10f, false); t.SetBounds(x, y, w, 28); pai.Controls.Add(t); return t;
        }
        static Panel Pagina(Control pai)
        {
            Panel p = new Panel(); p.Dock = DockStyle.Fill; p.BackColor = Cor.Fundo; p.Visible = false; pai.Controls.Add(p); return p;
        }
        static string Aleatorio(int n, string alfa)
        {
            byte[] b = new byte[n]; new RNGCryptoServiceProvider().GetBytes(b);
            StringBuilder sb = new StringBuilder(); for (int i = 0; i < n; i++) sb.Append(alfa[b[i] % alfa.Length]); return sb.ToString();
        }
        void UI(Action a) { if (IsDisposed || !IsHandleCreated) return; try { BeginInvoke(a); } catch { } }

        static Icon FazerIcone()
        {
            Bitmap b = new Bitmap(32, 32);
            using (Graphics g = Graphics.FromImage(b))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias; g.Clear(Color.Transparent);
                RectangleF r = new RectangleF(1, 1, 30, 30);
                using (GraphicsPath p = Desenho.Redondo(r, 8)) using (LinearGradientBrush lg = new LinearGradientBrush(r, Cor.Violeta, Cor.Azul, 45f)) g.FillPath(lg, p);
                using (Font f = new Font("Segoe UI", 15f, FontStyle.Bold, GraphicsUnit.Pixel))
                {
                    StringFormat sf = new StringFormat(); sf.Alignment = StringAlignment.Center; sf.LineAlignment = StringAlignment.Center;
                    g.DrawString("X", f, Brushes.White, new RectangleF(0, 1, 32, 32), sf);
                }
            }
            return Icon.FromHandle(b.GetHicon());
        }

        public Janela(string[] a)
        {
            args = a;
            pasta = AppDomain.CurrentDomain.BaseDirectory;
            cfg = Config.Carregar(Path.Combine(pasta, "config.json"));
            for (int i = 0; i < a.Length; i++)
            {
                if (a[i] == "--auto" && i + 1 < a.Length) autoSerial = a[i + 1];
                if (a[i] == "--encerrar-apos" && i + 1 < a.Length) int.TryParse(a[i + 1], out encerrarApos);
                if (a[i] == "--captura" && i + 2 < a.Length) { capturaArq = a[i + 1]; capturaPg = a[i + 2]; }
            }
            Text = "Xerife Desk";
            Font = Desenho.Fonte(9.5f, false);
            BackColor = Cor.Fundo; ForeColor = Cor.Texto;
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(900, 600);
            try { Icon = FazerIcone(); } catch { }
            DoubleBuffered = true;

            Montar();
            Carregar();
            FormClosing += AoFechar;
            Shown += AoMostrar;
        }

        // ---------- montagem da interface ----------
        void Montar()
        {
            lateral = new Panel(); lateral.SetBounds(0, 0, 200, 600); lateral.BackColor = Color.FromArgb(18, 19, 29); Controls.Add(lateral);
            lateral.Paint += delegate(object s, PaintEventArgs e)
            {
                Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
                RectangleF lg = new RectangleF(18, 22, 36, 36);
                using (GraphicsPath p = Desenho.Redondo(lg, 10)) using (LinearGradientBrush br = new LinearGradientBrush(lg, Cor.Violeta, Cor.Azul, 45f)) g.FillPath(br, p);
                using (Font f = Desenho.Fonte(15f, true)) { StringFormat sf = new StringFormat(); sf.Alignment = StringAlignment.Center; sf.LineAlignment = StringAlignment.Center; g.DrawString("X", f, Brushes.White, lg, sf); }
                using (Font f = Desenho.Fonte(14f, true))
                {
                    RectangleF tr = new RectangleF(62, 26, 130, 30);
                    using (LinearGradientBrush br = new LinearGradientBrush(tr, Cor.Violeta, Cor.Azul, 0f)) g.DrawString("Xerife Desk", f, br, 62, 27);
                }
                using (Font f = Desenho.Fonte(8f, false)) g.DrawString("Xerife Tech", f, new SolidBrush(Color.FromArgb(90, 93, 115)), 18, 570);
            };
            navConectar = Bot(lateral, "Conectar", 12, 88, 176, 42, EstiloBotao.Nav);
            navParear = Bot(lateral, "Parear por Wi-Fi", 12, 136, 176, 42, EstiloBotao.Nav);
            navOpcoes = Bot(lateral, "Opções", 12, 184, 176, 42, EstiloBotao.Nav);
            navPassos = Bot(lateral, "Primeiros passos", 12, 232, 176, 42, EstiloBotao.Nav);
            navConectar.Click += delegate { Mostrar(pgConectar); };
            navParear.Click += delegate { Mostrar(pgParear); };
            navOpcoes.Click += delegate { Mostrar(pgOpcoes); };
            navPassos.Click += delegate { passo = 0; AtualizaPasso(); Mostrar(pgPassos); };

            area = new Panel(); area.SetBounds(200, 0, 700, 600); area.BackColor = Cor.Fundo; Controls.Add(area);
            pgConectar = Pagina(area); pgParear = Pagina(area); pgUso = Pagina(area); pgPassos = Pagina(area); pgOpcoes = Pagina(area);
            MontarConectar(); MontarOpcoes(); MontarParear(); MontarUso(); MontarPassos();
        }

        void MontarConectar()
        {
            Panel p = pgConectar;
            Rot(p, "Conectar", 28, 18, 400, 36, 20f, Cor.Texto, true);
            Rot(p, "Escolha o celular e abra a área de trabalho no monitor.", 28, 54, 500, 22, 9.5f, Cor.Suave, false);
            btnAtualizar = Bot(p, "Atualizar", 556, 22, 116, 36, EstiloBotao.Normal);
            btnAtualizar.Click += delegate { Atualizar(); };

            Cartao cl = new Cartao(); cl.SetBounds(28, 88, 644, 316); p.Controls.Add(cl);
            lista = new ListBox(); lista.SetBounds(8, 8, 628, 300); lista.BorderStyle = BorderStyle.None; lista.BackColor = Cor.Cartao;
            lista.DrawMode = DrawMode.OwnerDrawFixed; lista.ItemHeight = 52; lista.IntegralHeight = false; lista.DrawItem += DesenhaItem;
            lista.SelectedIndexChanged += delegate { AtualizaBotao(); };
            cl.Controls.Add(lista);
            lblVazio = Rot(cl, "Procurando celulares...", 20, 130, 600, 50, 10f, Cor.Suave, false);
            lblVazio.TextAlign = ContentAlignment.MiddleCenter; lblVazio.BringToFront();

            lblPerfilCon = Rot(p, "", 28, 416, 644, 40, 9.5f, Cor.Suave, false);
            lblStatus = Rot(p, "", 28, 504, 390, 56, 9.5f, Cor.Suave, false);
            btnAbrir = Bot(p, "Abrir Xerife Desk", 432, 504, 240, 52, EstiloBotao.Primario);
            btnAbrir.Font = Desenho.Fonte(11.5f, true);
            btnAbrir.Click += delegate { AbrirDesk(); };
        }

        void MontarOpcoes()
        {
            Panel p = pgOpcoes;
            Rot(p, "Opções", 28, 18, 400, 36, 20f, Cor.Texto, true);
            Rot(p, "Tudo é salvo ao abrir o Desk. \"Automático\" usa o perfil detectado neste PC.", 28, 54, 600, 22, 9.5f, Cor.Suave, false);
            Cartao pf = new Cartao(); pf.SetBounds(28, 88, 644, 80); p.Controls.Add(pf);
            lblPerfilOp = Rot(pf, "", 20, 12, 470, 56, 10f, Cor.Texto, false);
            btnDetectar = Bot(pf, "Detectar de novo", 500, 20, 130, 40, EstiloBotao.Normal);
            btnDetectar.Click += delegate { DetectarPerfil(); };

            Cartao co = new Cartao(); co.SetBounds(28, 180, 644, 376); p.Controls.Add(co);
            Rot(co, "Qualidade", 20, 12, 190, 20, 9f, Cor.Suave, false);
            Rot(co, "Resolução da tela virtual", 230, 12, 190, 20, 9f, Cor.Suave, false);
            Rot(co, "Escala (dpi)", 440, 12, 190, 20, 9f, Cor.Suave, false);
            cbQual = Combo(co, 20, 34, 190, "Automática", "Leve", "Equilibrada", "Máxima", "Jogo (menor atraso)");
            cbRes = Combo(co, 230, 34, 190, "Automático", "Do monitor", "1280x720", "1600x900", "1920x1080", "2560x1440");
            cbDpi = Combo(co, 440, 34, 190, "Automático", "120", "140", "160", "200", "240");
            Rot(co, "Quadros por segundo", 20, 80, 190, 20, 9f, Cor.Suave, false);
            Rot(co, "Taxa de bits do vídeo", 230, 80, 190, 20, 9f, Cor.Suave, false);
            Rot(co, "Cursor do mouse no Desk", 440, 80, 190, 20, 9f, Cor.Suave, false);
            cbFps = Combo(co, 20, 102, 190, "Automático", "30", "60", "90", "120");
            cbTaxa = Combo(co, 230, 102, 190, "Automático", "4M", "6M", "10M", "16M", "24M");
            cbCursor = Combo(co, 440, 102, 190, Cursores.Nomes);
            Rot(co, "Atalho para prender/soltar mouse e teclado", 20, 148, 300, 20, 9f, Cor.Suave, false);
            txAtalho = Caixa(co, 20, 170, 190); txAtalho.ReadOnly = true; txAtalho.Cursor = Cursors.Hand;
            txAtalho.KeyDown += AoTeclaAtalho;
            Rot(co, "Clique no campo e aperte a combinação nova.", 230, 176, 400, 20, 8.5f, Cor.Suave, false);
            tCheia = Alt(co, "Tela cheia", 20, 226, 200);
            tSom = Alt(co, "Som no celular também", 215, 226, 205);
            tMouse = Alt(co, "Mouse para jogos (captura)", 435, 226, 205);
            tLeve = Alt(co, "Modo leve no celular (menos efeitos)", 20, 270, 300);
            Rot(co, "Capturar: Ctrl+Alt+S   |   Gravar: Ctrl+Alt+R   |   Modo leve: 1280x720, 30 quadros e animações reduzidas.", 20, 318, 604, 40, 8.5f, Cor.Suave, false);
        }

        void MontarParear()
        {
            Panel p = pgParear;
            Rot(p, "Parear por Wi-Fi", 28, 18, 400, 36, 20f, Cor.Texto, true);
            Rot(p, "Sem cabo (Android 11 ou mais novo). Celular e PC na mesma rede Wi-Fi.", 28, 54, 600, 22, 9.5f, Cor.Suave, false);
            Cartao q = new Cartao(); q.SetBounds(28, 88, 340, 470); p.Controls.Add(q);
            Rot(q, "Por QR code", 20, 12, 300, 24, 12f, Cor.Texto, true);
            pbQr = new PictureBox(); pbQr.SetBounds(45, 46, 250, 250); pbQr.BackColor = Cor.Cartao2; pbQr.SizeMode = PictureBoxSizeMode.CenterImage; q.Controls.Add(pbQr);
            Rot(q, "No celular: Opções do desenvolvedor > Depuração sem fio > Parear dispositivo com código QR, e aponte a câmera para o QR acima.", 20, 306, 300, 70, 9f, Cor.Suave, false);
            lblQrStatus = Rot(q, "", 20, 380, 300, 36, 9.5f, Cor.Texto, false);
            btnQr = Bot(q, "Gerar QR code", 20, 422, 170, 38, EstiloBotao.Primario);
            btnQrCancel = Bot(q, "Cancelar", 200, 422, 120, 38, EstiloBotao.Normal); btnQrCancel.Enabled = false;
            btnQr.Click += delegate { IniciarQr(); };
            btnQrCancel.Click += delegate { cancelaQr = true; };

            Cartao c = new Cartao(); c.SetBounds(384, 88, 288, 470); p.Controls.Add(c);
            Rot(c, "Por código", 20, 12, 250, 24, 12f, Cor.Texto, true);
            Rot(c, "No celular: Depuração sem fio > Parear dispositivo com código. Digite o que aparecer lá.", 20, 40, 250, 56, 9f, Cor.Suave, false);
            Rot(c, "IP:porta do pareamento", 20, 104, 250, 18, 9f, Cor.Suave, false);
            txIp = Caixa(c, 20, 124, 248);
            Rot(c, "Código de 6 dígitos", 20, 160, 250, 18, 9f, Cor.Suave, false);
            txCod = Caixa(c, 20, 180, 248);
            BotaoG bp = Bot(c, "Parear", 20, 220, 248, 38, EstiloBotao.Primario);
            bp.Click += delegate { ParearCodigo(); };
            Rot(c, "Já pareado? Conectar por IP:porta", 20, 280, 250, 18, 9f, Cor.Suave, false);
            txManual = Caixa(c, 20, 300, 248);
            BotaoG bm = Bot(c, "Conectar", 20, 340, 248, 38, EstiloBotao.Normal);
            bm.Click += delegate { ConectarManual(); };
            lblCodStatus = Rot(c, "", 20, 390, 250, 70, 9.5f, Cor.Texto, false);
        }

        void MontarUso()
        {
            Panel p = pgUso;
            Rot(p, "Xerife Desk aberto", 28, 18, 500, 36, 20f, Cor.Texto, true);
            Rot(p, "Use a janela do Xerife Desk no monitor. Aqui você acompanha o estado.", 28, 54, 600, 22, 9.5f, Cor.Suave, false);
            Cartao s = new Cartao(); s.SetBounds(28, 88, 644, 112); p.Controls.Add(s);
            Rot(s, "Celular", 20, 12, 120, 22, 9.5f, Cor.Suave, false); lblUsoCel = Rot(s, "-", 150, 12, 480, 22, 10f, Cor.Texto, true);
            Rot(s, "Motor de janelas", 20, 36, 130, 22, 9.5f, Cor.Suave, false); lblUsoMotor = Rot(s, "-", 150, 36, 480, 22, 10f, Cor.Texto, true);
            Rot(s, "Tela virtual", 20, 60, 120, 22, 9.5f, Cor.Suave, false); lblUsoTela = Rot(s, "-", 150, 60, 480, 22, 10f, Cor.Texto, true);
            Rot(s, "Mouse e teclado", 20, 84, 130, 22, 9.5f, Cor.Suave, false); lblUsoMouse = Rot(s, "livres", 150, 84, 300, 22, 10f, Cor.Verde, true);
            btnTrava = Bot(s, "Prender", 500, 74, 130, 30, EstiloBotao.Normal);
            btnTrava.Click += delegate { if (trava != null) trava.Alternar(); };

            Cartao k = new Cartao(); k.SetBounds(28, 212, 644, 132); p.Controls.Add(k);
            Rot(k, "Atalhos do teclado", 20, 8, 300, 22, 10f, Cor.Texto, true);
            string[][] at = {
                new string[]{"Win", "Launchpad"}, new string[]{"Win + setas", "encaixar a janela"}, new string[]{"Alt + Tab", "trocar de janela"},
                new string[]{"Alt + F4", "fechar a janela"}, new string[]{"Win + D", "área de trabalho"}, new string[]{"Win + K", "mapa de teclas"},
                new string[]{"Ctrl direito + F", "sair da tela cheia"} };
            for (int i = 0; i < at.Length; i++)
            {
                int col = i < 4 ? 0 : 1, lin = i < 4 ? i : i - 4;
                Rot(k, at[i][0], 20 + col * 320, 34 + lin * 22, 120, 20, 9f, Cor.Violeta, true);
                Rot(k, at[i][1], 142 + col * 320, 34 + lin * 22, 170, 20, 9f, Cor.Texto, false);
            }
            Rot(k, "Mouse e teclado presos: Alt+Tab, Win e Alt+F4 vão para o celular.", 340, 98, 296, 28, 8.5f, Cor.Suave, false);

            txLog = new TextBox(); txLog.Multiline = true; txLog.ReadOnly = true; txLog.ScrollBars = ScrollBars.Vertical;
            txLog.BorderStyle = BorderStyle.FixedSingle; txLog.BackColor = Cor.Cartao; txLog.ForeColor = Cor.Suave; txLog.Font = new Font("Consolas", 8.5f);
            txLog.SetBounds(28, 356, 644, 140); p.Controls.Add(txLog);
            btnEncerrar = Bot(p, "Encerrar", 512, 508, 160, 44, EstiloBotao.Primario);
            btnEncerrar.Click += delegate { Encerrar(); };
        }

        static readonly string[][] PASSOS = {
            new string[]{ "Ative as Opções do desenvolvedor",
                "No celular, abra Configurações > Sobre o telefone e toque 7 vezes seguidas em \"Número da versão\".\r\n\r\nVai aparecer \"Agora você é um desenvolvedor\". Em alguns aparelhos o Número da versão fica em \"Informações do software\"." },
            new string[]{ "Ligue a Depuração USB",
                "Volte e abra Configurações > Sistema > Opções do desenvolvedor.\r\n\r\nLigue \"Depuração USB\". Para usar sem cabo (Android 11 ou mais novo), ligue também \"Depuração sem fio\"." },
            new string[]{ "Conecte o cabo e aceite",
                "Ligue o celular ao PC com um cabo de dados. Na tela do celular vai aparecer \"Permitir depuração USB?\".\r\n\r\nMarque \"Sempre permitir\" e toque em Permitir. Depois clique em Atualizar na aba Conectar." },
            new string[]{ "Ou use o Wi-Fi, sem cabo",
                "Com PC e celular na mesma rede Wi-Fi, ligue \"Depuração sem fio\" e use a aba Parear por Wi-Fi: escaneie o QR code ou digite o código.\r\n\r\nDepois da primeira conexão o Xerife Desk lembra o aparelho." }
        };

        void MontarPassos()
        {
            Panel p = pgPassos;
            Rot(p, "Primeiros passos", 28, 18, 500, 36, 20f, Cor.Texto, true);
            Rot(p, "Faça uma vez em cada celular.", 28, 54, 500, 22, 9.5f, Cor.Suave, false);
            Cartao i = new Cartao(); i.SetBounds(28, 88, 300, 396); p.Controls.Add(i);
            ilu = new Ilustracao(); ilu.SetBounds(8, 8, 284, 384); i.Controls.Add(ilu);
            Cartao t = new Cartao(); t.SetBounds(344, 88, 328, 396); p.Controls.Add(t);
            lblPassoNum = Rot(t, "", 22, 18, 280, 20, 9f, Cor.Violeta, true);
            lblPassoTit = Rot(t, "", 22, 42, 290, 64, 15f, Cor.Texto, true);
            lblPassoTxt = Rot(t, "", 22, 112, 286, 270, 10f, Cor.Suave, false);
            lblPerfilPasso = Rot(p, "", 28, 494, 644, 20, 9f, Cor.Suave, false);
            btnVoltar = Bot(p, "Voltar", 28, 520, 130, 42, EstiloBotao.Normal);
            btnProx = Bot(p, "Próximo", 482, 520, 190, 42, EstiloBotao.Primario);
            btnVoltar.Click += delegate { if (passo == 0) Mostrar(pgConectar); else { passo--; AtualizaPasso(); } };
            btnProx.Click += delegate { if (passo >= PASSOS.Length - 1) Mostrar(pgParear); else { passo++; AtualizaPasso(); } };
        }

        void AtualizaPasso()
        {
            ilu.Passo = passo; ilu.Invalidate();
            lblPassoNum.Text = "PASSO " + (passo + 1) + " DE " + PASSOS.Length;
            lblPassoTit.Text = PASSOS[passo][0]; lblPassoTxt.Text = PASSOS[passo][1];
            btnVoltar.Text = passo == 0 ? "Pular" : "Voltar";
            btnProx.Text = passo == PASSOS.Length - 1 ? "Ir para Parear por Wi-Fi" : "Próximo";
        }

        void Mostrar(Panel pg)
        {
            foreach (Panel p in new Panel[] { pgConectar, pgParear, pgUso, pgPassos, pgOpcoes }) p.Visible = (p == pg);
            navConectar.Selecionado = pg == pgConectar || pg == pgUso; navParear.Selecionado = pg == pgParear; navPassos.Selecionado = pg == pgPassos; navOpcoes.Selecionado = pg == pgOpcoes;
            navOpcoes.Invalidate(); navConectar.Invalidate(); navParear.Invalidate(); navPassos.Invalidate();
        }

        void Carregar()
        {
            int iq = cfg.Int("qualidade", 0); cbQual.SelectedIndex = (iq >= 0 && iq < 5) ? iq : 0;
            Selecionar(cbRes, cfg.Str("res_sel", "Automático")); Selecionar(cbDpi, cfg.Str("dpi_sel", "Automático"));
            Selecionar(cbFps, cfg.Str("fps_sel", "Automático")); Selecionar(cbTaxa, cfg.Str("taxa_sel", "Automático"));
            tCheia.Marcado = cfg.Bool("tela_cheia", true);
            tSom.Marcado = cfg.Bool("som_celular", false);
            tMouse.Marcado = cfg.Bool("mouse_jogos", false);
            tLeve.Marcado = cfg.Bool("modo_leve", false);
            int ic = cfg.Int("cursor", 0); cbCursor.SelectedIndex = (ic >= 0 && ic < cbCursor.Itens.Length) ? ic : 0;
            txAtalho.Text = Atalho.Parse(cfg.Str("atalho_travar", "Ctrl+1")).Texto();
            perfil = Perfil.Carregar(cfg);
            AtualizaPerfil();
            Mostrar(pgConectar);
            if (!cfg.Bool("ja_conectou", false)) { passo = 0; AtualizaPasso(); Mostrar(pgPassos); }
            else AtualizaPasso();
            if (perfil == null) DetectarPerfil();
        }

        static void Selecionar(Escolha c, string v) { int i = c.Indice(v); c.SelectedIndex = i >= 0 ? i : 0; }

        void AtualizaPerfil()
        {
            string t = perfil != null ? perfil.Texto() : "Perfil: detectando este PC...";
            if (lblPerfilCon != null) lblPerfilCon.Text = t + (perfil != null ? "\r\nMude em Opções se quiser mais qualidade ou mais leveza." : "");
            if (lblPerfilOp != null) lblPerfilOp.Text = t + (perfil != null && perfil.MonW > 0 ? "\r\nMonitor " + perfil.MonW + "x" + perfil.MonH + (perfil.MonHz > 0 ? " a " + perfil.MonHz + " Hz" : "") : "");
            if (lblPerfilPasso != null) lblPerfilPasso.Text = t;
        }

        void DetectarPerfil()
        {
            if (btnDetectar != null) btnDetectar.Enabled = false;
            if (lblPerfilOp != null) lblPerfilOp.Text = "Detectando este PC...";
            Thread t = new Thread(delegate()
            {
                Perfil p = null;
                try { p = Perfil.Detectar(); p.Salvar(cfg); } catch (Exception ex) { Registrar("Detectar: " + ex); }
                UI(delegate { if (p != null) perfil = p; AtualizaPerfil(); if (btnDetectar != null) btnDetectar.Enabled = true; });
            });
            t.IsBackground = true; t.Start();
        }

        void SalvarOpcoes()
        {
            cfg.Set("qualidade", cbQual.SelectedIndex); cfg.Set("res_sel", cbRes.Text); cfg.Set("dpi_sel", cbDpi.Text);
            cfg.Set("fps_sel", cbFps.Text); cfg.Set("taxa_sel", cbTaxa.Text);
            cfg.Set("tela_cheia", tCheia.Marcado); cfg.Set("som_celular", tSom.Marcado); cfg.Set("mouse_jogos", tMouse.Marcado);
            cfg.Set("modo_leve", tLeve.Marcado); cfg.Set("cursor", cbCursor.SelectedIndex); cfg.Set("atalho_travar", txAtalho.Text);
            cfg.Salvar();
        }

        void AoTeclaAtalho(object s, KeyEventArgs e)
        {
            e.SuppressKeyPress = true; e.Handled = true;
            Keys k = e.KeyCode;
            if (k == Keys.ControlKey || k == Keys.ShiftKey || k == Keys.Menu || k == Keys.LWin || k == Keys.RWin) return;
            Atalho a = new Atalho(); a.Ctrl = e.Control; a.Alt = e.Alt; a.Shift = e.Shift; a.Tecla = k;
            txAtalho.Text = a.Texto();
        }

        // ---------- lista de celulares ----------
        void DesenhaItem(object s, DrawItemEventArgs e)
        {
            if (e.Index < 0) return;
            Dispositivo d = (Dispositivo)lista.Items[e.Index];
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
            using (SolidBrush bg = new SolidBrush(Cor.Cartao)) g.FillRectangle(bg, e.Bounds);
            bool sel = (e.State & DrawItemState.Selected) != 0;
            RectangleF r = new RectangleF(e.Bounds.X + 2, e.Bounds.Y + 3, e.Bounds.Width - 6, e.Bounds.Height - 6);
            using (GraphicsPath p = Desenho.Redondo(r, 10))
            {
                using (SolidBrush b = new SolidBrush(sel ? Cor.Cartao2 : Color.FromArgb(30, 32, 46))) g.FillPath(b, p);
                if (sel) using (LinearGradientBrush lg = new LinearGradientBrush(r, Cor.Violeta, Cor.Azul, 0f)) using (Pen pn = new Pen(lg, 1.6f)) g.DrawPath(pn, p);
            }
            Color dot = d.Pronto ? Cor.Verde : Cor.Amarelo;
            using (SolidBrush b = new SolidBrush(dot)) g.FillEllipse(b, r.X + 14, r.Y + 20, 10, 10);
            using (Font f = Desenho.Fonte(11f, true)) g.DrawString(d.Modelo, f, new SolidBrush(Cor.Texto), r.X + 34, r.Y + 5);
            string l2;
            if (d.Pronto) l2 = "Android " + d.Android + "   •   " + d.Tipo + "   •   " + d.Serial;
            else if (d.Estado == "unauthorized") l2 = "Aguardando: aceite \"Permitir depuração\" na tela do celular";
            else l2 = "Estado: " + d.Estado + "   •   " + d.Tipo + "   •   " + d.Serial;
            using (Font f = Desenho.Fonte(8.5f, false)) g.DrawString(l2, f, new SolidBrush(Cor.Suave), r.X + 34, r.Y + 27);
        }

        void AtualizaBotao()
        {
            Dispositivo d = lista.SelectedItem as Dispositivo;
            btnAbrir.Enabled = !emUso && d != null && d.Pronto;
        }

        void Status(string t, Color c) { lblStatus.Text = t; lblStatus.ForeColor = c; }

        void Atualizar()
        {
            if (ocupado || emUso) return;
            ocupado = true; btnAtualizar.Enabled = false; lblVazio.Text = "Procurando celulares..."; lblVazio.Visible = true;
            string ult = cfg.Str("ultimo_ip", "");
            Thread t = new Thread(delegate()
            {
                try
                {
                    if (ult != "") Adb.Rodar("connect " + ult, 7000);
                    List<Dispositivo> l = Adb.Dispositivos();
                    UI(delegate { PreencherLista(l); });
                }
                catch (Exception ex) { Registrar("Atualizar: " + ex); UI(delegate { ocupado = false; btnAtualizar.Enabled = true; lblVazio.Text = "Erro ao procurar celulares."; }); }
            });
            t.IsBackground = true; t.Start();
        }

        void PreencherLista(List<Dispositivo> l)
        {
            string selSerial = lista.SelectedItem != null ? ((Dispositivo)lista.SelectedItem).Serial : cfg.Str("ultimo_serial", "");
            lista.Items.Clear();
            foreach (Dispositivo d in l) lista.Items.Add(d);
            int idx = -1;
            for (int i = 0; i < lista.Items.Count; i++) if (((Dispositivo)lista.Items[i]).Serial == selSerial) idx = i;
            if (idx < 0) for (int i = 0; i < lista.Items.Count; i++) if (((Dispositivo)lista.Items[i]).Pronto) { idx = i; break; }
            if (idx >= 0) lista.SelectedIndex = idx;
            lblVazio.Visible = lista.Items.Count == 0;
            lblVazio.Text = "Nenhum celular encontrado. Veja \"Primeiros passos\" ou use o Wi-Fi.";
            foreach (Dispositivo d in l) if (d.Pronto && !cfg.Bool("ja_conectou", false)) { cfg.Set("ja_conectou", true); cfg.Salvar(); }
            ocupado = false; btnAtualizar.Enabled = true; AtualizaBotao();
            if (l.Count == 0 && !emUso) Status("Conecte o cabo USB com a depuração ligada, ou pareie por Wi-Fi.", Cor.Suave);
            else if (!emUso) Status(l.Count + (l.Count == 1 ? " celular encontrado." : " celulares encontrados."), Cor.Suave);
            if (autoSerial != null && !autoFeito)
            {
                autoFeito = true;
                for (int i = 0; i < lista.Items.Count; i++) if (((Dispositivo)lista.Items[i]).Serial == autoSerial) lista.SelectedIndex = i;
                Mostrar(pgConectar); AbrirDesk();
            }
        }

        // ---------- inicio ----------
        void AoMostrar(object s, EventArgs e)
        {
            Atualizar();
            if (capturaArq != null)
            {
                System.Windows.Forms.Timer t = new System.Windows.Forms.Timer(); t.Interval = 3500;
                t.Tick += delegate
                {
                    t.Stop();
                    if (capturaPg == "parear") { Mostrar(pgParear); IniciarQr(); }
                    else if (capturaPg == "passos") Mostrar(pgPassos);
                    else if (capturaPg.StartsWith("passo")) { passo = int.Parse(capturaPg.Substring(5)); AtualizaPasso(); Mostrar(pgPassos); }
                    else if (capturaPg == "uso") Mostrar(pgUso);
                    else if (capturaPg == "opcoes") Mostrar(pgOpcoes);
                    else Mostrar(pgConectar);
                    System.Windows.Forms.Timer t2 = new System.Windows.Forms.Timer(); t2.Interval = 1200;
                    t2.Tick += delegate
                    {
                        t2.Stop();
                        IntPtr ant = Nativo.SetThreadDpiAwarenessContext(new IntPtr(-4)); RECT rr;
                        if (Nativo.AreaCliente(Handle, out rr))
                            using (Bitmap b = new Bitmap(rr.R - rr.L, rr.B - rr.T))
                            {
                                using (Graphics g = Graphics.FromImage(b)) g.CopyFromScreen(rr.L, rr.T, 0, 0, b.Size);
                                b.Save(capturaArq, System.Drawing.Imaging.ImageFormat.Png);
                            }
                        Nativo.SetThreadDpiAwarenessContext(ant);
                        Close();
                    };
                    t2.Start();
                };
                t.Start();
            }
        }

        // ---------- Encerrar / fechar ----------
        void Encerrar()
        {
            try { if (scr != null && !scr.HasExited) scr.Kill(); } catch { }
        }

        void AoFechar(object s, FormClosingEventArgs e)
        {
            cancelaQr = true;
            try
            {
                if (emUso)
                {
                    Encerrar();
                    try { if (motor != null && !motor.HasExited) motor.Kill(); } catch { }
                }
                if (trava != null) { trava.Parar(); trava = null; }
                if (bandeja != null) { bandeja.Visible = false; bandeja.Dispose(); bandeja = null; }
            }
            finally { Cursores.Restaurar(); }
        }

        // ---------- sessao do Desk ----------
        void AbrirDesk()
        {
            if (emUso) return;
            Dispositivo ap = lista.SelectedItem as Dispositivo;
            if (ap == null || !ap.Pronto) { Status("Escolha um celular pronto na lista.", Cor.Amarelo); return; }
            if (!File.Exists(Adb.Exe) && Adb.Exe != "adb") { Erro("Não encontrei o adb.", "A pasta \"scrcpy\" precisa ficar ao lado do XerifeDesk.exe."); return; }
            string scrExe = Path.Combine(pasta, "scrcpy", "scrcpy.exe");
            if (!File.Exists(scrExe)) { Erro("Não encontrei o scrcpy.", "A pasta \"scrcpy\" precisa ficar ao lado do XerifeDesk.exe (\"" + scrExe + "\")."); return; }
            SalvarOpcoes();
            if (perfil == null) { try { perfil = Perfil.Detectar(); perfil.Salvar(cfg); AtualizaPerfil(); } catch { perfil = new Perfil(); perfil.Nivel = 1; } }
            Opc o = new Opc();
            o.P = perfil.Calcular(cbQual.SelectedIndex, cbRes.Text, cbDpi.Text, cbFps.Text, cbTaxa.Text, tLeve.Marcado);
            o.Cheia = tCheia.Marcado; o.Som = tSom.Marcado; o.MouseJogo = tMouse.Marcado;
            o.Cursor = cbCursor.SelectedIndex; o.Atalho = txAtalho.Text; o.PerfilTxt = perfil.Texto();
            if (args != null && Array.IndexOf(args, "--janela") >= 0) o.Cheia = false;
            atual = ap; cfg.Set("ultimo_serial", ap.Serial); cfg.Salvar();
            emUso = true; btnAbrir.Enabled = false; navConectar.Enabled = navParear.Enabled = navPassos.Enabled = navOpcoes.Enabled = false;
            txLog.Clear();
            lblUsoCel.Text = ap.Modelo + "  (Android " + ap.Android + ")  " + ap.Tipo; lblUsoMotor.Text = "preparando..."; lblUsoTela.Text = "aguardando...";
            lblUsoMouse.Text = "livres"; lblUsoMouse.ForeColor = Cor.Verde; btnTrava.Text = "Prender";
            btnEncerrar.Enabled = true;
            Mostrar(pgUso);
            if (bandeja == null)
            {
                bandeja = new NotifyIcon(); bandeja.Icon = Icon ?? SystemIcons.Application; bandeja.Text = "Xerife Desk - " + perfil.Texto().Substring(0, Math.Min(perfil.Texto().Length, 46));
                menuBandeja = new ContextMenuStrip(); menuBandeja.Renderer = new ToolStripProfessionalRenderer(new TabEscura());
                menuBandeja.BackColor = Cor.Cartao2; menuBandeja.ForeColor = Cor.Texto; menuBandeja.ShowImageMargin = false;
                menuBandeja.Items.Add("Capturar a tela (Ctrl+Alt+S)", null, delegate { Capturar(); });
                miGravar = new ToolStripMenuItem("Gravar a tela (Ctrl+Alt+R)"); miGravar.Click += delegate { AlternarGravacao(); }; menuBandeja.Items.Add(miGravar);
                menuBandeja.Items.Add("Prender/soltar mouse e teclado", null, delegate { if (trava != null) trava.Alternar(); });
                menuBandeja.Items.Add("Abrir pasta das capturas", null, delegate { AbrirPasta(PastaImagens()); });
                menuBandeja.Items.Add("Abrir pasta das gravações", null, delegate { AbrirPasta(PastaVideos()); });
                menuBandeja.Items.Add("Encerrar o Xerife Desk", null, delegate { Encerrar(); });
                foreach (ToolStripItem it in menuBandeja.Items) { it.ForeColor = Cor.Texto; it.BackColor = Cor.Cartao2; }
                bandeja.ContextMenuStrip = menuBandeja;
                bandeja.BalloonTipClicked += delegate { if (pastaBalao != null) AbrirPasta(pastaBalao); };
                bandeja.Visible = true;
            }
            sessao = new Thread(delegate() { Sessao(ap, o); });
            sessao.IsBackground = true; sessao.Start();
        }

        void Log(string t) { Registrar(t); UI(delegate { if (txLog != null) txLog.AppendText(t + "\r\n"); }); }
        void Passo(string t) { Log("> " + t); }

        void Erro(string titulo, string detalhe)
        {
            Registrar("ERRO: " + titulo + " " + detalhe);
            UI(delegate { Status(titulo, Cor.Vermelho); MessageBox.Show(this, titulo + "\r\n\r\n" + detalhe, "Xerife Desk", MessageBoxButtons.OK, MessageBoxIcon.Warning); });
        }

        bool Sim(string texto)
        {
            if (autoSerial != null) return false; // teste automatico: nunca reinicia o celular
            return (bool)Invoke(new Func<bool>(delegate { return MessageBox.Show(this, texto, "Xerife Desk", MessageBoxButtons.YesNo, MessageBoxIcon.Question) == DialogResult.Yes; }));
        }

        // acorda a tela e espera o celular ficar desbloqueado (com o celular bloqueado o Android não mostra o Desk na tela do monitor)
        void Desbloqueado(string serial)
        {
            Adb.Shell(serial, "input keyevent 224", 6000);   // acordar
            Adb.Shell(serial, "wm dismiss-keyguard", 6000);  // tira a tela de bloqueio sem senha
            bool avisou = false;
            for (int i = 0; i < 120; i++)   // até 2 minutos
            {
                if (!Bloqueado(serial)) { if (avisou) Log("Celular desbloqueado."); return; }
                if (!avisou)
                {
                    avisou = true;
                    Passo("Desbloqueie o celular para abrir a área de trabalho...");
                    UI(delegate { Status("Desbloqueie a tela do celular.", Cor.Amarelo); if (bandeja != null) bandeja.ShowBalloonTip(5000, "Xerife Desk", "Desbloqueie a tela do celular para abrir a área de trabalho.", ToolTipIcon.Info); });
                }
                Thread.Sleep(1000);
                if (i % 10 == 9) Adb.Shell(serial, "input keyevent 224", 6000);
            }
            Log("O celular continua bloqueado; abrindo assim mesmo.");
        }

        static bool Bloqueado(string serial)
        {
            string w = Adb.Shell(serial, "dumpsys window | grep -E 'mDreamingLockscreen|isKeyguardShowing|mShowingLockscreen|KeyguardShowing'", 8000);
            if (Regex.IsMatch(w, "(mDreamingLockscreen|isKeyguardShowing|mShowingLockscreen|KeyguardShowing)=true")) return true;
            string t = Adb.Shell(serial, "dumpsys power | grep -E 'mWakefulness='", 6000);
            return t.IndexOf("Asleep") >= 0 || t.IndexOf("Dozing") >= 0;
        }

        // confere se o Desk está na tela virtual (lê o dumpsys inteiro aqui no PC, sem depender do grep do celular)
        static bool DeskNaTela(string serial, string tela)
        {
            string a = Adb.Shell(serial, "dumpsys activity activities", 15000).Replace("\r", "");
            bool temDesk = a.IndexOf(PAC + "/.Desk") >= 0 || a.IndexOf(PAC + "/" + PAC + ".Desk") >= 0;
            if (!temDesk) return false;
            MatchCollection ms = Regex.Matches(a, "Display #(\\d+)");
            if (ms.Count == 0) return true;   // formato diferente neste Android: basta o Desk estar aberto
            for (int j = 0; j < ms.Count; j++)
            {
                if (ms[j].Groups[1].Value != tela) continue;
                int i = ms[j].Index;
                int f = j + 1 < ms.Count ? ms[j + 1].Index : a.Length;
                string bloco = a.Substring(i, f - i);
                if (bloco.IndexOf(PAC + "/.Desk") >= 0 || bloco.IndexOf(PAC + "/" + PAC + ".Desk") >= 0) return true;
            }
            // alguns aparelhos agrupam por tarefa: confere também a janela do Desk na tela pelo gerenciador de janelas
            string w = Adb.Shell(serial, "dumpsys window windows", 15000).Replace("\r", "");
            foreach (Match m in Regex.Matches(w, "Window\\{[^}]*" + Regex.Escape(PAC) + "/[^}]*\\}[\\s\\S]{0,1500}?displayId=(\\d+)"))
                if (m.Groups[1].Value == tela) return true;
            return false;
        }

        // modos de vídeo do scrcpy, do mais rápido ao que funciona em qualquer PC (placa sem driver, máquina virtual, PC antigo)
        static readonly string[] MODOS_VIDEO = { " --render-driver=direct3d", "", " --render-driver=opengl", " --render-driver=software" };

        // abre o scrcpy com a tela virtual; se ele fechar sozinho (o modo de vídeo não funciona neste PC), tenta o próximo modo
        Process AbrirTela(string serial, string sargs, StringBuilder sOut, ref int modo, out string tela)
        {
            tela = null;
            for (; modo < MODOS_VIDEO.Length; modo++)
            {
                if (modo > 0) Adb.Rodar("-s " + serial + " wait-for-device", 15000);
                lock (sOut) sOut.Length = 0;
                Process p = Adb.Iniciar(Path.Combine(pasta, "scrcpy", "scrcpy.exe"), sargs + MODOS_VIDEO[modo], delegate(string l) { lock (sOut) sOut.AppendLine(l); });
                string t = null;
                for (int i = 0; i < 80 && t == null; i++)
                {
                    Thread.Sleep(250);
                    string txt; lock (sOut) txt = sOut.ToString();
                    MatchCollection mc = Regex.Matches(txt, "New display.*id=(\\d+)");
                    if (mc.Count > 0) t = mc[mc.Count - 1].Groups[1].Value;
                    if (p.HasExited) break;
                }
                // a janela do scrcpy abre depois da tela virtual: espera um pouco para ver se ela ficou de pé
                if (t != null) for (int i = 0; i < 12 && !p.HasExited; i++) Thread.Sleep(250);
                if (t != null && !p.HasExited)
                {
                    tela = t;
                    if (cfg.Int("modo_video", 0) != modo) { cfg.Set("modo_video", modo); cfg.Salvar(); }
                    if (modo > 0) Log("Modo de vídeo compatível com este PC ativado.");
                    return p;
                }
                string saida; lock (sOut) saida = sOut.ToString().Trim();
                Registrar("scrcpy fechou (modo " + modo + "):\r\n" + saida);
                if (modo + 1 < MODOS_VIDEO.Length) Log("A tela não ficou aberta neste PC; tentando outro modo de vídeo...");
            }
            return null;
        }

        void Sessao(Dispositivo ap, Opc o)
        {
            string serial = ap.Serial; string erroFinal = null, detFinal = null;
            motor = null; scr = null;
            try
            {
                // 1. Wi-Fi pronto para a proxima vez
                Passo("Preparando o celular...");
                if (serial.IndexOf(':') < 0 && serial.IndexOf("_adb") < 0)
                {
                    string ip = Adb.Shell(serial, "ip -4 addr show wlan0 | grep -o 'inet [0-9.]*' | cut -d' ' -f2", 8000).Trim();
                    if (Regex.IsMatch(ip, "^\\d+\\.\\d+\\.\\d+\\.\\d+$"))
                    {
                        Adb.Rodar("-s " + serial + " tcpip 5555", 8000); Thread.Sleep(2000);
                        Adb.Rodar("connect " + ip + ":5555", 8000);
                        Adb.Rodar("-s " + serial + " wait-for-device", 15000);
                        cfg.Set("ultimo_ip", ip + ":5555"); cfg.Salvar();
                        Log("Wi-Fi pronto em " + ip + ":5555 (da próxima vez pode tirar o cabo).");
                    }
                }

                // 2. instalar / atualizar
                string apk = Path.Combine(pasta, "XerifeDesk.apk");
                string vLocal = File.Exists(apk) ? Apk.VersionCode(apk) : "";
                string so = Adb.Shell(serial, "dumpsys package " + PAC + " | grep versionCode", 12000);
                Match mv = Regex.Match(so, "versionCode=(\\d+)");
                string vInst = mv.Success ? mv.Groups[1].Value : "";
                bool instalar = false;
                string marca = "";
                if (File.Exists(apk)) { FileInfo fi = new FileInfo(apk); marca = fi.Length + "-" + fi.LastWriteTimeUtc.Ticks; }
                if (vInst == "") instalar = true;
                else if (vLocal != "") instalar = long.Parse(vLocal) > long.Parse(vInst);
                else instalar = marca != "" && cfg.Str("apk_marca_" + serial, "") != marca;
                if (instalar)
                {
                    if (!File.Exists(apk)) { erroFinal = "O arquivo XerifeDesk.apk não está ao lado do programa."; detFinal = "Copie o XerifeDesk.apk para a pasta do XerifeDesk.exe."; return; }
                    Passo("Instalando o Xerife Desk no celular...");
                    string tmp = Path.Combine(Path.GetTempPath(), "XerifeDesk.apk"); File.Copy(apk, tmp, true);
                    string rs = Adb.Rodar("-s " + serial + " install -r -g " + Adb.Aspas(tmp), 240000);
                    if (rs.IndexOf("Success") < 0) { erroFinal = "A instalação do app no celular falhou."; detFinal = rs.Trim() + "\r\n\r\nSe o celular perguntou algo, aceite lá e tente de novo (alguns aparelhos pedem permissão para instalar por USB)."; return; }
                    cfg.Set("apk_marca_" + serial, marca); cfg.Salvar();
                }

                // 3. permissoes
                Passo("Liberando permissões...");
                string[] cmds = {
                    "appops set " + PAC + " SYSTEM_ALERT_WINDOW allow",
                    "cmd notification allow_listener " + PAC + "/" + PAC + ".Avisos",
                    "appops set " + PAC + " MANAGE_EXTERNAL_STORAGE allow",
                    "pm grant " + PAC + " android.permission.READ_CALENDAR",
                    "pm grant " + PAC + " android.permission.READ_MEDIA_IMAGES",
                    "pm grant " + PAC + " android.permission.READ_MEDIA_VIDEO",
                    "pm grant " + PAC + " android.permission.POST_NOTIFICATIONS",
                    "pm grant " + PAC + " android.permission.BLUETOOTH_CONNECT",
                    "cmd notification allow_dnd " + PAC,
                    "appwidget grantbind --package " + PAC + " --user 0" };
                foreach (string c in cmds) Adb.Shell(serial, c, 10000); // erros ignorados
                string serv = PAC + "/" + PAC + ".Teclas";
                string ativos = Adb.Shell(serial, "settings get secure enabled_accessibility_services", 8000).Trim();
                if (ativos.IndexOf(serv) < 0)
                {
                    string novo = (ativos != "" && ativos != "null" && ativos.IndexOf("Exception") < 0) ? ativos + ":" + serv : serv;
                    Adb.Shell(serial, "settings put secure enabled_accessibility_services " + novo, 8000);
                    Adb.Shell(serial, "settings put secure accessibility_enabled 1", 8000);
                }
                bool reiniciar = false;
                foreach (string c in new string[] { "enable_freeform_support", "force_resizable_activities", "force_desktop_mode_on_external_displays" })
                    if (Adb.Shell(serial, "settings get global " + c, 8000).Trim() != "1") { Adb.Shell(serial, "settings put global " + c + " 1", 8000); reiniciar = true; }
                Adb.Shell(serial, "settings put global enable_non_resizable_multi_window 1", 8000);

                // modo leve
                Adb.Shell(serial, "settings put global xerife_desk_leve " + (o.P.Leve ? "1" : "0"), 8000);
                if (o.P.Leve)
                {
                    foreach (string n in new string[] { "window_animation_scale", "transition_animation_scale", "animator_duration_scale" })
                        Adb.Shell(serial, "settings put global " + n + " 0.5", 8000);
                    cfg.Set("leve_aplicado_" + serial, true); cfg.Salvar();
                }
                else if (cfg.Bool("leve_aplicado_" + serial, false))
                {
                    foreach (string n in new string[] { "window_animation_scale", "transition_animation_scale", "animator_duration_scale" })
                        Adb.Shell(serial, "settings put global " + n + " 1", 8000);
                    cfg.Set("leve_aplicado_" + serial, false); cfg.Salvar();
                }

                if (reiniciar)
                {
                    // não reinicia no meio: o Desk abre agora; as janelas livres dos apps passam a valer na próxima vez que o celular reiniciar
                    Log("Primeira vez neste celular: o Desk abre agora. As janelas livres dos apps passam a valer depois que o celular reiniciar (quando você quiser).");
                }

                // 4. motor de janelas
                Passo("Ligando o motor de janelas...");
                string token = Aleatorio(20, "0123456789abcdefghijklmnopqrstuvwxyz");
                Adb.Shell(serial, "pkill -f " + PAC + ".Motor", 6000);
                string caminho = "";
                foreach (string l in Adb.Shell(serial, "pm path " + PAC, 8000).Replace("\r", "").Split('\n'))
                    if (l.StartsWith("package:")) { caminho = l.Substring(8).Trim(); break; }
                StringBuilder motorOut = new StringBuilder();
                motor = Adb.Iniciar(Adb.Exe, "-s " + serial + " shell " + Adb.Aspas("CLASSPATH=" + caminho + " app_process / " + PAC + ".Motor " + token),
                    delegate(string l) { lock (motorOut) motorOut.AppendLine(l); });
                bool motorOk = false;
                for (int i = 0; i < 20; i++) { Thread.Sleep(300); lock (motorOut) { if (motorOut.ToString().IndexOf("MOTOR_PRONTO") >= 0) { motorOk = true; break; } } }
                if (motorOk) { Log("motor pronto"); UI(delegate { lblUsoMotor.Text = "pronto"; lblUsoMotor.ForeColor = Cor.Verde; }); }
                else
                {
                    string mo; lock (motorOut) mo = motorOut.ToString().Trim();
                    Log("O motor não respondeu (janelas sem minimizar/fechar por enquanto). " + mo);
                    UI(delegate { lblUsoMotor.Text = "sem resposta (janelas sem minimizar/fechar)"; lblUsoMotor.ForeColor = Cor.Amarelo; });
                }

                // 5. tela virtual
                string res = o.P.Res; int fps = o.P.Fps; string taxa = o.P.Taxa; int dpiTela = o.P.Dpi;
                // celular fraco (até ~4 GB): codificar menos pixels = menos atraso, mesmo com PC forte (só no modo Automática)
                if (cfg.Int("qualidade", 0) == 0)
                {
                    long memKb = 0;
                    Match mm = Regex.Match(Adb.Shell(serial, "cat /proc/meminfo", 5000), "MemTotal:\\s+(\\d+)");
                    if (mm.Success) long.TryParse(mm.Groups[1].Value, out memKb);
                    int alt = 0; Match mr = Regex.Match(res, "x(\\d+)"); if (mr.Success) int.TryParse(mr.Groups[1].Value, out alt);
                    if (memKb > 0 && memKb <= 4700000L && alt > 900)
                    {
                        res = "1600x900"; dpiTela = 140;
                        if (fps > 60) fps = 60;
                        int mbps; if (int.TryParse(taxa.TrimEnd('M', 'm'), out mbps) && mbps > 10) taxa = "10M";
                        Log("Celular com " + (memKb / 1024) + " MB: tela limitada a 1600x900 para responder mais rápido.");
                    }
                }
                Desbloqueado(serial);
                Passo("Abrindo a tela " + res + " (" + dpiTela + " dpi, " + fps + " fps, " + taxa + "bps)...");
                Log(o.PerfilTxt);
                if (serial.Contains(":")) Log("Ligado pelo Wi-Fi: para jogar com o menor atraso, use o cabo USB.");
                StringBuilder sOut = new StringBuilder();
                // baixa latência: sem quadros B, prioridade de tempo real e "latency 0" no codificador do celular
                string sargs = "-s " + serial + " --new-display=" + res + "/" + dpiTela + " --no-vd-system-decorations --window-title=\"Xerife Desk\" " +
                    "--mouse-bind=++++:bhsn --shortcut-mod=rctrl --stay-awake --gamepad=uhid --max-fps=" + fps +
                    " --video-codec=h264 --video-bit-rate=" + taxa + " --video-codec-options=latency:int=0,priority:int=0,max-bframes:int=0" +
                    " --video-buffer=0 --audio-buffer=40" +
                    " --display-ime-policy=local --keyboard=uhid";
                if (o.P.SemMipmaps) sargs += " --no-mipmaps";
                if (o.P.AudioBaixo) sargs += " --audio-bit-rate=64K";
                if (o.Cheia) sargs += " --fullscreen";
                if (o.Som) sargs += " --audio-dup";
                if (o.MouseJogo) sargs += " --mouse=uhid";
                int modoVideo = Math.Max(0, Math.Min(MODOS_VIDEO.Length - 1, cfg.Int("modo_video", 0)));
                string tela;
                scr = AbrirTela(serial, sargs, sOut, ref modoVideo, out tela);
                if (scr == null)
                {
                    string txt; lock (sOut) txt = sOut.ToString().Trim();
                    string[] ls = txt.Replace("\r", "").Split('\n'); int ini = Math.Max(0, ls.Length - 12);
                    erroFinal = "A tela virtual não abriu.";
                    detFinal = "Saída do scrcpy:\r\n" + string.Join("\r\n", ls, ini, ls.Length - ini) + "\r\n\r\nConfira se o celular está desbloqueado e se a Depuração USB (Configurações de segurança) permite simular entrada.";
                    return;
                }
                try { scr.PriorityClass = ProcessPriorityClass.AboveNormal; } catch { }
                string telaId = tela; telaAtual = tela; serialAtual = serial;
                UI(delegate { lblUsoTela.Text = "tela " + telaId + "  (" + res + ", " + o.P.Dpi + " dpi, " + fps + " fps" + (o.P.Leve ? ", modo leve" : "") + ")"; });

                // prender / soltar mouse e teclado + cursor
                Atalho at = Atalho.Parse(o.Atalho);
                Invoke(new MethodInvoker(delegate
                {
                    trava = new Trava(); trava.Serial = serial; trava.Token = token; trava.Tela = int.Parse(telaId); trava.Scr = scr;
                    trava.Atalho = at; trava.EstiloCursor = o.Cursor; trava.Leve = o.P.Leve;
                    trava.Log = delegate(string t) { Log(t); };
                    trava.Aviso = delegate(string t, string x) { if (bandeja != null) bandeja.ShowBalloonTip(3000, t, x, ToolTipIcon.Info); };
                    trava.Mudou = delegate(bool preso)
                    {
                        lblUsoMouse.Text = preso ? "presos no Desk (" + at.Texto() + " solta)" : "livres";
                        lblUsoMouse.ForeColor = preso ? Cor.Amarelo : Cor.Verde; btnTrava.Text = preso ? "Soltar" : "Prender";
                    };
                    trava.AoCaptura = delegate { Capturar(); };
                    trava.AoGravar = delegate { AlternarGravacao(); };
                    trava.Iniciar(this);
                    if (bandeja != null) bandeja.ShowBalloonTip(5000, "Xerife Desk", "Dica: " + at.Texto() + " prende mouse e teclado no Desk.\r\n" + o.PerfilTxt, ToolTipIcon.Info);
                }));

                bool apareceu = false;
                for (int tent = 0; tent < 4 && !apareceu; tent++)
                {
                    if (tent > 0)
                    {
                        Desbloqueado(serial);
                        if (scr.HasExited && modoVideo + 1 < MODOS_VIDEO.Length)
                        {
                            // o scrcpy fechou depois de criar a tela (modo de vídeo ruim neste PC): reabre no próximo modo
                            string sx; lock (sOut) sx = sOut.ToString().Trim();
                            Registrar("scrcpy fechou depois de abrir a tela:\r\n" + sx);
                            modoVideo++;
                            string nova; Process p2 = AbrirTela(serial, sargs, sOut, ref modoVideo, out nova);
                            if (p2 == null) break;
                            scr = p2; tela = nova; telaAtual = nova;
                            string tid = nova; Process sp = p2;
                            UI(delegate { lblUsoTela.Text = "tela " + tid + "  (" + res + ", " + o.P.Dpi + " dpi, " + fps + " fps" + (o.P.Leve ? ", modo leve" : "") + ")"; });
                            Invoke(new MethodInvoker(delegate { if (trava != null) { trava.Tela = int.Parse(tid); trava.Scr = sp; } }));
                        }
                        Log("A área de trabalho ainda não apareceu; abrindo de novo...");
                    }
                    string ra = Adb.Shell(serial, "am start --display " + tela + " --windowingMode 1 -n " + PAC + "/.Desk --es token " + token, 12000);
                    Registrar("am start (tentativa " + (tent + 1) + ", tela " + tela + "): " + ra.Trim());
                    if (ra.IndexOf("Error") >= 0 && tent >= 1)
                        ra = Adb.Shell(serial, "am start --display " + tela + " -n " + PAC + "/.Desk --es token " + token, 12000);
                    for (int k = 0; k < 10 && !apareceu; k++) { Thread.Sleep(500); apareceu = DeskNaTela(serial, tela); if (scr.HasExited) break; }
                }
                if (!apareceu)
                {
                    string sx; lock (sOut) sx = sOut.ToString().Trim();
                    Registrar("Diagnóstico - scrcpy:\r\n" + sx + "\r\nTelas:\r\n" + Adb.Shell(serial, "dumpsys display | grep -E 'mDisplayId|mBaseDisplayInfo'", 10000));
                    Log("Não consegui confirmar a área de trabalho na tela " + tela + ". Se a janela ficar preta, desbloqueie o celular.");
                }
                Log("Pronto! Área de trabalho na tela " + tela + ".");
                // comandos ao motor pelo mesmo canal das teclas: modo leve e teclado brasileiro
                Thread.Sleep(1500);
                if (trava != null) { trava.Comando("LEVE " + (o.P.Leve ? "1" : "0")); trava.Comando("LAYOUT_BR"); }
                Log("Win = Launchpad | Win+setas = encaixar | Alt+Tab | Alt+F4 | Win+D = área de trabalho | Win+K = mapa de teclas");
                Log("Ctrl direito + F = sair da tela cheia | " + at.Texto() + " = prender/soltar mouse e teclado | Ctrl+Alt+S = captura | Ctrl+Alt+R = gravar | feche a janela do Desk para encerrar.");
                if (args != null && Array.IndexOf(args, "--teste-extra") >= 0)
                {
                    Thread.Sleep(3000); UI(delegate { Capturar(); });
                    Thread.Sleep(2000); UI(delegate { AlternarGravacao(); });
                    Thread.Sleep(7000); UI(delegate { AlternarGravacao(); });
                    Thread.Sleep(8000);
                }
                if (encerrarApos > 0) { Thread.Sleep(encerrarApos * 1000); Log("(teste) encerrando automaticamente."); Encerrar(); }
                scr.WaitForExit();
                Log("Xerife Desk encerrado.");
            }
            catch (Exception ex)
            {
                Registrar("Sessao: " + ex);
                erroFinal = "Algo deu errado."; detFinal = ex.Message;
            }
            finally
            {
                try { PararGravacaoAgora(); } catch { }
                try { if (scr != null && !scr.HasExited) scr.Kill(); } catch { }
                try { if (motor != null && !motor.HasExited) motor.Kill(); } catch { }
                try { Adb.Shell(serial, "pkill -f " + PAC + ".Motor", 6000); } catch { }
                string ef = erroFinal, df = detFinal;
                UI(delegate
                {
                    if (trava != null) { trava.Parar(); trava = null; }
                    Cursores.Restaurar();
                    if (bandeja != null) { bandeja.Visible = false; bandeja.Dispose(); bandeja = null; }
                    emUso = false; navConectar.Enabled = navParear.Enabled = navPassos.Enabled = navOpcoes.Enabled = true;
                    Mostrar(pgConectar); AtualizaBotao();
                    if (ef != null) { Status(ef, Cor.Vermelho); MessageBox.Show(this, ef + "\r\n\r\n" + df, "Xerife Desk", MessageBoxButtons.OK, MessageBoxIcon.Warning); }
                    else Status("Xerife Desk encerrado.", Cor.Suave);
                    if (autoSerial != null) Close();
                });
            }
        }

        // ---------- captura e gravacao ----------
        static string PastaImagens() { string p = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyPictures), "Xerife Desk"); Directory.CreateDirectory(p); return p; }
        static string PastaVideos() { string p = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyVideos), "Xerife Desk"); Directory.CreateDirectory(p); return p; }
        static void AbrirPasta(string p) { try { Directory.CreateDirectory(p); Process.Start("explorer.exe", Adb.Aspas(p)); } catch { } }
        static string Carimbo() { return DateTime.Now.ToString("yyyy-MM-dd_HH-mm-ss"); }

        void Balao(string titulo, string texto, string pastaAbrir)
        {
            pastaBalao = pastaAbrir;
            if (bandeja != null) bandeja.ShowBalloonTip(3500, titulo, texto, ToolTipIcon.Info);
        }

        // Captura a area da janela do scrcpy (o processo precisa enxergar pixels reais: liga DPI aware so aqui)
        public string CapturarArquivo(string arq)
        {
            if (scr == null || scr.HasExited) return "O Xerife Desk não está aberto.";
            IntPtr ant = IntPtr.Zero; bool trocou = false;
            try { ant = Nativo.SetThreadDpiAwarenessContext(new IntPtr(-4)); trocou = ant != IntPtr.Zero; } catch { }
            try
            {
                IntPtr h = Nativo.AcharJanela(scr.Id, "Xerife Desk"); RECT r;
                if (h == IntPtr.Zero || !Nativo.AreaCliente(h, out r)) return "Não achei a janela do Desk.";
                using (Bitmap b = new Bitmap(r.R - r.L, r.B - r.T))
                {
                    using (Graphics g = Graphics.FromImage(b)) g.CopyFromScreen(r.L, r.T, 0, 0, b.Size);
                    b.Save(arq, System.Drawing.Imaging.ImageFormat.Png);
                }
                return null;
            }
            catch (Exception ex) { return ex.Message; }
            finally { if (trocou) { try { Nativo.SetThreadDpiAwarenessContext(ant); } catch { } } }
        }

        void Capturar()
        {
            string arq = Path.Combine(PastaImagens(), "Desk_" + Carimbo() + ".png");
            string erro = CapturarArquivo(arq);
            if (erro != null) { Balao("Captura não feita", erro, null); Log("Captura falhou: " + erro); return; }
            Log("Captura salva: " + arq);
            Balao("Captura salva", "Clique para abrir a pasta.", PastaImagens());
        }

        void AlternarGravacao()
        {
            if (rec != null && !rec.HasExited) { PararGravacao(); return; }
            if (parandoRec) return;
            if (scr == null || scr.HasExited || telaAtual == null) return;
            recArq = Path.Combine(PastaVideos(), "Desk_" + Carimbo() + ".mp4");
            StringBuilder so = new StringBuilder();
            try
            {
                rec = Adb.Iniciar(Path.Combine(pasta, "scrcpy", "scrcpy.exe"),
                    "-s " + serialAtual + " --display-id=" + telaAtual + " --no-window --no-control --no-audio-playback --record=" + Adb.Aspas(recArq),
                    delegate(string l) { lock (so) so.AppendLine(l); });
            }
            catch (Exception ex) { Balao("Gravação não iniciada", ex.Message, null); return; }
            Process este = rec; string arqRec = recArq;
            Thread t = new Thread(delegate()
            {
                Thread.Sleep(3000);
                if (este.HasExited)
                {
                    string txt; lock (so) txt = so.ToString().Trim();
                    Log("Gravação não iniciou: " + txt);
                    UI(delegate { Balao("Gravação não iniciada", "O scrcpy fechou ao começar a gravar (veja o registro).", null); if (miGravar != null) miGravar.Text = "Gravar a tela (Ctrl+Alt+R)"; });
                }
            });
            t.IsBackground = true; t.Start();
            Log("Gravando em " + recArq);
            if (miGravar != null) miGravar.Text = "Parar a gravação (Ctrl+Alt+R)";
            Balao("Gravando...", "Ctrl+Alt+R para parar.", PastaVideos());
        }

        void PararGravacao()
        {
            if (parandoRec || rec == null) return;
            parandoRec = true;
            Process p = rec; string arq = recArq;
            if (miGravar != null) miGravar.Text = "Gravar a tela (Ctrl+Alt+R)";
            Thread t = new Thread(delegate()
            {
                bool limpo = PararLimpo(p);
                Log(limpo ? "Gravação salva: " + arq : "Gravação encerrada à força (arquivo pode estar incompleto): " + arq);
                UI(delegate
                {
                    Balao(limpo ? "Gravação salva" : "Gravação encerrada", limpo ? "Clique para abrir a pasta." : "O arquivo pode estar incompleto.", PastaVideos());
                    parandoRec = false;
                });
            });
            t.IsBackground = true; t.Start();
        }

        void PararGravacaoAgora() { if (rec != null && !rec.HasExited) { PararLimpo(rec); } }

        // Ctrl+C no processo do scrcpy (ele fecha o arquivo direito); se nao der, mata
        static readonly object trCtrl = new object();
        static bool PararLimpo(Process p)
        {
            try
            {
                if (p.HasExited) return true;
                lock (trCtrl)
                {
                    Nativo.FreeConsole();
                    if (Nativo.AttachConsole((uint)p.Id))
                    {
                        Nativo.SetConsoleCtrlHandler(IntPtr.Zero, true);
                        Nativo.GenerateConsoleCtrlEvent(0, 0);
                        p.WaitForExit(10000);
                        Nativo.FreeConsole();
                        Nativo.SetConsoleCtrlHandler(IntPtr.Zero, false);
                    }
                }
                if (p.HasExited) return true;
                p.Kill(); return false;
            }
            catch { try { p.Kill(); } catch { } return false; }
        }

        // ---------- pareamento por Wi-Fi ----------
        static List<string[]> Mdns()
        {
            List<string[]> r = new List<string[]>();
            string o = Adb.Rodar("mdns services", 8000);
            foreach (string l in o.Replace("\r", "").Split('\n'))
            {
                string[] t = Regex.Split(l.Trim(), "\\s+");
                if (t.Length >= 3 && t[1].IndexOf("_adb-tls") >= 0) r.Add(t);
            }
            return r;
        }
        static string Ip(string addr) { int i = addr.LastIndexOf(':'); return i > 0 ? addr.Substring(0, i) : addr; }

        void IniciarQr()
        {
            if (pareando) return;
            pareando = true; cancelaQr = false; btnQr.Enabled = false; btnQrCancel.Enabled = true;
            string nome = "xerifedesk-" + Aleatorio(4, "abcdefghijklmnopqrstuvwxyz0123456789");
            string senha = Aleatorio(8, "abcdefghijkmnpqrstuvwxyz23456789");
            string txt = "WIFI:T:ADB;S:" + nome + ";P:" + senha + ";;";
            bool[,] m = Qr.Codificar(txt);
            int esc = Math.Max(2, 246 / (m.GetLength(0) + 8));
            if (pbQr.Image != null) { Image ant = pbQr.Image; pbQr.Image = null; ant.Dispose(); }
            pbQr.Image = Qr.ParaBitmap(m, esc);
            lblQrStatus.Text = "Aguardando o celular ler o QR code..."; lblQrStatus.ForeColor = Cor.Texto;
            Thread t = new Thread(delegate()
            {
                string fim = null; bool ok = false;
                try
                {
                    DateTime limite = DateTime.Now.AddMinutes(3);
                    string addr = null;
                    while (!cancelaQr && DateTime.Now < limite && addr == null)
                    {
                        foreach (string[] s in Mdns()) if (s[1].IndexOf("_adb-tls-pairing") >= 0 && s[0] == nome) { addr = s[2]; break; }
                        if (addr == null) Thread.Sleep(1000);
                    }
                    if (cancelaQr) fim = "Cancelado.";
                    else if (addr == null) fim = "Tempo esgotado. O celular precisa estar na tela \"Parear com código QR\" e no mesmo Wi-Fi.";
                    else
                    {
                        UI(delegate { lblQrStatus.Text = "Celular achado, pareando..."; });
                        string r = Adb.Rodar("pair " + addr + " " + senha, 30000);
                        if (r.IndexOf("Successfully paired") < 0) fim = "Não consegui parear: " + r.Trim();
                        else
                        {
                            UI(delegate { lblQrStatus.Text = "Pareado! Conectando..."; });
                            string ip = Ip(addr); string con = null; DateTime l2 = DateTime.Now.AddSeconds(30);
                            while (con == null && DateTime.Now < l2 && !cancelaQr)
                            {
                                foreach (string[] s in Mdns()) if (s[1].IndexOf("_adb-tls-connect") >= 0 && Ip(s[2]) == ip) { con = s[2]; break; }
                                if (con == null) Thread.Sleep(1000);
                            }
                            if (con == null) fim = "Pareado, mas não achei a porta de conexão. Use \"Conectar por IP:porta\" (o IP e a porta aparecem na tela Depuração sem fio).";
                            else
                            {
                                string rc = Adb.Rodar("connect " + con, 12000);
                                if (rc.IndexOf("connected") >= 0) { ok = true; cfg.Set("ultimo_ip", con); cfg.Set("ja_conectou", true); cfg.Salvar(); fim = "Conectado a " + con + "!"; }
                                else fim = "Pareado, mas a conexão falhou: " + rc.Trim();
                            }
                        }
                    }
                }
                catch (Exception ex) { fim = "Erro: " + ex.Message; }
                UI(delegate
                {
                    pareando = false; btnQr.Enabled = true; btnQrCancel.Enabled = false;
                    lblQrStatus.Text = fim; lblQrStatus.ForeColor = ok ? Cor.Verde : Cor.Amarelo;
                    if (ok) { Mostrar(pgConectar); Atualizar(); }
                });
            });
            t.IsBackground = true; t.Start();
        }

        void ParearCodigo()
        {
            string ip = txIp.Text.Trim(), cod = txCod.Text.Trim();
            if (!Regex.IsMatch(ip, "^[0-9.]+:\\d+$") || cod.Length < 4) { lblCodStatus.Text = "Digite o IP:porta (ex.: 192.168.0.20:37123) e o código."; lblCodStatus.ForeColor = Cor.Amarelo; return; }
            lblCodStatus.Text = "Pareando..."; lblCodStatus.ForeColor = Cor.Texto;
            Thread t = new Thread(delegate()
            {
                string fim; bool ok = false;
                string r = Adb.Rodar("pair " + ip + " " + cod, 30000);
                if (r.IndexOf("Successfully paired") < 0) fim = "Não consegui parear: " + r.Trim();
                else
                {
                    string con = null; DateTime l2 = DateTime.Now.AddSeconds(15);
                    while (con == null && DateTime.Now < l2)
                    {
                        foreach (string[] s in Mdns()) if (s[1].IndexOf("_adb-tls-connect") >= 0 && Ip(s[2]) == Ip(ip)) { con = s[2]; break; }
                        if (con == null) Thread.Sleep(1000);
                    }
                    if (con == null) fim = "Pareado! Agora digite o IP:porta da tela \"Depuração sem fio\" em \"Conectar por IP:porta\".";
                    else
                    {
                        string rc = Adb.Rodar("connect " + con, 12000);
                        if (rc.IndexOf("connected") >= 0) { ok = true; cfg.Set("ultimo_ip", con); cfg.Set("ja_conectou", true); cfg.Salvar(); fim = "Conectado a " + con + "!"; }
                        else fim = "Pareado, mas a conexão falhou: " + rc.Trim();
                    }
                }
                UI(delegate { lblCodStatus.Text = fim; lblCodStatus.ForeColor = ok ? Cor.Verde : Cor.Amarelo; if (ok) { Mostrar(pgConectar); Atualizar(); } });
            });
            t.IsBackground = true; t.Start();
        }

        void ConectarManual()
        {
            string ip = txManual.Text.Trim();
            if (!Regex.IsMatch(ip, "^[0-9.]+:\\d+$")) { lblCodStatus.Text = "Digite no formato IP:porta (ex.: 192.168.0.20:5555)."; lblCodStatus.ForeColor = Cor.Amarelo; return; }
            lblCodStatus.Text = "Conectando..."; lblCodStatus.ForeColor = Cor.Texto;
            Thread t = new Thread(delegate()
            {
                string rc = Adb.Rodar("connect " + ip, 12000);
                bool ok = rc.IndexOf("connected") >= 0 && rc.IndexOf("cannot") < 0 && rc.IndexOf("failed") < 0;
                if (ok) { cfg.Set("ultimo_ip", ip); cfg.Set("ja_conectou", true); cfg.Salvar(); }
                UI(delegate { lblCodStatus.Text = ok ? "Conectado a " + ip + "!" : "Falhou: " + rc.Trim(); lblCodStatus.ForeColor = ok ? Cor.Verde : Cor.Amarelo; if (ok) { Mostrar(pgConectar); Atualizar(); } });
            });
            t.IsBackground = true; t.Start();
        }
    }
}
