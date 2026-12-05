package br.com.xerifetech.desk;

import android.Manifest;
import android.app.ActivityManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.ExifInterface;
import android.net.Uri;
import android.net.TrafficStats;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Widgets livres da área de trabalho: cartões de vidro que se arrastam e guardam a posição.
 * Tipos: clima, notas, monitor, rede, agenda, fotos e "app:id" (widget real de app Android).
 */
final class Widgets {
    static final int HOST_ID = 4711;
    static final int REQ_CONFIG = 4711;
    static final String[] TIPOS = {"clima", "notas", "monitor", "rede", "agenda", "fotos"};
    static final String[] NOMES = {"Clima", "Nota rápida", "Monitor do sistema", "Rede", "Agenda", "Fotos"};
    static final String[] DESCS = {"Temperatura e previsão de 3 dias", "Bloco de notas na mesa", "CPU, memória e temperatura ao vivo",
            "Velocidade de download e upload", "Próximos compromissos", "Slideshow das fotos recentes"};
    static final int R_RAIO = 20;

    static AppWidgetHost host;
    static Area atual;
    static View janelaAberta;
    static int pendenteConfig = -1;
    private static final Locale BR = new Locale("pt", "BR");

    // ======================================================================
    // Preferências e utilidades
    // ======================================================================
    static SharedPreferences prefs(Context c) { return Apps.prefs(c); }

    static boolean leve(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), "xerife_desk_leve", 0) == 1; } catch (Exception e) { return false; }
    }

    static List<String> ativos(Context c) {
        List<String> r = new ArrayList<>();
        String s = prefs(c).getString("widgets_ativos", "");
        for (String p : s.split(",")) { p = p.trim(); if (!p.isEmpty() && !r.contains(p)) r.add(p); }
        return r;
    }

    static void salvarAtivos(Context c, List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(','); sb.append(s); }
        prefs(c).edit().putString("widgets_ativos", sb.toString()).apply();
    }

    static int tamanho(Context c, String tipo) { return Math.max(0, Math.min(2, prefs(c).getInt("wtam_" + tipo, 1))); }

    static float escala(int tam) { return tam == 0 ? 0.8f : tam == 2 ? 1.3f : 1f; }

    /** Tamanho do cartão em px, para o tamanho P/M/G. */
    static int[] dimensoes(Desk d, String tipo, int tam) {
        float w = 280, h = 190;
        switch (tipo) {
            case "clima": w = 280; h = 190; break;
            case "notas": w = 260; h = 190; break;
            case "monitor": w = 290; h = 200; break;
            case "rede": w = 270; h = 150; break;
            case "agenda": w = 290; h = 200; break;
            case "fotos": w = 300; h = 200; break;
            default:
                if (tipo.startsWith("app:")) {
                    w = 220; h = 130;
                    try {
                        AppWidgetProviderInfo i = AppWidgetManager.getInstance(d).getAppWidgetInfo(Integer.parseInt(tipo.substring(4)));
                        if (i != null) {
                            float den = d.getResources().getDisplayMetrics().density;
                            w = Math.max(100, Math.min(460, Math.max(i.minWidth, i.minResizeWidth) / den));
                            h = Math.max(70, Math.min(460, Math.max(i.minHeight, i.minResizeHeight) / den));
                        }
                    } catch (Exception ignored) {}
                }
        }
        float e = escala(tam);
        return new int[]{Ui.dp(w * e), Ui.dp(h * e)};
    }

    static String nomeDoTipo(Context c, String tipo) {
        for (int i = 0; i < TIPOS.length; i++) if (TIPOS[i].equals(tipo)) return NOMES[i];
        if (tipo.startsWith("app:")) {
            try {
                AppWidgetProviderInfo i = AppWidgetManager.getInstance(c).getAppWidgetInfo(Integer.parseInt(tipo.substring(4)));
                if (i != null) return String.valueOf(i.loadLabel(c.getPackageManager()));
            } catch (Exception ignored) {}
            return "Widget de app";
        }
        return tipo;
    }

    static String http(String u) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(10000);
        c.setRequestProperty("User-Agent", "XDesk-widgets/1.0");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            return sb.toString();
        } finally { c.disconnect(); }
    }

    static String fmtVel(double bps) {
        if (bps < 0) bps = 0;
        if (bps >= 1048576) return String.format(BR, "%.1f MB/s", bps / 1048576);
        if (bps >= 1024) return String.format(BR, "%.0f KB/s", bps / 1024);
        return String.format(BR, "%.0f B/s", bps);
    }

    // ======================================================================
    // Host de widgets de apps
    // ======================================================================
    static AppWidgetHost garantirHost(Context c) {
        if (host == null) host = new AppWidgetHost(c.getApplicationContext(), HOST_ID);
        return host;
    }

    static void iniciarHost(Context c) {
        try { garantirHost(c).startListening(); } catch (Exception ignored) {}
    }

    static void pararHost() {
        try { if (host != null) host.stopListening(); } catch (Exception ignored) {}
    }

    /** Lista própria de widgets de apps; ao escolher, vincula e adiciona na área. */
    static void escolherWidgetDeApp(final Desk d) {
        final AppWidgetManager mgr = AppWidgetManager.getInstance(d);
        List<AppWidgetProviderInfo> provs = new ArrayList<>();
        try { provs.addAll(mgr.getInstalledProviders()); } catch (Exception ignored) {}
        final PackageManager pm = d.getPackageManager();
        final int dpi = d.getResources().getDisplayMetrics().densityDpi;
        final java.util.Map<AppWidgetProviderInfo, String> nomes = new java.util.HashMap<>();
        for (AppWidgetProviderInfo i : provs) {
            String n;
            try { n = String.valueOf(i.loadLabel(pm)); } catch (Exception e) { n = i.provider.getShortClassName(); }
            nomes.put(i, n);
        }
        Collections.sort(provs, new Comparator<AppWidgetProviderInfo>() {
            public int compare(AppWidgetProviderInfo a, AppWidgetProviderInfo b) {
                return nomes.get(a).compareToIgnoreCase(nomes.get(b));
            }
        });
        Fundo.Mica m = new Fundo.Mica(d.oc, R_RAIO, 0xE6141520);
        LinearLayout c = Ui.coluna(d.oc);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(12));
        m.addView(c);
        c.addView(Ui.texto(d.oc, "Widgets de apps", 16, 0xFFFFFFFF, true));
        c.addView(Ui.texto(d.oc, provs.isEmpty() ? "Nenhum widget de app instalado." : "Escolha um para pôr na área de trabalho.", 12, 0x99FFFFFF, false),
                Ui.lp(-1, -2, 0, Ui.dp(2), 0, Ui.dp(10)));
        LinearLayout lista = Ui.coluna(d.oc);
        ScrollView sv = new ScrollView(d.oc);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(lista);
        c.addView(sv, Ui.lp(-1, 0, 0, 0, 0, 0));
        ((LinearLayout.LayoutParams) sv.getLayoutParams()).weight = 1;
        final List<ImageView> prevs = new ArrayList<>();
        final List<AppWidgetProviderInfo> prevInfo = new ArrayList<>();
        for (final AppWidgetProviderInfo info : provs) {
            LinearLayout l = Ui.linha(d.oc);
            l.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            l.setBackground(Ui.realce(12));
            ImageView ic = new ImageView(d.oc);
            try { Drawable dr = info.loadIcon(d, dpi); ic.setImageDrawable(dr); } catch (Exception ignored) {}
            l.addView(ic, Ui.lp(Ui.dp(36), Ui.dp(36)));
            LinearLayout tx = Ui.coluna(d.oc);
            TextView n = Ui.texto(d.oc, nomes.get(info), 13, 0xFFFFFFFF, true);
            n.setSingleLine(true); n.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(n);
            String app = info.provider.getPackageName();
            try { app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(app, 0))); } catch (Exception ignored) {}
            float den = d.getResources().getDisplayMetrics().density;
            TextView s = Ui.texto(d.oc, app + "  ·  " + Math.round(info.minWidth / den) + "×" + Math.round(info.minHeight / den) + " dp", 11, 0x99FFFFFF, false);
            s.setSingleLine(true); s.setEllipsize(TextUtils.TruncateAt.END);
            tx.addView(s, Ui.lp(-1, -2, 0, Ui.dp(2), 0, 0));
            LinearLayout.LayoutParams pt = new LinearLayout.LayoutParams(0, -2, 1);
            pt.leftMargin = Ui.dp(12);
            l.addView(tx, pt);
            ImageView pv = new ImageView(d.oc);
            pv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            l.addView(pv, Ui.lp(Ui.dp(96), Ui.dp(60)));
            prevs.add(pv); prevInfo.add(info);
            l.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.fecharPainel(); vincular(d, info); } });
            lista.addView(l, Ui.lp(-1, -2));
        }
        // prévias carregam em segundo plano (podem ser pesadas)
        new Thread(new Runnable() {
            public void run() {
                for (int i = 0; i < prevs.size(); i++) {
                    final ImageView pv = prevs.get(i);
                    if (!pv.isAttachedToWindow() && i > 3) break;
                    try {
                        final Drawable dr = prevInfo.get(i).loadPreviewImage(d, dpi);
                        if (dr != null) pv.post(new Runnable() { public void run() { pv.setImageDrawable(dr); } });
                    } catch (Exception ignored) {}
                }
            }
        }, "widgets-previas").start();
        int altMax = Math.min(d.H - d.barraH - Ui.dp(80), Ui.dp(580));
        FrameLayout.LayoutParams pos = new FrameLayout.LayoutParams(Ui.dp(480), altMax, Gravity.CENTER);
        d.abrirPainel(98, m, pos, false, 0x66000000);
    }

    static void vincular(Desk d, AppWidgetProviderInfo info) {
        AppWidgetHost hst = garantirHost(d);
        AppWidgetManager mgr = AppWidgetManager.getInstance(d);
        int id;
        try { id = hst.allocateAppWidgetId(); } catch (Exception e) { d.aviso("Não deu para reservar o widget"); return; }
        boolean ok = false;
        try { ok = mgr.bindAppWidgetIdIfAllowed(id, info.provider); } catch (Exception ignored) {}
        if (!ok) {
            try { hst.deleteAppWidgetId(id); } catch (Exception ignored) {}
            d.aviso("Sem permissão para vincular widgets: o PC precisa liberar (appwidget grantbind)");
            return;
        }
        boolean opcional = Build.VERSION.SDK_INT >= 28 && (info.widgetFeatures & AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0;
        if (info.configure != null && !opcional) {
            pendenteConfig = id;
            try {
                hst.startAppWidgetConfigureActivityForResult(d, id, 0, REQ_CONFIG, null);
                return;
            } catch (Exception e) {
                pendenteConfig = -1;
                try { hst.deleteAppWidgetId(id); } catch (Exception ignored) {}
                d.aviso("A tela de configuração desse widget não abriu");
                return;
            }
        }
        adicionar(d, "app:" + id);
        d.aviso("Widget adicionado");
    }

    /** Chame no onActivityResult do Desk; devolve true se o resultado era de configuração de widget. */
    static boolean aoResultado(Desk d, int req, int res, Intent data) {
        if (req != REQ_CONFIG) return false;
        int id = data != null ? data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendenteConfig) : pendenteConfig;
        pendenteConfig = -1;
        if (id < 0) return true;
        if (res == android.app.Activity.RESULT_OK) {
            adicionar(d, "app:" + id);
            d.aviso("Widget adicionado");
        } else {
            try { garantirHost(d).deleteAppWidgetId(id); } catch (Exception ignored) {}
        }
        return true;
    }

    // ======================================================================
    // Adicionar / remover / escolhedor
    // ======================================================================
    static void adicionar(Desk d, String tipo) {
        List<String> l = ativos(d);
        if (!l.contains(tipo)) { l.add(tipo); salvarAtivos(d, l); }
        if (atual != null) atual.refazer();
    }

    static void remover(Desk d, String tipo) {
        List<String> l = ativos(d);
        l.remove(tipo);
        salvarAtivos(d, l);
        prefs(d).edit().remove("wpos_" + tipo).remove("wtam_" + tipo).apply();
        if (tipo.startsWith("app:")) {
            try { garantirHost(d).deleteAppWidgetId(Integer.parseInt(tipo.substring(4))); } catch (Exception ignored) {}
        }
        if (atual != null) atual.refazer();
    }

    static View escolhedor(final Desk d) {
        Fundo.Mica m = new Fundo.Mica(d.oc, R_RAIO, 0xE6141520);
        LinearLayout c = Ui.coluna(d.oc);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(12));
        m.addView(c);
        c.addView(Ui.texto(d.oc, "Adicionar widget", 16, 0xFFFFFFFF, true), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));
        List<String> ativos = ativos(d);
        for (int i = 0; i < TIPOS.length; i++) {
            final String tipo = TIPOS[i];
            boolean ja = ativos.contains(tipo);
            LinearLayout l = Ui.coluna(d.oc);
            l.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(12), Ui.dp(9));
            l.setBackground(Ui.realce(12));
            l.addView(Ui.texto(d.oc, NOMES[i] + (ja ? "   ✓ já está na mesa" : ""), 14, ja ? 0x99FFFFFF : 0xFFFFFFFF, true));
            l.addView(Ui.texto(d.oc, DESCS[i], 11, 0x99FFFFFF, false), Ui.lp(-1, -2, 0, Ui.dp(2), 0, 0));
            l.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                d.fecharPainel();
                if (ativos(d).contains(tipo)) d.aviso("Esse widget já está na área de trabalho");
                else adicionar(d, tipo);
            } });
            c.addView(l, Ui.lp(-1, -2));
        }
        View sep = new View(d.oc);
        sep.setBackgroundColor(0x22FFFFFF);
        c.addView(sep, Ui.lp(-1, Math.max(1, Ui.dp(1)), Ui.dp(8), Ui.dp(6), Ui.dp(8), Ui.dp(6)));
        LinearLayout l = Ui.coluna(d.oc);
        l.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(12), Ui.dp(9));
        l.setBackground(Ui.realce(12));
        l.addView(Ui.texto(d.oc, "Widget de app...", 14, 0xFFFFFFFF, true));
        l.addView(Ui.texto(d.oc, "Widgets reais dos apps instalados no aparelho", 11, 0x99FFFFFF, false), Ui.lp(-1, -2, 0, Ui.dp(2), 0, 0));
        l.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { d.fecharPainel(); escolherWidgetDeApp(d); } });
        c.addView(l, Ui.lp(-1, -2));
        return m;
    }

    /** Atalho: abre o painel "Adicionar widget" centralizado. */
    static void abrirEscolhedor(Desk d) {
        d.abrirPainel(97, escolhedor(d), new FrameLayout.LayoutParams(Ui.dp(380), -2, Gravity.CENTER), false, 0x55000000);
    }

    // ======================================================================
    // Área livre
    // ======================================================================
    static FrameLayout area(Desk d) { return new Area(d); }

    static final class Area extends FrameLayout {
        final Desk d;

        Area(Desk d) {
            super(d);
            this.d = d;
            setLayoutParams(new FrameLayout.LayoutParams(d.W, Math.max(1, d.H - d.barraH)));
            setClipChildren(false);
            refazer();
        }

        void refazer() {
            removeAllViews();
            int cor = d.destaque();
            int aw = getWidth() > 0 ? getWidth() : d.W, ah = getHeight() > 0 ? getHeight() : Math.max(1, d.H - d.barraH);
            // começa à esquerda da coluna fixa (relógio, calendário, música, sistema), quando ela está ligada
            int coluna = prefs(d).getBoolean("widgets", true) ? Ui.dp(d.modo == Desk.M_JOGO ? 420 : 340) + Ui.dp(16) : 0;
            int cx = aw - Ui.dp(24) - coluna, cy = Ui.dp(20), colW = 0;
            SharedPreferences p = prefs(d);
            // tela de outro tamanho (outra resolução/escala): as posições salvas não servem mais, arruma de novo
            String medida = aw + "x" + ah + "@" + coluna;
            if (!medida.equals(p.getString("wpos_medida", ""))) {
                SharedPreferences.Editor ed = p.edit();
                for (String t : ativos(d)) ed.remove("wpos_" + t);
                ed.putString("wpos_medida", medida).apply();
            }
            for (String t : ativos(d)) {
                Card c = criar(d, t, cor);
                if (c == null) continue;
                int[] dim = dimensoes(d, t, tamanho(d, t));
                String pos = p.getString("wpos_" + t, null);
                int x = 0, y = 0;
                boolean tem = false;
                if (pos != null) {
                    try {
                        String[] pp = pos.split(",");
                        x = Math.round(Float.parseFloat(pp[0]) * Ui.d); y = Math.round(Float.parseFloat(pp[1]) * Ui.d);
                        tem = true;
                    } catch (Exception ignored) {}
                }
                if (!tem) {
                    if (cy + dim[1] > ah - Ui.dp(16) && cy > Ui.dp(20)) { cx -= colW + Ui.dp(16); cy = Ui.dp(20); colW = 0; }
                    x = cx - dim[0]; y = cy;
                    cy += dim[1] + Ui.dp(14);
                    colW = Math.max(colW, dim[0]);
                    p.edit().putString("wpos_" + t, (x / Ui.d) + "," + (y / Ui.d)).apply();
                }
                x = Math.max(0, Math.min(x, Math.max(0, aw - dim[0])));
                y = Math.max(0, Math.min(y, Math.max(0, ah - dim[1])));
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dim[0], dim[1], Gravity.TOP | Gravity.START);
                lp.leftMargin = x; lp.topMargin = y;
                addView(c, lp);
            }
        }

        @Override
        protected void onAttachedToWindow() { super.onAttachedToWindow(); atual = this; }

        @Override
        protected void onDetachedFromWindow() {
            if (atual == this) atual = null;
            super.onDetachedFromWindow();   // cada cartão para os próprios timers ao sair da janela
        }
    }

    // ======================================================================
    // Cartões
    // ======================================================================
    static View cartao(Desk d, String tipo, int cor) {
        Card c = criar(d, tipo, cor);
        if (c == null) return null;
        int[] dim = dimensoes(d, tipo, tamanho(d, tipo));
        c.setLayoutParams(new FrameLayout.LayoutParams(dim[0], dim[1]));
        return c;
    }

    static Card criar(Desk d, String tipo, int cor) {
        try {
            switch (tipo) {
                case "clima": return new Clima(d, tipo, cor);
                case "notas": return new Notas(d, tipo, cor);
                case "monitor": return new Monitor(d, tipo, cor);
                case "rede": return new Rede(d, tipo, cor);
                case "agenda": return new Agenda(d, tipo, cor);
                case "fotos": return new Fotos(d, tipo, cor);
                default:
                    if (tipo.startsWith("app:")) return new AppCard(d, tipo, Integer.parseInt(tipo.substring(4)), cor);
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** Base: vidro, título que serve de alça, arrastar, menu de botão direito e laço de atualização. */
    static class Card extends Fundo.Mica {
        final Desk d;
        final String tipo;
        final int cor;
        final Handler uih = new Handler(Looper.getMainLooper());
        final LinearLayout corpo, cab;
        final int altCab;
        final int slop;
        boolean ligado, pressionando, arrastando, imediato, menuFeito;
        float rx0, ry0;
        int ml0, mt0;
        final Runnable inicioArraste = new Runnable() { public void run() { if (pressionando && !arrastando) comecarArraste(); } };
        final Runnable laco = new Runnable() {
            public void run() {
                if (!ligado) return;
                try { atualizar(); } catch (Exception ignored) {}
                if (ligado) uih.postDelayed(this, intervalo(leve(d)));
            }
        };

        Card(Desk d, String tipo, int cor, String titulo) {
            super(d, R_RAIO, 0x33000000);
            this.d = d; this.tipo = tipo; this.cor = cor;
            slop = Ui.dp(6);
            corpo = Ui.coluna(d);
            cab = Ui.linha(d);
            if (titulo != null) {
                corpo.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(14));
                TextView t = Ui.texto(d, titulo.toUpperCase(BR), 10.5f, 0x99FFFFFF, true);
                t.setLetterSpacing(.08f);
                cab.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                corpo.addView(cab, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(8)));
                altCab = Ui.dp(38);
                addView(corpo, new FrameLayout.LayoutParams(-1, -1));
            } else {
                altCab = 0;
            }
            setClickable(true);
            setOutlineProvider(new ViewOutlineProvider() {
                public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), raio); }
            });
            setClipToOutline(true);
        }

        void atualizar() {}
        long intervalo(boolean leve) { return 60000; }
        void aoDesligar() {}
        List<Desk.Item> extras() { return new ArrayList<>(); }

        void postar(final Runnable r) {
            uih.post(new Runnable() { public void run() { if (ligado) r.run(); } });
        }

        @Override
        protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            ligado = true;
            uih.post(laco);
        }

        @Override
        protected void onDetachedFromWindow() {
            ligado = false;
            uih.removeCallbacksAndMessages(null);
            aoDesligar();
            super.onDetachedFromWindow();
        }

        // ---- menu de botão direito ----
        void abrirMenu(float x, float y) {
            List<Desk.Item> l = new ArrayList<>(extras());
            if (!l.isEmpty()) l.add(null);
            final int tam = tamanho(d, tipo);
            String[] n = {"Pequeno (P)", "Médio (M)", "Grande (G)"};
            for (int i = 0; i < 3; i++) {
                final int ti = i;
                l.add(new Desk.Item("Tamanho: " + (i == tam ? "✓ " : "") + n[i], new Runnable() { public void run() {
                    prefs(d).edit().putInt("wtam_" + tipo, ti).apply();
                    if (atual != null) atual.refazer();
                } }, false));
            }
            l.add(null);
            l.add(new Desk.Item("Remover", new Runnable() { public void run() { remover(d, tipo); } }, true));
            d.menu(l, x, y, false);
        }

        // ---- arrastar ----
        void movimento(MotionEvent e) {
            if (!pressionando || arrastando) return;
            if (Math.abs(e.getRawX() - rx0) > slop || Math.abs(e.getRawY() - ry0) > slop) {
                if (imediato) comecarArraste(); else uih.removeCallbacks(inicioArraste);
            }
        }

        void comecarArraste() {
            if (!(getParent() instanceof Area)) return;
            arrastando = true;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            ml0 = lp.leftMargin; mt0 = lp.topMargin;
            getParent().requestDisallowInterceptTouchEvent(true);
            bringToFront();
            animate().scaleX(1.03f).scaleY(1.03f).alpha(.92f).setDuration(120).start();
        }

        void mover(MotionEvent e) {
            View pai = (View) getParent();
            float tx = e.getRawX() - rx0, ty = e.getRawY() - ry0;
            tx = Math.max(-ml0, Math.min(tx, pai.getWidth() - getWidth() - ml0));
            ty = Math.max(-mt0, Math.min(ty, pai.getHeight() - getHeight() - mt0));
            setTranslationX(tx); setTranslationY(ty);
        }

        void terminarArraste() {
            arrastando = false;
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            lp.leftMargin = ml0 + Math.round(getTranslationX());
            lp.topMargin = mt0 + Math.round(getTranslationY());
            setTranslationX(0); setTranslationY(0);
            setLayoutParams(lp);
            animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(120).start();
            prefs(d).edit().putString("wpos_" + tipo, (lp.leftMargin / Ui.d) + "," + (lp.topMargin / Ui.d)).apply();
        }

        void soltou() {
            uih.removeCallbacks(inicioArraste);
            pressionando = false;
            if (arrastando) terminarArraste();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if ((e.getButtonState() & MotionEvent.BUTTON_SECONDARY) != 0) {
                        menuFeito = true;
                        abrirMenu(e.getRawX(), e.getRawY());
                        return true;
                    }
                    pressionando = true; arrastando = false; menuFeito = false;
                    rx0 = e.getRawX(); ry0 = e.getRawY();
                    imediato = altCab > 0 && e.getY() < altCab;
                    if (!imediato) uih.postDelayed(inicioArraste, 300);
                    break;
                case MotionEvent.ACTION_MOVE:
                    movimento(e);
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (arrastando) { soltou(); return true; }
                    soltou();
                    break;
            }
            return arrastando;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (menuFeito) {
                if (e.getActionMasked() == MotionEvent.ACTION_UP || e.getActionMasked() == MotionEvent.ACTION_CANCEL) menuFeito = false;
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: return true;
                case MotionEvent.ACTION_MOVE:
                    movimento(e);
                    if (arrastando) mover(e);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    soltou();
                    return true;
            }
            return true;
        }
    }

    // ======================================================================
    // Desenhos auxiliares
    // ======================================================================
    /** Mini-gráfico de linha com os últimos pontos (1 ou 2 séries). */
    static final class Grafico extends View {
        static final int N = 30;
        final float[][] v;
        final int[] cores;
        float teto;                 // > 0 = fixo (ex.: 100); 0 = automático
        final float piso;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path linha = new Path(), area = new Path();

        Grafico(Context c, float teto, float piso, int... cores) {
            super(c);
            this.teto = teto; this.piso = piso; this.cores = cores;
            v = new float[cores.length][N];
        }

        void por(float... val) {
            for (int s = 0; s < v.length; s++) {
                System.arraycopy(v[s], 1, v[s], 0, N - 1);
                v[s][N - 1] = s < val.length ? val[s] : 0;
            }
            invalidate();
        }

        @Override
        protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float max = teto;
            if (max <= 0) {
                max = piso;
                for (float[] s : v) for (float x : s) max = Math.max(max, x);
            }
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1, Ui.dp(1)));
            p.setColor(0x1AFFFFFF);
            for (int i = 1; i < 3; i++) k.drawLine(0, h * i / 3f, w, h * i / 3f, p);
            float pad = Ui.dp(2);
            for (int s = 0; s < v.length; s++) {
                linha.reset(); area.reset();
                for (int i = 0; i < N; i++) {
                    float x = w * i / (N - 1f);
                    float y = pad + (h - 2 * pad) * (1f - Math.min(1f, v[s][i] / max));
                    if (i == 0) { linha.moveTo(x, y); area.moveTo(x, h); area.lineTo(x, y); }
                    else { linha.lineTo(x, y); area.lineTo(x, y); }
                }
                if (s == 0) {
                    area.lineTo(w, h); area.close();
                    p.setStyle(Paint.Style.FILL);
                    p.setColor(Ui.alfa(cores[s], 0x30));
                    k.drawPath(area, p);
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Ui.dp(1.6f));
                p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeJoin(Paint.Join.ROUND);
                p.setColor(cores[s]);
                k.drawPath(linha, p);
            }
        }
    }

    /** Ícone de tempo (sol, nuvem, chuva...) desenhado em caixa 24x24. */
    static final class IconeClima extends View {
        int grupo = 2;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path c = new Path();
        final RectF r = new RectF();

        IconeClima(Context ctx) { super(ctx); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); }

        void grupo(int g) { grupo = g; invalidate(); }

        static int grupoDe(int code) {
            if (code == 0) return 0;
            if (code <= 2) return 1;
            if (code == 3) return 2;
            if (code == 45 || code == 48) return 3;
            if ((code >= 51 && code <= 67) || (code >= 80 && code <= 82)) return 4;
            if ((code >= 71 && code <= 77) || code == 85 || code == 86) return 5;
            if (code >= 95) return 6;
            return 2;
        }

        static String textoDe(int code) {
            if (code == 0) return "Céu limpo";
            if (code == 1) return "Quase limpo";
            if (code == 2) return "Parcialmente nublado";
            if (code == 3) return "Nublado";
            if (code == 45 || code == 48) return "Neblina";
            if (code >= 51 && code <= 57) return "Garoa";
            if (code >= 61 && code <= 67) return "Chuva";
            if ((code >= 71 && code <= 77) || code == 85 || code == 86) return "Neve";
            if (code >= 80 && code <= 82) return "Pancadas de chuva";
            if (code >= 95) return "Tempestade";
            return "Nublado";
        }

        void sol(Canvas k, float cx, float cy, float rr, boolean raios) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFC83D);
            k.drawCircle(cx, cy, rr, p);
            if (!raios) return;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.6f);
            for (int i = 0; i < 8; i++) {
                double a = Math.PI / 4 * i;
                k.drawLine((float) (cx + Math.cos(a) * (rr + 1.8f)), (float) (cy + Math.sin(a) * (rr + 1.8f)),
                        (float) (cx + Math.cos(a) * (rr + 4f)), (float) (cy + Math.sin(a) * (rr + 4f)), p);
            }
        }

        void nuvem(Canvas k, int cor) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(cor);
            k.drawCircle(8, 14, 3.8f, p);
            k.drawCircle(12.2f, 11, 5f, p);
            k.drawCircle(16.5f, 14, 3.5f, p);
            r.set(8, 12, 16.5f, 17.8f);
            k.drawRect(r, p);
        }

        @Override
        protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight();
            float s = Math.min(w, h) / 24f;
            k.save();
            k.translate((w - 24 * s) / 2f, (h - 24 * s) / 2f);
            k.scale(s, s);
            switch (grupo) {
                case 0: sol(k, 12, 12, 5, true); break;
                case 1:
                    sol(k, 16, 8, 4, false);
                    k.save(); k.translate(-1.5f, 2); nuvem(k, 0xFFE6EAF2); k.restore();
                    break;
                case 2: nuvem(k, 0xFFD5DAE6); break;
                case 3:
                    k.save(); k.translate(0, -3); nuvem(k, 0xFFC9CFDC); k.restore();
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f); p.setColor(0xFFC9CFDC);
                    k.drawLine(5, 17, 19, 17, p); k.drawLine(7, 20, 17, 20, p);
                    break;
                case 4:
                    k.save(); k.translate(0, -3); nuvem(k, 0xFFB8C2D6); k.restore();
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.7f); p.setColor(0xFF5BB6FF);
                    k.drawLine(9, 16, 7.5f, 20, p); k.drawLine(13, 16, 11.5f, 20, p); k.drawLine(17, 16, 15.5f, 20, p);
                    break;
                case 5:
                    k.save(); k.translate(0, -3); nuvem(k, 0xFFC9CFDC); k.restore();
                    p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF);
                    k.drawCircle(8.5f, 18, 1.2f, p); k.drawCircle(12.5f, 20, 1.2f, p); k.drawCircle(16.5f, 18, 1.2f, p);
                    break;
                default:
                    k.save(); k.translate(0, -3); nuvem(k, 0xFF8F99B0); k.restore();
                    c.reset(); c.moveTo(13, 14); c.lineTo(9.5f, 19); c.lineTo(12.5f, 19); c.lineTo(11, 23); c.lineTo(16, 17); c.lineTo(13, 17); c.close();
                    p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFC83D);
                    k.drawPath(c, p);
            }
            k.restore();
        }
    }

    // ======================================================================
    // Janela com teclado (notas, cidade)
    // ======================================================================
    interface AoSalvar { void salvar(String texto); }

    static void fecharJanelas(Desk d) {
        if (janelaAberta != null) { d.tirar(janelaAberta); janelaAberta = null; }
    }

    static void janelaTexto(final Desk d, String titulo, String inicial, boolean multi, final AoSalvar cb) {
        if (!d.podeCamada()) { d.aviso("Sem permissão para abrir janelas sobrepostas"); return; }
        fecharJanelas(d);
        final FrameLayout capa = new FrameLayout(d.oc) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE || e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) fecharJanelas(d);
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        capa.setBackgroundColor(0x80000000);
        capa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharJanelas(d); } });
        Fundo.Mica m = new Fundo.Mica(d.oc, R_RAIO, 0xF0141520);
        m.setClickable(true);
        LinearLayout c = Ui.coluna(d.oc);
        c.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(16));
        m.addView(c);
        c.addView(Ui.texto(d.oc, titulo, 16, 0xFFFFFFFF, true), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(12)));
        final EditText et = new EditText(d.oc);
        et.setText(inicial == null ? "" : inicial);
        et.setTextColor(0xFFFFFFFF);
        et.setHintTextColor(0x66FFFFFF);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(14));
        et.setBackground(Ui.caixa(0x22FFFFFF, 12));
        et.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        final Runnable salvar = new Runnable() { public void run() {
            String t = et.getText().toString();
            fecharJanelas(d);
            cb.salvar(t);
        } };
        if (multi) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            et.setGravity(Gravity.TOP | Gravity.START);
            et.setMinLines(7);
            et.setMaxLines(14);
            et.setHint("Escreva aqui...");
        } else {
            et.setSingleLine(true);
            et.setImeOptions(EditorInfo.IME_ACTION_DONE);
            et.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                public boolean onEditorAction(TextView v, int a, KeyEvent e) { salvar.run(); return true; }
            });
        }
        c.addView(et, Ui.lp(-1, -2));
        LinearLayout bt = Ui.linha(d.oc);
        bt.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        TextView cancelar = Ui.texto(d.oc, "Fechar", 13, 0xFFFFFFFF, true);
        cancelar.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(10));
        cancelar.setBackground(Ui.realce(12));
        cancelar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharJanelas(d); } });
        TextView ok = Ui.texto(d.oc, "Salvar", 13, 0xFFFFFFFF, true);
        ok.setPadding(Ui.dp(22), Ui.dp(10), Ui.dp(22), Ui.dp(10));
        ok.setBackground(Ui.caixa(d.destaque(), 12));
        ok.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { salvar.run(); } });
        bt.addView(cancelar);
        bt.addView(ok, Ui.lp(-2, -2, Ui.dp(8), 0, 0, 0));
        c.addView(bt, Ui.lp(-1, -2, 0, Ui.dp(14), 0, 0));
        capa.addView(m, new FrameLayout.LayoutParams(Ui.dp(460), -2, Gravity.CENTER));
        WindowManager.LayoutParams lp = d.params(-1, d.H - d.barraH, Gravity.TOP | Gravity.START, true, true);
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN;
        try {
            d.wm.addView(capa, lp);
            janelaAberta = capa;
            et.requestFocus();
            et.setSelection(et.getText().length());
        } catch (Exception e) { d.aviso("Não deu para abrir a janela de texto"); }
    }

    // ======================================================================
    // Clima
    // ======================================================================
    static final class Clima extends Card {
        final IconeClima ic;
        final TextView temp, cond, vento, cidadeTv, status, usar;
        final LinearLayout dados, dias;
        boolean primeira = true;

        Clima(Desk d, String tipo, int cor) {
            super(d, tipo, cor, "Clima");
            cidadeTv = Ui.texto(d, "", 11, 0xCCFFFFFF, true);
            cidadeTv.setSingleLine(true);
            cidadeTv.setEllipsize(TextUtils.TruncateAt.END);
            cidadeTv.setBackground(Ui.realce(8));
            cidadeTv.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
            cidadeTv.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pedirCidade(); } });
            cab.addView(cidadeTv, Ui.lp(-2, -2));
            status = Ui.texto(d, "", 13, 0xCCFFFFFF, false);
            status.setGravity(Gravity.CENTER);
            usar = Ui.texto(d, "", 12, 0xFFFFFFFF, true);
            usar.setGravity(Gravity.CENTER);
            usar.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
            usar.setBackground(Ui.caixa(cor, 12));
            usar.setVisibility(View.GONE);
            usar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { usarSugestao(); } });
            dados = Ui.coluna(d);
            LinearLayout topo = Ui.linha(d);
            ic = new IconeClima(d);
            topo.addView(ic, Ui.lp(Ui.dp(52), Ui.dp(52)));
            temp = Ui.fino(d, "--°", 40, 0xFFFFFFFF);
            topo.addView(temp, Ui.lp(-2, -2, Ui.dp(10), 0, Ui.dp(10), 0));
            LinearLayout tx = Ui.coluna(d);
            cond = Ui.texto(d, "", 12, 0xFFFFFFFF, true);
            cond.setMaxLines(2);
            vento = Ui.texto(d, "", 11, 0x99FFFFFF, false);
            tx.addView(cond);
            tx.addView(vento, Ui.lp(-2, -2, 0, Ui.dp(3), 0, 0));
            topo.addView(tx, new LinearLayout.LayoutParams(0, -2, 1));
            dados.addView(topo);
            dias = Ui.linha(d);
            dados.addView(dias, Ui.lp(-1, 0, 0, Ui.dp(10), 0, 0));
            ((LinearLayout.LayoutParams) dias.getLayoutParams()).weight = 1;
            corpo.addView(dados, new LinearLayout.LayoutParams(-1, 0, 1));
            corpo.addView(status, new LinearLayout.LayoutParams(-1, 0, 1));
            corpo.addView(usar, Ui.lp(-1, -2));
            dados.setVisibility(View.GONE);
            atualizarCidade();
        }

        @Override long intervalo(boolean leve) { return leve ? 3600000L : 1800000L; }

        @Override
        List<Desk.Item> extras() {
            List<Desk.Item> l = new ArrayList<>();
            l.add(new Desk.Item("Mudar cidade...", new Runnable() { public void run() { pedirCidade(); } }, false));
            return l;
        }

        void atualizarCidade() {
            String c = prefs(d).getString("clima_cidade", "");
            cidadeTv.setText(c.isEmpty() ? "Escolher cidade" : c);
        }

        void pedirCidade() {
            janelaTexto(d, "Cidade para o clima", prefs(d).getString("clima_cidade", ""), false, new AoSalvar() {
                public void salvar(String t) { geocodificar(t.trim()); }
            });
        }

        void geocodificar(final String nome) {
            if (nome.isEmpty()) return;
            new Thread(new Runnable() {
                public void run() {
                    try {
                        String b = http("https://geocoding-api.open-meteo.com/v1/search?name=" + URLEncoder.encode(nome, "UTF-8") + "&count=1&language=pt");
                        JSONArray rs = new JSONObject(b).optJSONArray("results");
                        if (rs == null || rs.length() == 0) { avisar("Cidade não encontrada"); return; }
                        JSONObject o = rs.getJSONObject(0);
                        guardar(o.optString("name", nome), o.getDouble("latitude"), o.getDouble("longitude"));
                    } catch (Exception e) { avisar("Sem conexão para buscar a cidade"); }
                }
            }, "clima-geo").start();
        }

        void avisar(final String s) { d.h.post(new Runnable() { public void run() { d.aviso(s); } }); }

        void guardar(String nome, double lat, double lon) {
            prefs(d).edit().putString("clima_cidade", nome).putString("clima_lat", String.valueOf(lat))
                    .putString("clima_lon", String.valueOf(lon)).remove("clima_cache").apply();
            postar(new Runnable() { public void run() { primeira = true; atualizarCidade(); atualizar(); } });
        }

        void usarSugestao() {
            String s = prefs(d).getString("clima_sug", "");
            String[] p = s.split("\\|");
            if (p.length < 3) return;
            try { guardar(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2])); } catch (Exception ignored) {}
        }

        @Override
        void atualizar() {
            final SharedPreferences p = prefs(d);
            String lat = p.getString("clima_lat", null), lon = p.getString("clima_lon", null);
            atualizarCidade();
            if (lat == null || lon == null) { semCidade(); return; }
            usar.setVisibility(View.GONE);
            String cache = p.getString("clima_cache", null);
            if (primeira && cache != null) { mostrar(cache); }
            else if (primeira) { dados.setVisibility(View.GONE); status.setVisibility(View.VISIBLE); status.setText("Buscando previsão..."); }
            primeira = false;
            final String url = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current=temperature_2m,weather_code,wind_speed_10m&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=auto";
            new Thread(new Runnable() {
                public void run() {
                    try {
                        final String b = http(url);
                        new JSONObject(b);
                        p.edit().putString("clima_cache", b).apply();
                        postar(new Runnable() { public void run() { mostrar(b); } });
                    } catch (Exception e) {
                        postar(new Runnable() { public void run() {
                            if (p.getString("clima_cache", null) == null) {
                                dados.setVisibility(View.GONE); status.setVisibility(View.VISIBLE); status.setText("Sem conexão com o serviço de clima");
                            }
                        } });
                    }
                }
            }, "clima-http").start();
        }

        void semCidade() {
            dados.setVisibility(View.GONE);
            status.setVisibility(View.VISIBLE);
            SharedPreferences p = prefs(d);
            String sug = p.getString("clima_sug", "");
            String[] sp = sug.split("\\|");
            if (sp.length >= 3) {
                status.setText("Quer o clima da sua região?");
                usar.setText("Usar " + sp[0]);
                usar.setVisibility(View.VISIBLE);
            } else {
                status.setText("Toque em \"Escolher cidade\" para ver a previsão");
                usar.setVisibility(View.GONE);
                if (!p.getBoolean("clima_ip_feito", false)) {
                    p.edit().putBoolean("clima_ip_feito", true).apply();   // só uma vez
                    new Thread(new Runnable() {
                        public void run() {
                            try {
                                JSONObject o = new JSONObject(http("https://ipwho.is/"));
                                if (!o.optBoolean("success", true)) return;
                                String cid = o.optString("city", "");
                                if (cid.isEmpty()) return;
                                prefs(d).edit().putString("clima_sug", cid + "|" + o.getDouble("latitude") + "|" + o.getDouble("longitude")).apply();
                                postar(new Runnable() { public void run() { if (prefs(d).getString("clima_lat", null) == null) semCidade(); } });
                            } catch (Exception ignored) {}
                        }
                    }, "clima-ip").start();
                }
            }
        }

        void mostrar(String body) {
            try {
                JSONObject j = new JSONObject(body);
                JSONObject cur = j.getJSONObject("current");
                int code = cur.getInt("weather_code");
                status.setVisibility(View.GONE);
                dados.setVisibility(View.VISIBLE);
                ic.grupo(IconeClima.grupoDe(code));
                temp.setText(Math.round(cur.getDouble("temperature_2m")) + "°");
                cond.setText(IconeClima.textoDe(code));
                vento.setText("Vento " + Math.round(cur.getDouble("wind_speed_10m")) + " km/h");
                JSONObject dj = j.getJSONObject("daily");
                JSONArray ts = dj.getJSONArray("time"), mx = dj.getJSONArray("temperature_2m_max"),
                        mn = dj.getJSONArray("temperature_2m_min"), cs = dj.getJSONArray("weather_code");
                dias.removeAllViews();
                SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US), out = new SimpleDateFormat("EEE", BR);
                for (int i = 0; i < 3 && i < ts.length(); i++) {
                    String nome = i == 0 ? "Hoje" : i == 1 ? "Amanhã" : "";
                    if (nome.isEmpty()) {
                        try { Date dt = in.parse(ts.getString(i)); nome = out.format(dt).replace(".", ""); } catch (Exception e) { nome = "+" + i; }
                        nome = nome.substring(0, 1).toUpperCase(BR) + nome.substring(1);
                    }
                    LinearLayout col = Ui.coluna(d);
                    col.setGravity(Gravity.CENTER_HORIZONTAL);
                    col.addView(Ui.texto(d, nome, 11, 0x99FFFFFF, true));
                    IconeClima mi = new IconeClima(d);
                    mi.grupo(IconeClima.grupoDe(cs.getInt(i)));
                    col.addView(mi, Ui.lp(Ui.dp(22), Ui.dp(22), 0, Ui.dp(3), 0, Ui.dp(3)));
                    col.addView(Ui.texto(d, Math.round(mn.getDouble(i)) + "° / " + Math.round(mx.getDouble(i)) + "°", 11, 0xFFFFFFFF, false));
                    dias.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
                }
            } catch (Exception e) {
                status.setVisibility(View.VISIBLE); dados.setVisibility(View.GONE); status.setText("Não deu para ler a previsão");
            }
        }
    }

    // ======================================================================
    // Notas
    // ======================================================================
    static final class Notas extends Card {
        final TextView txt;

        Notas(Desk d, String tipo, int cor) {
            super(d, tipo, cor, "Nota rápida");
            txt = Ui.texto(d, "", 13, 0xFFFFFFFF, false);
            txt.setLineSpacing(0, 1.12f);
            txt.setEllipsize(TextUtils.TruncateAt.END);
            txt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { editar(); } });
            corpo.addView(txt, new LinearLayout.LayoutParams(-1, 0, 1));
            mostrar();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            int linhas = Math.max(2, (int) ((h - Ui.dp(70)) / (Ui.dp(13) * 1.5f)));
            txt.setMaxLines(linhas);
        }

        @Override
        List<Desk.Item> extras() {
            List<Desk.Item> l = new ArrayList<>();
            l.add(new Desk.Item("Editar nota", new Runnable() { public void run() { editar(); } }, false));
            return l;
        }

        void mostrar() {
            String n = prefs(d).getString("nota", "");
            if (n.trim().isEmpty()) { txt.setText("Toque para escrever uma nota..."); txt.setTextColor(0x77FFFFFF); }
            else { txt.setText(n); txt.setTextColor(0xFFFFFFFF); }
        }

        void editar() {
            janelaTexto(d, "Nota rápida", prefs(d).getString("nota", ""), true, new AoSalvar() {
                public void salvar(String t) { prefs(d).edit().putString("nota", t).apply(); mostrar(); }
            });
        }

        @Override void atualizar() { mostrar(); }
        @Override long intervalo(boolean leve) { return 30000; }
    }

    // ======================================================================
    // Monitor do sistema
    // ======================================================================
    static final class Monitor extends Card {
        final TextView cpuTv, ramTv, tempTv, aviso;
        final Grafico gCpu, gRam;
        boolean pendente;
        final ActivityManager am;

        Monitor(Desk d, String tipo, int cor) {
            super(d, tipo, cor, "Monitor");
            am = (ActivityManager) d.getSystemService(Context.ACTIVITY_SERVICE);
            tempTv = Ui.texto(d, "", 11, 0xCCFFFFFF, true);
            cab.addView(tempTv, Ui.lp(-2, -2));
            cpuTv = Ui.texto(d, "CPU  --", 12, 0xFFFFFFFF, true);
            gCpu = new Grafico(d, 100f, 100f, cor);
            ramTv = Ui.texto(d, "Memória  --", 12, 0xFFFFFFFF, true);
            gRam = new Grafico(d, 100f, 100f, 0xFF4DD0A1);
            aviso = Ui.texto(d, "", 10.5f, 0x88FFFFFF, false);
            corpo.addView(cpuTv);
            corpo.addView(gCpu, Ui.lp(-1, 0, 0, Ui.dp(4), 0, Ui.dp(8)));
            ((LinearLayout.LayoutParams) gCpu.getLayoutParams()).weight = 1;
            corpo.addView(ramTv);
            corpo.addView(gRam, Ui.lp(-1, 0, 0, Ui.dp(4), 0, 0));
            ((LinearLayout.LayoutParams) gRam.getLayoutParams()).weight = 1;
            corpo.addView(aviso, Ui.lp(-1, -2, 0, Ui.dp(4), 0, 0));
        }

        @Override long intervalo(boolean leve) { return leve ? 6000 : 2000; }

        @Override
        void atualizar() {
            final boolean leve = leve(d);
            int vis = leve ? View.GONE : View.VISIBLE;
            gCpu.setVisibility(vis); gRam.setVisibility(vis);
            if (pendente) return;
            pendente = true;
            MotorCliente.consultar("SISTEMA", false, new MotorCliente.Resposta() {
                public void chegou(List<String> linhas) {
                    pendente = false;
                    if (!ligado) return;
                    boolean ok = false;
                    if (linhas != null && !linhas.isEmpty()) {
                        try {
                            String[] p = linhas.get(0).split("\\|");
                            double cpu = Double.parseDouble(p[0].trim()), usada = Double.parseDouble(p[1].trim()), tot = Double.parseDouble(p[2].trim());
                            double t = p.length > 3 ? Double.parseDouble(p[3].trim()) : 0;
                            cpuTv.setText(String.format(BR, "CPU  %.0f%%", cpu));
                            gCpu.setVisibility(leve ? View.GONE : View.VISIBLE);
                            gCpu.por((float) cpu);
                            ramPor(usada / 1024.0, tot / 1024.0);
                            gRam.por((float) (tot > 0 ? usada * 100 / tot : 0));
                            tempTv.setText(t > 0 ? String.format(BR, "%.0f °C", t) : "");
                            aviso.setText("");
                            ok = true;
                        } catch (Exception ignored) {}
                    }
                    if (!ok) semMotor();
                }
            });
        }

        void ramPor(double usadaGb, double totGb) {
            ramTv.setText(String.format(BR, "Memória  %.1f / %.1f GB", usadaGb, totGb));
        }

        void semMotor() {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            double usada = (mi.totalMem - mi.availMem) / 1e9, tot = mi.totalMem / 1e9;
            ramPor(usada, tot);
            gRam.por((float) (usada * 100 / tot));
            cpuTv.setText("CPU  indisponível");
            gCpu.setVisibility(View.GONE);
            tempTv.setText("");
            aviso.setText("Motor desligado: só a memória");
        }
    }

    // ======================================================================
    // Rede
    // ======================================================================
    static final class Rede extends Card {
        final TextView baixa, sobe;
        final Grafico g;
        long rx0 = -1, tx0 = -1, t0;

        Rede(Desk d, String tipo, int cor) {
            super(d, tipo, cor, "Rede");
            baixa = Ui.texto(d, "↓  --", 15, 0xFFFFFFFF, true);
            sobe = Ui.texto(d, "↑  --", 12, 0xCCFFFFFF, true);
            g = new Grafico(d, 0f, 65536f, cor, 0xFFFFB84D);
            LinearLayout l = Ui.linha(d);
            l.addView(baixa, new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(sobe);
            corpo.addView(l);
            corpo.addView(g, Ui.lp(-1, 0, 0, Ui.dp(8), 0, 0));
            ((LinearLayout.LayoutParams) g.getLayoutParams()).weight = 1;
        }

        @Override long intervalo(boolean leve) { return leve ? 4000 : 1000; }

        @Override
        void atualizar() {
            long rx = TrafficStats.getTotalRxBytes(), tx = TrafficStats.getTotalTxBytes(), t = SystemClock.elapsedRealtime();
            if (rx == TrafficStats.UNSUPPORTED || tx == TrafficStats.UNSUPPORTED) { baixa.setText("Indisponível neste aparelho"); sobe.setText(""); return; }
            if (rx0 >= 0 && t > t0) {
                double dt = (t - t0) / 1000.0;
                double dl = Math.max(0, (rx - rx0) / dt), ul = Math.max(0, (tx - tx0) / dt);
                baixa.setText("↓  " + fmtVel(dl));
                sobe.setText("↑  " + fmtVel(ul));
                if (leve(d)) g.setVisibility(View.GONE); else { g.setVisibility(View.VISIBLE); g.por((float) dl, (float) ul); }
            }
            rx0 = rx; tx0 = tx; t0 = t;
        }
    }

    // ======================================================================
    // Agenda
    // ======================================================================
    static final class Agenda extends Card {
        final LinearLayout lista;
        final TextView msg;

        static final class Ev { String titulo; long ini; boolean diaTodo; int dia; }

        Agenda(Desk d, String tipo, int cor) {
            super(d, tipo, cor, "Agenda");
            lista = Ui.coluna(d);
            msg = Ui.texto(d, "", 12, 0xAAFFFFFF, false);
            corpo.addView(lista, new LinearLayout.LayoutParams(-1, 0, 1));
            corpo.addView(msg, Ui.lp(-1, -2));
        }

        @Override long intervalo(boolean leve) { return leve ? 600000L : 300000L; }

        @Override
        void atualizar() {
            if (d.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
                lista.removeAllViews();
                msg.setText("Sem acesso à agenda");
                return;
            }
            final int max = tamanho(d, tipo) == 0 ? 3 : tamanho(d, tipo) == 2 ? 5 : 4;
            new Thread(new Runnable() {
                public void run() {
                    final List<Ev> evs = new ArrayList<>();
                    boolean falhou = false;
                    Cursor c = null;
                    try {
                        Calendar hoje = Calendar.getInstance();
                        hoje.set(Calendar.HOUR_OF_DAY, 0); hoje.set(Calendar.MINUTE, 0); hoje.set(Calendar.SECOND, 0); hoje.set(Calendar.MILLISECOND, 0);
                        long agora = System.currentTimeMillis(), ini = hoje.getTimeInMillis();
                        Calendar fim = (Calendar) hoje.clone();
                        fim.add(Calendar.DAY_OF_MONTH, 2);
                        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
                        ContentUris.appendId(b, ini);
                        ContentUris.appendId(b, fim.getTimeInMillis());
                        c = d.getContentResolver().query(b.build(), new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
                                CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY}, null, null, CalendarContract.Instances.BEGIN + " ASC");
                        while (c != null && c.moveToNext()) {
                            Ev e = new Ev();
                            e.titulo = c.getString(0);
                            if (e.titulo == null || e.titulo.trim().isEmpty()) e.titulo = "(sem título)";
                            long bg = c.getLong(1), en = c.getLong(2);
                            e.diaTodo = c.getInt(3) == 1;
                            e.ini = bg;
                            if (e.diaTodo) {
                                Calendar u = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
                                u.setTimeInMillis(bg);
                                Calendar l = Calendar.getInstance();
                                l.set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH), 0, 0, 0);
                                l.set(Calendar.MILLISECOND, 0);
                                e.dia = (int) Math.round((l.getTimeInMillis() - ini) / 86400000.0);
                                if (e.dia < 0) e.dia = 0;
                            } else {
                                if (en < agora) continue;
                                Calendar l = Calendar.getInstance();
                                l.setTimeInMillis(bg);
                                l.set(Calendar.HOUR_OF_DAY, 0); l.set(Calendar.MINUTE, 0); l.set(Calendar.SECOND, 0); l.set(Calendar.MILLISECOND, 0);
                                e.dia = (int) Math.round((l.getTimeInMillis() - ini) / 86400000.0);
                                if (e.dia < 0) e.dia = 0;
                            }
                            if (e.dia <= 1) evs.add(e);
                        }
                    } catch (Exception e) { falhou = true; }
                    finally { if (c != null) try { c.close(); } catch (Exception ignored) {} }
                    Collections.sort(evs, new Comparator<Ev>() {
                        public int compare(Ev a, Ev b) {
                            if (a.dia != b.dia) return a.dia - b.dia;
                            if (a.diaTodo != b.diaTodo) return a.diaTodo ? -1 : 1;
                            return Long.compare(a.ini, b.ini);
                        }
                    });
                    final boolean erro = falhou;
                    postar(new Runnable() { public void run() { mostrar(evs, max, erro); } });
                }
            }, "agenda").start();
        }

        void mostrar(List<Ev> evs, int max, boolean erro) {
            lista.removeAllViews();
            if (erro) { msg.setText("Não deu para ler a agenda"); return; }
            if (evs.isEmpty()) { msg.setText("Nada marcado para hoje e amanhã"); return; }
            msg.setText(evs.size() > max ? "+" + (evs.size() - max) + " compromissos" : "");
            SimpleDateFormat hf = new SimpleDateFormat("HH:mm", BR);
            for (int i = 0; i < evs.size() && i < max; i++) {
                Ev e = evs.get(i);
                LinearLayout l = Ui.linha(d);
                LinearLayout col = Ui.coluna(d);
                col.addView(Ui.texto(d, e.dia == 0 ? "HOJE" : "AMANHÃ", 9.5f, 0x88FFFFFF, true));
                String hora = e.diaTodo ? "Dia todo" : hf.format(new Date(e.ini));
                col.addView(Ui.texto(d, hora, 12, cor, true));
                l.addView(col, Ui.lp(Ui.dp(64), -2));
                TextView t = Ui.texto(d, e.titulo, 13, 0xFFFFFFFF, false);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
                lista.addView(l, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(8)));
            }
        }
    }

    // ======================================================================
    // Fotos
    // ======================================================================
    static final class Fotos extends Card {
        final ImageView base, topo;
        final TextView msg;
        final List<Long> ids = new ArrayList<>();
        int idx = 0;
        long carregouLista = 0;
        boolean ocupado;

        Fotos(Desk d, String tipo, int cor) {
            super(d, tipo, cor, null);
            base = new ImageView(d);
            base.setScaleType(ImageView.ScaleType.CENTER_CROP);
            topo = new ImageView(d);
            topo.setScaleType(ImageView.ScaleType.CENTER_CROP);
            topo.setAlpha(0f);
            addView(base, new FrameLayout.LayoutParams(-1, -1));
            addView(topo, new FrameLayout.LayoutParams(-1, -1));
            msg = Ui.texto(d, "", 13, 0xCCFFFFFF, false);
            msg.setGravity(Gravity.CENTER);
            addView(msg, new FrameLayout.LayoutParams(-1, -1));
        }

        @Override long intervalo(boolean leve) { return leve ? 16000 : 8000; }

        boolean temAcesso() {
            if (Environment.isExternalStorageManager()) return true;
            String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
            return d.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
        }

        @Override
        void atualizar() {
            if (!temAcesso()) { msg.setText("Sem acesso às fotos"); return; }
            if (ocupado) return;
            ocupado = true;
            final boolean precisaLista = ids.isEmpty() || SystemClock.elapsedRealtime() - carregouLista > 600000L;
            final int alvo = Math.max(getWidth(), getHeight());
            final boolean leve = leve(d);
            new Thread(new Runnable() {
                public void run() {
                    Bitmap bmp = null;
                    String erro = null;
                    try {
                        if (precisaLista) {
                            List<Long> novos = new ArrayList<>();
                            Bundle q = new Bundle();
                            q.putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, new String[]{MediaStore.Images.Media.DATE_ADDED});
                            q.putInt(ContentResolver.QUERY_ARG_SORT_DIRECTION, ContentResolver.QUERY_SORT_DIRECTION_DESCENDING);
                            q.putInt(ContentResolver.QUERY_ARG_LIMIT, 80);
                            Cursor c = d.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, new String[]{MediaStore.Images.Media._ID}, q, null);
                            if (c != null) { while (c.moveToNext()) novos.add(c.getLong(0)); c.close(); }
                            synchronized (ids) { ids.clear(); ids.addAll(novos); idx = 0; }
                            carregouLista = SystemClock.elapsedRealtime();
                        }
                        long id = -1;
                        synchronized (ids) { if (!ids.isEmpty()) { id = ids.get(idx % ids.size()); idx++; } }
                        if (id < 0) erro = "Nenhuma foto encontrada";
                        else bmp = decodificar(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id), Math.max(400, Math.min(alvo, 1200)));
                        if (id >= 0 && bmp == null) erro = "";   // foto ilegível: tenta a próxima no próximo ciclo
                    } catch (SecurityException e) { erro = "Sem acesso às fotos"; }
                    catch (Exception e) { erro = ""; }
                    final Bitmap fb = bmp;
                    final String fe = erro;
                    postar(new Runnable() { public void run() {
                        ocupado = false;
                        if (fb != null) { msg.setText(""); trocar(fb, leve); }
                        else if (fe != null && !fe.isEmpty()) msg.setText(fe);
                    } });
                }
            }, "fotos").start();
        }

        Bitmap decodificar(Uri u, int alvo) throws Exception {
            ContentResolver cr = d.getContentResolver();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            InputStream in = cr.openInputStream(u);
            BitmapFactory.decodeStream(in, null, o);
            if (in != null) in.close();
            if (o.outWidth <= 0) return null;
            int s = 1;
            while (o.outWidth / (s * 2) >= alvo && o.outHeight / (s * 2) >= alvo) s *= 2;
            o.inJustDecodeBounds = false;
            o.inSampleSize = s;
            in = cr.openInputStream(u);
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            if (in != null) in.close();
            if (b == null) return null;
            int rot = 0;
            try {
                in = cr.openInputStream(u);
                int ori = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (in != null) in.close();
                if (ori == ExifInterface.ORIENTATION_ROTATE_90) rot = 90;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_180) rot = 180;
                else if (ori == ExifInterface.ORIENTATION_ROTATE_270) rot = 270;
            } catch (Exception ignored) {}
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
            }
            return b;
        }

        void trocar(final Bitmap b, boolean leve) {
            if (leve) { base.setImageBitmap(b); topo.setAlpha(0f); return; }
            topo.animate().cancel();
            topo.setImageBitmap(b);
            topo.setAlpha(0f);
            topo.animate().alpha(1f).setDuration(700).withEndAction(new Runnable() { public void run() {
                base.setImageBitmap(b);
                topo.setAlpha(0f);
            } }).start();
        }

        @Override void aoDesligar() { topo.animate().cancel(); }
    }

    // ======================================================================
    // Widget real de app
    // ======================================================================
    static final class AppCard extends Card {
        AppWidgetHostView hv;
        final int id;

        AppCard(Desk d, String tipo, int id, int cor) {
            super(d, tipo, cor, null);
            this.id = id;
            AppWidgetProviderInfo info = null;
            try { info = AppWidgetManager.getInstance(d).getAppWidgetInfo(id); } catch (Exception ignored) {}
            if (info == null) {
                TextView t = Ui.texto(d, "Widget indisponível\n(botão direito para remover)", 12, 0xAAFFFFFF, false);
                t.setGravity(Gravity.CENTER);
                addView(t, new FrameLayout.LayoutParams(-1, -1));
            } else {
                try {
                    hv = garantirHost(d).createView(d, id, info);
                    addView(hv, new FrameLayout.LayoutParams(-1, -1));
                } catch (Exception e) {
                    TextView t = Ui.texto(d, "Não deu para mostrar este widget", 12, 0xAAFFFFFF, false);
                    t.setGravity(Gravity.CENTER);
                    addView(t, new FrameLayout.LayoutParams(-1, -1));
                }
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (hv != null && w > 0 && h > 0) {
                int wd = Math.round(w / Ui.d), hd = Math.round(h / Ui.d);
                try { hv.updateAppWidgetSize(null, wd, hd, wd, hd); } catch (Exception ignored) {}
            }
        }

        @Override long intervalo(boolean leve) { return 3600000L; }
    }

    private Widgets() {}
}
