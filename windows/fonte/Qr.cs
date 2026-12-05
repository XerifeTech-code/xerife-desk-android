// Gerador de QR code em C# puro: modo byte, correcao de erro M, versoes 1 a 10, mascara escolhida pela penalidade.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Text;

namespace XerifeDesk
{
    public static class Qr
    {
        // por versao: ec por bloco, blocos grupo 1, dados grupo 1, blocos grupo 2, dados grupo 2 (nivel M)
        static readonly int[][] TAB = new int[][] {
            new int[0],
            new int[]{10,1,16,0,0}, new int[]{16,1,28,0,0}, new int[]{26,1,44,0,0}, new int[]{18,2,32,0,0},
            new int[]{24,2,43,0,0}, new int[]{16,4,27,0,0}, new int[]{18,4,31,0,0}, new int[]{22,2,38,2,39},
            new int[]{22,3,36,2,37}, new int[]{26,4,43,1,44}
        };
        static readonly int[][] ALIN = new int[][] {
            new int[0], new int[0], new int[]{6,18}, new int[]{6,22}, new int[]{6,26}, new int[]{6,30},
            new int[]{6,34}, new int[]{6,22,38}, new int[]{6,24,42}, new int[]{6,26,46}, new int[]{6,28,50}
        };

        static int TotalDados(int v) { int[] t = TAB[v]; return t[1] * t[2] + t[3] * t[4]; }

        static int Mul(int x, int y)
        {
            int z = 0;
            for (int i = 7; i >= 0; i--) { z = (z << 1) ^ ((z >> 7) * 0x11D); z ^= ((y >> i) & 1) * x; }
            return z;
        }
        static byte[] Divisor(int grau)
        {
            byte[] r = new byte[grau]; r[grau - 1] = 1; int raiz = 1;
            for (int i = 0; i < grau; i++)
            {
                for (int j = 0; j < grau; j++) { r[j] = (byte)Mul(r[j], raiz); if (j + 1 < grau) r[j] ^= r[j + 1]; }
                raiz = Mul(raiz, 2);
            }
            return r;
        }
        static byte[] Resto(byte[] dados, byte[] div)
        {
            byte[] r = new byte[div.Length];
            foreach (byte b in dados)
            {
                int f = b ^ r[0];
                Array.Copy(r, 1, r, 0, r.Length - 1); r[r.Length - 1] = 0;
                for (int i = 0; i < r.Length; i++) r[i] ^= (byte)Mul(div[i], f);
            }
            return r;
        }

        static void Bits(List<bool> l, int val, int n) { for (int i = n - 1; i >= 0; i--) l.Add(((val >> i) & 1) != 0); }

        public static bool[,] Codificar(string texto)
        {
            byte[] dados = Encoding.UTF8.GetBytes(texto);
            int ver = 0;
            for (int v = 1; v <= 10; v++)
            {
                int cc = v < 10 ? 8 : 16;
                if (4 + cc + 8 * dados.Length <= TotalDados(v) * 8) { ver = v; break; }
            }
            if (ver == 0) throw new ArgumentException("Texto grande demais para o QR code.");
            int total = TotalDados(ver);
            List<bool> bits = new List<bool>();
            Bits(bits, 4, 4);
            Bits(bits, dados.Length, ver < 10 ? 8 : 16);
            foreach (byte b in dados) Bits(bits, b, 8);
            int falta = total * 8 - bits.Count;
            Bits(bits, 0, Math.Min(4, falta));
            while (bits.Count % 8 != 0) bits.Add(false);
            bool alt = false;
            while (bits.Count < total * 8) { Bits(bits, alt ? 0x11 : 0xEC, 8); alt = !alt; }
            byte[] cw = new byte[total];
            for (int i = 0; i < bits.Count; i++) if (bits[i]) cw[i >> 3] |= (byte)(0x80 >> (i & 7));

            int[] t = TAB[ver];
            int ec = t[0], nb = t[1] + t[3];
            byte[][] bd = new byte[nb][]; byte[][] be = new byte[nb][];
            byte[] div = Divisor(ec);
            int pos = 0;
            for (int b = 0; b < nb; b++)
            {
                int len = b < t[1] ? t[2] : t[4];
                bd[b] = new byte[len]; Array.Copy(cw, pos, bd[b], 0, len); pos += len;
                be[b] = Resto(bd[b], div);
            }
            List<byte> fin = new List<byte>();
            int maxd = Math.Max(t[2], t[4]);
            for (int i = 0; i < maxd; i++) for (int b = 0; b < nb; b++) if (i < bd[b].Length) fin.Add(bd[b][i]);
            for (int i = 0; i < ec; i++) for (int b = 0; b < nb; b++) fin.Add(be[b][i]);
            return Matriz(ver, fin.ToArray());
        }

        static int tam; static bool[,] mod; static bool[,] fun;

        static void SetF(int x, int y, bool d) { if (x >= 0 && x < tam && y >= 0 && y < tam) { mod[y, x] = d; fun[y, x] = true; } }

        static bool[,] Matriz(int ver, byte[] dados)
        {
            tam = ver * 4 + 17;
            mod = new bool[tam, tam]; fun = new bool[tam, tam];
            for (int i = 0; i < tam; i++) { SetF(6, i, i % 2 == 0); SetF(i, 6, i % 2 == 0); }
            Finder(3, 3); Finder(tam - 4, 3); Finder(3, tam - 4);
            int[] al = ALIN[ver]; int ult = al.Length - 1;
            for (int i = 0; i < al.Length; i++)
                for (int j = 0; j < al.Length; j++)
                {
                    if ((i == 0 && j == 0) || (i == 0 && j == ult) || (i == ult && j == 0)) continue;
                    Alinhamento(al[i], al[j]);
                }
            Formato(0);
            if (ver >= 7)
            {
                int rem = ver;
                for (int i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >> 11) * 0x1F25);
                int bv = (ver << 12) | rem;
                for (int i = 0; i < 18; i++)
                {
                    bool b = ((bv >> i) & 1) != 0; int a = tam - 11 + i % 3; int c = i / 3;
                    SetF(a, c, b); SetF(c, a, b);
                }
            }
            // dados em zigue-zague
            int k = 0;
            for (int dir = tam - 1; dir >= 1; dir -= 2)
            {
                if (dir == 6) dir = 5;
                for (int vert = 0; vert < tam; vert++)
                    for (int j = 0; j < 2; j++)
                    {
                        int x = dir - j; bool sobe = ((dir + 1) & 2) == 0;
                        int y = sobe ? tam - 1 - vert : vert;
                        if (!fun[y, x] && k < dados.Length * 8)
                        {
                            mod[y, x] = ((dados[k >> 3] >> (7 - (k & 7))) & 1) != 0; k++;
                        }
                    }
            }
            int melhor = 0, menor = int.MaxValue;
            for (int m = 0; m < 8; m++)
            {
                Mascara(m); Formato(m);
                int p = Penalidade();
                if (p < menor) { menor = p; melhor = m; }
                Mascara(m);
            }
            Mascara(melhor); Formato(melhor);
            bool[,] r = new bool[tam, tam];
            Array.Copy(mod, r, mod.Length);
            return r;
        }

        static void Finder(int cx, int cy)
        {
            for (int dy = -4; dy <= 4; dy++)
                for (int dx = -4; dx <= 4; dx++)
                {
                    int d = Math.Max(Math.Abs(dx), Math.Abs(dy));
                    SetF(cx + dx, cy + dy, d != 2 && d != 4);
                }
        }
        static void Alinhamento(int cx, int cy)
        {
            for (int dy = -2; dy <= 2; dy++)
                for (int dx = -2; dx <= 2; dx++)
                    SetF(cx + dx, cy + dy, Math.Max(Math.Abs(dx), Math.Abs(dy)) != 1);
        }
        static void Formato(int mask)
        {
            int data = (0 << 3) | mask; // nivel M = 00
            int rem = data;
            for (int i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >> 9) * 0x537);
            int bits = ((data << 10) | rem) ^ 0x5412;
            for (int i = 0; i <= 5; i++) SetF(8, i, Bit(bits, i));
            SetF(8, 7, Bit(bits, 6)); SetF(8, 8, Bit(bits, 7)); SetF(7, 8, Bit(bits, 8));
            for (int i = 9; i < 15; i++) SetF(14 - i, 8, Bit(bits, i));
            for (int i = 0; i < 8; i++) SetF(tam - 1 - i, 8, Bit(bits, i));
            for (int i = 8; i < 15; i++) SetF(8, tam - 15 + i, Bit(bits, i));
            SetF(8, tam - 8, true);
        }
        static bool Bit(int v, int i) { return ((v >> i) & 1) != 0; }

        static void Mascara(int m)
        {
            for (int y = 0; y < tam; y++)
                for (int x = 0; x < tam; x++)
                {
                    if (fun[y, x]) continue;
                    bool inv;
                    switch (m)
                    {
                        case 0: inv = (x + y) % 2 == 0; break;
                        case 1: inv = y % 2 == 0; break;
                        case 2: inv = x % 3 == 0; break;
                        case 3: inv = (x + y) % 3 == 0; break;
                        case 4: inv = (x / 3 + y / 2) % 2 == 0; break;
                        case 5: inv = x * y % 2 + x * y % 3 == 0; break;
                        case 6: inv = (x * y % 2 + x * y % 3) % 2 == 0; break;
                        default: inv = ((x + y) % 2 + x * y % 3) % 2 == 0; break;
                    }
                    if (inv) mod[y, x] = !mod[y, x];
                }
        }

        static int Penalidade()
        {
            int p = 0, n = tam;
            for (int pass = 0; pass < 2; pass++)
                for (int a = 0; a < n; a++)
                {
                    int run = 1;
                    for (int b = 1; b < n; b++)
                    {
                        bool cur = pass == 0 ? mod[a, b] : mod[b, a];
                        bool prev = pass == 0 ? mod[a, b - 1] : mod[b - 1, a];
                        if (cur == prev) { run++; if (run == 5) p += 3; else if (run > 5) p++; } else run = 1;
                    }
                }
            for (int y = 0; y < n - 1; y++)
                for (int x = 0; x < n - 1; x++)
                {
                    bool c = mod[y, x];
                    if (c == mod[y, x + 1] && c == mod[y + 1, x] && c == mod[y + 1, x + 1]) p += 3;
                }
            int[] A = { 0, 0, 0, 0, 1, 0, 1, 1, 1, 0, 1 };
            int[] B = { 1, 0, 1, 1, 1, 0, 1, 0, 0, 0, 0 };
            for (int pass = 0; pass < 2; pass++)
                for (int a = 0; a < n; a++)
                    for (int b = 0; b + 11 <= n; b++)
                    {
                        bool ma = true, mb = true;
                        for (int i = 0; i < 11 && (ma || mb); i++)
                        {
                            int v = (pass == 0 ? mod[a, b + i] : mod[b + i, a]) ? 1 : 0;
                            if (v != A[i]) ma = false;
                            if (v != B[i]) mb = false;
                        }
                        if (ma) p += 40;
                        if (mb) p += 40;
                    }
            int escuros = 0;
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (mod[y, x]) escuros++;
            int totalM = n * n;
            int kk = (Math.Abs(escuros * 20 - totalM * 10) + totalM - 1) / totalM - 1;
            p += kk * 10;
            return p;
        }

        public static Bitmap ParaBitmap(bool[,] m, int escala)
        {
            int n = m.GetLength(0), q = 4;
            int w = (n + 2 * q) * escala;
            Bitmap bmp = new Bitmap(w, w);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.Clear(Color.White);
                g.SmoothingMode = SmoothingMode.None;
                using (SolidBrush pre = new SolidBrush(Color.Black))
                    for (int y = 0; y < n; y++)
                        for (int x = 0; x < n; x++)
                            if (m[y, x]) g.FillRectangle(pre, (x + q) * escala, (y + q) * escala, escala, escala);
            }
            return bmp;
        }
    }
}
