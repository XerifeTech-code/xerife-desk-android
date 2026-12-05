package br.com.xerifetech.desk;

import android.app.ActivityOptions;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/** Galeria de papéis de parede: embutidos + próprios, troca automática (rodízio) e fundo animado (vídeo). */
final class Galeria {
    static final int PEDIR_VIDEO = 8;
    private static Runnable tarefa;

    // ---------- lista ----------
    /** Embutidos + próprios ("p:<ts>") + o antigo "proprio" se ainda existir. */
    static List<String> todos(Desk d) {
        Fundo.listar(d);
        List<String> l = new ArrayList<>();
        for (String n : Fundo.NOMES) l.add(n);
        if (Fundo.personalizado(d).exists()) l.add("proprio");
        return l;
    }

    // ---------- painel ----------
    static View painel(final Desk d) {
        final int cor = d.destaque();
        LinearLayout c = Ui.coluna(d.oc);

        // miniaturas
        HorizontalScrollView hs = new HorizontalScrollView(d.oc);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout fs = Ui.linha(d.oc);
        hs.addView(fs);
        String atual = d.fundoAtual();
        for (final String n : todos(d)) {
            boolean sel = n.equals(atual);
            final boolean proprio = n.equals("proprio") || Fundo.ehProprio(n);
            FrameLayout cel = new FrameLayout(d.oc);
            cel.setBackground(Ui.caixa(sel ? cor : 0x33FFFFFF, 10));
            int b = sel ? Ui.dp(3) : 0;
            cel.setPadding(b, b, b, b);
            ImageView im = new ImageView(d.oc);
            im.setScaleType(ImageView.ScaleType.CENTER_CROP);
            im.setImageBitmap(Fundo.miniatura(d, n));
            im.setClipToOutline(true);
            im.setBackground(Ui.caixa(0x33FFFFFF, 8));
            cel.addView(im, new FrameLayout.LayoutParams(-1, -1));
            cel.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.mudarFundo(n); } });
            if (proprio) {
                FrameLayout x = new FrameLayout(d.oc);
                x.setBackground(Ui.caixa(0xB3000000, 10));
                Icone ic = new Icone(d.oc, Icone.FECHAR);
                ic.cor(0xFFFFFFFF);
                x.addView(ic, new FrameLayout.LayoutParams(Ui.dp(14), Ui.dp(14), Gravity.CENTER));
                x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { excluir(d, n); } });
                cel.addView(x, new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.TOP | Gravity.END));
            }
            fs.addView(cel, Ui.lp(Ui.dp(96), Ui.dp(56), 0, 0, Ui.dp(8), 0));
        }
        FrameLayout mais = new FrameLayout(d.oc);
        mais.setBackground(Ui.caixa(0x1FFFFFFF, 10, 0x33FFFFFF));
        mais.addView(new Icone(d.oc, Icone.MAIS), new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER));
        mais.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.escolherImagem(); } });
        fs.addView(mais, Ui.lp(Ui.dp(56), Ui.dp(56)));
        c.addView(hs);

        // troca automática
        c.addView(rotulo(d, "Trocar o fundo sozinho"), Ui.lp(-2, -2, 0, Ui.dp(14), 0, Ui.dp(6)));
        LinearLayout rz = Ui.linha(d.oc);
        final int atualRz = Apps.prefs(d).getInt("fundo_rodizio", 0);
        int[] mins = {0, 60, 1440};
        String[] nomes = {"Desligada", "A cada hora", "Todo dia"};
        for (int i = 0; i < mins.length; i++) {
            final int m = mins[i];
            rz.addView(chip(d, nomes[i], atualRz == m, cor, new Runnable() {
                public void run() {
                    Apps.prefs(d).edit().putInt("fundo_rodizio", m).putLong("fundo_rodizio_ultimo", System.currentTimeMillis()).apply();
                    agendar(d);
                    refazerPainel(d);
                }
            }), Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
        }
        c.addView(rz);

        // fundo animado
        c.addView(rotulo(d, "Fundo animado (vídeo)"), Ui.lp(-2, -2, 0, Ui.dp(14), 0, Ui.dp(6)));
        LinearLayout an = Ui.linha(d.oc);
        final boolean tem = Fundo.video(d).exists();
        final boolean lig = Fundo.animadoLigado(d);
        an.addView(chip(d, lig ? "Ligado" : "Desligado", lig, cor, new Runnable() {
            public void run() {
                if (!tem) { d.aviso("Escolha um vídeo primeiro"); return; }
                Apps.prefs(d).edit().putBoolean("fundo_animado", !lig).apply();
                atualizarAnimado(d);
                refazerPainel(d);
            }
        }), Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
        an.addView(chip(d, tem ? "Trocar vídeo" : "Escolher vídeo", false, cor, new Runnable() {
            public void run() { escolherVideo(d); }
        }));
        c.addView(an);
        if (Fundo.modoLeve(d)) {
            c.addView(Ui.texto(d.oc, "Modo leve ligado: o vídeo fica parado até desligar o modo leve.", 11, 0x99FFFFFF, false),
                    Ui.lp(-2, -2, 0, Ui.dp(6), 0, 0));
        }
        return c;
    }

    private static void refazerPainel(Desk d) { d.abrirCentral(); }

    private static View rotulo(Desk d, String s) { return Ui.texto(d.oc, s, 12, 0xAAFFFFFF, true); }

    private static View chip(Desk d, String s, boolean sel, int cor, final Runnable r) {
        TextView t = Ui.texto(d.oc, s, 12, 0xFFFFFFFF, true);
        t.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        t.setBackground(Ui.caixa(sel ? cor : 0x26FFFFFF, 14));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
        return t;
    }

    private static void excluir(Desk d, String nome) {
        boolean eraAtual = nome.equals(d.fundoAtual());
        Fundo.excluirProprio(d, nome);
        Fundo.listar(d);
        if (eraAtual) d.mudarFundo(Fundo.NOMES[0]); else refazerPainel(d);
    }

    // ---------- rodízio ----------
    /** Liga (ou desliga) a troca automática conforme prefs "fundo_rodizio" (minutos: 0, 60, 1440). Chame no onCreate e ao mudar a opção. */
    static void agendar(final Desk d) {
        if (tarefa != null) { d.h.removeCallbacks(tarefa); tarefa = null; }
        final int min = Apps.prefs(d).getInt("fundo_rodizio", 0);
        if (min <= 0) return;
        long periodo = min * 60000L;
        long ultimo = Apps.prefs(d).getLong("fundo_rodizio_ultimo", 0);
        if (ultimo == 0) { ultimo = System.currentTimeMillis(); Apps.prefs(d).edit().putLong("fundo_rodizio_ultimo", ultimo).apply(); }
        long espera = Math.max(5000L, ultimo + periodo - System.currentTimeMillis());
        tarefa = new Runnable() {
            public void run() {
                trocarAgora(d);
                tarefa = null;
                agendar(d);
            }
        };
        d.h.postDelayed(tarefa, espera);
    }

    /** Passa para o próximo fundo da lista, sem abrir a Central (mesmo efeito de Desk.mudarFundo, em silêncio). */
    static void trocarAgora(Desk d) {
        List<String> l = todos(d);
        if (l.size() < 2) return;
        int i = l.indexOf(d.fundoAtual());
        String prox = l.get((i + 1) % l.size());
        Apps.prefs(d).edit().putString("fundo_" + d.modo, prox).putLong("fundo_rodizio_ultimo", System.currentTimeMillis()).apply();
        Fundo.carregar(d, prox, d.W, d.H);
        d.imgFundo.setImageBitmap(Fundo.tela);
        d.refazer();
    }

    // ---------- fundo animado ----------
    static void escolherVideo(Desk d) {
        d.fecharPainel();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("video/*").addCategory(Intent.CATEGORY_OPENABLE);
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(d.tela());
        o.setLaunchBounds(d.limitesPara(Desk.J_JANELA));
        try { d.startActivityForResult(i, PEDIR_VIDEO, o.toBundle()); } catch (Exception e) { d.aviso("Sem app para escolher vídeo"); }
    }

    /** Chame no começo do Desk.onActivityResult; devolve true se o resultado era do vídeo (já tratado). */
    static boolean aoResultado(Desk d, int req, int res, Intent data) {
        if (req != PEDIR_VIDEO) return false;
        if (res != android.app.Activity.RESULT_OK || data == null || data.getData() == null) return true;
        try {
            InputStream in = d.getContentResolver().openInputStream(data.getData());
            if (Fundo.salvarVideo(d, in)) {
                Apps.prefs(d).edit().putBoolean("fundo_animado", true).apply();
                atualizarAnimado(d);
                d.aviso("Fundo animado ligado");
            } else d.aviso("Não deu para usar esse vídeo");
        } catch (Exception e) { d.aviso("Não deu para usar esse vídeo"); }
        return true;
    }

    /** Tira o vídeo de fundo atual (se houver) e põe de novo conforme as preferências. Chame no fim do Desk.montarMesa(). */
    static void atualizarAnimado(Desk d) {
        if (d.raiz == null) return;
        View velho = d.raiz.findViewWithTag("fundo_animado");
        if (velho != null) d.raiz.removeView(velho);
        View novo = Fundo.vistaAnimada(d);
        if (novo != null) d.raiz.addView(novo, 1, new FrameLayout.LayoutParams(-1, -1));
    }

    private Galeria() {}
}
