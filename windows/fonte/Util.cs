// Utilitarios: configuracao, execucao do adb, leitura do versionCode do APK.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;

namespace XerifeDesk
{
    public class Config
    {
        public string Arq;
        Dictionary<string, object> d = new Dictionary<string, object>();
        public static Config Carregar(string arq)
        {
            Config c = new Config(); c.Arq = arq;
            try
            {
                if (File.Exists(arq))
                {
                    Dictionary<string, object> r = new JavaScriptSerializer().Deserialize<Dictionary<string, object>>(File.ReadAllText(arq, Encoding.UTF8));
                    if (r != null) c.d = r;
                }
            }
            catch { }
            return c;
        }
        public string Str(string k, string pad) { object o; if (d.TryGetValue(k, out o) && o != null) return Convert.ToString(o); return pad; }
        public int Int(string k, int pad) { int v; return int.TryParse(Str(k, ""), out v) ? v : pad; }
        public bool Bool(string k, bool pad) { string s = Str(k, ""); if (s == "") return pad; return s.ToLower() == "true"; }
        public void Set(string k, object v) { d[k] = v; }
        public void Salvar()
        {
            try { File.WriteAllText(Arq, new JavaScriptSerializer().Serialize(d), new UTF8Encoding(false)); } catch { }
        }
    }

    public class Dispositivo
    {
        public string Serial, Estado, Modelo, Android, Tipo;
        public bool Pronto { get { return Estado == "device"; } }
        public override string ToString() { return Modelo + " [" + Serial + "]"; }
    }

    public static class Adb
    {
        public static string Exe = "adb";
        static readonly object trava = new object();

        public static string Aspas(string s) { return "\"" + s.Replace("\"", "\\\"") + "\""; }

        static ProcessStartInfo Info(string exe, string args)
        {
            ProcessStartInfo psi = new ProcessStartInfo(exe, args);
            psi.UseShellExecute = false; psi.CreateNoWindow = true;
            psi.RedirectStandardOutput = true; psi.RedirectStandardError = true;
            psi.StandardOutputEncoding = Encoding.UTF8; psi.StandardErrorEncoding = Encoding.UTF8;
            return psi;
        }

        // roda e devolve saida + erro (texto)
        public static string Rodar(string args, int timeoutMs)
        {
            try
            {
                using (Process p = new Process())
                {
                    p.StartInfo = Info(Exe, args);
                    StringBuilder sb = new StringBuilder();
                    p.OutputDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) lock (sb) sb.AppendLine(e.Data); };
                    p.ErrorDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null) lock (sb) sb.AppendLine(e.Data); };
                    p.Start(); p.BeginOutputReadLine(); p.BeginErrorReadLine();
                    if (!p.WaitForExit(timeoutMs)) { try { p.Kill(); } catch { } lock (sb) return sb.ToString() + "\n[tempo esgotado]"; }
                    p.WaitForExit();
                    lock (sb) return sb.ToString();
                }
            }
            catch (Exception ex) { return "[erro: " + ex.Message + "]"; }
        }

        public static string Shell(string serial, string cmd, int timeoutMs)
        {
            return Rodar("-s " + serial + " shell " + Aspas(cmd), timeoutMs);
        }

        // processo que fica rodando; cada linha de saida vai para aoLinha
        public static Process Iniciar(string exe, string args, Action<string> aoLinha)
        {
            Process p = new Process();
            p.StartInfo = Info(exe, args);
            p.OutputDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null && aoLinha != null) aoLinha(e.Data); };
            p.ErrorDataReceived += delegate(object s, DataReceivedEventArgs e) { if (e.Data != null && aoLinha != null) aoLinha(e.Data); };
            p.Start(); p.BeginOutputReadLine(); p.BeginErrorReadLine();
            return p;
        }

        public static List<Dispositivo> Dispositivos()
        {
            List<Dispositivo> r = new List<Dispositivo>();
            string o = Rodar("devices -l", 15000);
            foreach (string l in o.Split('\n'))
            {
                string linha = l.Trim();
                if (linha == "" || linha.StartsWith("List of") || linha.StartsWith("*")) continue;
                string[] t = Regex.Split(linha, "\\s+");
                if (t.Length < 2) continue;
                Dispositivo d = new Dispositivo(); d.Serial = t[0]; d.Estado = t[1];
                d.Tipo = (d.Serial.IndexOf(':') >= 0 || d.Serial.IndexOf("_adb-tls") >= 0) ? "Wi-Fi" : "USB";
                Match m = Regex.Match(linha, "model:(\\S+)");
                d.Modelo = m.Success ? m.Groups[1].Value.Replace('_', ' ') : "Celular";
                d.Android = "";
                if (d.Pronto)
                {
                    string s = Shell(d.Serial, "getprop ro.product.model; getprop ro.build.version.release", 8000);
                    string[] ls = s.Replace("\r", "").Split('\n');
                    if (ls.Length > 0 && ls[0].Trim() != "" && !ls[0].StartsWith("[")) d.Modelo = ls[0].Trim();
                    if (ls.Length > 1) d.Android = ls[1].Trim();
                }
                r.Add(d);
            }
            // tira duplicados do mDNS quando o mesmo aparelho ja aparece por IP
            List<Dispositivo> fin = new List<Dispositivo>();
            foreach (Dispositivo d in r)
            {
                bool dup = false;
                if (d.Serial.IndexOf("_adb-tls") >= 0)
                    foreach (Dispositivo o2 in r) if (o2 != d && o2.Serial.IndexOf(':') >= 0 && o2.Modelo == d.Modelo) dup = true;
                if (!dup) fin.Add(d);
            }
            return fin;
        }
    }

    public static class Apk
    {
        static int U16(byte[] b, int o) { return b[o] | (b[o + 1] << 8); }
        static int U32(byte[] b, int o) { return b[o] | (b[o + 1] << 8) | (b[o + 2] << 16) | (b[o + 3] << 24); }

        static string[] Pool(byte[] m, int off)
        {
            int n = U32(m, off + 8), flags = U32(m, off + 16), ini = U32(m, off + 20);
            bool u8 = (flags & 0x100) != 0;
            string[] r = new string[n];
            for (int i = 0; i < n; i++)
            {
                int p = off + ini + U32(m, off + 28 + i * 4);
                if (u8)
                {
                    p += (m[p] & 0x80) != 0 ? 2 : 1;
                    int l = m[p];
                    if ((l & 0x80) != 0) { l = ((l & 0x7F) << 8) | m[p + 1]; p += 2; } else p++;
                    r[i] = Encoding.UTF8.GetString(m, p, l);
                }
                else
                {
                    int l = U16(m, p);
                    if ((l & 0x8000) != 0) { l = ((l & 0x7FFF) << 16) | U16(m, p + 2); p += 4; } else p += 2;
                    r[i] = Encoding.Unicode.GetString(m, p, l * 2);
                }
            }
            return r;
        }

        // devolve o versionCode do APK ou "" se nao der para ler
        public static string VersionCode(string apk)
        {
            try
            {
                byte[] m;
                using (ZipArchive z = ZipFile.OpenRead(apk))
                {
                    ZipArchiveEntry e = z.GetEntry("AndroidManifest.xml");
                    using (Stream s = e.Open())
                    using (MemoryStream ms = new MemoryStream()) { s.CopyTo(ms); m = ms.ToArray(); }
                }
                int off = U16(m, 2);
                string[] ss = null;
                while (off + 8 <= m.Length)
                {
                    int tipo = U16(m, off), tam = U32(m, off + 4);
                    if (tipo == 0x0001) ss = Pool(m, off);
                    else if (tipo == 0x0102 && ss != null)
                    {
                        int ext = off + 16;
                        string nome = ss[U32(m, ext + 4)];
                        if (nome != "manifest") return "";
                        int ao = U16(m, ext + 8), at = U16(m, ext + 10), n = U16(m, ext + 12);
                        for (int i = 0; i < n; i++)
                        {
                            int a = ext + ao + i * at;
                            int ni = U32(m, a + 4);
                            if (ni >= 0 && ni < ss.Length && ss[ni] == "versionCode") return U32(m, a + 16).ToString();
                        }
                        return "";
                    }
                    if (tam <= 0) break;
                    off += tam;
                }
            }
            catch { }
            return "";
        }
    }
}
