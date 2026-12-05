package br.com.xerifetech.desk;

import android.app.ActivityOptions;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.FileObserver;
import android.os.StrictMode;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

import org.json.JSONObject;

/** Pequenos extras: Desk sozinho em tela sem fio, arquivo recebido do PC, aviso de versão e teclado ABNT2. */
final class Extras {
    private static final Handler principal = new Handler(Looper.getMainLooper());

    // ---------------------------------------------------------------- 9g: tela sem fio / HDMI
    private static DisplayManager dmVigia;
    private static boolean vigiando;

    /** Quando surge uma tela sem fio/HDMI, abre o Desk nela (pref "auto_tela_externa", padrão ligado). */
    static void vigiarTelas(final Context c) {
        if (vigiando) return;
        vigiando = true;
        final Context app = c.getApplicationContext();
        dmVigia = (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
        dmVigia.registerDisplayListener(new DisplayManager.DisplayListener() {
            public void onDisplayAdded(final int id) {
                if (!Apps.prefs(app).getBoolean("auto_tela_externa", true)) return;
                principal.postDelayed(new Runnable() { public void run() { abrirNaTela(app, id); } }, 1500);
            }
            public void onDisplayRemoved(int id) {}
            public void onDisplayChanged(int id) {}
        }, principal);
    }

    private static void abrirNaTela(Context app, int id) {
        try {
            if (id == Display.DEFAULT_DISPLAY) return;
            Display d = dmVigia.getDisplay(id);
            if (d == null) return;
            if ((d.getFlags() & Display.FLAG_PRIVATE) != 0) return;
            String nome = String.valueOf(d.getName()).toLowerCase(Locale.ROOT);
            if (nome.contains("scrcpy") || nome.contains("overlay") || nome.contains("virtual")) return;
            boolean semFio = nome.contains("wifi") || nome.contains("wi-fi") || nome.contains("miracast") || nome.contains("wireless")
                    || nome.contains("cast") || nome.contains("hdmi") || nome.contains("sem fio") || nome.contains("display port")
                    || nome.contains("displayport") || nome.contains("external") || nome.contains("externa");
            if (!semFio) return;
            if (Desk.atual != null) return;    // já há um Desk aberto (por exemplo, aberto pelo PC)
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setLaunchDisplayId(id);
            app.startActivity(new Intent(app, Desk.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
        } catch (Throwable t) {
            android.util.Log.e("XerifeDesk", "auto tela externa", t);
        }
    }

    // ---------------------------------------------------------------- 7f: arquivo que chegou do PC
    private static FileObserver observador;
    private static String ultimoNome = "";
    private static long ultimoMomento;
    private static View painelAtual;
    private static Desk painelDono;

    static void vigiarDownloads(final Desk d) {
        if (observador != null) observador.stopWatching();
        final File pasta = new File("/sdcard/Download");
        observador = new FileObserver(pasta, FileObserver.CLOSE_WRITE | FileObserver.MOVED_TO) {
            @Override
            public void onEvent(int evento, final String nome) {
                if (nome == null || nome.startsWith(".") || nome.endsWith(".tmp") || nome.endsWith(".crdownload")
                        || nome.endsWith(".part") || nome.endsWith(".pending")) return;
                long agora = System.currentTimeMillis();
                if (nome.equals(ultimoNome) && agora - ultimoMomento < 2500) return;
                ultimoNome = nome;
                ultimoMomento = agora;
                d.h.post(new Runnable() { public void run() { chegou(d, new File(pasta, nome)); } });
            }
        };
        observador.startWatching();
    }

    private static void chegou(final Desk d, final File f) {
        if (Desk.atual != d) return;
        boolean apk = f.getName().toLowerCase(Locale.ROOT).endsWith(".apk");
        painel(d, "Recebido do PC: " + f.getName(), apk ? "Instalar" : null, apk ? new Runnable() {
            public void run() {
                try {
                    StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build());
                    Intent i = new Intent(Intent.ACTION_VIEW);
                    i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    d.iniciar(i, d.limitesPara(Desk.J_JANELA));
                } catch (Throwable t) { d.aviso("Não deu para instalar: " + t.getMessage()); }
            }
        } : null, "Abrir pasta", new Runnable() {
            public void run() { d.iniciar(new Intent(d, Explorador.class).putExtra("pasta", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getPath()), d.limitesPara(Desk.J_JANELA)); }
        }, 9000);
    }

    // ---------------------------------------------------------------- aviso com botões (janela sobreposta clicável)
    static void painel(final Desk d, String texto, String rot1, final Runnable a1, String rot2, final Runnable a2, long ms) {
        if (!d.podeCamada()) { d.aviso(texto); return; }
        fecharPainel();
        LinearLayout l = Ui.linha(d.oc);
        l.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(10), Ui.dp(10));
        l.setBackground(Ui.caixa(0xF0181A24, 20, Ui.alfa(d.destaque(), 0x88)));
        TextView t = Ui.texto(d.oc, texto, 14, 0xFFFFFFFF, true);
        t.setMaxWidth(Math.max(Ui.dp(260), d.W / 3));
        l.addView(t, Ui.lp(-2, -2, 0, 0, Ui.dp(12), 0));
        if (rot1 != null && a1 != null) l.addView(botaoPainel(d, rot1, a1), Ui.lp(-2, -2, 0, 0, Ui.dp(6), 0));
        if (rot2 != null && a2 != null) l.addView(botaoPainel(d, rot2, a2), Ui.lp(-2, -2, 0, 0, Ui.dp(6), 0));
        l.addView(botaoPainelSimples(d, "✕", new Runnable() { public void run() {} }));
        WindowManager.LayoutParams lp = d.params(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, false, true);
        lp.y = d.barraH + Ui.dp(18);
        try { d.wm.addView(l, lp); } catch (Exception e) { return; }
        painelAtual = l;
        painelDono = d;
        final View este = l;
        d.h.postDelayed(new Runnable() { public void run() { if (painelAtual == este) fecharPainel(); } }, ms);
    }

    private static View botaoPainel(final Desk d, String rot, final Runnable acao) {
        TextView b = Ui.texto(d.oc, rot, 13, 0xFFFFFFFF, true);
        b.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        b.setBackground(Ui.caixa(Ui.alfa(d.destaque(), 0xCC), 14));
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fecharPainel(); try { acao.run(); } catch (Throwable t) { android.util.Log.e("XerifeDesk", "painel", t); } }
        });
        return b;
    }

    private static View botaoPainelSimples(Desk d, String rot, final Runnable acao) {
        TextView b = Ui.texto(d.oc, rot, 14, 0xCCFFFFFF, true);
        b.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        b.setBackground(Ui.realce(12));
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharPainel(); } });
        return b;
    }

    static void fecharPainel() {
        if (painelAtual != null && painelDono != null) painelDono.tirar(painelAtual);
        painelAtual = null;
    }

    // ---------------------------------------------------------------- 9d: aviso de versão nova
    private static final String URL_VERSAO = "https://raw.githubusercontent.com/XerifeTech-code/xerife-desk-android/main/versao.json";

    static void conferirVersao(final Desk d) {
        final android.content.SharedPreferences p = Apps.prefs(d);
        long agora = System.currentTimeMillis();
        if (agora - p.getLong("versao_conferida", 0) < 24L * 3600 * 1000) return;
        new Thread(new Runnable() {
            public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(URL_VERSAO).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(8000);
                    if (c.getResponseCode() != 200) { c.disconnect(); return; }
                    InputStream in = c.getInputStream();
                    BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String l;
                    while ((l = r.readLine()) != null && sb.length() < 20000) sb.append(l).append('\n');
                    c.disconnect();
                    final JSONObject j = new JSONObject(sb.toString());
                    p.edit().putLong("versao_conferida", System.currentTimeMillis()).apply();
                    int nova = j.optInt("versionCode", 0);
                    int atual = (int) d.getPackageManager().getPackageInfo(d.getPackageName(), 0).getLongVersionCode();
                    if (nova <= atual) return;
                    final String versao = j.optString("versao", "");
                    final String novidades = j.optString("novidades", "");
                    final String link = j.optString("link", "");
                    d.h.post(new Runnable() {
                        public void run() {
                            if (Desk.atual != d) return;
                            Runnable baixar = null;
                            final Uri u = Uri.parse(link);
                            if (link.startsWith("https://") || link.startsWith("http://")) baixar = new Runnable() {
                                public void run() { d.iniciar(new Intent(Intent.ACTION_VIEW, u), d.limitesPara(Desk.J_JANELA)); }
                            };
                            String tx = "Versão nova do Desk" + (versao.isEmpty() ? "" : " (" + versao + ")")
                                    + (novidades.isEmpty() ? "" : ": " + novidades);
                            painel(d, tx, baixar != null ? "Baixar" : null, baixar, null, null, 15000);
                        }
                    });
                } catch (Throwable ignored) { /* sem internet, 404 ou JSON ruim: em silêncio */ }
            }
        }, "desk-versao").start();
    }

    // ---------------------------------------------------------------- 9c: teclado ABNT2
    private static boolean vigiaBr, enviadoBr;

    /** Manda LAYOUT_BR ao motor cada vez que ele liga (pref "layout_br", padrão ligado). */
    static void tecladoBr() {
        if (vigiaBr) return;
        vigiaBr = true;
        principal.post(new Runnable() {
            public void run() {
                if (MotorCliente.ligado()) {
                    if (!enviadoBr && Desk.atual != null && Apps.prefs(Desk.atual).getBoolean("layout_br", true)) {
                        MotorCliente.mandar("LAYOUT_BR");
                        enviadoBr = true;
                    }
                } else enviadoBr = false;
                principal.postDelayed(this, 2000);
            }
        });
    }

    private Extras() {}
}
