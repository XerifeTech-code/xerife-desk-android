// Prender/soltar mouse e teclado no Desk: ClipCursor + hook global de teclado que repassa
// Alt+Tab, Alt+F4, Win, Ctrl+Esc... ao celular pelo motor (porta 47960 via adb forward).
using System;
using System.Collections.Concurrent;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net.Sockets;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace XerifeDesk
{
    public class Atalho
    {
        public bool Ctrl, Alt, Shift; public Keys Tecla;
        public static Atalho Parse(string s)
        {
            Atalho a = new Atalho(); a.Tecla = Keys.D1; a.Ctrl = true;
            if (string.IsNullOrEmpty(s)) return a;
            Atalho r = new Atalho(); bool ok = false;
            foreach (string p0 in s.Split('+'))
            {
                string p = p0.Trim();
                if (p.Equals("Ctrl", StringComparison.OrdinalIgnoreCase)) r.Ctrl = true;
                else if (p.Equals("Alt", StringComparison.OrdinalIgnoreCase)) r.Alt = true;
                else if (p.Equals("Shift", StringComparison.OrdinalIgnoreCase)) r.Shift = true;
                else
                {
                    if (p.Length == 1 && char.IsDigit(p[0])) { r.Tecla = (Keys)((int)Keys.D0 + (p[0] - '0')); ok = true; }
                    else { try { r.Tecla = (Keys)Enum.Parse(typeof(Keys), p, true); ok = true; } catch { } }
                }
            }
            return ok ? r : a;
        }
        public static string NomeTecla(Keys k)
        {
            if (k >= Keys.D0 && k <= Keys.D9) return ((int)k - (int)Keys.D0).ToString();
            return k.ToString();
        }
        public string Texto()
        {
            string t = "";
            if (Ctrl) t += "Ctrl+"; if (Alt) t += "Alt+"; if (Shift) t += "Shift+";
            return t + NomeTecla(Tecla);
        }
    }

    public class Trava
    {
        const int WH_KEYBOARD_LL = 13, WH_MOUSE_LL = 14;
        public string Serial, Token; public int Tela; public Process Scr;
        public Atalho Atalho; public int EstiloCursor;
        public Action<string> Log;
        public Action<string, string> Aviso;      // titulo, texto
        public Action<bool> Mudou;                // true = preso
        public Action AoCaptura, AoGravar;

        IntPtr hook = IntPtr.Zero; HookProc cb;
        IntPtr hwnd = IntPtr.Zero;
        volatile bool preso, motorOk, parado;
        bool alt, ctrl, shift, win, altEnv, ctrlEnv;
        readonly HashSet<uint> engolidas = new HashSet<uint>();
        BlockingCollection<string> fila = new BlockingCollection<string>();
        Thread envio; TcpClient tcp;
        System.Windows.Forms.Timer timer;
        Control ui; MethodInvoker invAlternar;
        public bool Leve; int ciclo, cpuAlto; bool avisouCpu;
        // jogo: com perfil de teclas ligado no motor, teclas e mouse cru vao direto para ele (sem passar pelo Android)
        volatile bool jogo, mira; bool avisouJogo;
        readonly HashSet<uint> seguradas = new HashSet<uint>();
        IntPtr hookMouse = IntPtr.Zero; HookProc cbMouse;
        readonly object travaMouse = new object(); int accX, accY; bool mousePendente; int cx, cy;
        const string MARCA_MOUSE = "\u0001M";

        public bool Preso { get { return preso; } }

        public void Iniciar(Control controleUi)
        {
            ui = controleUi; invAlternar = new MethodInvoker(Alternar);
            cb = new HookProc(Hook);
            hook = Nativo.SetWindowsHookEx(WH_KEYBOARD_LL, cb, Nativo.GetModuleHandle(null), 0);
            if (hook == IntPtr.Zero && Log != null) Log("Não consegui instalar o hook de teclado (atalho de prender não vai funcionar).");
            envio = new Thread(Enviar); envio.IsBackground = true; envio.Start();
            timer = new System.Windows.Forms.Timer(); timer.Interval = 1000; timer.Tick += Tique; timer.Start();
        }

        public void Parar()
        {
            parado = true;
            try { if (preso) Soltar(false); } catch { }
            if (timer != null) { timer.Stop(); timer.Dispose(); timer = null; }
            if (hook != IntPtr.Zero) { Nativo.UnhookWindowsHookEx(hook); hook = IntPtr.Zero; }
            MiraLocal(false);
            try { fila.CompleteAdding(); } catch { }
            try { if (tcp != null) tcp.Close(); } catch { }
            Cursores.Restaurar();
            try { Adb.Rodar("-s " + Serial + " forward --remove tcp:47961", 5000); } catch { }
        }

        // ---- conexao com o motor ----
        void Enviar()
        {
            try
            {
                Adb.Rodar("-s " + Serial + " forward tcp:47961 tcp:47960", 8000);
                for (int t = 0; t < 10 && !parado; t++)
                {
                    try
                    {
                        tcp = new TcpClient(); tcp.ReceiveTimeout = 2500; tcp.SendTimeout = 2500;
                        tcp.Connect("127.0.0.1", 47961); break;
                    }
                    catch { try { tcp.Close(); } catch { } tcp = null; Thread.Sleep(500); }
                }
                if (tcp == null || !tcp.Connected) { if (Log != null) Log("Motor sem conexão de teclas (porta 47960)."); return; }
                tcp.NoDelay = true;
                NetworkStream ns = tcp.GetStream();
                StreamReader rd = new StreamReader(ns, Encoding.UTF8);
                Action<string> escreve = delegate(string linha)
                {
                    byte[] b = Encoding.UTF8.GetBytes(linha + "\n"); ns.Write(b, 0, b.Length);
                };
                escreve("OLA " + Token);
                string r = rd.ReadLine();
                if (r == null || !r.StartsWith("OK")) { if (Log != null) Log("Motor recusou a conexão de teclas: " + r); return; }
                tcp.ReceiveTimeout = 0;   // leitura fica esperando eventos (mira, jogo) sem tempo limite
                escreve("JOGO_OUVIR");
                motorOk = true;
                if (Log != null) Log("Repasse de teclas ligado.");
                Thread leitor = new Thread(delegate()
                {
                    try
                    {
                        string l;
                        while ((l = rd.ReadLine()) != null) Evento(l);
                    }
                    catch { }
                    motorOk = false;
                    try { tcp.Close(); } catch { }
                    try { fila.Add(""); } catch { }   // acorda o envio para ele ver que caiu
                });
                leitor.IsBackground = true; leitor.Start();
                foreach (string linha in fila.GetConsumingEnumerable())
                {
                    if (!motorOk) break;
                    if (linha.Length == 0) continue;
                    if (linha == MARCA_MOUSE)
                    {
                        int dx, dy;
                        lock (travaMouse) { dx = accX; dy = accY; accX = accY = 0; mousePendente = false; }
                        if (dx != 0 || dy != 0) escreve("MOUSE " + dx + " " + dy);
                        continue;
                    }
                    escreve(linha);
                }
            }
            catch (Exception ex) { if (Log != null && !parado) Log("Repasse de teclas parou: " + ex.Message); }
            jogo = false;
            if (mira) { mira = false; try { ui.BeginInvoke(new MethodInvoker(delegate { MiraLocal(false); })); } catch { } }
            motorOk = false;
        }

        void Evento(string l)
        {
            if (l.StartsWith("EVENTO JOGO "))
            {
                jogo = l.EndsWith("1");
                if (jogo && !preso && !avisouJogo)
                {
                    avisouJogo = true;
                    try { ui.BeginInvoke(new MethodInvoker(delegate { if (Aviso != null) Aviso("Jogo com mapa de teclas", Atalho.Texto() + " prende mouse e teclado: as teclas vão direto ao jogo, com o menor atraso."); })); } catch { }
                }
                if (!jogo && mira) { mira = false; try { ui.BeginInvoke(new MethodInvoker(delegate { MiraLocal(false); })); } catch { } }
            }
            else if (l.StartsWith("EVENTO MIRA "))
            {
                bool on = l.EndsWith("1");
                mira = on;
                try { ui.BeginInvoke(new MethodInvoker(delegate { MiraLocal(on && preso); })); } catch { }
            }
            else if (l.IndexOf('|') > 0) Cpu(l);
        }

        // ---- mira: mouse cru (hook de mouse so enquanto a mira esta ligada) ----
        void MiraLocal(bool on)
        {
            if (on)
            {
                RECT r;
                if (hwnd == IntPtr.Zero || !Nativo.AreaCliente(hwnd, out r)) return;
                cx = (r.L + r.R) / 2; cy = (r.T + r.B) / 2;
                Nativo.SetCursorPos(cx, cy);
                lock (travaMouse) { accX = accY = 0; }
                if (hookMouse == IntPtr.Zero)
                {
                    cbMouse = new HookProc(HookMouse);
                    hookMouse = Nativo.SetWindowsHookEx(WH_MOUSE_LL, cbMouse, Nativo.GetModuleHandle(null), 0);
                }
            }
            else if (hookMouse != IntPtr.Zero) { Nativo.UnhookWindowsHookEx(hookMouse); hookMouse = IntPtr.Zero; }
        }

        IntPtr HookMouse(int code, IntPtr w, IntPtr l)
        {
            if (code >= 0 && preso && mira && motorOk)
            {
                try
                {
                    int flags = System.Runtime.InteropServices.Marshal.ReadInt32(l, 12);
                    if ((flags & 1) == 0)   // ignora o que foi injetado
                    {
                        int msg = w.ToInt32();
                        if (msg == 0x200)
                        {
                            int dx = System.Runtime.InteropServices.Marshal.ReadInt32(l, 0) - cx;
                            int dy = System.Runtime.InteropServices.Marshal.ReadInt32(l, 4) - cy;
                            if (dx != 0 || dy != 0)
                            {
                                bool novo;
                                lock (travaMouse) { accX += dx; accY += dy; novo = !mousePendente; mousePendente = true; }
                                if (novo) { try { fila.Add(MARCA_MOUSE); } catch { } }
                            }
                            return (IntPtr)1;   // cursor fica parado no centro
                        }
                        string b = null;
                        switch (msg)
                        {
                            case 0x201: b = "ESQ BAIXO"; break; case 0x202: b = "ESQ CIMA"; break;
                            case 0x204: b = "DIR BAIXO"; break; case 0x205: b = "DIR CIMA"; break;
                            case 0x20A: return (IntPtr)1;
                        }
                        if (b != null) { try { fila.Add("BOTAO " + b); } catch { } return (IntPtr)1; }
                    }
                }
                catch { }
            }
            return Nativo.CallNextHookEx(hookMouse, code, w, l);
        }

        // tecla do Windows -> codigo de tecla do Android (teclado inteiro, para o mapa de jogo)
        static int CodigoJogo(uint vk)
        {
            if (vk >= 0x41 && vk <= 0x5A) return 29 + (int)(vk - 0x41);
            if (vk >= 0x30 && vk <= 0x39) return 7 + (int)(vk - 0x30);
            if (vk >= 0x70 && vk <= 0x7B) return 131 + (int)(vk - 0x70);
            if (vk >= 0x60 && vk <= 0x69) return 144 + (int)(vk - 0x60);
            switch (vk)
            {
                case 0x20: return 62; case 0x0D: return 66; case 0x08: return 67; case 0x09: return 61; case 0x1B: return 111;
                case 0xA0: case 0x10: return 59; case 0xA1: return 60;
                case 0xA2: case 0x11: return 113; case 0xA3: return 114;
                case 0xA4: case 0x12: return 57; case 0xA5: return 58;
                case 0x5B: return 117; case 0x5C: return 118;
                case 0x26: return 19; case 0x28: return 20; case 0x25: return 21; case 0x27: return 22;
                case 0x14: return 115; case 0x2E: return 112; case 0x2D: return 124; case 0x24: return 122; case 0x23: return 123;
                case 0x21: return 92; case 0x22: return 93;
                case 0xC0: return 68; case 0xBD: return 69; case 0xBB: return 70; case 0xDB: return 71; case 0xDD: return 72;
                case 0xDC: return 73; case 0xBA: return 74; case 0xDE: return 75; case 0xBC: return 55; case 0xBE: return 56; case 0xBF: return 76;
                case 0x6A: return 155; case 0x6B: return 157; case 0x6D: return 156; case 0x6F: return 154; case 0x6E: return 158;
            }
            return 0;
        }

        // adaptacao: se a CPU do celular passar de 85% por 30 s seguidos, sugere o modo leve (so avisa)
        void Cpu(string resp)
        {
            System.Text.RegularExpressions.Match m = System.Text.RegularExpressions.Regex.Match(resp, "(\\d+)\\s*\\|");
            if (!m.Success) return;
            int cpu = int.Parse(m.Groups[1].Value);
            if (cpu >= 85) cpuAlto++; else cpuAlto = 0;
            if (cpuAlto >= 3 && !avisouCpu && !Leve)
            {
                avisouCpu = true;
                try { ui.BeginInvoke(new MethodInvoker(delegate { if (Aviso != null) Aviso("Celular com a CPU lá em cima", "Fica mais fluido no Modo leve: marque em Opções e abra o Desk de novo."); })); } catch { }
            }
        }

        // manda qualquer comando ao motor (ex.: LAYOUT_BR, LEVE 1)
        public void Comando(string c) { if (!parado) { try { fila.Add(c); } catch { } } }

        // ---- teclado ----
        static int CodigoAndroid(uint vk)
        {
            switch (vk)
            {
                case 0x09: return 61;   // Tab
                case 0x73: return 134;  // F4
                case 0x5B: return 117;  // Win esq
                case 0x5C: return 118;  // Win dir
                case 0xA4: case 0x12: return 57;
                case 0xA5: return 58;
                case 0xA2: case 0x11: return 113;
                case 0x1B: return 111;  // Esc
                case 0x26: return 19; case 0x28: return 20; case 0x25: return 21; case 0x27: return 22;
                case 0x44: return 32;   // D
                case 0x41: return 29;   // A
                case 0x4E: return 42;   // N
                case 0x4B: return 39;   // K
                case 0x45: return 33;   // E
                case 0x53: return 47;   // S
            }
            return 0;
        }

        int Meta()
        {
            int m = 0;
            if (alt) m |= 0x12;
            if (win) m |= 0x30000;
            if (ctrl) m |= 0x3000;
            if (shift) m |= 0x41;
            return m;
        }

        void Manda(int codigo, bool baixo)
        {
            if (codigo == 0 || parado) return;
            try { fila.Add("TECLA " + Tela + " " + codigo + " " + (baixo ? "BAIXO" : "CIMA") + " " + Meta()); } catch { }
        }

        void GarantirMods()
        {
            if (alt && !altEnv) { altEnv = true; Manda(57, true); }
            if (ctrl && !ctrlEnv) { ctrlEnv = true; Manda(113, true); }
        }

        bool EmFoco()
        {
            IntPtr f = Nativo.GetForegroundWindow();
            return hwnd != IntPtr.Zero && f == hwnd;
        }

        IntPtr Hook(int code, IntPtr w, IntPtr l)
        {
            if (code >= 0)
            {
                try
                {
                    uint vk = (uint)System.Runtime.InteropServices.Marshal.ReadInt32(l, 0);
                    uint flags = (uint)System.Runtime.InteropServices.Marshal.ReadInt32(l, 8);
                    if ((flags & 0x10) == 0)
                    {
                        long wp = w.ToInt64();
                        bool baixo = wp == 0x100 || wp == 0x104, cima = wp == 0x101 || wp == 0x105;
                        if ((baixo || cima) && Processar(vk, baixo)) return (IntPtr)1;
                    }
                }
                catch { }
            }
            return Nativo.CallNextHookEx(hook, code, w, l);
        }

        bool Processar(uint vk, bool baixo)
        {
            // acompanha modificadores
            switch (vk)
            {
                case 0xA4: case 0xA5: case 0x12:
                    alt = baixo;
                    if (!baixo && altEnv) { altEnv = false; Manda(57, false); }
                    break;
                case 0xA2: case 0xA3: case 0x11:
                    ctrl = baixo;
                    if (!baixo && ctrlEnv) { ctrlEnv = false; Manda(113, false); }
                    break;
                case 0xA0: case 0xA1: case 0x10: shift = baixo; break;
            }
            bool ehWin = vk == 0x5B || vk == 0x5C;
            if (ehWin && !baixo && !preso && !engolidas.Contains(vk)) { win = false; return false; }

            if (!baixo)
            {
                if (seguradas.Remove(vk)) { if (ehWin) win = false; Manda(CodigoJogo(vk), false); return true; }
                if (engolidas.Remove(vk))
                {
                    if (ehWin) { win = false; }
                    if (motorOk) Manda(CodigoAndroid(vk), false);
                    return true;
                }
                return false;
            }

            // captura e gravacao de tela (valem com o mouse preso ou solto)
            if ((vk == 0x53 || vk == 0x52) && ctrl && alt && !shift)
            {
                engolidas.Add(vk);
                Action a = vk == 0x53 ? AoCaptura : AoGravar;
                if (a != null) { try { ui.BeginInvoke(a); } catch { } }
                return true;
            }

            // atalho de prender/soltar
            if (vk == (uint)Atalho.Tecla && alt == Atalho.Alt && ctrl == Atalho.Ctrl && shift == Atalho.Shift && (preso || EmFoco()))
            {
                engolidas.Add(vk);
                try { ui.BeginInvoke(invAlternar); } catch { }
                return true;
            }

            if (!preso || !motorOk) return false;

            // jogo com perfil: todas as teclas vao direto ao motor (o mapa vira toque la mesmo); repeticao do Windows e ignorada
            if (jogo)
            {
                int c = CodigoJogo(vk);
                if (c != 0)
                {
                    if (ehWin) win = true;
                    if (seguradas.Add(vk)) Manda(c, true);
                    return true;
                }
            }

            if (ehWin)
            {
                win = true; engolidas.Add(vk); Manda(CodigoAndroid(vk), true); return true;
            }
            bool especial = false;
            if (vk == 0x09 && (alt || win)) especial = true;
            else if (vk == 0x73 && alt) especial = true;
            else if (vk == 0x1B && (ctrl || alt)) especial = true;
            else if (win && CodigoAndroid(vk) != 0) especial = true;
            if (especial)
            {
                GarantirMods();
                engolidas.Add(vk); Manda(CodigoAndroid(vk), true); return true;
            }
            return false;
        }

        // ---- prender / soltar ----
        public void Alternar() { if (preso) Soltar(true); else Travar(); }

        public void Travar()
        {
            if (parado) return;
            hwnd = Nativo.AcharJanela(Scr.Id, "Xerife Desk");
            if (hwnd == IntPtr.Zero) { if (Aviso != null) Aviso("Xerife Desk", "Não achei a janela do Desk para prender o mouse."); return; }
            if (Nativo.IsIconic(hwnd)) Nativo.ShowWindow(hwnd, 9);
            Nativo.BringWindowToTop(hwnd); Nativo.SetForegroundWindow(hwnd);
            alt = ctrl = shift = win = false; altEnv = ctrlEnv = false;
            preso = true;
            Clip();
            if (!motorOk && (envio == null || !envio.IsAlive) && !parado)
            {
                fila = new BlockingCollection<string>();
                envio = new Thread(Enviar); envio.IsBackground = true; envio.Start();
            }
            if (Aviso != null) Aviso("Mouse e teclado presos no Xerife Desk", "Ctrl+1 para soltar".Replace("Ctrl+1", Atalho.Texto()));
            if (Mudou != null) Mudou(true);
        }

        public void Soltar(bool avisar)
        {
            if (!preso) return;
            preso = false;
            Nativo.ClipCursor(IntPtr.Zero);
            if (altEnv) { altEnv = false; Manda(57, false); }
            if (ctrlEnv) { ctrlEnv = false; Manda(113, false); }
            foreach (uint v in new List<uint>(engolidas)) if (v == 0x5B || v == 0x5C) Manda(CodigoAndroid(v), false);
            foreach (uint v in new List<uint>(seguradas)) Manda(CodigoJogo(v), false);
            seguradas.Clear();
            win = false;
            if (mira) Comando("MIRA_OFF");
            MiraLocal(false);
            if (avisar && Aviso != null) Aviso("Xerife Desk", "Mouse livre");
            if (Mudou != null) Mudou(false);
        }

        void Clip()
        {
            RECT r;
            if (hwnd != IntPtr.Zero && Nativo.AreaCliente(hwnd, out r)) Nativo.ClipCursor(ref r);
        }

        void Tique(object s, EventArgs e)
        {
            try
            {
                if (parado) return;
                if (++ciclo % 10 == 0 && motorOk) Comando("SISTEMA");
                if (Scr == null || Scr.HasExited) { if (preso) Soltar(true); Cursores.Restaurar(); return; }
                if (hwnd == IntPtr.Zero || !Nativo.IsWindow(hwnd) || !Nativo.IsWindowVisible(hwnd))
                {
                    hwnd = Nativo.AcharJanela(Scr.Id, "Xerife Desk");
                    if (hwnd == IntPtr.Zero) { if (preso) Soltar(true); Cursores.Restaurar(); return; }
                }
                if (preso)
                {
                    if (Nativo.IsIconic(hwnd)) Nativo.ShowWindow(hwnd, 9);
                    if (!EmFoco()) { Nativo.BringWindowToTop(hwnd); Nativo.SetForegroundWindow(hwnd); }
                    Clip();
                }
                if (EstiloCursor > 0)
                {
                    RECT r; PT p;
                    bool dentro = false;
                    if (Nativo.AreaCliente(hwnd, out r) && Nativo.GetCursorPos(out p))
                    {
                        dentro = p.X >= r.L && p.X < r.R && p.Y >= r.T && p.Y < r.B;
                        if (dentro)
                        {
                            IntPtr topo = Nativo.GetAncestor(Nativo.WindowFromPoint(p), 2);
                            dentro = topo == hwnd;
                        }
                    }
                    if (dentro) Cursores.Aplicar(EstiloCursor); else if (Cursores.Aplicado) Cursores.Restaurar();
                }
            }
            catch { Cursores.Restaurar(); }
        }
    }
}
