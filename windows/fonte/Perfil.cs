// Deteccao do PC (nucleos, RAM, placa de video, monitor) e escolha automatica do perfil de desempenho.
using System;
using System.Management;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;

namespace XerifeDesk
{
    // parametros finais usados para abrir o scrcpy
    public class Param
    {
        public string Res = "1920x1080"; public int Dpi = 160, Fps = 60; public string Taxa = "10M";
        public bool SemMipmaps, AudioBaixo, Leve; public int Nivel;
    }

    public class Perfil
    {
        public int Nivel;                 // 0 leve, 1 equilibrado, 2 forte
        public int Nucleos; public double RamGb; public string Gpu = ""; public bool GpuDedicada, GpuFraca;
        public int MonW, MonH, MonHz;

        public static readonly string[] Nomes = { "Leve", "Equilibrado", "Forte" };

        [StructLayout(LayoutKind.Sequential)]
        class MEMSTAT
        {
            public uint dwLength = (uint)Marshal.SizeOf(typeof(MEMSTAT)); public uint dwMemoryLoad;
            public ulong ullTotalPhys, ullAvailPhys, ullTotalPageFile, ullAvailPageFile, ullTotalVirtual, ullAvailVirtual, ullAvailExtendedVirtual;
        }
        [DllImport("kernel32.dll")] static extern bool GlobalMemoryStatusEx([In, Out] MEMSTAT s);

        static string Limpa(string n)
        {
            n = n.Replace("(R)", "").Replace("(TM)", "").Replace("(tm)", "").Replace("(r)", "");
            n = Regex.Replace(n, "\\s+", " ").Trim();
            n = n.Replace("NVIDIA ", "").Replace("Graphics", "").Trim();
            return n;
        }

        public static Perfil Detectar()
        {
            Perfil p = new Perfil();
            p.Nucleos = Environment.ProcessorCount;
            try { MEMSTAT m = new MEMSTAT(); if (GlobalMemoryStatusEx(m)) p.RamGb = m.ullTotalPhys / 1073741824.0; } catch { }
            string melhor = "", ativo = ""; bool temDedic = false; bool temFraca = false; bool tem = false;
            try
            {
                using (ManagementObjectSearcher s = new ManagementObjectSearcher("SELECT Name, AdapterRAM, CurrentHorizontalResolution, CurrentVerticalResolution, CurrentRefreshRate FROM Win32_VideoController"))
                    foreach (ManagementObject o in s.Get())
                    {
                        string nome = o["Name"] != null ? o["Name"].ToString() : "";
                        string n = nome.ToLower();
                        if (n == "") continue;
                        tem = true;
                        bool dedic = n.Contains("nvidia") || n.Contains("geforce") || n.Contains("rtx") || n.Contains("gtx") || n.Contains("radeon rx") || n.Contains("radeon pro") || n.Contains("quadro") || n.StartsWith("intel(r) arc") || n.Contains(" arc ");
                        bool fraca = n.Contains("basic render") || n.Contains("basic display") || (n.Contains("intel") && (n.Contains("hd graphics") || n.Contains("uhd graphics")));
                        if (dedic) { temDedic = true; melhor = nome; }
                        else { if (fraca) temFraca = true; if (melhor == "") melhor = nome; }
                        if (o["CurrentHorizontalResolution"] != null && p.MonW == 0)
                        {
                            p.MonW = Convert.ToInt32(o["CurrentHorizontalResolution"]); p.MonH = Convert.ToInt32(o["CurrentVerticalResolution"]);
                            if (o["CurrentRefreshRate"] != null) p.MonHz = Convert.ToInt32(o["CurrentRefreshRate"]);
                            ativo = nome;
                        }
                    }
            }
            catch { }
            p.Gpu = Limpa(melhor == "" ? ativo : melhor);
            p.GpuDedicada = temDedic;
            p.GpuFraca = !temDedic && (temFraca || !tem);
            if (p.Nucleos <= 4 || (p.RamGb > 0 && p.RamGb <= 6.5) || p.GpuFraca) p.Nivel = 0;
            else if (p.Nucleos >= 8 && p.RamGb >= 12 && p.GpuDedicada) p.Nivel = 2;
            else p.Nivel = 1;
            return p;
        }

        public string Texto()
        {
            string g = Gpu != "" ? Gpu : "placa de vídeo não identificada";
            return "Perfil: " + Nomes[Nivel] + " — PC com " + Nucleos + " núcleos, " + Math.Round(RamGb) + " GB e " + g;
        }

        public void Salvar(Config c)
        {
            c.Set("perfil_nivel", Nivel); c.Set("perfil_nucleos", Nucleos); c.Set("perfil_ram", RamGb.ToString(System.Globalization.CultureInfo.InvariantCulture));
            c.Set("perfil_gpu", Gpu); c.Set("perfil_dedic", GpuDedicada); c.Set("perfil_fraca", GpuFraca);
            c.Set("perfil_monw", MonW); c.Set("perfil_monh", MonH); c.Set("perfil_monhz", MonHz); c.Salvar();
        }
        public static Perfil Carregar(Config c)
        {
            if (c.Str("perfil_nivel", "") == "") return null;
            Perfil p = new Perfil();
            p.Nivel = c.Int("perfil_nivel", 1); p.Nucleos = c.Int("perfil_nucleos", 4);
            double r; double.TryParse(c.Str("perfil_ram", "8"), System.Globalization.NumberStyles.Any, System.Globalization.CultureInfo.InvariantCulture, out r); p.RamGb = r;
            p.Gpu = c.Str("perfil_gpu", ""); p.GpuDedicada = c.Bool("perfil_dedic", false); p.GpuFraca = c.Bool("perfil_fraca", false);
            p.MonW = c.Int("perfil_monw", 0); p.MonH = c.Int("perfil_monh", 0); p.MonHz = c.Int("perfil_monhz", 0);
            return p;
        }

        static int DpiPara(int altura) { int d = (int)Math.Round(altura / 6.75); return Math.Max(120, Math.Min(240, d)); }

        // resolucao do monitor limitada a 2560x1440 (numeros pares)
        public string ResMonitor(out int altura)
        {
            int w = MonW > 0 ? MonW : 1920, h = MonH > 0 ? MonH : 1080;
            if (w > 2560 || h > 1440) { double f = Math.Min(2560.0 / w, 1440.0 / h); w = (int)(w * f); h = (int)(h * f); }
            w -= w % 2; h -= h % 2; altura = h; return w + "x" + h;
        }

        public Param Predefinido(int nivel)
        {
            Param p = new Param(); p.Nivel = nivel;
            if (nivel == 0) { p.Res = "1280x720"; p.Dpi = 120; p.Fps = 30; p.Taxa = "6M"; p.SemMipmaps = true; p.AudioBaixo = true; p.Leve = true; }
            else if (nivel == 1)
            {
                if (MonH >= 1080 || MonH == 0) { p.Res = "1920x1080"; p.Dpi = 160; } else { p.Res = "1600x900"; p.Dpi = 140; }
                p.Fps = 60; p.Taxa = "10M"; p.SemMipmaps = true;
            }
            else if (nivel == 3)
            {
                // jogo: menos pixels para o celular codificar = cada quadro chega antes; tela cheia de jogo fica nítida do mesmo jeito
                p.Res = "1280x720"; p.Dpi = 120; p.Fps = 60; p.Taxa = "8M"; p.SemMipmaps = true; p.AudioBaixo = true;
            }
            else
            {
                int alt; p.Res = ResMonitor(out alt); p.Dpi = (int)Math.Round(alt / 6.75);
                p.Fps = MonHz >= 90 ? Math.Min(MonHz, 120) : 60; p.Taxa = "16M";
            }
            return p;
        }

        // qual: 0 Automatica, 1 Leve, 2 Equilibrada, 3 Maxima, 4 Jogo (menor atraso). Os campos manuais valem mais que o perfil.
        public Param Calcular(int qual, string res, string dpi, string fps, string taxa, bool leve)
        {
            Param p = Predefinido(qual == 0 ? Nivel : qual == 4 ? 3 : qual - 1);
            int altura = 0, d;
            if (res == "Do monitor") { p.Res = ResMonitor(out altura); p.Dpi = DpiPara(altura); }
            else if (Regex.IsMatch(res, "^\\d+x\\d+$")) { p.Res = res; altura = int.Parse(res.Substring(res.IndexOf('x') + 1)); p.Dpi = DpiPara(altura); }
            if (int.TryParse(dpi, out d)) p.Dpi = d;
            if (int.TryParse(fps, out d)) p.Fps = d;
            if (Regex.IsMatch(taxa, "^\\d+M$")) p.Taxa = taxa;
            if (leve) p.Leve = true;
            return p;
        }
    }
}
