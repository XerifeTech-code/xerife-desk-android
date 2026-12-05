// Controles desenhados em GDI+ para o visual escuro do Xerife Desk.
using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Windows.Forms;

namespace XerifeDesk
{
    public static class Cor
    {
        public static readonly Color Fundo = ColorTranslator.FromHtml("#0E0F17");
        public static readonly Color Cartao = ColorTranslator.FromHtml("#181A26");
        public static readonly Color Cartao2 = ColorTranslator.FromHtml("#242738");
        public static readonly Color Texto = ColorTranslator.FromHtml("#E8E9F2");
        public static readonly Color Suave = ColorTranslator.FromHtml("#8A8DA6");
        public static readonly Color Violeta = ColorTranslator.FromHtml("#8B6CFF");
        public static readonly Color Azul = ColorTranslator.FromHtml("#3FA9F5");
        public static readonly Color Verde = ColorTranslator.FromHtml("#4ADE80");
        public static readonly Color Vermelho = ColorTranslator.FromHtml("#F87171");
        public static readonly Color Amarelo = ColorTranslator.FromHtml("#FBBF24");
    }

    public static class Desenho
    {
        public static GraphicsPath Redondo(RectangleF r, float raio)
        {
            GraphicsPath p = new GraphicsPath(); float d = raio * 2;
            if (d > r.Width) d = r.Width; if (d > r.Height) d = r.Height;
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure(); return p;
        }
        public static Font Fonte(float tam, bool negrito) { return new Font("Segoe UI", tam, negrito ? FontStyle.Bold : FontStyle.Regular, GraphicsUnit.Point); }
    }

    public enum EstiloBotao { Normal, Primario, Nav }

    public class BotaoG : Control
    {
        public EstiloBotao Estilo = EstiloBotao.Normal;
        public bool Selecionado;
        bool sobre, preso;
        public BotaoG()
        {
            SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.Selectable, true);
            Cursor = Cursors.Hand; Font = Desenho.Fonte(10f, true); ForeColor = Cor.Texto; TabStop = true;
        }
        protected override void OnMouseEnter(EventArgs e) { sobre = true; Invalidate(); base.OnMouseEnter(e); }
        protected override void OnMouseLeave(EventArgs e) { sobre = false; preso = false; Invalidate(); base.OnMouseLeave(e); }
        protected override void OnMouseDown(MouseEventArgs e) { preso = true; Invalidate(); base.OnMouseDown(e); }
        protected override void OnMouseUp(MouseEventArgs e) { preso = false; Invalidate(); base.OnMouseUp(e); }
        protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }
        protected override bool IsInputKey(Keys k) { return k == Keys.Enter || k == Keys.Space || base.IsInputKey(k); }
        protected override void OnKeyDown(KeyEventArgs e) { if (e.KeyCode == Keys.Enter || e.KeyCode == Keys.Space) OnClick(EventArgs.Empty); base.OnKeyDown(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
            g.Clear(Parent != null ? Parent.BackColor : Cor.Fundo);
            RectangleF r = new RectangleF(0.5f, 0.5f, Width - 2, Height - 2);
            Color txt = Cor.Texto;
            StringFormat sf = new StringFormat(); sf.Alignment = StringAlignment.Center; sf.LineAlignment = StringAlignment.Center;
            if (Estilo == EstiloBotao.Nav)
            {
                if (Selecionado || sobre)
                    using (GraphicsPath p = Desenho.Redondo(r, 10))
                    using (SolidBrush b = new SolidBrush(Selecionado ? Cor.Cartao2 : Cor.Cartao)) g.FillPath(b, p);
                if (Selecionado)
                    using (LinearGradientBrush lg = new LinearGradientBrush(new Rectangle(0, 8, 4, Height - 16), Cor.Violeta, Cor.Azul, 90f))
                        g.FillRectangle(lg, 0, 8, 4, Height - 16);
                txt = Selecionado ? Cor.Texto : Cor.Suave;
                sf.Alignment = StringAlignment.Near;
                g.DrawString(Text, Font, new SolidBrush(txt), new RectangleF(16, 0, Width - 16, Height), sf);
                return;
            }
            using (GraphicsPath p = Desenho.Redondo(r, 10))
            {
                if (!Enabled)
                {
                    using (SolidBrush b = new SolidBrush(Cor.Cartao2)) g.FillPath(b, p);
                    txt = Cor.Suave;
                }
                else if (Estilo == EstiloBotao.Primario)
                {
                    Color a = Cor.Violeta, c = Cor.Azul;
                    if (sobre) { a = ControlPaint.Light(a, 0.2f); c = ControlPaint.Light(c, 0.2f); }
                    if (preso) { a = ControlPaint.Dark(a, 0.1f); c = ControlPaint.Dark(c, 0.1f); }
                    using (LinearGradientBrush lg = new LinearGradientBrush(new RectangleF(0, 0, Width, Height), a, c, 0f)) g.FillPath(lg, p);
                    txt = Color.White;
                }
                else
                {
                    using (SolidBrush b = new SolidBrush(sobre ? ControlPaint.Light(Cor.Cartao2, 0.15f) : Cor.Cartao2)) g.FillPath(b, p);
                    using (Pen pn = new Pen(Color.FromArgb(60, 255, 255, 255))) g.DrawPath(pn, p);
                }
            }
            using (SolidBrush tb = new SolidBrush(txt)) g.DrawString(Text, Font, tb, new RectangleF(0, 0, Width, Height), sf);
        }
    }

    public class Cartao : Panel
    {
        public Cartao() { SetStyle(ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw | ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint, true); BackColor = Cor.Cartao; }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias;
            g.Clear(Parent != null ? Parent.BackColor : Cor.Fundo);
            using (GraphicsPath p = Desenho.Redondo(new RectangleF(0, 0, Width - 1, Height - 1), 14))
            {
                using (SolidBrush b = new SolidBrush(Cor.Cartao)) g.FillPath(b, p);
                using (Pen pn = new Pen(Color.FromArgb(28, 255, 255, 255))) g.DrawPath(pn, p);
            }
        }
    }

    public class TabEscura : ProfessionalColorTable
    {
        public override Color MenuItemSelected { get { return Cor.Cartao; } }
        public override Color MenuItemSelectedGradientBegin { get { return Color.FromArgb(52, 46, 96); } }
        public override Color MenuItemSelectedGradientEnd { get { return Color.FromArgb(52, 46, 96); } }
        public override Color MenuItemBorder { get { return Cor.Violeta; } }
        public override Color MenuBorder { get { return Color.FromArgb(60, 64, 90); } }
        public override Color ToolStripDropDownBackground { get { return Cor.Cartao2; } }
        public override Color ImageMarginGradientBegin { get { return Cor.Cartao2; } }
        public override Color ImageMarginGradientMiddle { get { return Cor.Cartao2; } }
        public override Color ImageMarginGradientEnd { get { return Cor.Cartao2; } }
        public override Color SeparatorDark { get { return Color.FromArgb(60, 64, 90); } }
        public override Color SeparatorLight { get { return Color.FromArgb(60, 64, 90); } }
    }

    // caixa de selecao escura (no lugar do ComboBox, que nao aceita tema escuro direito)
    public class Escolha : Control
    {
        public string[] Itens; int sel;
        public event EventHandler Mudou;
        public int SelectedIndex { get { return sel; } set { if (value != sel) { sel = value; Invalidate(); if (Mudou != null) Mudou(this, EventArgs.Empty); } } }
        public override string Text { get { return (Itens != null && sel >= 0 && sel < Itens.Length) ? Itens[sel] : ""; } set { } }
        public int Indice(string s) { return Itens == null ? -1 : Array.IndexOf(Itens, s); }
        public Escolha(string[] itens)
        {
            Itens = itens; SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
            Cursor = Cursors.Hand; Font = Desenho.Fonte(10f, false); Height = 30;
        }
        protected override void OnClick(EventArgs e)
        {
            ContextMenuStrip m = new ContextMenuStrip(); m.Renderer = new ToolStripProfessionalRenderer(new TabEscura());
            m.BackColor = Cor.Cartao2; m.ForeColor = Cor.Texto; m.Font = Font; m.ShowImageMargin = false; m.MinimumSize = new Size(Width, 0);
            for (int i = 0; i < Itens.Length; i++)
            {
                int k = i; ToolStripMenuItem mi = new ToolStripMenuItem(Itens[i]); mi.ForeColor = Cor.Texto; mi.BackColor = Cor.Cartao2;
                if (i == sel) mi.Font = Desenho.Fonte(10f, true);
                mi.Click += delegate { SelectedIndex = k; };
                m.Items.Add(mi);
            }
            m.Show(this, new Point(0, Height));
            base.OnClick(e);
        }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
            g.Clear(Parent != null ? Parent.BackColor : Cor.Fundo);
            RectangleF r = new RectangleF(0.5f, 0.5f, Width - 2, Height - 2);
            using (GraphicsPath p = Desenho.Redondo(r, 8))
            {
                using (SolidBrush b = new SolidBrush(Cor.Cartao2)) g.FillPath(b, p);
                using (Pen pn = new Pen(Color.FromArgb(60, 255, 255, 255))) g.DrawPath(pn, p);
            }
            StringFormat sf = new StringFormat(); sf.LineAlignment = StringAlignment.Center; sf.Trimming = StringTrimming.EllipsisCharacter; sf.FormatFlags = StringFormatFlags.NoWrap;
            using (SolidBrush tb = new SolidBrush(Cor.Texto)) g.DrawString(Text, Font, tb, new RectangleF(12, 0, Width - 34, Height), sf);
            using (Pen pn = new Pen(Cor.Suave, 2f)) { float cx = Width - 16, cy = Height / 2f; g.DrawLines(pn, new PointF[] { new PointF(cx - 4, cy - 2), new PointF(cx, cy + 2), new PointF(cx + 4, cy - 2) }); }
        }
    }

    public class Alternador : Control
    {
        bool marcado;
        public event EventHandler Mudou;
        public bool Marcado { get { return marcado; } set { if (marcado != value) { marcado = value; Invalidate(); if (Mudou != null) Mudou(this, EventArgs.Empty); } } }
        public Alternador()
        {
            SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true);
            Cursor = Cursors.Hand; Font = Desenho.Fonte(9.5f, false); ForeColor = Cor.Texto; Height = 28;
        }
        protected override void OnClick(EventArgs e) { Marcado = !Marcado; base.OnClick(e); }
        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
            g.Clear(Parent != null ? Parent.BackColor : Cor.Fundo);
            RectangleF tr = new RectangleF(0, (Height - 20) / 2f, 38, 20);
            using (GraphicsPath p = Desenho.Redondo(tr, 10))
            {
                if (marcado) using (LinearGradientBrush lg = new LinearGradientBrush(tr, Cor.Violeta, Cor.Azul, 0f)) g.FillPath(lg, p);
                else using (SolidBrush b = new SolidBrush(Cor.Cartao2)) g.FillPath(b, p);
            }
            float bx = marcado ? tr.Right - 18 : tr.X + 2;
            g.FillEllipse(Brushes.White, bx, tr.Y + 2, 16, 16);
            StringFormat sf = new StringFormat(); sf.LineAlignment = StringAlignment.Center; sf.Trimming = StringTrimming.EllipsisCharacter;
            using (SolidBrush tb = new SolidBrush(Cor.Texto)) g.DrawString(Text, Font, tb, new RectangleF(46, 0, Width - 46, Height), sf);
        }
    }

    // Ilustracoes simples do assistente (tudo desenhado em codigo)
    public class Ilustracao : Control
    {
        public int Passo;
        public Ilustracao() { SetStyle(ControlStyles.UserPaint | ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.ResizeRedraw, true); }

        void Celular(Graphics g, float x, float y, float w, float h)
        {
            using (GraphicsPath p = Desenho.Redondo(new RectangleF(x, y, w, h), 22))
            {
                using (SolidBrush b = new SolidBrush(Color.FromArgb(12, 13, 20))) g.FillPath(b, p);
                using (Pen pn = new Pen(Color.FromArgb(120, 140, 150, 190), 2.5f)) g.DrawPath(pn, p);
            }
            using (GraphicsPath p = Desenho.Redondo(new RectangleF(x + 8, y + 18, w - 16, h - 36), 10))
            using (SolidBrush b = new SolidBrush(Color.FromArgb(28, 30, 44))) g.FillPath(b, p);
        }
        void Linha(Graphics g, float x, float y, float w, bool destaque, string txt)
        {
            RectangleF r = new RectangleF(x, y, w, 28);
            using (GraphicsPath p = Desenho.Redondo(r, 6))
            {
                if (destaque) using (LinearGradientBrush lg = new LinearGradientBrush(r, Cor.Violeta, Cor.Azul, 0f)) g.FillPath(lg, p);
                else using (SolidBrush b = new SolidBrush(Color.FromArgb(40, 42, 60))) g.FillPath(b, p);
            }
            using (Font f = Desenho.Fonte(7.5f, destaque))
            using (SolidBrush t = new SolidBrush(destaque ? Color.White : Cor.Suave)) g.DrawString(txt, f, t, x + 8, y + 7);
        }
        void Computador(Graphics g, float x, float y, float w, float h)
        {
            RectangleF tela = new RectangleF(x, y, w, h);
            using (GraphicsPath p = Desenho.Redondo(tela, 6))
            {
                using (SolidBrush b = new SolidBrush(Color.FromArgb(18, 19, 30))) g.FillPath(b, p);
                using (Pen pn = new Pen(Color.FromArgb(120, 140, 150, 190), 2.5f)) g.DrawPath(pn, p);
            }
            using (Pen pn = new Pen(Color.FromArgb(120, 140, 150, 190), 3f)) { g.DrawLine(pn, x + w / 2, y + h, x + w / 2, y + h + 12); g.DrawLine(pn, x + w / 2 - 22, y + h + 12, x + w / 2 + 22, y + h + 12); }
        }
        void Selo(Graphics g, float cx, float cy, string t)
        {
            RectangleF r = new RectangleF(cx - 20, cy - 20, 40, 40);
            using (LinearGradientBrush lg = new LinearGradientBrush(r, Cor.Violeta, Cor.Azul, 45f)) g.FillEllipse(lg, r);
            using (Font f = Desenho.Fonte(12f, true)) { SizeF s = g.MeasureString(t, f); g.DrawString(t, f, Brushes.White, cx - s.Width / 2, cy - s.Height / 2); }
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics; g.SmoothingMode = SmoothingMode.AntiAlias; g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
            g.Clear(Cor.Cartao);
            float cx = Width / 2f;
            if (Passo == 0)
            {
                Celular(g, cx - 75, 30, 150, 300);
                Linha(g, cx - 65, 62, 130, false, "Rede e internet");
                Linha(g, cx - 65, 96, 130, false, "Tela");
                Linha(g, cx - 65, 130, 130, false, "Número do modelo");
                Linha(g, cx - 65, 164, 130, true, "Número da versão");
                Linha(g, cx - 65, 198, 130, false, "Versão do Android");
                Selo(g, cx + 70, 178, "7x");
                using (Font f = Desenho.Fonte(9f, false)) g.DrawString("Sobre o telefone", f, new SolidBrush(Cor.Suave), cx - 52, 342);
            }
            else if (Passo == 1)
            {
                Celular(g, cx - 75, 30, 150, 300);
                Linha(g, cx - 65, 62, 130, false, "Opções do desenvolvedor");
                Linha(g, cx - 65, 112, 130, false, "Manter tela ligada");
                RectangleF r = new RectangleF(cx - 65, 146, 130, 34);
                using (GraphicsPath p = Desenho.Redondo(r, 6)) using (SolidBrush b = new SolidBrush(Color.FromArgb(40, 42, 60))) g.FillPath(b, p);
                using (Font f = Desenho.Fonte(7.5f, true)) g.DrawString("Depuração USB", f, new SolidBrush(Cor.Texto), cx - 57, 156);
                RectangleF tg = new RectangleF(cx + 24, 154, 34, 18);
                using (GraphicsPath p = Desenho.Redondo(tg, 9)) using (LinearGradientBrush lg = new LinearGradientBrush(tg, Cor.Violeta, Cor.Azul, 0f)) g.FillPath(lg, p);
                g.FillEllipse(Brushes.White, tg.Right - 16, tg.Y + 2, 14, 14);
                Linha(g, cx - 65, 196, 130, false, "Depuração sem fio");
            }
            else if (Passo == 2)
            {
                Celular(g, 20, 40, 120, 250);
                RectangleF d = new RectangleF(30, 110, 100, 90);
                using (GraphicsPath p = Desenho.Redondo(d, 8)) using (SolidBrush b = new SolidBrush(Color.FromArgb(46, 48, 68))) g.FillPath(b, p);
                using (Font f = Desenho.Fonte(7f, true)) g.DrawString("Permitir depuração\nUSB?", f, new SolidBrush(Cor.Texto), 38, 118);
                using (Font f = Desenho.Fonte(6.5f, false)) g.DrawString("Sempre permitir", f, new SolidBrush(Cor.Suave), 50, 152);
                g.DrawRectangle(new Pen(Cor.Suave), 38, 152, 8, 8);
                RectangleF ok = new RectangleF(84, 172, 40, 20);
                using (GraphicsPath p = Desenho.Redondo(ok, 6)) using (LinearGradientBrush lg = new LinearGradientBrush(ok, Cor.Violeta, Cor.Azul, 0f)) g.FillPath(lg, p);
                using (Font f = Desenho.Fonte(7f, true)) g.DrawString("Permitir", f, Brushes.White, 87, 176);
                Computador(g, Width - 140, 90, 120, 80);
                using (Pen cab = new Pen(Cor.Azul, 3f))
                    g.DrawBezier(cab, 80, 290, 80, 340, Width - 80, 330, Width - 80, 190);
                using (Font f = Desenho.Fonte(8f, false)) g.DrawString("cabo USB", f, new SolidBrush(Cor.Suave), cx - 20, 340);
            }
            else
            {
                Celular(g, 20, 70, 120, 230);
                using (Pen w = new Pen(Cor.Violeta, 3f))
                    for (int i = 1; i <= 3; i++) g.DrawArc(w, 80 - i * 14, 36 - i * 14 + 14, i * 28, i * 28, 225, 90);
                g.FillEllipse(new SolidBrush(Cor.Violeta), 77, 44, 6, 6);
                Random rnd = new Random(7);
                RectangleF q = new RectangleF(34, 140, 92, 92);
                g.FillRectangle(Brushes.White, q);
                for (int yy = 0; yy < 9; yy++) for (int xx = 0; xx < 9; xx++) if (rnd.Next(2) == 0) g.FillRectangle(Brushes.Black, q.X + 4 + xx * 9, q.Y + 4 + yy * 9, 9, 9);
                Computador(g, Width - 150, 100, 130, 84);
                using (Font f = Desenho.Fonte(8f, true)) g.DrawString("Xerife Desk", f, new SolidBrush(Cor.Texto), Width - 130, 130);
                using (Pen pn = new Pen(Color.FromArgb(120, Cor.Azul), 2f) { DashStyle = DashStyle.Dash }) g.DrawLine(pn, 150, 190, Width - 150, 145);
                using (Font f = Desenho.Fonte(8f, false)) g.DrawString("mesmo Wi-Fi", f, new SolidBrush(Cor.Suave), cx - 24, 330);
            }
        }
    }
}
