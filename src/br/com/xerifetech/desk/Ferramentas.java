package br.com.xerifetech.desk;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.Environment;
import android.os.StatFs;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Ferramentas do Desk: limpeza, otimizar, gerenciador de tarefas, desempenho ao vivo e dicas de arquivos. */
final class Ferramentas {
    static final int PAINEL = 97;
    private static final String[] ABAS = {"Limpeza", "Otimizar", "Tarefas", "Desempenho", "Arquivos do PC"};
    private static final int[] ICONES = {Icone.ENGRENAGEM, Icone.RAIO, Icone.JANELA, Icone.BATERIA, Icone.PASTA};

    private static final String[] PROTEGIDOS = {
            "br.com.xerifetech.desk", "system_server", "com.android.systemui", "com.android.phone", "android",
            "com.android.server", "com.android.bluetooth", "com.android.nfc", "com.android.providers",
            "com.android.shell", "com.android.networkstack", "com.android.se", "com.android.inputmethod",
            "com.google.android.inputmethod", "com.samsung.android.honeyboard", "com.samsung.android.incallui",
            "com.android.settings", "com.android.permissioncontroller", "android.ext.services"};

    private static int geracao;          // invalida os temporizadores de uma aba/painel antigo
    private static String confirmando;   // pacote esperando confirmação de "Fechar"
    private static View contador;
    private static int geracaoContador;

    // ------------------------------------------------------------------
    // Painel principal
    // ------------------------------------------------------------------
    static void abrir(final Desk d) { abrir(d, 0); }

    static void abrir(final Desk d, final int abaInicial) {
        final Context c = d.oc;
        final int cor = d.destaque();
        Fundo.Mica m = new Fundo.Mica(c, 22, 0xD9101119);
        LinearLayout raiz = Ui.linha(c);
        raiz.setGravity(Gravity.TOP);
        m.addView(raiz, new FrameLayout.LayoutParams(-1, -1));

        final LinearLayout abas = Ui.coluna(c);
        abas.setPadding(Ui.dp(12), Ui.dp(16), Ui.dp(8), Ui.dp(12));
        abas.addView(Ui.texto(c, "Ferramentas", 16, 0xFFFFFFFF, true), Ui.lp(-2, -2, Ui.dp(8), 0, 0, Ui.dp(14)));
        raiz.addView(abas, Ui.lp(Ui.dp(190), -1));

        View sep = new View(c);
        sep.setBackgroundColor(0x1FFFFFFF);
        raiz.addView(sep, Ui.lp(Math.max(1, Ui.dp(1)), -1));

        final FrameLayout conteudo = new FrameLayout(c);
        conteudo.setPadding(Ui.dp(22), Ui.dp(20), Ui.dp(22), Ui.dp(18));
        raiz.addView(conteudo, new LinearLayout.LayoutParams(0, -1, 1));

        final List<View> botoes = new ArrayList<>();
        final FrameLayout[] capaRef = new FrameLayout[1];
        final Runnable[] selecionar = new Runnable[1];
        final int[] atual = {abaInicial};
        selecionar[0] = new Runnable() {
            public void run() {
                for (int i = 0; i < botoes.size(); i++) {
                    botoes.get(i).setBackground(i == atual[0] ? Ui.caixa(Ui.alfa(cor, 0xD9), 12) : Ui.realce(12));
                }
                conteudo.removeAllViews();
                geracao++;
                confirmando = null;
                construir(d, atual[0], conteudo, capaRef);
            }
        };
        for (int i = 0; i < ABAS.length; i++) {
            final int idx = i;
            LinearLayout b = Ui.linha(c);
            b.setPadding(Ui.dp(12), Ui.dp(11), Ui.dp(12), Ui.dp(11));
            b.addView(new Icone(c, ICONES[i]), Ui.lp(Ui.dp(18), Ui.dp(18)));
            b.addView(Ui.texto(c, ABAS[i], 13, 0xFFFFFFFF, true), Ui.lp(-2, -2, Ui.dp(10), 0, 0, 0));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { atual[0] = idx; selecionar[0].run(); } });
            botoes.add(b);
            abas.addView(b, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(4)));
        }
        abas.addView(Ui.espaco(c, 1));
        LinearLayout fechar = Ui.linha(c);
        fechar.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        fechar.setBackground(Ui.realce(12));
        fechar.addView(new Icone(c, Icone.FECHAR), Ui.lp(Ui.dp(18), Ui.dp(18)));
        fechar.addView(Ui.texto(c, "Fechar", 13, 0xCCFFFFFF, false), Ui.lp(-2, -2, Ui.dp(10), 0, 0, 0));
        fechar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.fecharPainel(); } });
        abas.addView(fechar, Ui.lp(-1, -2));

        int w = Math.min(Ui.dp(900), d.W - Ui.dp(24));
        int h = Math.min(Ui.dp(640), d.H - d.barraH - Ui.dp(24));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h, Gravity.CENTER);
        capaRef[0] = d.abrirPainel(PAINEL, m, p, false, 0x66000000);
        selecionar[0].run();
    }

    private static boolean vivo(Desk d, FrameLayout[] capa, int gen) {
        return gen == geracao && capa[0] != null && d.painel == capa[0];
    }

    private static void construir(Desk d, int aba, FrameLayout conteudo, FrameLayout[] capa) {
        boolean semMotor = !MotorCliente.ligado();
        LinearLayout col = Ui.coluna(d.oc);
        conteudo.addView(col, new FrameLayout.LayoutParams(-1, -1));
        col.addView(Ui.texto(d.oc, ABAS[aba], 20, 0xFFFFFFFF, true));
        if (semMotor && aba != 4) {
            col.addView(Ui.texto(d.oc, "Precisa do motor (abra pelo PC). Os botões ficam esmaecidos até ele ligar.", 12, 0xFFFFB020, false),
                    Ui.lp(-2, -2, 0, Ui.dp(6), 0, 0));
        }
        switch (aba) {
            case 0: limpeza(d, col, semMotor); break;
            case 1: otimizar(d, col, semMotor); break;
            case 2: tarefas(d, col, capa, semMotor); break;
            case 3: desempenho(d, col, capa, semMotor); break;
            default: arquivos(d, col); break;
        }
    }

    // ------------------------------------------------------------------
    // Peças comuns
    // ------------------------------------------------------------------
    private static TextView botaoGrande(Desk d, String texto, boolean ativo) {
        TextView t = Ui.texto(d.oc, texto, 15, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(28), Ui.dp(16), Ui.dp(28), Ui.dp(16));
        t.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0xE0), 16));
        t.setAlpha(ativo ? 1f : 0.4f);
        return t;
    }

    private static ProgressBar rodando(Desk d) {
        ProgressBar pb = new ProgressBar(d.oc);
        pb.setIndeterminate(true);
        pb.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(d.destaque()));
        return pb;
    }

    /** Barra de proporção (0..1). */
    private static View barra(Desk d, float frac, int cor) {
        LinearLayout l = Ui.linha(d.oc);
        l.setBackground(Ui.caixa(0x26FFFFFF, 6));
        frac = Math.max(0f, Math.min(1f, frac));
        View in = new View(d.oc);
        in.setBackground(Ui.caixa(cor, 6));
        l.addView(in, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, frac)));
        l.addView(new View(d.oc), new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, 1f - frac)));
        return l;
    }

    private static String fmt(long mb) {
        if (mb >= 1024) return String.format(java.util.Locale.US, "%.1f GB", mb / 1024.0).replace('.', ',');
        return mb + " MB";
    }

    private static long[] armazenamento() {   // {livreMB, totalMB}
        try {
            StatFs s = new StatFs(Environment.getExternalStorageDirectory().getPath());
            return new long[]{s.getAvailableBytes() >> 20, s.getTotalBytes() >> 20};
        } catch (Exception e) {
            return new long[]{0, 1};
        }
    }

    private static long[] memoria(Desk d) {   // {usadaMB, totalMB}
        ActivityManager am = (ActivityManager) d.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        return new long[]{(mi.totalMem - mi.availMem) >> 20, mi.totalMem >> 20};
    }

    private static long mbDeResposta(List<String> l) {
        if (l == null || l.isEmpty()) return -1;
        String s = l.get(0).trim();
        if (!s.startsWith("OK")) return -1;
        try { return Long.parseLong(s.substring(2).trim()); } catch (Exception e) { return 0; }
    }

    // ------------------------------------------------------------------
    // 1. Limpeza
    // ------------------------------------------------------------------
    private static void limpeza(final Desk d, LinearLayout col, boolean semMotor) {
        final Context c = d.oc;
        col.addView(Ui.texto(c, "Apaga o cache dos apps e arquivos temporários.", 12, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(18)));
        final TextView espaco = Ui.texto(c, "", 15, 0xFFFFFFFF, true);
        final FrameLayout barraBox = new FrameLayout(c);
        col.addView(espaco);
        col.addView(barraBox, Ui.lp(-1, Ui.dp(12), 0, Ui.dp(10), 0, Ui.dp(24)));
        final Runnable atualizar = new Runnable() {
            public void run() {
                long[] a = armazenamento();
                espaco.setText(fmt(a[0]) + " livres de " + fmt(a[1]));
                barraBox.removeAllViews();
                barraBox.addView(barra(d, (a[1] - a[0]) / (float) a[1], d.destaque()), new FrameLayout.LayoutParams(-1, -1));
            }
        };
        atualizar.run();
        final FrameLayout area = new FrameLayout(c);
        final TextView botao = botaoGrande(d, "Limpar agora", !semMotor);
        area.addView(botao, new FrameLayout.LayoutParams(-2, -2, Gravity.START));
        col.addView(area, Ui.lp(-1, -2));
        final TextView resultado = Ui.texto(c, "", 18, 0xFF4CD964, true);
        col.addView(resultado, Ui.lp(-2, -2, 0, Ui.dp(22), 0, 0));
        final boolean[] ocupado = {false};
        botao.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!MotorCliente.ligado()) { d.aviso("precisa do motor (abra pelo PC)"); return; }
                if (ocupado[0]) return;
                ocupado[0] = true;
                resultado.setText("");
                botao.setVisibility(View.GONE);
                final ProgressBar pb = rodando(d);
                area.addView(pb, new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.START));
                resultado.setTextColor(0xCCFFFFFF);
                resultado.setText("Limpando… pode demorar");
                MotorCliente.consultar("LIMPAR", false, new MotorCliente.Resposta() {
                    public void chegou(List<String> l) {
                        ocupado[0] = false;
                        area.removeView(pb);
                        botao.setVisibility(View.VISIBLE);
                        long mb = mbDeResposta(l);
                        if (mb < 0) { resultado.setTextColor(0xFFFFB020); resultado.setText("Não deu para limpar (motor sem resposta)"); }
                        else { resultado.setTextColor(0xFF4CD964); resultado.setText(mb + " MB liberados"); }
                        atualizar.run();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // 2. Otimizar
    // ------------------------------------------------------------------
    private static void otimizar(final Desk d, LinearLayout col, boolean semMotor) {
        final Context c = d.oc;
        col.addView(Ui.texto(c, "Fecha apps em segundo plano e devolve memória para o que você está usando.", 12, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(18)));
        final LinearLayout bloco = Ui.coluna(c);
        col.addView(bloco);
        final Runnable pintar = new Runnable() { public void run() { }};
        final long[] antes = memoria(d);
        bloco.addView(Ui.texto(c, "Memória agora", 12, 0xAAFFFFFF, false));
        bloco.addView(Ui.texto(c, fmt(antes[0]) + " usados de " + fmt(antes[1]), 15, 0xFFFFFFFF, true), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(8)));
        bloco.addView(barra(d, antes[0] / (float) antes[1], 0xFFFFB020), Ui.lp(-1, Ui.dp(12)));
        final LinearLayout depoisBox = Ui.coluna(c);
        col.addView(depoisBox, Ui.lp(-1, -2, 0, Ui.dp(16), 0, 0));

        final FrameLayout area = new FrameLayout(c);
        final TextView botao = botaoGrande(d, "Otimizar agora", !semMotor);
        area.addView(botao, new FrameLayout.LayoutParams(-2, -2, Gravity.START));
        col.addView(area, Ui.lp(-1, -2, 0, Ui.dp(24), 0, 0));
        final TextView resultado = Ui.texto(c, "", 18, 0xFF4CD964, true);
        col.addView(resultado, Ui.lp(-2, -2, 0, Ui.dp(22), 0, 0));
        final boolean[] ocupado = {false};
        botao.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (!MotorCliente.ligado()) { d.aviso("precisa do motor (abra pelo PC)"); return; }
                if (ocupado[0]) return;
                ocupado[0] = true;
                resultado.setText("");
                depoisBox.removeAllViews();
                botao.setVisibility(View.GONE);
                final ProgressBar pb = rodando(d);
                area.addView(pb, new FrameLayout.LayoutParams(Ui.dp(44), Ui.dp(44), Gravity.START));
                MotorCliente.consultar("OTIMIZAR", false, new MotorCliente.Resposta() {
                    public void chegou(List<String> l) {
                        ocupado[0] = false;
                        area.removeView(pb);
                        botao.setVisibility(View.VISIBLE);
                        long mb = mbDeResposta(l);
                        if (mb < 0) { resultado.setTextColor(0xFFFFB020); resultado.setText("Não deu para otimizar (motor sem resposta)"); return; }
                        resultado.setTextColor(0xFF4CD964);
                        resultado.setText(mb + " MB de memória liberados");
                        long[] dep = memoria(d);
                        depoisBox.addView(Ui.texto(d.oc, "Memória depois", 12, 0xAAFFFFFF, false));
                        depoisBox.addView(Ui.texto(d.oc, fmt(dep[0]) + " usados de " + fmt(dep[1]), 15, 0xFFFFFFFF, true), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(8)));
                        depoisBox.addView(barra(d, dep[0] / (float) dep[1], 0xFF4CD964), Ui.lp(-1, Ui.dp(12)));
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------------
    // 3. Gerenciador de tarefas
    // ------------------------------------------------------------------
    private static boolean protegido(String pacote) {
        if (pacote == null || pacote.indexOf('.') < 0) return true;   // processos nativos (zygote etc.)
        for (String p : PROTEGIDOS) if (pacote.equals(p) || pacote.startsWith(p + ".")) return true;
        return false;
    }

    private static void tarefas(final Desk d, LinearLayout col, final FrameLayout[] capa, boolean semMotor) {
        final Context c = d.oc;
        col.addView(Ui.texto(c, "Apps em memória, do que mais usa para o que menos usa. Atualiza a cada 3 segundos.", 12, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(12)));
        ScrollView sv = new ScrollView(c);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout lista = Ui.coluna(c);
        sv.addView(lista);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        if (semMotor) {
            lista.addView(Ui.texto(c, "Sem motor, não há lista de apps.", 13, 0xAAFFFFFF, false));
            return;
        }
        final int gen = geracao;
        final boolean[] pendente = {false};
        final Runnable[] ciclo = new Runnable[1];
        ciclo[0] = new Runnable() {
            public void run() {
                if (!vivo(d, capa, gen)) return;
                if (pendente[0]) { d.h.postDelayed(this, 3000); return; }
                pendente[0] = true;
                MotorCliente.consultar("PROCESSOS", true, new MotorCliente.Resposta() {
                    public void chegou(List<String> l) {
                        pendente[0] = false;
                        if (!vivo(d, capa, gen)) return;
                        desenharLista(d, lista, l, capa, gen);
                        d.h.postDelayed(ciclo[0], 3000);
                    }
                });
            }
        };
        ciclo[0].run();
    }

    private static void desenharLista(final Desk d, final LinearLayout lista, List<String> l, final FrameLayout[] capa, final int gen) {
        lista.removeAllViews();
        if (l == null) { lista.addView(Ui.texto(d.oc, "O motor não respondeu.", 13, 0xFFFFB020, false)); return; }
        Map<String, Long> soma = new LinkedHashMap<>();
        for (String s : l) {
            String[] p = s.split("\\|");
            if (p.length < 2) continue;
            String pk = p[0].trim();
            int dp = pk.indexOf(':');
            if (dp > 0) pk = pk.substring(0, dp);
            if (protegido(pk)) continue;
            long mb;
            try { mb = Long.parseLong(p[1].trim()); } catch (Exception e) { continue; }
            Long a = soma.get(pk);
            soma.put(pk, (a == null ? 0 : a) + mb);
        }
        List<Map.Entry<String, Long>> es = new ArrayList<>(soma.entrySet());
        Collections.sort(es, new Comparator<Map.Entry<String, Long>>() {
            public int compare(Map.Entry<String, Long> a, Map.Entry<String, Long> b) { return Long.compare(b.getValue(), a.getValue()); }
        });
        if (es.isEmpty()) { lista.addView(Ui.texto(d.oc, "Nenhum app aberto em segundo plano.", 13, 0xAAFFFFFF, false)); return; }
        for (final Map.Entry<String, Long> e : es) {
            final String pk = e.getKey();
            Apps.App app = Apps.porPacote.get(pk);
            LinearLayout ln = Ui.linha(d.oc);
            ln.setPadding(Ui.dp(8), Ui.dp(7), Ui.dp(8), Ui.dp(7));
            ln.setBackground(Ui.realce(10));
            android.widget.ImageView im = new android.widget.ImageView(d.oc);
            if (app != null && app.icone != null) im.setImageDrawable(app.icone);
            else im.setBackground(Ui.caixa(0x33FFFFFF, 8));
            ln.addView(im, Ui.lp(Ui.dp(32), Ui.dp(32)));
            LinearLayout tx = Ui.coluna(d.oc);
            tx.addView(Ui.texto(d.oc, app != null ? app.nome : pk, 13, 0xFFFFFFFF, true));
            if (app != null) tx.addView(Ui.texto(d.oc, pk, 10, 0x88FFFFFF, false));
            ln.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            tx.setPadding(Ui.dp(10), 0, 0, 0);
            ln.addView(Ui.texto(d.oc, e.getValue() + " MB", 13, 0xCCFFFFFF, false), Ui.lp(-2, -2, 0, 0, Ui.dp(12), 0));
            if (pk.equals(confirmando)) {
                TextView sim = Ui.texto(d.oc, "Fechar mesmo", 12, 0xFFFFFFFF, true);
                sim.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
                sim.setBackground(Ui.caixa(0xFFE5484D, 10));
                sim.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    confirmando = null;
                    MotorCliente.mandar("PARAR " + pk);
                    d.aviso("Fechando " + pk);
                    v.setVisibility(View.GONE);
                } });
                ln.addView(sim);
                TextView nao = Ui.texto(d.oc, "Não", 12, 0xFFFFFFFF, false);
                nao.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
                nao.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { confirmando = null; ((View) v.getParent()).setBackground(Ui.realce(10)); v.setVisibility(View.GONE); } });
                ln.addView(nao);
            } else {
                TextView fechar = Ui.texto(d.oc, "Fechar", 12, 0xFFFFFFFF, true);
                fechar.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
                fechar.setBackground(Ui.caixa(0x33FFFFFF, 10));
                fechar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    confirmando = pk;
                    TextView t = (TextView) v;
                    t.setText("Fechar " + (Apps.porPacote.get(pk) != null ? Apps.porPacote.get(pk).nome : pk) + "? Clique de novo para confirmar");
                    t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(11));
                    t.setOnClickListener(new View.OnClickListener() { public void onClick(View v2) {
                        confirmando = null;
                        MotorCliente.mandar("PARAR " + pk);
                        d.aviso("Fechando " + pk);
                        ((View) v2.getParent()).setVisibility(View.GONE);
                    } });
                } });
                ln.addView(fechar);
            }
            lista.addView(ln);
        }
    }

    // ------------------------------------------------------------------
    // 4. Desempenho
    // ------------------------------------------------------------------
    /** Gráfico de linha simples com os últimos pontos. */
    private static final class Grafico extends View {
        final float[] v = new float[60];
        int n;
        float min, max;
        int cor;
        private final Paint pl = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint pf = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final Path area = new Path();

        Grafico(Context c, int cor, float min, float max) {
            super(c);
            this.cor = cor; this.min = min; this.max = max;
            pl.setStyle(Paint.Style.STROKE);
            pl.setStrokeWidth(Math.max(2, Ui.dp(2)));
            pl.setStrokeJoin(Paint.Join.ROUND);
            pl.setColor(cor);
        }

        void add(float x) {
            if (n < v.length) v[n++] = x;
            else { System.arraycopy(v, 1, v, 0, v.length - 1); v[v.length - 1] = x; }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight();
            pl.setColor(0x1FFFFFFF);
            pl.setStrokeWidth(1);
            for (int i = 1; i < 4; i++) k.drawLine(0, h * i / 4f, w, h * i / 4f, pl);
            pl.setColor(cor);
            pl.setStrokeWidth(Math.max(2, Ui.dp(2)));
            if (n < 2) return;
            float topo = Math.max(max, 1f);
            for (int i = 0; i < n; i++) if (v[i] > topo) topo = v[i] * 1.1f;
            path.reset(); area.reset();
            float passo = w / (v.length - 1);
            float x0 = w - (n - 1) * passo;
            for (int i = 0; i < n; i++) {
                float x = x0 + i * passo;
                float y = h - (v[i] - min) / (topo - min) * (h - 4) - 2;
                if (i == 0) { path.moveTo(x, y); area.moveTo(x, h); area.lineTo(x, y); }
                else { path.lineTo(x, y); area.lineTo(x, y); }
            }
            area.lineTo(w, h); area.close();
            pf.setShader(new LinearGradient(0, 0, 0, h, Ui.alfa(cor, 0x66), Ui.alfa(cor, 0x00), Shader.TileMode.CLAMP));
            k.drawPath(area, pf);
            k.drawPath(path, pl);
        }
    }

    private static LinearLayout cartao(Desk d, String titulo, TextView valor, Grafico g) {
        LinearLayout cd = Ui.coluna(d.oc);
        cd.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(14), Ui.dp(12));
        cd.setBackground(Ui.caixa(0x1FFFFFFF, 16));
        LinearLayout topo = Ui.linha(d.oc);
        topo.addView(Ui.texto(d.oc, titulo, 12, 0xAAFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        topo.addView(valor);
        cd.addView(topo);
        cd.addView(g, Ui.lp(-1, 0, 0, Ui.dp(8), 0, 0));
        ((LinearLayout.LayoutParams) g.getLayoutParams()).weight = 1;
        return cd;
    }

    private static void desempenho(final Desk d, LinearLayout col, final FrameLayout[] capa, boolean semMotor) {
        final Context c = d.oc;
        col.addView(Ui.texto(c, "Gráficos ao vivo, último minuto.", 12, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(12)));
        final TextView vCpu = Ui.texto(c, "--", 15, 0xFFFFFFFF, true), vRam = Ui.texto(c, "--", 15, 0xFFFFFFFF, true),
                vTemp = Ui.texto(c, "--", 15, 0xFFFFFFFF, true), vFps = Ui.texto(c, "--", 15, 0xFFFFFFFF, true);
        final Grafico gCpu = new Grafico(c, 0xFF5AC8FA, 0, 100), gRam = new Grafico(c, 0xFFB07CFF, 0, 100),
                gTemp = new Grafico(c, 0xFFFFB020, 20, 60), gFps = new Grafico(c, 0xFF4CD964, 0, 60);
        LinearLayout l1 = Ui.linha(c), l2 = Ui.linha(c);
        LinearLayout.LayoutParams pa = new LinearLayout.LayoutParams(0, -1, 1);
        pa.setMargins(0, 0, Ui.dp(6), 0);
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, -1, 1);
        pb.setMargins(Ui.dp(6), 0, 0, 0);
        l1.addView(cartao(d, "CPU", vCpu, gCpu), pa);
        l1.addView(cartao(d, "MEMÓRIA", vRam, gRam), pb);
        LinearLayout.LayoutParams pc = new LinearLayout.LayoutParams(0, -1, 1), pd = new LinearLayout.LayoutParams(0, -1, 1);
        pc.setMargins(0, 0, Ui.dp(6), 0); pd.setMargins(Ui.dp(6), 0, 0, 0);
        l2.addView(cartao(d, "TEMPERATURA", vTemp, gTemp), pc);
        final TextView legendaFps = Ui.texto(c, "", 10, 0x88FFFFFF, false);
        LinearLayout cf = cartao(d, "FPS DO APP EM FOCO", vFps, gFps);
        cf.addView(legendaFps);
        l2.addView(cf, pd);
        col.addView(l1, new LinearLayout.LayoutParams(-1, 0, 1));
        col.addView(new View(c), Ui.lp(-1, Ui.dp(12)));
        col.addView(l2, new LinearLayout.LayoutParams(-1, 0, 1));
        if (semMotor) {
            // RAM ainda dá para mostrar sem o motor; o resto fica parado
            final int gen0 = geracao;
            final Runnable[] r = new Runnable[1];
            r[0] = new Runnable() { public void run() {
                if (!vivo(d, capa, gen0)) return;
                long[] m = memoria(d);
                gRam.add(m[0] * 100f / m[1]);
                vRam.setText(Math.round(m[0] * 100f / m[1]) + "%");
                d.h.postDelayed(this, 1000);
            } };
            r[0].run();
            return;
        }
        final int gen = geracao;
        final boolean[] pend = {false, false};
        final Runnable[] ciclo = new Runnable[1];
        ciclo[0] = new Runnable() {
            public void run() {
                if (!vivo(d, capa, gen)) return;
                if (!pend[0]) {
                    pend[0] = true;
                    MotorCliente.consultar("SISTEMA", false, new MotorCliente.Resposta() {
                        public void chegou(List<String> l) {
                            pend[0] = false;
                            if (!vivo(d, capa, gen) || l == null || l.isEmpty()) return;
                            String[] p = l.get(0).trim().split("\\|");
                            if (p.length < 4) return;
                            try {
                                float cpu = Float.parseFloat(p[0]), usada = Float.parseFloat(p[1]), total = Float.parseFloat(p[2]), t = Float.parseFloat(p[3]);
                                gCpu.add(cpu); vCpu.setText(Math.round(cpu) + "%");
                                float pct = total > 0 ? usada * 100f / total : 0;
                                gRam.add(pct); vRam.setText(Math.round(pct) + "%  " + fmt((long) usada));
                                if (t > 0) { gTemp.add(t); vTemp.setText(Math.round(t) + " °C"); }
                            } catch (Exception ignored) {}
                        }
                    });
                }
                String pk = pacoteEmFoco(d);
                if (pk == null) {
                    vFps.setText("--");
                    legendaFps.setText("Nenhum app em foco");
                } else if (!pend[1]) {
                    pend[1] = true;
                    legendaFps.setText(Apps.porPacote.get(pk) != null ? Apps.porPacote.get(pk).nome : pk);
                    MotorCliente.consultar("FPS " + pk, false, new MotorCliente.Resposta() {
                        public void chegou(List<String> l) {
                            pend[1] = false;
                            if (!vivo(d, capa, gen) || l == null || l.isEmpty()) return;
                            try {
                                float f = Float.parseFloat(l.get(0).trim());
                                gFps.add(f); vFps.setText(Math.round(f) + " FPS");
                            } catch (Exception ignored) {}
                        }
                    });
                }
                d.h.postDelayed(this, 1000);
            }
        };
        ciclo[0].run();
    }

    private static String pacoteEmFoco(Desk d) {
        for (MotorCliente.Janela j : d.janelas) if (j.foco && !j.minimizada && j.pacote != null) return j.pacote;
        return null;
    }

    // ------------------------------------------------------------------
    // 5. Arquivos do PC
    // ------------------------------------------------------------------
    private static void arquivos(Desk d, LinearLayout col) {
        String[] itens = {
                "Arraste arquivos do PC para a janela do Desk: eles vão para a pasta Download do celular.",
                "Se o arquivo arrastado for um APK, ele é instalado.",
                "Copiar e colar texto funciona entre o PC e o celular."};
        col.addView(new View(d.oc), Ui.lp(-1, Ui.dp(14)));
        for (String s : itens) {
            LinearLayout ln = Ui.linha(d.oc);
            ln.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
            ln.setBackground(Ui.caixa(0x1FFFFFFF, 14));
            ln.addView(new Icone(d.oc, Icone.PASTA), Ui.lp(Ui.dp(22), Ui.dp(22)));
            ln.addView(Ui.texto(d.oc, s, 14, 0xFFFFFFFF, false), Ui.lp(-2, -2, Ui.dp(14), 0, 0, 0));
            col.addView(ln, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));
        }
    }

    // ------------------------------------------------------------------
    // Contador de FPS no canto superior esquerdo
    // ------------------------------------------------------------------
    /** Tira a janelinha sem mudar a preferência (o Desk está fechando). */
    static void soltarContador(Desk d) { geracaoContador++; if (contador != null) { d.tirar(contador); contador = null; } }

    static void contadorFps(final Desk d, boolean ligar) {
        Apps.prefs(d).edit().putBoolean("fps_canto", ligar).apply();
        geracaoContador++;
        if (contador != null) { d.tirar(contador); contador = null; }
        if (!ligar) return;
        final TextView t = Ui.texto(d.oc, "FPS -- · CPU --% · --°C", 12, 0xFFFFFFFF, true);
        t.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
        t.setBackground(Ui.caixa(0xB3101119, 10, 0x33FFFFFF));
        WindowManager.LayoutParams lp = d.params(-2, -2, Gravity.TOP | Gravity.START, false, false);
        lp.x = Ui.dp(10); lp.y = Ui.dp(10);
        try { d.wm.addView(t, lp); } catch (Exception e) { return; }
        contador = t;
        final int gen = geracaoContador;
        final String[] cpu = {"--", "--"};   // cpu%, temp
        final String[] fps = {"--"};
        final boolean[] pend = {false, false};
        final Runnable[] ciclo = new Runnable[1];
        ciclo[0] = new Runnable() {
            public void run() {
                if (gen != geracaoContador || contador != t) return;
                if (MotorCliente.ligado()) {
                    if (!pend[0]) {
                        pend[0] = true;
                        MotorCliente.consultar("SISTEMA", false, new MotorCliente.Resposta() {
                            public void chegou(List<String> l) {
                                pend[0] = false;
                                if (l == null || l.isEmpty()) return;
                                String[] p = l.get(0).trim().split("\\|");
                                if (p.length >= 4) {
                                    cpu[0] = p[0];
                                    try { cpu[1] = String.valueOf(Math.round(Float.parseFloat(p[3]))); } catch (Exception ignored) {}
                                }
                            }
                        });
                    }
                    String pk = pacoteEmFoco(d);
                    if (pk == null) fps[0] = "--";
                    else if (!pend[1]) {
                        pend[1] = true;
                        MotorCliente.consultar("FPS " + pk, false, new MotorCliente.Resposta() {
                            public void chegou(List<String> l) {
                                pend[1] = false;
                                if (l == null || l.isEmpty()) return;
                                try { fps[0] = String.valueOf(Math.round(Float.parseFloat(l.get(0).trim()))); } catch (Exception ignored) { fps[0] = "--"; }
                            }
                        });
                    }
                }
                t.setText("FPS " + fps[0] + " · CPU " + cpu[0] + "% · " + cpu[1] + "°C");
                d.h.postDelayed(this, 1000);
            }
        };
        ciclo[0].run();
    }

    private Ferramentas() {}
}
