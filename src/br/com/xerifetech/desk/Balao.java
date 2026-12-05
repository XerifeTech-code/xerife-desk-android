package br.com.xerifetech.desk;

import android.app.ActivityOptions;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.InputType;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Balões de notificação no canto da tela externa, resposta direta (RemoteInput) e a central agrupada por app.
 * Preferência "baloes" (padrão ligado) liga/desliga os balões.
 */
final class Balao {
    private static final int LARG = 380;        // dp
    private static final int MAX = 3;
    private static final long TEMPO = 6000;     // ms visível
    private static final long TEMPO_SAIDA = 2500; // ms restantes depois de tirar o mouse

    // ------------------------------------------------------------------ vidro que avisa o mouse
    static final class Vidro extends Fundo.Mica {
        Runnable entrou, saiu;
        Vidro(Context c, float raio, int tinta) { super(c, raio, tinta); }

        @Override
        protected boolean dispatchHoverEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_HOVER_ENTER || a == MotionEvent.ACTION_HOVER_MOVE) { if (entrou != null) entrou.run(); }
            else if (a == MotionEvent.ACTION_HOVER_EXIT) { if (saiu != null) saiu.run(); }
            return super.dispatchHoverEvent(e);
        }
    }

    private static final class Cartao {
        Vidro v;
        View conteudo;
        String chave;
        boolean respondendo, removido;
        Runnable fechar;
    }

    private static final List<Cartao> pilha = new ArrayList<>();
    private static LinearLayout caixa;
    private static WindowManager.LayoutParams caixaLp;
    private static Desk dono;

    // resposta avulsa (aberta a partir da central)
    private static Vidro resView;
    private static Desk resDono;

    // ------------------------------------------------------------------ utilidades
    static boolean leve(Desk d) {
        try { return Settings.Global.getInt(d.getContentResolver(), "xerife_desk_leve", 0) == 1; } catch (Exception e) { return false; }
    }

    private static CharSequence titulo(Notification n) {
        return n.extras == null ? null : n.extras.getCharSequence(Notification.EXTRA_TITLE);
    }

    private static CharSequence texto(Notification n, boolean longo) {
        if (n.extras == null) return null;
        CharSequence t = longo ? n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) : null;
        if (t == null) t = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        return t;
    }

    /** Ação com campo de texto livre (WhatsApp, Telegram...). */
    static Notification.Action acaoResposta(Notification n) {
        if (n.actions == null) return null;
        for (Notification.Action a : n.actions) {
            if (a == null || a.actionIntent == null) continue;
            RemoteInput[] ris = a.getRemoteInputs();
            if (ris == null) continue;
            for (RemoteInput ri : ris) if (ri.getAllowFreeFormInput()) return a;
        }
        return null;
    }

    private static Drawable iconeDe(Desk d, StatusBarNotification s, boolean grande) {
        Notification n = s.getNotification();
        Drawable ic = null;
        if (grande) try { if (n.getLargeIcon() != null) ic = n.getLargeIcon().loadDrawable(d); } catch (Exception ignored) {}
        if (ic == null) {
            Apps.App a = Apps.porPacote.get(s.getPackageName());
            if (a != null && a.icone != null) {
                Drawable.ConstantState cs = a.icone.getConstantState();
                ic = cs != null ? cs.newDrawable().mutate() : a.icone;
            }
        }
        return ic;
    }

    private static String nomeApp(StatusBarNotification s) {
        Apps.App a = Apps.porPacote.get(s.getPackageName());
        return a != null ? a.nome : s.getPackageName();
    }

    /** Abre a intenção na tela externa, na janela padrão. */
    static void abrir(Desk d, PendingIntent pi) {
        if (pi == null) return;
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(d.tela());
            o.setLaunchBounds(d.limitesPara(Desk.J_AUTO));
            pi.send(d, 0, null, null, null, null, o.toBundle());
        } catch (Exception ignored) {}
    }

    private static boolean podeMostrar(Desk d, StatusBarNotification s) {
        if (!Apps.prefs(d).getBoolean("baloes", true)) return false;
        Notification n = s.getNotification();
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return false;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return false;
        if (s.getPackageName().equals(d.getPackageName())) return false;
        if (titulo(n) == null) return false;
        if (s.getPackageName().equals("android") && !s.isClearable()) return false;
        try {
            NotificationManager nm = (NotificationManager) d.getSystemService(Context.NOTIFICATION_SERVICE);
            int f = nm.getCurrentInterruptionFilter();
            if (f > NotificationManager.INTERRUPTION_FILTER_ALL) return false;   // Não perturbe
        } catch (Exception ignored) {}
        return true;
    }

    // ------------------------------------------------------------------ janela dos balões
    private static void garantirJanela(Desk d) {
        if (caixa != null && dono == d) return;
        destruirJanela();
        dono = d;
        caixa = new LinearLayout(d.oc);
        caixa.setOrientation(LinearLayout.VERTICAL);
        WindowManager.LayoutParams lp = d.params(Ui.dp(LARG), -2, Gravity.BOTTOM | Gravity.END, false, true);
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        lp.x = Ui.dp(12);
        lp.y = d.barraH + Ui.dp(12);
        caixaLp = lp;
        try { d.wm.addView(caixa, lp); } catch (Exception e) { caixa = null; dono = null; }
    }

    private static void destruirJanela() {
        if (caixa != null && dono != null) try { dono.wm.removeView(caixa); } catch (Exception ignored) {}
        caixa = null; caixaLp = null; dono = null;
        pilha.clear();
    }

    /** Tira tudo (chame no onDestroy do Desk). */
    static void limpar() {
        for (Cartao c : new ArrayList<>(pilha)) if (dono != null) dono.h.removeCallbacks(c.fechar);
        destruirJanela();
        fecharResposta();
    }

    private static void atualizarFoco() {
        if (caixa == null || dono == null || caixaLp == null) return;
        boolean algum = false;
        for (Cartao c : pilha) if (c.respondendo) algum = true;
        int f = caixaLp.flags;
        if (algum) f &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE; else f |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (f != caixaLp.flags) {
            caixaLp.flags = f;
            try { dono.wm.updateViewLayout(caixa, caixaLp); } catch (Exception ignored) {}
        }
    }

    // ------------------------------------------------------------------ API: mostrar
    /** Pode ser chamado de qualquer thread. */
    static void mostrar(final Desk d, final StatusBarNotification s) {
        if (d == null || s == null) return;
        d.h.post(new Runnable() { public void run() { mostrarUi(d, s); } });
    }

    private static void mostrarUi(final Desk d, final StatusBarNotification s) {
        try {
            if (!podeMostrar(d, s) || !d.podeCamada()) return;
            garantirJanela(d);
            if (caixa == null) return;
            // mesma conversa que já está na pilha: troca o cartão
            for (Cartao x : new ArrayList<>(pilha)) if (x.chave.equals(s.getKey())) remover(x, false);
            final Cartao c = novoCartao(d, s);
            pilha.add(c);
            caixa.addView(c.v, Ui.lp(-1, -2, 0, Ui.dp(8), 0, 0));
            while (pilha.size() > MAX) remover(pilha.get(0), false);
            if (!leve(d)) {
                c.v.setAlpha(0f);
                c.v.setTranslationX(Ui.dp(48));
                c.v.animate().alpha(1f).translationX(0).setDuration(200).start();
            }
            agendar(d, c, TEMPO);
        } catch (Exception ignored) {}
    }

    private static void agendar(Desk d, Cartao c, long ms) {
        d.h.removeCallbacks(c.fechar);
        if (!c.respondendo && !c.removido) d.h.postDelayed(c.fechar, ms);
    }

    private static void remover(final Cartao c, boolean animar) {
        if (c.removido) return;
        c.removido = true;
        final Desk d = dono;
        if (d != null) d.h.removeCallbacks(c.fechar);
        pilha.remove(c);
        atualizarFoco();
        final Runnable tirar = new Runnable() { public void run() {
            if (caixa != null) {
                caixa.removeView(c.v);
                if (caixa.getChildCount() == 0) destruirJanela();
            }
        } };
        if (animar && d != null && !leve(d)) {
            c.v.animate().alpha(0f).translationX(Ui.dp(48)).setDuration(170).withEndAction(tirar).start();
        } else tirar.run();
    }

    // ------------------------------------------------------------------ cartão do balão
    private static Cartao novoCartao(final Desk d, final StatusBarNotification s) {
        final Cartao c = new Cartao();
        c.chave = s.getKey();
        c.v = new Vidro(d.oc, 16, 0xD9141520);
        c.fechar = new Runnable() { public void run() { remover(c, true); } };
        c.v.entrou = new Runnable() { public void run() { d.h.removeCallbacks(c.fechar); } };
        c.v.saiu = new Runnable() { public void run() { agendar(d, c, TEMPO_SAIDA); } };
        c.conteudo = montarBalao(d, s, c);
        c.v.addView(c.conteudo);
        return c;
    }

    private static View montarBalao(final Desk d, final StatusBarNotification s, final Cartao c) {
        final Notification n = s.getNotification();
        LinearLayout col = Ui.coluna(d.oc);
        col.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(10), Ui.dp(12));

        LinearLayout topo = Ui.linha(d.oc);
        ImageView im = new ImageView(d.oc);
        im.setImageDrawable(iconeDe(d, s, false));
        im.setClipToOutline(true);
        im.setBackground(Ui.caixa(0x00000000, 6));
        topo.addView(im, Ui.lp(Ui.dp(20), Ui.dp(20)));
        TextView nome = Ui.texto(d.oc, nomeApp(s), 11, 0xBBFFFFFF, false);
        nome.setSingleLine(true);
        nome.setEllipsize(TextUtils.TruncateAt.END);
        topo.addView(nome, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(8); }});
        Icone x = new Icone(d.oc, Icone.FECHAR);
        x.cor(0xBBFFFFFF);
        x.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        x.setBackground(Ui.realce(12));
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View z) { remover(c, true); } });
        topo.addView(x, Ui.lp(Ui.dp(26), Ui.dp(26)));
        col.addView(topo);

        LinearLayout corpo = Ui.coluna(d.oc);
        CharSequence ti = titulo(n);
        TextView tt = Ui.texto(d.oc, ti == null ? "" : ti.toString(), 13, 0xFFFFFFFF, true);
        tt.setSingleLine(true);
        tt.setEllipsize(TextUtils.TruncateAt.END);
        corpo.addView(tt, Ui.lp(-1, -2, 0, Ui.dp(4), 0, 0));
        CharSequence te = texto(n, false);
        if (te != null && te.length() > 0) {
            TextView tb = Ui.texto(d.oc, te.toString(), 12, 0xDDFFFFFF, false);
            tb.setMaxLines(2);
            tb.setEllipsize(TextUtils.TruncateAt.END);
            tb.setLineSpacing(Ui.dp(2), 1f);
            corpo.addView(tb, Ui.lp(-1, -2, 0, Ui.dp(3), 0, 0));
        }
        corpo.setBackground(Ui.realce(8));
        corpo.setOnClickListener(new View.OnClickListener() {
            public void onClick(View z) {
                abrir(d, n.contentIntent);
                if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) Avisos.apagar(s);
                remover(c, true);
            }
        });
        col.addView(corpo, Ui.lp(-1, -2, 0, Ui.dp(4), Ui.dp(4), 0));

        // botões das ações
        if (n.actions != null && n.actions.length > 0) {
            LinearLayout bt = Ui.linha(d.oc);
            Notification.Action resp = acaoResposta(n);
            int qtd = 0;
            for (final Notification.Action a : n.actions) {
                if (a == null || a.actionIntent == null || qtd >= 3) continue;
                final boolean ehResp = a == resp;
                CharSequence rot = ehResp ? "Responder" : a.title;
                if (rot == null || rot.length() == 0) continue;
                TextView b = Ui.texto(d.oc, rot.toString(), 12, ehResp ? 0xFFFFFFFF : 0xFFE6E6F0, true);
                b.setSingleLine(true);
                b.setEllipsize(TextUtils.TruncateAt.END);
                b.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
                b.setBackground(Ui.caixa(ehResp ? Ui.alfa(d.destaque(), 0xB0) : 0x26FFFFFF, 12));
                b.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View z) {
                        if (ehResp) { responderNoBalao(d, s, a, c); return; }
                        abrir(d, a.actionIntent);
                        remover(c, true);
                    }
                });
                bt.addView(b, Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
                qtd++;
            }
            if (qtd > 0) col.addView(bt, Ui.lp(-1, -2, 0, Ui.dp(8), 0, 0));
        }
        return col;
    }

    // ------------------------------------------------------------------ responder (8b)
    private static void responderNoBalao(final Desk d, final StatusBarNotification s, Notification.Action a, final Cartao c) {
        c.respondendo = true;
        d.h.removeCallbacks(c.fechar);
        c.v.removeAllViews();
        c.v.addView(campoResposta(d, s, a,
                new Runnable() { public void run() {   // cancelar: volta ao cartão
                    c.respondendo = false;
                    c.v.removeAllViews();
                    c.v.addView(c.conteudo);
                    atualizarFoco();
                    agendar(d, c, TEMPO);
                } },
                new Runnable() { public void run() { c.respondendo = false; remover(c, true); } }));
        atualizarFoco();
    }

    /** Campo de texto + enviar. aoCancelar: X; aoEnviar: depois de mostrar "Enviado". */
    private static LinearLayout campoResposta(final Desk d, final StatusBarNotification s, final Notification.Action a,
                                              final Runnable aoCancelar, final Runnable aoEnviar) {
        final LinearLayout col = Ui.coluna(d.oc);
        col.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(10), Ui.dp(12));
        LinearLayout topo = Ui.linha(d.oc);
        CharSequence ti = titulo(s.getNotification());
        TextView lab = Ui.texto(d.oc, "Responder a " + (ti == null ? nomeApp(s) : ti), 12, 0xCCFFFFFF, true);
        lab.setSingleLine(true);
        lab.setEllipsize(TextUtils.TruncateAt.END);
        topo.addView(lab, new LinearLayout.LayoutParams(0, -2, 1));
        Icone x = new Icone(d.oc, Icone.FECHAR);
        x.cor(0xBBFFFFFF);
        x.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        x.setBackground(Ui.realce(12));
        x.setOnClickListener(new View.OnClickListener() { public void onClick(View z) { esconderTeclado(d, col); aoCancelar.run(); } });
        topo.addView(x, Ui.lp(Ui.dp(26), Ui.dp(26)));
        col.addView(topo);

        LinearLayout linha = Ui.linha(d.oc);
        final EditText et = new EditText(d.oc);
        et.setHint("Escreva a resposta");
        et.setHintTextColor(0x88FFFFFF);
        et.setTextColor(0xFFFFFFFF);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(13));
        et.setBackground(Ui.caixa(0x26FFFFFF, 12));
        et.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        et.setImeOptions(EditorInfo.IME_ACTION_SEND);
        et.setMaxLines(3);
        linha.addView(et, new LinearLayout.LayoutParams(0, -2, 1));
        TextView env = Ui.texto(d.oc, "Enviar", 12, 0xFFFFFFFF, true);
        env.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        env.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0xD0), 12));
        linha.addView(env, Ui.lp(-2, -2, Ui.dp(8), 0, 0, 0));
        col.addView(linha, Ui.lp(-1, -2, 0, Ui.dp(8), Ui.dp(4), 0));

        final Runnable enviar = new Runnable() { public void run() {
            String t = et.getText().toString().trim();
            if (t.length() == 0) return;
            boolean ok = enviarResposta(d, a, t);
            esconderTeclado(d, col);
            col.removeAllViews();
            TextView r = Ui.texto(d.oc, ok ? "Enviado" : "Não foi possível enviar", 14, ok ? 0xFFFFFFFF : 0xFFFF8A8A, true);
            r.setGravity(Gravity.CENTER);
            r.setPadding(0, Ui.dp(14), 0, Ui.dp(14));
            col.addView(r, Ui.lp(-1, -2));
            d.h.postDelayed(aoEnviar, 1300);
        } };
        env.setOnClickListener(new View.OnClickListener() { public void onClick(View z) { enviar.run(); } });
        et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) { enviar.run(); return true; }
        });
        et.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int code, KeyEvent ev) {
                if (code == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN && !ev.isShiftPressed()) { enviar.run(); return true; }
                return false;
            }
        });
        // foco só depois que a janela virar focável
        d.h.postDelayed(new Runnable() { public void run() {
            try {
                et.requestFocus();
                InputMethodManager imm = (InputMethodManager) d.oc.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(et, 0);
            } catch (Exception ignored) {}
        } }, 150);
        return col;
    }

    private static void esconderTeclado(Desk d, View v) {
        try {
            InputMethodManager imm = (InputMethodManager) d.oc.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignored) {}
    }

    private static boolean enviarResposta(Desk d, Notification.Action a, String texto) {
        try {
            RemoteInput[] ris = a.getRemoteInputs();
            Intent i = new Intent();
            Bundle b = new Bundle();
            for (RemoteInput ri : ris) b.putCharSequence(ri.getResultKey(), texto);
            RemoteInput.addResultsToIntent(ris, i, b);
            if (Build.VERSION.SDK_INT >= 28) RemoteInput.setResultsSource(i, RemoteInput.SOURCE_FREE_FORM_INPUT);
            a.actionIntent.send(d, 0, i);
            return true;
        } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ resposta avulsa (usada pela central)
    private static void fecharResposta() {
        if (resView != null && resDono != null) {
            esconderTeclado(resDono, resView);
            try { resDono.wm.removeView(resView); } catch (Exception ignored) {}
        }
        resView = null; resDono = null;
    }

    /** Janela de resposta ao lado esquerdo do painel de notificações (400 dp + margens). */
    static void responderAvulso(final Desk d, StatusBarNotification s, Notification.Action a) {
        fecharResposta();
        resDono = d;
        resView = new Vidro(d.oc, 16, 0xE6141520);
        Runnable fim = new Runnable() { public void run() { fecharResposta(); } };
        resView.addView(campoResposta(d, s, a, fim, fim));
        WindowManager.LayoutParams lp = d.params(Ui.dp(LARG), -2, Gravity.BOTTOM | Gravity.END, true, true);
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        lp.x = Ui.dp(12 + 400 + 12);
        lp.y = d.barraH + Ui.dp(12);
        try { d.wm.addView(resView, lp); } catch (Exception e) { resView = null; resDono = null; }
    }

    // ------------------------------------------------------------------ central agrupada (8c)
    private static final Set<String> recolhidos = new HashSet<>();
    private static final Set<String> expandidos = new HashSet<>();

    /** Conteúdo completo da central (título, Limpar tudo, data e a lista por app), já com margens internas. */
    static View central(final Desk d) {
        final Context oc = d.oc;
        LinearLayout c = Ui.coluna(oc);
        c.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(14));
        LinearLayout cab = Ui.linha(oc);
        cab.addView(Ui.texto(oc, "Notificações", 17, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView limpar = Ui.texto(oc, "Limpar tudo", 12, 0xFFFFFFFF, true);
        limpar.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        limpar.setBackground(Ui.caixa(0x26FFFFFF, 12));
        limpar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Avisos.apagarTudo(); } });
        cab.addView(limpar);
        c.addView(cab);
        String dt = new SimpleDateFormat("EEEE, d 'de' MMMM", new Locale("pt", "BR")).format(new java.util.Date());
        c.addView(Ui.texto(oc, dt.substring(0, 1).toUpperCase() + dt.substring(1), 12, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(12)));

        ScrollView sv = new ScrollView(oc);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout lista = Ui.coluna(oc);
        sv.addView(lista);
        c.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        if (Avisos.ativo == null) {
            lista.addView(Ui.texto(oc, "O acesso às notificações está desligado. O atalho do PC liga sozinho; ou ative em Ajustes > Notificações > Acesso a notificações > Xerife Desk.",
                    13, 0xCCFFFFFF, false));
        } else {
            preencher(d, lista);
        }
        return c;
    }

    private static void preencher(final Desk d, final LinearLayout lista) {
        Context oc = d.oc;
        lista.removeAllViews();
        List<StatusBarNotification> todas = Avisos.lista();
        if (todas.isEmpty()) {
            TextView t = Ui.texto(oc, "Tudo em dia. Nenhuma notificação.", 14, 0xAAFFFFFF, false);
            t.setGravity(Gravity.CENTER);
            lista.addView(t, Ui.lp(-1, Ui.dp(120)));
            return;
        }
        Map<String, List<StatusBarNotification>> grupos = new LinkedHashMap<>();
        for (StatusBarNotification s : todas) {
            List<StatusBarNotification> g = grupos.get(s.getPackageName());
            if (g == null) { g = new ArrayList<>(); grupos.put(s.getPackageName(), g); }
            g.add(s);
        }
        for (Map.Entry<String, List<StatusBarNotification>> en : grupos.entrySet())
            lista.addView(grupo(d, lista, en.getKey(), en.getValue()), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(12)));
    }

    private static View grupo(final Desk d, final LinearLayout lista, final String pacote, final List<StatusBarNotification> itens) {
        final Context oc = d.oc;
        LinearLayout g = Ui.coluna(oc);
        final boolean fechado = recolhidos.contains(pacote);

        LinearLayout cab = Ui.linha(oc);
        cab.setPadding(Ui.dp(4), Ui.dp(2), 0, Ui.dp(6));
        ImageView im = new ImageView(oc);
        im.setImageDrawable(iconeDe(d, itens.get(0), false));
        im.setClipToOutline(true);
        im.setBackground(Ui.caixa(0x00000000, 6));
        cab.addView(im, Ui.lp(Ui.dp(22), Ui.dp(22)));
        TextView nome = Ui.texto(oc, nomeApp(itens.get(0)), 13, 0xFFFFFFFF, true);
        nome.setSingleLine(true);
        nome.setEllipsize(TextUtils.TruncateAt.END);
        cab.addView(nome, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(8); }});
        TextView cont = Ui.texto(oc, String.valueOf(itens.size()), 11, 0xFFFFFFFF, true);
        cont.setGravity(Gravity.CENTER);
        cont.setPadding(Ui.dp(8), Ui.dp(2), Ui.dp(8), Ui.dp(2));
        cont.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0xB0), 10));
        cab.addView(cont, Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
        TextView limp = Ui.texto(oc, "Limpar", 11, 0xFFE6E6F0, true);
        limp.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(8), Ui.dp(4));
        limp.setBackground(Ui.caixa(0x26FFFFFF, 10));
        limp.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            for (StatusBarNotification s : itens) if (s.isClearable()) Avisos.apagar(s);
        } });
        cab.addView(limp, Ui.lp(-2, -2, 0, 0, Ui.dp(6), 0));
        TextView rec = Ui.texto(oc, fechado ? "Expandir" : "Recolher", 11, 0xFFE6E6F0, true);
        rec.setPadding(Ui.dp(8), Ui.dp(4), Ui.dp(8), Ui.dp(4));
        rec.setBackground(Ui.caixa(0x26FFFFFF, 10));
        rec.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            if (!recolhidos.remove(pacote)) recolhidos.add(pacote);
            preencher(d, lista);
        } });
        cab.addView(rec);
        g.addView(cab);

        if (!fechado) {
            boolean tudo = expandidos.contains(pacote);
            int mostrar = tudo ? itens.size() : Math.min(3, itens.size());
            for (int i = 0; i < mostrar; i++) g.addView(cartaoCentral(d, itens.get(i)), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(6)));
            if (itens.size() > mostrar) {
                TextView mais = Ui.texto(oc, "mais " + (itens.size() - mostrar), 12, 0xFFE6E6F0, true);
                mais.setGravity(Gravity.CENTER);
                mais.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
                mais.setBackground(Ui.caixa(0x14FFFFFF, 12));
                mais.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { expandidos.add(pacote); preencher(d, lista); } });
                g.addView(mais, Ui.lp(-1, -2));
            } else if (tudo && itens.size() > 3) {
                TextView menos = Ui.texto(oc, "mostrar menos", 12, 0xFFE6E6F0, true);
                menos.setGravity(Gravity.CENTER);
                menos.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
                menos.setBackground(Ui.caixa(0x14FFFFFF, 12));
                menos.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { expandidos.remove(pacote); preencher(d, lista); } });
                g.addView(menos, Ui.lp(-1, -2));
            }
        }
        return g;
    }

    private static View cartaoCentral(final Desk d, final StatusBarNotification s) {
        final Context oc = d.oc;
        final Notification n = s.getNotification();
        LinearLayout v = Ui.linha(oc);
        v.setGravity(Gravity.TOP);
        v.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(8), Ui.dp(10));
        v.setBackground(Ui.caixa(0x1AFFFFFF, 14));
        ImageView im = new ImageView(oc);
        im.setImageDrawable(iconeDe(d, s, true));
        im.setClipToOutline(true);
        im.setBackground(Ui.caixa(0x00000000, 10));
        v.addView(im, Ui.lp(Ui.dp(32), Ui.dp(32)));

        LinearLayout tx = Ui.coluna(oc);
        CharSequence quando = DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        tx.addView(Ui.texto(oc, String.valueOf(quando), 11, 0x99FFFFFF, false));
        CharSequence ti = titulo(n);
        tx.addView(Ui.texto(oc, ti == null ? "" : ti.toString(), 13, 0xFFFFFFFF, true), Ui.lp(-2, -2, 0, Ui.dp(3), 0, 0));
        CharSequence te = texto(n, true);
        if (te != null && te.length() > 0) {
            TextView tb = Ui.texto(oc, te.toString(), 12, 0xDDFFFFFF, false);
            tb.setMaxLines(3);
            tb.setEllipsize(TextUtils.TruncateAt.END);
            tb.setLineSpacing(Ui.dp(2), 1f);
            tx.addView(tb, Ui.lp(-2, -2, 0, Ui.dp(3), 0, 0));
        }
        final Notification.Action resp = acaoResposta(n);
        if (resp != null) {
            TextView b = Ui.texto(oc, "Responder", 12, 0xFFFFFFFF, true);
            b.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
            b.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0xB0), 12));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View z) { responderAvulso(d, s, resp); } });
            tx.addView(b, Ui.lp(-2, -2, 0, Ui.dp(8), 0, 0));
        }
        v.addView(tx, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(12); }});
        if (s.isClearable()) {
            Icone x = new Icone(oc, Icone.FECHAR);
            x.cor(0x99FFFFFF);
            x.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            x.setBackground(Ui.realce(12));
            x.setOnClickListener(new View.OnClickListener() { public void onClick(View z) { Avisos.apagar(s); } });
            v.addView(x, Ui.lp(Ui.dp(26), Ui.dp(26)));
        }
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View z) {
                abrir(d, n.contentIntent);
                if ((n.flags & Notification.FLAG_AUTO_CANCEL) != 0) Avisos.apagar(s);
                d.fecharPainel();
            }
        });
        return v;
    }

    private Balao() {}
}
