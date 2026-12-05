package br.com.xerifetech.desk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Gestão de janelas: pílula _ [] X sobre a janela em foco, tamanhos fixos, Alt+Tab com miniaturas,
 * encaixe ao arrastar para a borda e áreas de trabalho virtuais.
 */
final class Janelas {
    /** Quanto fica livre (dp) à direita da janela para os botões que o sistema já desenha. */
    static final int PILULA_DX_PADRAO = 120;
    static final int PILULA_DY = 4;          // dp abaixo do topo da janela
    static final int BTN = 30, BTN_ALTURA = 26;
    static final int AREAS = 4;
    static final long FIM_ARRASTO_MS = 600;
    static final long ALT_TEMPO_MS = 1500;

    private static final long AGORA0 = 0;

    // ======================================================================
    // Pílula
    // ======================================================================
    private static FrameLayout pilula;
    private static WindowManager.LayoutParams pilulaLp;
    private static int pilulaId = -1;
    private static boolean pilulaMax;

    // estado do arrasto / encaixe
    private static int arrId = -1;
    private static final Rect arrUltimo = new Rect();
    private static long arrMudou;
    private static boolean arrArmado;
    private static long ignorarAte;
    private static final Map<Integer, Rect> anteriores = new HashMap<>();   // tamanho antes de encaixar
    private static final Map<Integer, Rect> encaixados = new HashMap<>();    // retângulo do encaixe aplicado
    private static View previa;
    private static WindowManager.LayoutParams previaLp;

    private static final List<Integer> mru = new ArrayList<>();

    private static boolean pref(Desk d, String k, boolean padrao) { return Apps.prefs(d).getBoolean(k, padrao); }

    private static WindowManager.LayoutParams camada(Desk d, int w, int h, boolean tocavel) {
        WindowManager.LayoutParams lp = d.params(w, h, Gravity.TOP | Gravity.START, false, tocavel);
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        return lp;
    }

    private static boolean ehMaxima(Desk d, Rect r) {
        Rect u = d.areaUtil();
        return r.left <= 2 && r.top <= 2 && r.right >= u.right - 2 && r.bottom >= u.bottom - 2;
    }

    /** Chamar a cada lista nova de janelas (~500 ms). */
    static void atualizar(Desk d, List<MotorCliente.Janela> l) {
        if (d == null || d.oc == null) return;
        try { atualizar2(d, l); } catch (Throwable t) { android.util.Log.e("XerifeDesk", "Janelas.atualizar", t); }
    }

    private static void atualizar2(Desk d, List<MotorCliente.Janela> l) {
        long agora = android.os.SystemClock.uptimeMillis();
        atribuirAreas(d, l);

        MotorCliente.Janela f = null;
        for (MotorCliente.Janela j : l) if (j.foco && !j.minimizada && j.visivel) { f = j; break; }
        if (f != null) {
            mru.remove((Integer) f.id);
            mru.add(0, f.id);
            focoPorArea[areaDe(f.id)] = f.id;
        }
        // esquece janelas que sumiram
        Set<Integer> vivos = new HashSet<>();
        for (MotorCliente.Janela j : l) vivos.add(j.id);
        mru.retainAll(vivos);
        anteriores.keySet().retainAll(vivos);
        encaixados.keySet().retainAll(vivos);

        if (f == null || areaDe(f.id) != atual) { esconderPilula(d); esconderPrevia(d); arrId = -1; return; }

        // ---- acompanha o arrasto ----
        if (f.id != arrId) {
            arrId = f.id; arrUltimo.set(f.limites); arrMudou = 0; arrArmado = false;
        } else if (!f.limites.equals(arrUltimo)) {
            arrUltimo.set(f.limites);
            if (agora >= ignorarAte) { arrMudou = agora; arrArmado = true; }
            else { arrMudou = 0; arrArmado = false; }
            restaurarTamanhoSeArrastou(d, f);
        }
        boolean arrastando = arrArmado && agora - arrMudou < FIM_ARRASTO_MS;
        int zona = pref(d, "encaixe", true) ? zona(d, f) : 0;
        if (arrArmado && zona != 0) {
            if (agora - arrMudou >= FIM_ARRASTO_MS) {
                arrArmado = false;
                esconderPrevia(d);
                encaixar(d, f, zona);
            } else mostrarPrevia(d, areaDaZona(d, zona));
        } else {
            esconderPrevia(d);
            if (!arrastando) arrArmado = false;
        }

        // ---- pílula ----
        boolean tabletCheio = (d.modo == Desk.M_TABLET && ehMaxima(d, f.limites)) || d.cheia(f);
        if (!pref(d, "pilula", true) || tabletCheio || arrastando || altAberto()) { esconderPilula(d); return; }
        mostrarPilula(d, f);
    }

    // ---------------- encaixe nas bordas ----------------
    private static final int Z_NENHUMA = 0, Z_MAX = 1, Z_ESQ = 2, Z_DIR = 3;

    private static int zona(Desk d, MotorCliente.Janela f) {
        Rect r = f.limites;
        Rect u = d.areaUtil();
        if (r.top <= 2) {
            if (ehMaxima(d, r)) return Z_NENHUMA;
            return Z_MAX;
        }
        if (r.left <= 0 && !r.equals(areaDaZona(d, Z_ESQ))) return Z_ESQ;
        if (r.right >= d.W && !r.equals(areaDaZona(d, Z_DIR))) return Z_DIR;
        return Z_NENHUMA;
    }

    private static Rect areaDaZona(Desk d, int zona) {
        Rect u = d.areaUtil();
        if (zona == Z_ESQ) return new Rect(0, 0, d.W / 2, u.bottom);
        if (zona == Z_DIR) return new Rect(d.W / 2, 0, d.W, u.bottom);
        return u;
    }

    private static void encaixar(Desk d, MotorCliente.Janela f, int zona) {
        anteriores.put(f.id, new Rect(f.limites));
        Rect alvo = areaDaZona(d, zona);
        encaixados.put(f.id, new Rect(alvo));
        ignorarAte = android.os.SystemClock.uptimeMillis() + 1500;
        if (zona == Z_MAX) MotorCliente.maximizar(f.id, alvo);
        else MotorCliente.limites(f.id, alvo);
    }

    /** Janela encaixada que foi arrastada de volta: devolve o tamanho de antes. */
    private static void restaurarTamanhoSeArrastou(Desk d, MotorCliente.Janela f) {
        Rect alvo = encaixados.get(f.id), antes = anteriores.get(f.id);
        if (alvo == null || antes == null) return;
        Rect r = f.limites;
        boolean mesmoTamanho = Math.abs(r.width() - alvo.width()) <= 2 && Math.abs(r.height() - alvo.height()) <= 2;
        boolean moveu = Math.abs(r.left - alvo.left) > Ui.dp(24) || Math.abs(r.top - alvo.top) > Ui.dp(24);
        if (!mesmoTamanho) { // redimensionada na mão: esquece
            encaixados.remove(f.id); anteriores.remove(f.id);
            return;
        }
        if (!moveu) return;
        encaixados.remove(f.id);
        anteriores.remove(f.id);
        int w = antes.width(), h = antes.height();
        int x = r.left + (r.width() - w) / 2, y = Math.max(0, r.top);
        x = Math.max(0, Math.min(d.W - w, x));
        Rect n = new Rect(x, y, x + w, y + h);
        ignorarAte = android.os.SystemClock.uptimeMillis() + 1200;
        MotorCliente.limites(f.id, n);
    }

    private static void mostrarPrevia(Desk d, Rect r) {
        try {
            if (previa == null) {
                previa = new View(d.oc);
                previa.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0x40), 14, Ui.alfa(d.destaque(), 0xAA)));
                previaLp = camada(d, r.width(), r.height(), false);
                previaLp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                previaLp.x = r.left; previaLp.y = r.top;
                d.wm.addView(previa, previaLp);
            } else {
                previaLp.width = r.width(); previaLp.height = r.height();
                previaLp.x = r.left; previaLp.y = r.top;
                d.wm.updateViewLayout(previa, previaLp);
            }
        } catch (Exception e) { previa = null; }
    }

    private static void esconderPrevia(Desk d) {
        if (previa != null) { d.tirar(previa); previa = null; }
    }

    // ---------------- pílula ----------------
    /** Ícone desenhado dos botões da pílula. */
    private static final class Glifo extends View {
        static final int TAMANHO = 0, MIN = 1, MAX = 2, FECHAR = 3;
        final int tipo;
        boolean restaurar;
        boolean vermelho;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        Glifo(Context c, int tipo) { super(c); this.tipo = tipo; }

        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, s = Ui.dp(5);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.5f, Ui.dp(1.4f)));
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(vermelho && tipo == FECHAR ? 0xFFFFFFFF : 0xFFE8E8F0);
            switch (tipo) {
                case MIN: k.drawLine(cx - s, cy + s * .6f, cx + s, cy + s * .6f, p); break;
                case MAX:
                    if (restaurar) {
                        r.set(cx - s, cy - s * .4f, cx + s * .5f, cy + s);
                        k.drawRoundRect(r, 1.5f, 1.5f, p);
                        k.drawLine(cx - s * .4f, cy - s * .4f - 0.1f, cx - s * .4f, cy - s, p);
                        k.drawLine(cx - s * .4f, cy - s, cx + s, cy - s, p);
                        k.drawLine(cx + s, cy - s, cx + s, cy + s * .5f, p);
                        k.drawLine(cx + s, cy + s * .5f, cx + s * .5f, cy + s * .5f, p);
                    } else {
                        r.set(cx - s, cy - s, cx + s, cy + s);
                        k.drawRoundRect(r, 2f, 2f, p);
                    }
                    break;
                case FECHAR:
                    k.drawLine(cx - s, cy - s, cx + s, cy + s, p);
                    k.drawLine(cx + s, cy - s, cx - s, cy + s, p);
                    break;
                default: // tamanho: quatro cantos
                    float a = s, b = s * .45f;
                    k.drawLine(cx - a, cy - a, cx - b, cy - a, p); k.drawLine(cx - a, cy - a, cx - a, cy - b, p);
                    k.drawLine(cx + a, cy - a, cx + b, cy - a, p); k.drawLine(cx + a, cy - a, cx + a, cy - b, p);
                    k.drawLine(cx - a, cy + a, cx - b, cy + a, p); k.drawLine(cx - a, cy + a, cx - a, cy + b, p);
                    k.drawLine(cx + a, cy + a, cx + b, cy + a, p); k.drawLine(cx + a, cy + a, cx + a, cy + b, p);
            }
        }
    }

    private static Glifo glMax;

    private static void montarPilula(final Desk d) {
        Context c = d.oc;
        pilula = new FrameLayout(c);
        pilula.setBackground(Ui.caixa(0xCC171824, 14, 0x30FFFFFF));
        LinearLayout l = Ui.linha(c);
        l.setPadding(Ui.dp(3), Ui.dp(2), Ui.dp(3), Ui.dp(2));
        pilula.addView(l, new FrameLayout.LayoutParams(-2, -2));
        for (int t = 0; t < 4; t++) {
            final int tipo = t;
            final Glifo g = new Glifo(c, tipo);
            g.setBackground(Ui.realce(11));
            g.setClickable(true);
            if (tipo == Glifo.MAX) {
                glMax = g;
                // segurar o maximizar = tela cheia de verdade (cobre a barra)
                g.setOnLongClickListener(new View.OnLongClickListener() {
                    public boolean onLongClick(View v) { MotorCliente.Janela j = janelaPorId(d, pilulaId); if (j != null) d.telaCheia(j); return true; }
                });
            }
            if (tipo == Glifo.FECHAR) {
                g.setOnHoverListener(new View.OnHoverListener() {
                    public boolean onHover(View v, MotionEvent e) {
                        if (e.getAction() == MotionEvent.ACTION_HOVER_ENTER) { g.vermelho = true; g.setBackground(Ui.caixa(0xFFE5484D, 11)); g.invalidate(); }
                        else if (e.getAction() == MotionEvent.ACTION_HOVER_EXIT) { g.vermelho = false; g.setBackground(Ui.realce(11)); g.invalidate(); }
                        return false;
                    }
                });
            }
            g.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    int id = pilulaId;
                    if (id < 0) return;
                    switch (tipo) {
                        case Glifo.MIN: MotorCliente.minimizar(id); break;
                        case Glifo.MAX:
                            encaixados.remove(id); anteriores.remove(id);
                            ignorarAte = android.os.SystemClock.uptimeMillis() + 1500;
                            MotorCliente.maximizar(id, d.areaUtil());
                            break;
                        case Glifo.FECHAR: MotorCliente.fechar(id); break;
                        default:
                            MotorCliente.Janela j = janelaPorId(d, id);
                            int[] loc = new int[2];
                            v.getLocationOnScreen(loc);
                            if (j != null) menuTamanhos(d, j, loc[0], loc[1] + v.getHeight() + Ui.dp(6));
                    }
                }
            });
            l.addView(g, Ui.lp(Ui.dp(BTN), Ui.dp(BTN_ALTURA), tipo == 0 ? 0 : Ui.dp(1), 0, 0, 0));
        }
        pilulaLp = camada(d, -2, -2, true);
    }

    private static MotorCliente.Janela janelaPorId(Desk d, int id) {
        for (MotorCliente.Janela j : d.janelas) if (j.id == id) return j;
        return null;
    }

    private static void mostrarPilula(Desk d, MotorCliente.Janela f) {
        try {
            if (pilula == null) montarPilula(d);
            pilulaId = f.id;
            boolean max = ehMaxima(d, f.limites);
            if (glMax != null && glMax.restaurar != max) { glMax.restaurar = max; glMax.invalidate(); }
            int dx = Apps.prefs(d).getInt("pilula_dx", PILULA_DX_PADRAO);
            int larg = Ui.dp(BTN * 4 + 3 + 6);
            int x = Math.max(0, f.limites.right - Ui.dp(dx) - larg);
            int y = f.limites.top + Ui.dp(PILULA_DY);
            if (pilula.getParent() == null) {
                pilulaLp.x = x; pilulaLp.y = y;
                d.wm.addView(pilula, pilulaLp);
            } else if (pilulaLp.x != x || pilulaLp.y != y) {
                pilulaLp.x = x; pilulaLp.y = y;
                d.wm.updateViewLayout(pilula, pilulaLp);
            }
        } catch (Exception e) {
            android.util.Log.e("XerifeDesk", "pilula", e);
            pilula = null;
        }
    }

    private static void esconderPilula(Desk d) {
        pilulaId = -1;
        if (pilula != null && pilula.getParent() != null) { d.tirar(pilula); }
        pilula = null;
    }

    // ======================================================================
    // Tamanhos fixos
    // ======================================================================
    private static Rect centrado(Desk d, int w, int h) {
        Rect u = d.areaUtil();
        float esc = Math.min(1f, Math.min(u.width() / (float) w, u.height() / (float) h));
        w = Math.round(w * esc); h = Math.round(h * esc);
        int x = u.left + (u.width() - w) / 2, y = u.top + (u.height() - h) / 2;
        return new Rect(x, y, x + w, y + h);
    }

    private static Desk.Item item(final Desk d, final int id, String nome, final Rect r) {
        return new Desk.Item(nome, new Runnable() { public void run() {
            encaixados.remove(id); anteriores.remove(id);
            ignorarAte = android.os.SystemClock.uptimeMillis() + 1500;
            MotorCliente.limites(id, r);
        } }, false);
    }

    static void menuTamanhos(final Desk d, final MotorCliente.Janela j, float x, float y) {
        List<Desk.Item> l = new ArrayList<>();
        l.add(new Desk.Item("Tela cheia (F11)", new Runnable() { public void run() { d.telaCheia(j); } }, false));
        l.add(null);
        l.add(item(d, j.id, "1280 x 720", centrado(d, 1280, 720)));
        l.add(item(d, j.id, "1600 x 900", centrado(d, 1600, 900)));
        l.add(item(d, j.id, "960 x 540", centrado(d, 960, 540)));
        l.add(item(d, j.id, "800 x 600", centrado(d, 800, 600)));
        l.add(item(d, j.id, "Retrato 540 x 960", centrado(d, 540, 960)));
        l.add(item(d, j.id, "Retrato 720 x 1280", centrado(d, 720, 1280)));
        l.add(null);
        Rect u = d.areaUtil();
        int mw = d.W / 2, mh = u.bottom / 2;
        l.add(item(d, j.id, "Metade esquerda", new Rect(0, 0, mw, u.bottom)));
        l.add(item(d, j.id, "Metade direita", new Rect(mw, 0, d.W, u.bottom)));
        l.add(item(d, j.id, "Quarto superior esquerdo", new Rect(0, 0, mw, mh)));
        l.add(item(d, j.id, "Quarto superior direito", new Rect(mw, 0, d.W, mh)));
        l.add(item(d, j.id, "Quarto inferior esquerdo", new Rect(0, mh, mw, u.bottom)));
        l.add(item(d, j.id, "Quarto inferior direito", new Rect(mw, mh, d.W, u.bottom)));
        d.menu(l, x, y, false);
    }

    // ======================================================================
    // Alt+Tab com miniaturas
    // ======================================================================
    private static FrameLayout altView;
    private static LinearLayout altFaixa;
    private static final List<MotorCliente.Janela> altLista = new ArrayList<>();
    private static int altSel;
    private static final Map<Integer, Bitmap> miniaturas = new HashMap<>();
    private static final Map<Integer, ImageView> altImagens = new HashMap<>();
    private static final List<View> altCartoes = new ArrayList<>();
    private static Runnable altTempo;

    static boolean altAberto() { return altView != null; }

    static void altTab(final Desk d) {
        if (d == null || d.oc == null) return;
        if (altView == null) {
            // ordem: mais recentes primeiro; só as da área atual
            altLista.clear();
            List<MotorCliente.Janela> base = new ArrayList<>();
            for (MotorCliente.Janela j : d.janelas) if (areaDe(j.id) == atual) base.add(j);
            for (int id : mru) for (MotorCliente.Janela j : base) if (j.id == id && !altLista.contains(j)) altLista.add(j);
            for (MotorCliente.Janela j : base) if (!altLista.contains(j)) altLista.add(j);
            if (altLista.isEmpty()) { d.aviso("Nenhuma janela aberta"); return; }
            altSel = altLista.size() > 1 ? 1 : 0;
            montarAlt(d);
            for (MotorCliente.Janela j : altLista) buscarMiniatura(j.id);
        } else {
            altSel = (altSel + 1) % altLista.size();
            marcarAlt(d);
        }
        reiniciarTempoAlt(d);
    }

    private static boolean altFixo;

    /** Recentes (botão da barra): a mesma faixa, mas fica aberta até clicar numa janela; clicar de novo fecha. */
    static void recentes(Desk d) {
        if (altView != null) { fechar(d); return; }
        altFixo = true;
        altTab(d);
        if (altTempo != null) { d.h.removeCallbacks(altTempo); altTempo = null; }
        if (altView != null && altLista.size() > 0) { altSel = 0; marcarAlt(d); }
    }

    static void fechar(Desk d) {
        if (altTempo != null) { d.h.removeCallbacks(altTempo); altTempo = null; }
        altFixo = false;
        if (altView != null) fecharAlt(d);
    }

    static void soltarAlt(Desk d) {
        if (altView == null) return;
        confirmarAlt(d, altSel);
    }

    private static void reiniciarTempoAlt(final Desk d) {
        if (altTempo != null) d.h.removeCallbacks(altTempo);
        if (altFixo) return;
        altTempo = new Runnable() { public void run() { if (altView != null) confirmarAlt(d, altSel); } };
        d.h.postDelayed(altTempo, ALT_TEMPO_MS);
    }

    private static void confirmarAlt(Desk d, int i) {
        if (altTempo != null) { d.h.removeCallbacks(altTempo); altTempo = null; }
        int id = i >= 0 && i < altLista.size() ? altLista.get(i).id : -1;
        altFixo = false;
        fecharAlt(d);
        if (id >= 0) MotorCliente.frente(id);
    }

    private static void fecharAlt(Desk d) {
        if (altView != null) d.tirar(altView);
        altView = null; altFaixa = null;
        altImagens.clear(); altCartoes.clear();
    }

    private static void montarAlt(final Desk d) {
        Context c = d.oc;
        altView = new FrameLayout(c);
        altView.setBackground(Ui.caixa(0xE6141520, 20, 0x2EFFFFFF));
        altFaixa = Ui.linha(c);
        altFaixa.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        altView.addView(altFaixa, new FrameLayout.LayoutParams(-2, -2));
        altImagens.clear(); altCartoes.clear();
        for (int i = 0; i < altLista.size(); i++) {
            final int idx = i;
            MotorCliente.Janela j = altLista.get(i);
            Apps.App a = Apps.porPacote.get(j.pacote);
            LinearLayout cart = Ui.coluna(c);
            cart.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            cart.setClickable(true);
            LinearLayout topo = Ui.linha(c);
            ImageView ic = new ImageView(c);
            if (a != null) ic.setImageDrawable(a.icone);
            topo.addView(ic, Ui.lp(Ui.dp(22), Ui.dp(22), 0, 0, Ui.dp(8), 0));
            TextView nome = Ui.texto(c, a != null ? a.nome : j.pacote, 12, 0xFFFFFFFF, true);
            nome.setSingleLine(true);
            nome.setEllipsize(android.text.TextUtils.TruncateAt.END);
            topo.addView(nome, Ui.lp(0, -2, 0, 0, 0, 0));
            ((LinearLayout.LayoutParams) nome.getLayoutParams()).weight = 1f;
            cart.addView(topo, Ui.lp(Ui.dp(176), -2, 0, 0, 0, Ui.dp(6)));
            ImageView mini = new ImageView(c);
            mini.setScaleType(ImageView.ScaleType.CENTER_CROP);
            mini.setBackground(Ui.caixa(0xFF0B0C12, 8));
            Bitmap b = miniaturas.get(j.id);
            if (b != null) mini.setImageBitmap(b);
            else if (a != null) { mini.setScaleType(ImageView.ScaleType.CENTER); mini.setImageDrawable(a.icone); }
            altImagens.put(j.id, mini);
            cart.addView(mini, Ui.lp(Ui.dp(176), Ui.dp(100)));
            cart.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { confirmarAlt(d, idx); } });
            cart.setOnHoverListener(new View.OnHoverListener() {
                public boolean onHover(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_HOVER_MOVE) reiniciarTempoAlt(d);
                    return false;
                }
            });
            altCartoes.add(cart);
            altFaixa.addView(cart, Ui.lp(-2, -2, Ui.dp(4), 0, Ui.dp(4), 0));
        }
        marcarAlt(d);
        // limita a largura à tela: se não couber, reduz a escala
        altFaixa.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int lw = altFaixa.getMeasuredWidth(), lh = altFaixa.getMeasuredHeight();
        float max = d.W - Ui.dp(40);
        if (lw > max) { float e = max / lw; altFaixa.setPivotX(0); altFaixa.setPivotY(0); altFaixa.setScaleX(e); altFaixa.setScaleY(e); lw = Math.round(lw * e); lh = Math.round(lh * e); }
        WindowManager.LayoutParams lp = camada(d, lw, lh, true);
        lp.x = (d.W - lw) / 2;
        lp.y = Math.max(0, (d.areaUtil().bottom - lh) / 2);
        try { d.wm.addView(altView, lp); } catch (Exception e) { altView = null; }
    }

    private static void marcarAlt(Desk d) {
        int cor = d.destaque();
        for (int i = 0; i < altCartoes.size(); i++) {
            altCartoes.get(i).setBackground(i == altSel ? Ui.caixa(Ui.alfa(cor, 0x40), 14, cor) : Ui.caixa(0x00000000, 14));
        }
    }

    private static void buscarMiniatura(final int id) {
        MotorCliente.consultar("MINIATURA " + id, false, new MotorCliente.Resposta() {
            public void chegou(List<String> linhas) {
                if (linhas == null || linhas.isEmpty()) return;
                String s = linhas.get(0).trim();
                if (s.isEmpty() || s.equals("VAZIO") || s.startsWith("ERRO")) return;
                try {
                    byte[] b = Base64.decode(s, Base64.DEFAULT);
                    Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length);
                    if (bm == null) return;
                    miniaturas.put(id, bm);
                    ImageView v = altImagens.get(id);
                    if (v != null) { v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setImageBitmap(bm); }
                } catch (Exception ignored) {}
            }
        });
    }

    // ======================================================================
    // Áreas de trabalho virtuais
    // ======================================================================
    static int atual;
    private static final Map<Integer, Integer> areas = new HashMap<>();
    private static final int[] focoPorArea = new int[AREAS];
    private static final Set<Integer> minimizadasPorTroca = new HashSet<>();
    private static boolean areasCarregadas;
    private static LinearLayout seletorView;

    private static void carregarAreas(Desk d) {
        if (areasCarregadas) return;
        areasCarregadas = true;
        atual = Math.max(0, Math.min(AREAS - 1, Apps.prefs(d).getInt("area_atual", 0)));
        String s = Apps.prefs(d).getString("areas", "");
        for (String par : s.split(",")) {
            String[] p = par.split(":");
            if (p.length != 2) continue;
            try { areas.put(Integer.parseInt(p[0]), Integer.parseInt(p[1])); } catch (Exception ignored) {}
        }
    }

    private static void salvarAreas(Desk d) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : areas.entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        Apps.prefs(d).edit().putString("areas", sb.toString()).putInt("area_atual", atual).apply();
    }

    static int areaDe(int id) {
        Integer n = areas.get(id);
        return n == null ? atual : n;
    }

    private static void atribuirAreas(Desk d, List<MotorCliente.Janela> l) {
        carregarAreas(d);
        boolean mudou = false;
        for (MotorCliente.Janela j : l) if (!areas.containsKey(j.id)) { areas.put(j.id, atual); mudou = true; }
        if (!l.isEmpty()) {
            Set<Integer> vivos = new HashSet<>();
            for (MotorCliente.Janela j : l) vivos.add(j.id);
            if (areas.keySet().retainAll(vivos)) mudou = true;
            minimizadasPorTroca.retainAll(vivos);
        }
        if (mudou) { salvarAreas(d); atualizarSeletor(d); }
    }

    static void moverPara(int id, int n) {
        Desk d = Desk.atual;
        if (d == null || n < 0 || n >= AREAS) return;
        carregarAreas(d);
        areas.put(id, n);
        if (n != atual) { MotorCliente.minimizar(id); minimizadasPorTroca.add(id); }
        salvarAreas(d);
        atualizarSeletor(d);
        d.atualizarBarra();
    }

    static void trocar(Desk d, int delta) { irPara(d, (atual + delta + AREAS) % AREAS); }

    static void irPara(Desk d, int n) {
        if (d == null || n < 0 || n >= AREAS) return;
        carregarAreas(d);
        if (n == atual) return;
        esconderPrevia(d);
        for (MotorCliente.Janela j : d.janelas) {
            if (areaDe(j.id) != atual || j.minimizada) continue;
            MotorCliente.minimizar(j.id);
            minimizadasPorTroca.add(j.id);
        }
        atual = n;
        int foco = focoPorArea[n];
        List<Integer> trazer = new ArrayList<>();
        for (MotorCliente.Janela j : d.janelas) {
            if (areaDe(j.id) == n && minimizadasPorTroca.remove(j.id) && j.id != foco) trazer.add(j.id);
        }
        for (int id : trazer) MotorCliente.frente(id);
        if (foco != 0 && areas.containsKey(foco) && areaDe(foco) == n) { minimizadasPorTroca.remove(foco); MotorCliente.frente(foco); }
        salvarAreas(d);
        atualizarSeletor(d);
        d.atualizarBarra();
        d.aviso("Área de trabalho " + (n + 1));
    }

    static boolean visivelNaBarra(MotorCliente.Janela j) { return areaDe(j.id) == atual; }

    private static int contar(Desk d, int n) {
        int c = 0;
        for (MotorCliente.Janela j : d.janelas) if (areaDe(j.id) == n) c++;
        return c;
    }

    /** Quatro botões numerados para a barra de tarefas (um novo a cada chamada; o antigo deixa de ser atualizado). */
    static View seletor(final Desk d) {
        if (seletorView != null && seletorView.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) seletorView.getParent()).removeView(seletorView);
        seletorView = Ui.linha(d.oc);
        preencherSeletor(d);
        return seletorView;
    }

    private static void preencherSeletor(final Desk d) {
        if (seletorView == null) return;
        seletorView.removeAllViews();
        int cor = d.destaque();
        for (int i = 0; i < AREAS; i++) {
            final int n = i;
            boolean on = i == atual;
            int qtd = contar(d, i);
            FrameLayout f = new FrameLayout(d.oc);
            f.setBackground(on ? Ui.caixa(Ui.alfa(cor, 0x55), 8, cor) : Ui.realce(8));
            TextView t = Ui.texto(d.oc, String.valueOf(i + 1), 12, on ? 0xFFFFFFFF : 0xCCFFFFFF, on);
            f.addView(t, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
            if (qtd > 0) {
                View ponto = new View(d.oc);
                ponto.setBackground(Ui.caixa(on ? cor : 0xAAFFFFFF, 2));
                FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(Ui.dp(Math.min(14, 4 + qtd * 3)), Ui.dp(3), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                pp.bottomMargin = Ui.dp(2);
                f.addView(ponto, pp);
            }
            f.setClickable(true);
            f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { irPara(d, n); } });
            d.dicaNoMouse(f, "Área de trabalho " + (i + 1) + (qtd > 0 ? " · " + qtd + (qtd == 1 ? " janela" : " janelas") : " · vazia"));
            seletorView.addView(f, Ui.lp(Ui.dp(26), Ui.dp(30), Ui.dp(1), 0, Ui.dp(1), 0));
        }
    }

    private static void atualizarSeletor(Desk d) {
        if (seletorView != null) preencherSeletor(d);
    }

    private Janelas() {}
}
