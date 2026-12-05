// Cursores personalizados (gerados em codigo) trocados so enquanto o ponteiro esta sobre a janela do Desk.
using System;
using System.Drawing;
using System.Drawing.Drawing2D;

namespace XerifeDesk
{
    public static class Cursores
    {
        public static readonly string[] Nomes = { "Padrão do Windows", "Seta branca grande", "Seta neon violeta", "Ponto" };
        static bool aplicado;
        static readonly uint[] IDS = { 32512, 32513, 32649 }; // seta, I, mao

        public static bool Aplicado { get { return aplicado; } }

        static GraphicsPath Seta(float s, float ox, float oy)
        {
            PointF[] p = {
                new PointF(0, 0), new PointF(0, 17), new PointF(4, 13), new PointF(7, 20),
                new PointF(10, 19), new PointF(7, 12), new PointF(12, 12) };
            for (int i = 0; i < p.Length; i++) p[i] = new PointF(ox + p[i].X * s, oy + p[i].Y * s);
            GraphicsPath gp = new GraphicsPath(); gp.AddPolygon(p); return gp;
        }

        static IntPtr Criar(int estilo)
        {
            int w = 48;
            Bitmap bmp = new Bitmap(w, w, System.Drawing.Imaging.PixelFormat.Format32bppArgb);
            int hx = 3, hy = 3;
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.SmoothingMode = SmoothingMode.AntiAlias;
                g.Clear(Color.Transparent);
                if (estilo == 1)
                {
                    using (GraphicsPath gp = Seta(1.7f, 4, 4))
                    {
                        using (Pen o = new Pen(Color.FromArgb(230, 20, 20, 30), 3f)) { o.LineJoin = LineJoin.Round; g.DrawPath(o, gp); }
                        g.FillPath(Brushes.White, gp);
                    }
                }
                else if (estilo == 2)
                {
                    using (GraphicsPath gp = Seta(1.6f, 6, 6))
                    {
                        for (int i = 4; i >= 1; i--)
                            using (Pen o = new Pen(Color.FromArgb(28 * (5 - i), 139, 108, 255), i * 2.2f)) { o.LineJoin = LineJoin.Round; g.DrawPath(o, gp); }
                        using (SolidBrush b = new SolidBrush(Color.FromArgb(139, 108, 255))) g.FillPath(b, gp);
                        using (Pen o = new Pen(Color.FromArgb(63, 169, 245), 1.6f)) { o.LineJoin = LineJoin.Round; g.DrawPath(o, gp); }
                    }
                    hx = 6; hy = 6;
                }
                else
                {
                    using (SolidBrush glow = new SolidBrush(Color.FromArgb(70, 139, 108, 255))) g.FillEllipse(glow, 8, 8, 32, 32);
                    using (SolidBrush b = new SolidBrush(Color.FromArgb(139, 108, 255))) g.FillEllipse(b, 14, 14, 20, 20);
                    using (Pen o = new Pen(Color.White, 2.2f)) g.DrawEllipse(o, 14, 14, 20, 20);
                    hx = 24; hy = 24;
                }
            }
            IntPtr hi = bmp.GetHicon();
            ICONINFO ii;
            Nativo.GetIconInfo(hi, out ii);
            ii.fIcon = false; ii.xHot = hx; ii.yHot = hy;
            IntPtr cur = Nativo.CreateIconIndirect(ref ii);
            Nativo.DeleteObject(ii.hbmMask); Nativo.DeleteObject(ii.hbmColor);
            Nativo.DestroyIcon(hi);
            bmp.Dispose();
            return cur;
        }

        public static void Aplicar(int estilo)
        {
            if (estilo <= 0 || aplicado) return;
            try
            {
                foreach (uint id in IDS)
                {
                    IntPtr c = Criar(estilo);
                    if (c != IntPtr.Zero) Nativo.SetSystemCursor(c, id); // o Windows fica com o cursor
                }
                aplicado = true;
            }
            catch { Restaurar(); }
        }

        public static void Restaurar()
        {
            try { Nativo.SystemParametersInfo(0x57, 0, IntPtr.Zero, 0); } catch { }
            aplicado = false;
        }
    }
}
