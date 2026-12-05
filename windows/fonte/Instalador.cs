// Instalador do Xerife Desk para Windows: leva o programa (zip embutido), instala só para o usuário
// (sem administrador) em %LOCALAPPDATA%\Programs\XerifeDesk, cria atalhos e a entrada de desinstalar.
// Compilado pelo compilar.bat (csc do .NET Framework 4). "/s" instala sem perguntar; "Desinstalar.exe /desinstalar [/s]" remove tudo.
using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace XerifeDeskInstalador
{
    static class Programa
    {
        public const string Nome = "Xerife Desk";
        public static string Pasta { get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "XerifeDesk"); } }
        const string ChaveDesinstalar = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\XerifeDesk";

        [STAThread]
        static void Main(string[] args)
        {
            Application.EnableVisualStyles();
            bool desinstalar = false, silencioso = false;
            foreach (string a in args)
            {
                if (a.Equals("/desinstalar", StringComparison.OrdinalIgnoreCase)) desinstalar = true;
                if (a.Equals("/s", StringComparison.OrdinalIgnoreCase)) silencioso = true;
            }
            if (desinstalar) { Desinstalar(silencioso); return; }
            if (silencioso)   // XerifeDesk-Instalador.exe /s : instala sem perguntar (com atalho na Área de Trabalho)
            {
                try { Instalar(true, delegate(string p) { }); } catch { Environment.Exit(1); }
                return;
            }
            Application.Run(new Janela());
        }

        public static string Versao()
        {
            Version v = Assembly.GetExecutingAssembly().GetName().Version;
            return v.Major + "." + v.Minor + "." + v.Build;
        }

        static void FecharPrograma()
        {
            foreach (Process p in Process.GetProcessesByName("XerifeDesk"))
            {
                try { if (p.MainModule.FileName.StartsWith(Pasta, StringComparison.OrdinalIgnoreCase)) { p.Kill(); p.WaitForExit(5000); } } catch { }
            }
            foreach (Process p in Process.GetProcessesByName("scrcpy")) { try { if (p.MainModule.FileName.StartsWith(Pasta, StringComparison.OrdinalIgnoreCase)) p.Kill(); } catch { } }
            foreach (Process p in Process.GetProcessesByName("adb")) { try { if (p.MainModule.FileName.StartsWith(Pasta, StringComparison.OrdinalIgnoreCase)) p.Kill(); } catch { } }
        }

        public static void Instalar(bool atalhoMesa, Action<string> passo)
        {
            passo("Fechando o Xerife Desk, se estiver aberto...");
            FecharPrograma();
            Directory.CreateDirectory(Pasta);
            passo("Copiando os arquivos...");
            using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream("XerifeDesk-Portatil.zip"))
            using (ZipArchive z = new ZipArchive(s, ZipArchiveMode.Read))
            {
                foreach (ZipArchiveEntry e in z.Entries)
                {
                    // o zip tem a pasta XerifeDesk\ na raiz; instala o conteúdo direto na pasta do programa
                    string rel = e.FullName.Replace('/', '\\');
                    int i = rel.IndexOf('\\');
                    if (i >= 0 && rel.Substring(0, i).Equals("XerifeDesk", StringComparison.OrdinalIgnoreCase)) rel = rel.Substring(i + 1);
                    if (rel.Length == 0) continue;
                    string destino = Path.GetFullPath(Path.Combine(Pasta, rel));
                    if (!destino.StartsWith(Pasta, StringComparison.OrdinalIgnoreCase)) continue;
                    if (rel.EndsWith("\\")) { Directory.CreateDirectory(destino); continue; }
                    if (rel.Equals("config.json", StringComparison.OrdinalIgnoreCase) && File.Exists(destino)) continue;   // mantém as opções de quem atualiza
                    Directory.CreateDirectory(Path.GetDirectoryName(destino));
                    e.ExtractToFile(destino, true);
                }
            }
            // o próprio instalador fica na pasta para desinstalar depois
            string desinst = Path.Combine(Pasta, "Desinstalar.exe");
            try { File.Copy(Assembly.GetExecutingAssembly().Location, desinst, true); } catch { }

            passo("Criando os atalhos...");
            string exe = Path.Combine(Pasta, "XerifeDesk.exe");
            string menu = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Nome + ".lnk");
            Atalho(menu, exe);
            string mesa = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Nome + ".lnk");
            if (atalhoMesa) Atalho(mesa, exe); else if (File.Exists(mesa)) File.Delete(mesa);

            passo("Registrando em Aplicativos instalados...");
            using (RegistryKey k = Registry.CurrentUser.CreateSubKey(ChaveDesinstalar))
            {
                k.SetValue("DisplayName", Nome);
                k.SetValue("DisplayVersion", Versao());
                k.SetValue("Publisher", "Xerife Tech");
                k.SetValue("DisplayIcon", exe);
                k.SetValue("InstallLocation", Pasta);
                k.SetValue("UninstallString", "\"" + desinst + "\" /desinstalar");
                k.SetValue("QuietUninstallString", "\"" + desinst + "\" /desinstalar /s");
                k.SetValue("URLInfoAbout", "https://github.com/XerifeTech-code/xerife-desk-android");
                k.SetValue("NoModify", 1, RegistryValueKind.DWord);
                k.SetValue("NoRepair", 1, RegistryValueKind.DWord);
                try
                {
                    long tam = 0;
                    foreach (string f in Directory.GetFiles(Pasta, "*", SearchOption.AllDirectories)) tam += new FileInfo(f).Length;
                    k.SetValue("EstimatedSize", (int)(tam / 1024), RegistryValueKind.DWord);
                }
                catch { }
            }
        }

        static void Atalho(string lnk, string alvo)
        {
            Type t = Type.GetTypeFromProgID("WScript.Shell");
            object sh = Activator.CreateInstance(t);
            object a = t.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, sh, new object[] { lnk });
            Type ta = a.GetType();
            ta.InvokeMember("TargetPath", BindingFlags.SetProperty, null, a, new object[] { alvo });
            ta.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, a, new object[] { Path.GetDirectoryName(alvo) });
            ta.InvokeMember("IconLocation", BindingFlags.SetProperty, null, a, new object[] { alvo + ",0" });
            ta.InvokeMember("Description", BindingFlags.SetProperty, null, a, new object[] { "Use o celular Android como um PC no monitor" });
            ta.InvokeMember("Save", BindingFlags.InvokeMethod, null, a, null);
        }

        static void Desinstalar(bool silencioso)
        {
            if (!silencioso && MessageBox.Show("Remover o " + Nome + " deste computador?\r\n\r\nO app no celular continua instalado; para tirar, desinstale por lá.",
                    Nome, MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            FecharPrograma();
            try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), Nome + ".lnk")); } catch { }
            try { File.Delete(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), Nome + ".lnk")); } catch { }
            try { Registry.CurrentUser.DeleteSubKeyTree(ChaveDesinstalar, false); } catch { }
            // apaga tudo menos o próprio Desinstalar.exe (em uso); um cmd espera fechar e apaga a pasta
            try
            {
                foreach (string d in Directory.GetDirectories(Pasta)) { try { Directory.Delete(d, true); } catch { } }
                foreach (string f in Directory.GetFiles(Pasta)) { try { File.Delete(f); } catch { } }
                ProcessStartInfo psi = new ProcessStartInfo("cmd.exe", "/c ping 127.0.0.1 -n 3 >nul & rmdir /s /q \"" + Pasta + "\"");
                psi.CreateNoWindow = true; psi.UseShellExecute = false;
                Process.Start(psi);
            }
            catch { }
            if (!silencioso) MessageBox.Show(Nome + " foi removido.", Nome, MessageBoxButtons.OK, MessageBoxIcon.Information);
        }
    }

    class Janela : Form
    {
        static readonly Color Fundo = ColorTranslator.FromHtml("#12121C"), Texto = Color.White, Suave = ColorTranslator.FromHtml("#A9A9C2"),
            Violeta = ColorTranslator.FromHtml("#8B6CFF"), Azul = ColorTranslator.FromHtml("#3FA9F5");
        Label lblPasso; Button btn; CheckBox ckMesa, ckAbrir; bool pronto;

        public Janela()
        {
            Text = "Instalar o Xerife Desk " + Programa.Versao();
            FormBorderStyle = FormBorderStyle.FixedSingle; MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            ClientSize = new Size(560, 330); BackColor = Fundo; ForeColor = Texto;
            Font = new Font("Segoe UI", 10f);
            try { Icon = Icon.ExtractAssociatedIcon(Application.ExecutablePath); } catch { }

            PictureBox logo = new PictureBox(); logo.SetBounds(28, 26, 64, 64); logo.SizeMode = PictureBoxSizeMode.Zoom;
            try { logo.Image = Icon.ExtractAssociatedIcon(Application.ExecutablePath).ToBitmap(); } catch { }
            Controls.Add(logo);
            Rotulo("Xerife Desk", 108, 28, 420, 34, 18f, Texto, true);
            Rotulo("Use o celular Android como um PC no monitor do computador.", 108, 64, 430, 22, 10f, Suave, false);
            Rotulo("Instala só para o seu usuário, sem pedir administrador, em:\r\n" + Programa.Pasta, 28, 110, 510, 44, 9.5f, Suave, false);

            ckMesa = Caixa("Criar atalho na Área de Trabalho", 28, 168, true);
            ckAbrir = Caixa("Abrir o Xerife Desk ao terminar", 28, 198, true);

            lblPasso = Rotulo("", 28, 238, 510, 22, 9.5f, Suave, false);

            btn = new Button(); btn.Text = "Instalar"; btn.SetBounds(400, 270, 132, 40);
            btn.FlatStyle = FlatStyle.Flat; btn.FlatAppearance.BorderSize = 0; btn.BackColor = Violeta; btn.ForeColor = Color.White;
            btn.Font = new Font("Segoe UI Semibold", 10.5f); btn.Cursor = Cursors.Hand;
            btn.Click += Clicou;
            Controls.Add(btn);
            AcceptButton = btn;
        }

        Label Rotulo(string t, int x, int y, int w, int h, float tam, Color c, bool negrito)
        {
            Label l = new Label(); l.Text = t; l.SetBounds(x, y, w, h); l.ForeColor = c; l.BackColor = Color.Transparent;
            l.Font = new Font("Segoe UI", tam, negrito ? FontStyle.Bold : FontStyle.Regular); Controls.Add(l); return l;
        }

        CheckBox Caixa(string t, int x, int y, bool marcado)
        {
            CheckBox c = new CheckBox(); c.Text = t; c.SetBounds(x, y, 400, 26); c.Checked = marcado; c.ForeColor = Texto; c.BackColor = Fundo;
            Controls.Add(c); return c;
        }

        void Clicou(object s, EventArgs e)
        {
            if (pronto) { Close(); return; }
            btn.Enabled = false; ckMesa.Enabled = false; ckAbrir.Enabled = false;
            bool mesa = ckMesa.Checked, abrir = ckAbrir.Checked;
            Thread t = new Thread(delegate()
            {
                try
                {
                    Programa.Instalar(mesa, delegate(string p) { Passo(p); });
                    BeginInvoke(new MethodInvoker(delegate
                    {
                        pronto = true; lblPasso.Text = "Pronto! O Xerife Desk está no Menu Iniciar."; lblPasso.ForeColor = Azul;
                        btn.Text = "Concluir"; btn.Enabled = true;
                        if (abrir) { try { Process.Start(new ProcessStartInfo(Path.Combine(Programa.Pasta, "XerifeDesk.exe")) { WorkingDirectory = Programa.Pasta }); } catch { } }
                    }));
                }
                catch (Exception ex)
                {
                    BeginInvoke(new MethodInvoker(delegate
                    {
                        lblPasso.Text = "Não deu para instalar: " + ex.Message; lblPasso.ForeColor = Color.Salmon;
                        btn.Text = "Tentar de novo"; btn.Enabled = true; ckMesa.Enabled = true; ckAbrir.Enabled = true;
                    }));
                }
            });
            t.IsBackground = true; t.Start();
        }

        void Passo(string p) { try { BeginInvoke(new MethodInvoker(delegate { lblPasso.Text = p; })); } catch { } }
    }
}
