package br.com.xerifetech.desk;

import android.content.Context;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Menu Iniciar compacto (estilo Windows): busca, fixados, recentes, lista de todos os apps e rodapé. */
final class MenuIniciar {
    static final int TIPO = 98;      // Desk.painelTipo enquanto o menu está aberto
    private static final int COLUNAS = 6;

    // ---------- preferências ----------
    /** true se o botão Iniciar deve abrir este menu (prefs "inicio_estilo" = "menu"); senão, Launchpad. */
    static boolean usarMenu(Context c) { return "menu".equals(Apps.prefs(c).getString("inicio_estilo", "launchpad")); }

    static void definirEstilo(Context c, boolean menu) { Apps.prefs(c).edit().putString("inicio_estilo", menu ? "menu" : "launchpad").apply(); }

    /** Chame quando um app abrir: ele vai para o começo de "recentes" (até 8). */
    static void registrarUso(Context c, String pacote) {
        if (pacote == null) return;
        String s = Apps.prefs(c).getString("recentes", "");
        List<String> l = new ArrayList<>();
        l.add(pacote);
        for (String p : s.split(",")) if (p.length() > 0 && !l.contains(p)) l.add(p);
        while (l.size() > 8) l.remove(l.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String p : l) { if (sb.length() > 0) sb.append(','); sb.append(p); }
        Apps.prefs(c).edit().putString("recentes", sb.toString()).apply();
    }

    static void alternar(Desk d) {
        if (d.painel != null && d.painelTipo == TIPO) d.fecharPainel(); else abrir(d);
    }

    // ---------- menu ----------
    static void abrir(final Desk d) {
        final Context oc = d.oc;
        final int cor = d.destaque();
        final boolean[] todos = {false};
        final String[] filtro = {""};
        final Runnable[] preencher = new Runnable[1];

        final Fundo.Mica m = new Fundo.Mica(oc, 18, 0xB3101119);
        LinearLayout col = Ui.coluna(oc);
        col.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(12));
        m.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // busca
        LinearLayout caixa = Ui.linha(oc);
        caixa.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        caixa.setBackground(Ui.caixa(0x33FFFFFF, 20, 0x33FFFFFF));
        Icone lupa = new Icone(oc, Icone.BUSCA);
        lupa.cor(0xCCFFFFFF);
        caixa.addView(lupa, Ui.lp(Ui.dp(16), Ui.dp(16)));
        final EditText busca = new EditText(oc);
        busca.setHint("Pesquisar apps");
        busca.setHintTextColor(0x99FFFFFF);
        busca.setTextColor(0xFFFFFFFF);
        busca.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(14));
        busca.setBackground(null);
        busca.setSingleLine();
        busca.setImeOptions(EditorInfo.IME_ACTION_GO);
        LinearLayout.LayoutParams pb = new LinearLayout.LayoutParams(0, -1, 1);
        pb.leftMargin = Ui.dp(10);
        caixa.addView(busca, pb);
        col.addView(caixa, Ui.lp(-1, Ui.dp(40)));

        // área rolável
        final ScrollView sv = new ScrollView(oc);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout conteudo = Ui.coluna(oc);
        sv.addView(conteudo, new FrameLayout.LayoutParams(-1, -2));
        col.addView(sv, Ui.lp(-1, 0, 0, Ui.dp(10), 0, Ui.dp(8)));
        ((LinearLayout.LayoutParams) sv.getLayoutParams()).weight = 1;

        // rodapé
        final LinearLayout rodape = Ui.linha(oc);
        col.addView(rodape, Ui.lp(-1, Ui.dp(40)));
        final Runnable[] montarRodape = new Runnable[1];
        montarRodape[0] = new Runnable() {
            public void run() {
                rodape.removeAllViews();
                rodape.addView(botaoRodape(oc, Icone.ENGRENAGEM, "Ajustes do Desk", false, new Runnable() {
                    public void run() { d.rodar(Desk.ACAO_CENTRAL); }
                }), Ui.lp(0, -1, 0, 0, Ui.dp(6), 0));
                ((LinearLayout.LayoutParams) rodape.getChildAt(0).getLayoutParams()).weight = 1;
                rodape.addView(botaoRodape(oc, Icone.PASTA, "Arquivos", false, new Runnable() {
                    public void run() { d.fecharPainel(); d.rodar(Desk.ACAO_ARQUIVOS); }
                }), Ui.lp(0, -1, 0, 0, Ui.dp(6), 0));
                ((LinearLayout.LayoutParams) rodape.getChildAt(1).getLayoutParams()).weight = 1;
                rodape.addView(botaoRodape(oc, Icone.FECHAR, "Desligar o Desk", true, new Runnable() {
                    public void run() { confirmarDesligar(d, rodape, montarRodape[0]); }
                }), Ui.lp(0, -1));
                ((LinearLayout.LayoutParams) rodape.getChildAt(2).getLayoutParams()).weight = 1;
            }
        };
        montarRodape[0].run();

        preencher[0] = new Runnable() {
            public void run() {
                conteudo.removeAllViews();
                String q = Desk.semAcento(filtro[0].trim()).toLowerCase();
                if (q.length() > 0) {
                    List<Apps.App> r = achar(q);
                    conteudo.addView(titulo(oc, r.isEmpty() ? "Nada encontrado" : "Resultados", null, null));
                    grade(d, oc, conteudo, r, preencher[0]);
                } else if (!todos[0]) {
                    // Fixados + Recentes
                    List<Apps.App> fx = apps(Apps.fixados(d));
                    conteudo.addView(titulo(oc, "Fixados", "Todos os apps  >", new Runnable() {
                        public void run() { todos[0] = true; preencher[0].run(); }
                    }));
                    if (fx.isEmpty()) conteudo.addView(Ui.texto(oc, "Nenhum app fixado. Clique com o botão direito num app para fixar.", 12, 0x99FFFFFF, false));
                    else grade(d, oc, conteudo, fx, preencher[0]);
                    List<Apps.App> rc = apps(Apps.lista(d, "recentes", new String[0]));
                    if (rc.size() > 8) rc = rc.subList(0, 8);
                    if (!rc.isEmpty()) {
                        conteudo.addView(titulo(oc, "Recentes", null, null));
                        grade(d, oc, conteudo, rc, preencher[0]);
                    }
                } else {
                    conteudo.addView(titulo(oc, "Todos os apps", "<  Voltar", new Runnable() {
                        public void run() { todos[0] = false; preencher[0].run(); }
                    }));
                    String letra = "";
                    for (final Apps.App a : Apps.todos) {
                        String l = letraDe(a.nome);
                        if (!l.equals(letra)) {
                            letra = l;
                            TextView t = Ui.texto(oc, l, 13, cor, true);
                            t.setPadding(Ui.dp(10), Ui.dp(10), 0, Ui.dp(4));
                            conteudo.addView(t);
                        }
                        conteudo.addView(linhaApp(d, oc, a, preencher[0]));
                    }
                }
                sv.scrollTo(0, 0);
            }
        };
        preencher[0].run();

        busca.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) { filtro[0] = e.toString(); preencher[0].run(); }
        });
        busca.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                String q = Desk.semAcento(filtro[0].trim()).toLowerCase();
                if (q.length() == 0) return true;
                List<Apps.App> r = achar(q);
                if (!r.isEmpty()) { registrarUso(d, r.get(0).pacote); d.abrir(r.get(0), Desk.J_AUTO); }
                return true;
            }
        });

        int w = Math.min(Ui.dp(640), d.W - Ui.dp(24));
        int hh = Math.min(Ui.dp(720), d.H - d.barraH - Ui.dp(24));
        FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(w, hh, Gravity.TOP | Gravity.START);
        pos.leftMargin = Ui.dp(12);
        pos.topMargin = d.H - d.barraH - hh - Ui.dp(12);
        d.abrirPainel(TIPO, m, pos, true, 0);
        busca.requestFocus();
    }

    // ---------- peças ----------
    private static List<Apps.App> apps(List<String> pacotes) {
        List<Apps.App> l = new ArrayList<>();
        for (String p : pacotes) { Apps.App a = Apps.porPacote.get(p); if (a != null) l.add(a); }
        return l;
    }

    private static List<Apps.App> achar(String q) {
        List<Apps.App> r = new ArrayList<>();
        for (Apps.App a : Apps.todos) if (Desk.semAcento(a.nome).toLowerCase().contains(q)) r.add(a);
        return r;
    }

    private static String letraDe(String nome) {
        String s = Desk.semAcento(nome == null ? "" : nome.trim()).toUpperCase();
        if (s.length() == 0) return "#";
        char ch = s.charAt(0);
        return ch >= 'A' && ch <= 'Z' ? String.valueOf(ch) : "#";
    }

    private static View titulo(Context oc, String nome, String acao, final Runnable aoClicar) {
        LinearLayout l = Ui.linha(oc);
        l.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(6));
        TextView t = Ui.texto(oc, nome, 14, 0xFFFFFFFF, true);
        l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        if (acao != null) {
            TextView b = Ui.texto(oc, acao, 12, 0xFFFFFFFF, true);
            b.setPadding(Ui.dp(10), Ui.dp(5), Ui.dp(10), Ui.dp(5));
            b.setBackground(Ui.caixa(0x26FFFFFF, 8));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { aoClicar.run(); } });
            l.addView(b);
        }
        return l;
    }

    private static void grade(Desk d, Context oc, LinearLayout dono, List<Apps.App> lista, Runnable refazer) {
        LinearLayout linha = null;
        for (int i = 0; i < lista.size(); i++) {
            if (i % COLUNAS == 0) {
                linha = Ui.linha(oc);
                linha.setBaselineAligned(false);
                dono.addView(linha, Ui.lp(-1, -2));
            }
            linha.addView(celula(d, oc, lista.get(i), refazer), new LinearLayout.LayoutParams(0, -2, 1));
        }
        if (linha != null) {
            for (int i = lista.size() % COLUNAS; i != 0 && i < COLUNAS; i++) linha.addView(Ui.espaco(oc, 1));
        }
    }

    private static void ligar(final Desk d, View v, final Apps.App a, final Runnable refazer) {
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) { registrarUso(d, a.pacote); d.abrir(a, Desk.J_AUTO); }
        });
        final Runnable fixar = new Runnable() {
            public void run() {
                Apps.alternar(d, "fixados", a.pacote);
                d.aviso(Apps.fixados(d).contains(a.pacote) ? "Fixado no menu" : "Desafixado do menu");
                refazer.run();
            }
        };
        v.setOnContextClickListener(new View.OnContextClickListener() { public boolean onContextClick(View x) { fixar.run(); return true; } });
        v.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View x) { fixar.run(); return true; } });
    }

    private static View celula(Desk d, Context oc, Apps.App a, Runnable refazer) {
        LinearLayout v = Ui.coluna(oc);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(Ui.dp(3), Ui.dp(8), Ui.dp(3), Ui.dp(6));
        v.setBackground(Ui.realce(10));
        ImageView im = new ImageView(oc);
        im.setImageDrawable(a.icone);
        v.addView(im, Ui.lp(Ui.dp(44), Ui.dp(44)));
        TextView t = Ui.texto(oc, a.nome, 11, 0xFFFFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        v.addView(t, Ui.lp(-1, -2, 0, Ui.dp(6), 0, 0));
        ligar(d, v, a, refazer);
        return v;
    }

    private static View linhaApp(Desk d, Context oc, Apps.App a, Runnable refazer) {
        LinearLayout v = Ui.linha(oc);
        v.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        v.setBackground(Ui.realce(10));
        ImageView im = new ImageView(oc);
        im.setImageDrawable(a.icone);
        v.addView(im, Ui.lp(Ui.dp(32), Ui.dp(32)));
        TextView t = Ui.texto(oc, a.nome, 14, 0xFFFFFFFF, false);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        v.addView(t, Ui.lp(-1, -2, Ui.dp(12), 0, 0, 0));
        ligar(d, v, a, refazer);
        return v;
    }

    private static View botaoRodape(Context oc, int icone, String texto, boolean perigo, final Runnable r) {
        LinearLayout b = Ui.linha(oc);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.caixa(0x1FFFFFFF, 12));
        Icone ic = new Icone(oc, icone);
        ic.cor(perigo ? 0xFFFF6B6B : 0xFFFFFFFF);
        b.addView(ic, Ui.lp(Ui.dp(16), Ui.dp(16)));
        TextView t = Ui.texto(oc, texto, 12, perigo ? 0xFFFF6B6B : 0xFFFFFFFF, true);
        t.setSingleLine();
        b.addView(t, Ui.lp(-2, -2, Ui.dp(6), 0, 0, 0));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
        return b;
    }

    private static void confirmarDesligar(final Desk d, LinearLayout rodape, final Runnable voltar) {
        Context oc = d.oc;
        rodape.removeAllViews();
        TextView p = Ui.texto(oc, "Desligar o Desk e fechar tudo?", 13, 0xFFFFFFFF, true);
        rodape.addView(p, new LinearLayout.LayoutParams(0, -2, 1));
        TextView nao = Ui.texto(oc, "Cancelar", 12, 0xFFFFFFFF, true);
        nao.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        nao.setBackground(Ui.caixa(0x26FFFFFF, 10));
        nao.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { voltar.run(); } });
        rodape.addView(nao, Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
        TextView sim = Ui.texto(oc, "Desligar", 12, 0xFFFFFFFF, true);
        sim.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        sim.setBackground(Ui.caixa(0xFFD64545, 10));
        sim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                MotorCliente.mandar("LEVE 0");
                d.finishAndRemoveTask();
            }
        });
        rodape.addView(sim);
    }

    private MenuIniciar() {}
}
