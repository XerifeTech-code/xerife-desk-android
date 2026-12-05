package br.com.xerifetech.desk;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.Notification;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.service.notification.StatusBarNotification;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Display;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * A área de trabalho da tela externa. A atividade desenha o fundo, os ícones e os widgets;
 * a barra de tarefas, o Launchpad e os painéis são janelas sobrepostas (ficam acima dos apps).
 */
public final class Desk extends Activity implements MotorCliente.Ouvinte {
    static Desk atual;

    static final int ACAO_LAUNCHPAD = 1, ACAO_MESA = 2, ACAO_MAXIMIZAR = 3, ACAO_MINIMIZAR = 4, ACAO_ESQUERDA = 5,
            ACAO_DIREITA = 6, ACAO_CENTRAL = 7, ACAO_AVISOS = 8, ACAO_MAPA = 9, ACAO_ALT_TAB = 10, ACAO_FECHAR = 11,
            ACAO_ARQUIVOS = 12, ACAO_BUSCA = 13, ACAO_TELA_CHEIA = 14;

    // modos de operar
    static final int M_DESKTOP = 0, M_TABLET = 1, M_LADO = 2, M_JOGO = 3;
    static final String[] MODOS = {"Área de trabalho", "Tablet", "Lado a lado", "Jogo"};
    static final String[] MODOS_DESC = {"Apps em janelas livres", "Apps em tela inteira", "Duas janelas encaixadas", "Tela cheia + mapa de teclas"};
    static final int[] MODOS_ICONE = {Icone.JANELA, Icone.TABLET, Icone.LADO, Icone.JOGO};
    static final String[] MODOS_FUNDO = {"ambar", "ceu", "noite", "fluido"};
    static final int[] MODOS_COR = {0xFF8B6CFF, 0xFF2EC4B6, 0xFF3FA9F5, 0xFFFF3B5C};
    static final int[] CORES = {0xFF8B6CFF, 0xFF3FA9F5, 0xFF2EC4B6, 0xFF4CD964, 0xFFFFB020, 0xFFFF7A45, 0xFFFF3B5C, 0xFFEC4899};

    static final int J_AUTO = 0, J_JANELA = 1, J_CHEIA = 2, J_ESQ = 3, J_DIR = 4;

    final Handler h = new Handler(Looper.getMainLooper());
    int W = 1920, H = 1080, barraH;
    int modo;
    Context oc;                 // contexto das janelas sobrepostas, na tela externa
    int tipoCamada;
    WindowManager wm;
    FrameLayout raiz, camadaMesa;
    ImageView imgFundo;
    LinearLayout colunaWidgets;

    Fundo.Mica barra;
    LinearLayout barraApps, barraEsq, bandeja;
    View espacoA;
    TextView horaBarra, dataBarra, bateriaTexto, selo;
    Icone icWifi, icBateria, icMapa;
    View painel, dica, toast;
    int painelTipo;
    View editorMapa;

    List<MotorCliente.Janela> janelas = new ArrayList<>();
    final List<String> lancados = new ArrayList<>();
    int cascata;
    int bateria = 100;
    boolean carregando;
    float temperatura;
    float ultimoX, ultimoY;

    TextView relogioGrande, relogioData, relogioSaudacao;
    LinearLayout cartaoMusica;
    TextView musicaTitulo, musicaArtista;
    ImageView musicaCapa;
    Icone musicaPlay;
    MediaController controle;
    MediaSessionManager sessoes;
    final MediaController.Callback aoTocar = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState s) { atualizarMusica(); }
        @Override public void onMetadataChanged(MediaMetadata m) { atualizarMusica(); }
    };
    final MediaSessionManager.OnActiveSessionsChangedListener aoMudarSessoes =
            new MediaSessionManager.OnActiveSessionsChangedListener() {
                public void onActiveSessionsChanged(List<MediaController> l) { escolherSessao(l); }
            };

    // ======================================================================
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        atual = this;
        Ui.d = getResources().getDisplayMetrics().density;
        String tk = getIntent().getStringExtra("token");
        if (tk != null) Apps.prefs(this).edit().putString("token", tk).apply();
        MotorCliente.token = Apps.prefs(this).getString("token", "");
        modo = Apps.prefs(this).getInt("modo", M_DESKTOP);

        Display tela = Build.VERSION.SDK_INT >= 30 ? getDisplay() : getWindowManager().getDefaultDisplay();
        android.graphics.Point p = new android.graphics.Point();
        tela.getRealSize(p);
        W = p.x; H = p.y;
        barraH = Ui.dp(56);

        // as camadas (barra, Launchpad, painéis) saem pelo serviço de acessibilidade quando ele está ligado:
        // esse tipo de janela fica acima da barra de navegação que o Android põe na tela externa
        Context base = Teclas.ativo != null ? Teclas.ativo : this;
        tipoCamada = Teclas.ativo != null ? WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY : WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY;
        oc = base.createDisplayContext(tela);
        if (Build.VERSION.SDK_INT >= 30) oc = oc.createWindowContext(tipoCamada, null);
        wm = (WindowManager) oc.getSystemService(Context.WINDOW_SERVICE);

        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            WindowManager.LayoutParams wl = getWindow().getAttributes();
            wl.setFitInsetsTypes(0);
            wl.setFitInsetsSides(0);
            getWindow().setAttributes(wl);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        // sem foco: um clique no fundo não traz a área de trabalho para cima das janelas abertas
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);

        decidirLeve();
        Widgets.iniciarHost(this);
        Apps.carregar(this);
        Fundo.carregar(this, fundoAtual(), W, H);
        montarMesa();
        setContentView(raiz);
        Galeria.agendar(this);

        if (podeCamada()) {
            montarBarra();
            if (Apps.prefs(this).getBoolean("fps_canto", false)) Ferramentas.contadorFps(this, true);
            Descanso.iniciar(this);
        }
        contarUso();

        MotorCliente.iniciar(tela(), this);
        MotorCliente.ouvir();
        Extras.vigiarDownloads(this);
        Extras.conferirVersao(this);
        Extras.tecladoBr();
        Avisos.aoChegar = new Avisos.Ouvinte() { public void chegou(StatusBarNotification s) { Balao.mostrar(Desk.this, s); } };
        Avisos.aoMudar = new Runnable() { public void run() { h.post(new Runnable() { public void run() { atualizarSino(); if (painelTipo == ACAO_AVISOS) abrirAvisos(); } }); } };

        IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        f.addAction(Intent.ACTION_TIME_TICK);
        f.addAction(ConnectivityManager.CONNECTIVITY_ACTION);
        registerReceiver(receptor, f);
        IntentFilter fp = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        fp.addAction(Intent.ACTION_PACKAGE_REMOVED);
        fp.addDataScheme("package");
        registerReceiver(pacotes, fp);
        iniciarMusica();
        h.post(relogio);
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        String tk = i.getStringExtra("token");
        if (tk != null) { Apps.prefs(this).edit().putString("token", tk).apply(); MotorCliente.token = tk; }
    }

    @Override
    protected void onDestroy() {
        if (atual == this) atual = null;
        Mapa.soltar(this);
        MotorCliente.parar();
        Avisos.aoMudar = null;
        Avisos.aoChegar = null; Balao.limpar(); Descanso.parar();
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(receptor); unregisterReceiver(pacotes); } catch (Exception ignored) {}
        if (sessoes != null) try { sessoes.removeOnActiveSessionsChangedListener(aoMudarSessoes); } catch (Exception ignored) {}
        if (controle != null) controle.unregisterCallback(aoTocar);
        fecharPainel();
        Ferramentas.soltarContador(this);
        Widgets.pararHost(); Widgets.fecharJanelas(this);
        Touchpad.tirarCursor();
        Extras.fecharPainel();
        tirar(dica); tirar(toast); tirar(editorMapa); tirar(barra);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() { /* a área de trabalho não fecha com o voltar */ }

    /**
     * Foco do teclado: se a área de trabalho é a tela de cima (nenhum app na frente), ela PRECISA aceitar foco,
     * senão o Android trava o app ("não tem janela com foco") na primeira tecla. Com um app na frente ela volta a
     * não aceitar foco, para um clique no fundo não cobrir as janelas abertas.
     */
    @Override
    public void onTopResumedActivityChanged(boolean emCima) {
        super.onTopResumedActivityChanged(emCima);
        focavel(emCima);
    }

    /** Voltar: fecha o painel aberto; senão manda Voltar para o app em foco nesta tela. */
    void voltar() {
        if (painel != null) { fecharPainel(); return; }
        if (Janelas.altAberto()) { Janelas.fechar(this); return; }
        if (MotorCliente.ligado()) {
            MotorCliente.toque("INJETAR_TECLA " + tela() + " 4 BAIXO 0");
            MotorCliente.toque("INJETAR_TECLA " + tela() + " 4 CIMA 0");
        } else if (Teclas.ativo != null) {
            Teclas.ativo.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK);
        }
    }

    /** Recentes: a faixa do Alt+Tab com as miniaturas (fica aberta até escolher). */
    void recentes() {
        if (!MotorCliente.ligado() || janelas.isEmpty()) { aviso("Nenhuma janela aberta"); return; }
        Janelas.recentes(this);
    }

    void focavel(boolean sim) {
        if (sim) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) { Descanso.tocou(this); Fundo.Mica.px = ultimoX = e.getRawX(); Fundo.Mica.py = ultimoY = e.getRawY(); return super.dispatchTouchEvent(e); }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) { Descanso.tocou(this); Fundo.Mica.px = ultimoX = e.getRawX(); Fundo.Mica.py = ultimoY = e.getRawY(); return super.dispatchGenericMotionEvent(e); }

    boolean podeCamada() { return tipoCamada == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY || Settings.canDrawOverlays(this); }

    /** O canal só abre a partir do 3º uso e no máximo uma vez por semana. */
    void contarUso() {
        android.content.SharedPreferences p = Apps.prefs(this);
        int usos = p.getInt("usos", 0) + 1;
        p.edit().putInt("usos", usos).apply();
        long ultima = p.getLong("canal_em", 0), agora = System.currentTimeMillis();
        if (usos < 3 || agora - ultima < 7L * 24 * 3600 * 1000) return;
        p.edit().putLong("canal_em", agora).apply();
        h.postDelayed(new Runnable() { public void run() {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/@xerifetech"));
            iniciar(i, limitesPara(J_JANELA));
        } }, 6000);
    }

    /**
     * Modo leve: ligado pela pessoa (Central), pelo PC (settings global xerife_desk_leve) ou sozinho na primeira vez
     * em celular com pouca memória (até 4 GB) ou marcado como "low RAM".
     */
    void decidirLeve() {
        android.content.SharedPreferences p = Apps.prefs(this);
        if (!p.getBoolean("leve_decidido", false)) {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            boolean fraco = am.isLowRamDevice() || mi.totalMem < 4400L * 1024 * 1024 || Runtime.getRuntime().availableProcessors() <= 4;
            p.edit().putBoolean("leve_decidido", true).putBoolean("leve", fraco).apply();
        }
        Ui.leve = p.getBoolean("leve", false) || Fundo.modoLeve(this);
    }

    int tela() { return Build.VERSION.SDK_INT >= 30 && getDisplay() != null ? getDisplay().getDisplayId() : getWindowManager().getDefaultDisplay().getDisplayId(); }

    int destaque() { return Apps.prefs(this).getInt("cor_" + modo, MODOS_COR[modo]); }

    String fundoAtual() { return Apps.prefs(this).getString("fundo_" + modo, MODOS_FUNDO[modo]); }

    Rect areaUtil() { return new Rect(0, 0, W, H - barraH); }
    Rect telaInteira() { return new Rect(0, 0, W, H); }
    /** janela cobrindo a tela toda (por cima da barra): tela cheia de verdade */
    boolean cheia(MotorCliente.Janela j) {
        return j != null && !j.minimizada && j.limites.left <= 0 && j.limites.top <= 0 && j.limites.right >= W && j.limites.bottom >= H;
    }
    final java.util.Map<Integer, Rect> antesCheia = new java.util.HashMap<>();
    void telaCheia(MotorCliente.Janela j) {
        if (j == null) return;
        boolean ia = !cheia(j);
        MotorCliente.frente(j.id);
        if (ia) { antesCheia.put(j.id, new Rect(j.limites)); MotorCliente.cheia(j.id, telaInteira()); }
        else {
            // volta ao tamanho de antes; se o app já abriu em tela inteira, fica maximizado com a barra
            Rect a = antesCheia.remove(j.id);
            MotorCliente.limites(j.id, a != null && !a.equals(telaInteira()) ? a : areaUtil());
        }
        if (ia && !Apps.prefs(this).getBoolean("dica_cheia", false)) {
            Apps.prefs(this).edit().putBoolean("dica_cheia", true).apply();
            aviso("Tela cheia: F11 de novo (ou Win+seta para baixo) para sair");
        }
    }

    // ======================================================================
    // Área de trabalho (fundo, ícones e widgets)
    // ======================================================================
    void montarMesa() {
        raiz = new FrameLayout(this);
        imgFundo = new ImageView(this);
        imgFundo.setScaleType(ImageView.ScaleType.FIT_XY);
        imgFundo.setImageBitmap(Fundo.tela);
        raiz.addView(imgFundo, new FrameLayout.LayoutParams(-1, -1));
        View sombra = new View(this);
        sombra.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00000000, 0x00000000, 0x66000000}));
        raiz.addView(sombra, new FrameLayout.LayoutParams(-1, -1));
        camadaMesa = new FrameLayout(this);
        raiz.addView(camadaMesa, new FrameLayout.LayoutParams(-1, -1));
        // marca d'água bem discreta no canto
        TextView marca = Ui.texto(this, "Xerife Tech", 11, 0x47FFFFFF, true);
        marca.setLetterSpacing(.06f);
        FrameLayout.LayoutParams pm = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        pm.rightMargin = Ui.dp(14); pm.bottomMargin = Ui.dp(56 + 10);
        raiz.addView(marca, pm);
        Galeria.atualizarAnimado(this);
        raiz.setOnContextClickListener(new View.OnContextClickListener() {
            public boolean onContextClick(View v) { menuMesa(); return true; }
        });
        raiz.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { menuMesa(); return true; }
        });
        raiz.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharPainel(); limparSelecao(); } });
        desenharMesa();
    }

    View selecionado;

    void limparSelecao() { if (selecionado != null) selecionado.setSelected(false); selecionado = null; }

    void desenharMesa() {
        camadaMesa.removeAllViews();
        boolean widgets = Apps.prefs(this).getBoolean("widgets", true);
        List<String> mesa = Apps.mesa(this);
        if (modo == M_TABLET) {
            // tablet: grade grande no meio da tela
            LinearLayout grade = Ui.coluna(this);
            grade.setGravity(Gravity.CENTER_HORIZONTAL);
            List<String> todos = new ArrayList<>(mesa);
            for (String f : Apps.fixados(this)) if (!todos.contains(f)) todos.add(f);
            int cols = 6, i = 0;
            LinearLayout linha = null;
            for (String pk : todos) {
                Apps.App a = Apps.porPacote.get(pk);
                if (a == null) continue;
                if (i % cols == 0) { linha = Ui.linha(this); grade.addView(linha); }
                linha.addView(iconeMesa(a, 72, 120, true));
                i++;
            }
            FrameLayout.LayoutParams pg = new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START);
            pg.leftMargin = Ui.dp(60);
            camadaMesa.addView(grade, pg);
        } else {
            // coluna de ícones à esquerda, de cima para baixo
            int cel = Ui.dp(96), alt = Ui.dp(100), topo = Ui.dp(20), linhas = Math.max(1, (H - barraH - topo * 2) / alt);
            int i = 0;
            for (String pk : mesa) {
                Apps.App a = Apps.porPacote.get(pk);
                if (a == null) continue;
                View v = iconeMesa(a, 46, 96, false);
                FrameLayout.LayoutParams pi = new FrameLayout.LayoutParams(cel, alt);
                pi.leftMargin = Ui.dp(16) + (i / linhas) * cel;
                pi.topMargin = topo + (i % linhas) * alt;
                camadaMesa.addView(v, pi);
                i++;
            }
        }
        if (widgets) {
            colunaWidgets = Ui.coluna(this);
            montarWidgets(colunaWidgets);
            ScrollView sv = new ScrollView(this);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(colunaWidgets);
            FrameLayout.LayoutParams pw = new FrameLayout.LayoutParams(Ui.dp(modo == M_JOGO ? 420 : 340), H - barraH - Ui.dp(32), Gravity.END | Gravity.TOP);
            pw.rightMargin = Ui.dp(24);
            pw.topMargin = Ui.dp(20);
            camadaMesa.addView(sv, pw);
        }
        if (!Apps.prefs(this).contains("widgets_ativos")) Apps.prefs(this).edit().putString("widgets_ativos", "clima,monitor").apply();
        camadaMesa.addView(Widgets.area(this));
        atualizarRelogio();
    }

    View iconeMesa(final Apps.App a, int tamIcone, int largura, boolean grande) {
        LinearLayout v = Ui.coluna(this);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), Ui.dp(4));
        v.setBackground(Ui.realce(12));
        ImageView im = new ImageView(this);
        im.setImageDrawable(a.icone);
        v.addView(im, Ui.lp(Ui.dp(tamIcone), Ui.dp(tamIcone)));
        TextView t = Ui.texto(this, a.nome, grande ? 13 : 12, 0xFFFFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0xCC000000);
        v.addView(t, Ui.lp(Ui.dp(largura - 8), -2, 0, Ui.dp(6), 0, 0));
        if (grande) v.setLayoutParams(Ui.lp(Ui.dp(largura), Ui.dp(largura), Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6)));
        final long[] ultimo = {0};
        v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                fecharPainel();
                long agora = System.currentTimeMillis();
                // no modo tablet um toque abre; no resto, clique duplo (como num PC)
                if (modo == M_TABLET || agora - ultimo[0] < 450) { abrir(a, J_AUTO); limparSelecao(); }
                else { limparSelecao(); selecionado = x; x.setSelected(true); }
                ultimo[0] = agora;
            }
        });
        View.OnLongClickListener menu = new View.OnLongClickListener() {
            public boolean onLongClick(View x) { menuApp(a, true); return true; }
        };
        v.setOnLongClickListener(menu);
        v.setOnContextClickListener(new View.OnContextClickListener() { public boolean onContextClick(View x) { menuApp(a, true); return true; } });
        return v;
    }

    // ---------------- widgets ----------------
    void montarWidgets(LinearLayout col) {
        int cor = destaque();
        // relógio
        Fundo.Mica rel = new Fundo.Mica(this, 22, 0x33000000);
        LinearLayout rc = Ui.coluna(this);
        rc.setPadding(Ui.dp(22), Ui.dp(18), Ui.dp(22), Ui.dp(18));
        relogioSaudacao = Ui.texto(this, "", 14, 0xCCFFFFFF, false);
        relogioGrande = Ui.fino(this, "", 68, 0xFFFFFFFF);
        relogioData = Ui.texto(this, "", 15, 0xFFFFFFFF, true);
        rc.addView(relogioSaudacao);
        rc.addView(relogioGrande, Ui.lp(-2, -2, 0, Ui.dp(4), 0, Ui.dp(4)));
        rc.addView(relogioData);
        rel.addView(rc);
        col.addView(rel, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(14)));

        if (modo == M_JOGO) {
            Fundo.Mica jg = new Fundo.Mica(this, 22, 0x33000000);
            LinearLayout jc = Ui.coluna(this);
            jc.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));
            LinearLayout cab = Ui.linha(this);
            Icone ij = new Icone(this, Icone.JOGO); ij.cor(cor);
            cab.addView(ij, Ui.lp(Ui.dp(22), Ui.dp(22)));
            cab.addView(Ui.texto(this, "  Central de jogos", 16, 0xFFFFFFFF, true));
            jc.addView(cab);
            List<Apps.App> jogos = Apps.jogos();
            if (jogos.isEmpty()) jc.addView(Ui.texto(this, "Nenhum jogo instalado ainda.", 13, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(12), 0, 0));
            LinearLayout ln = null;
            for (int i = 0; i < Math.min(9, jogos.size()); i++) {
                if (i % 3 == 0) { ln = Ui.linha(this); jc.addView(ln, Ui.lp(-1, -2, 0, Ui.dp(10), 0, 0)); }
                final Apps.App a = jogos.get(i);
                LinearLayout c = Ui.coluna(this);
                c.setGravity(Gravity.CENTER_HORIZONTAL);
                c.setPadding(Ui.dp(6), Ui.dp(10), Ui.dp(6), Ui.dp(8));
                c.setBackground(Ui.caixa(0x22FFFFFF, 14));
                ImageView im = new ImageView(this); im.setImageDrawable(a.icone);
                c.addView(im, Ui.lp(Ui.dp(56), Ui.dp(56)));
                TextView t = Ui.texto(this, a.nome, 12, 0xFFFFFFFF, false);
                t.setSingleLine(); t.setEllipsize(TextUtils.TruncateAt.END); t.setGravity(Gravity.CENTER);
                c.addView(t, Ui.lp(-1, -2, 0, Ui.dp(6), 0, 0));
                c.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { abrir(a, J_AUTO); } });
                Ui.crescerNoMouse(c, 1.05f);
                ln.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
                if (i % 3 != 2) ln.addView(new View(this), Ui.lp(Ui.dp(10), 1));
            }
            TextView dica = Ui.texto(this, "Win+K edita o mapa de teclas do jogo aberto. Controle do PC funciona como joystick.", 12, 0xAAFFFFFF, false);
            jc.addView(dica, Ui.lp(-1, -2, 0, Ui.dp(14), 0, 0));
            jg.addView(jc);
            col.addView(jg, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(14)));
        } else {
            col.addView(calendario(cor), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(14)));
        }

        // música
        cartaoMusica = Ui.linha(this);
        Fundo.Mica mus = new Fundo.Mica(this, 22, 0x33000000);
        cartaoMusica.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        musicaCapa = new ImageView(this);
        musicaCapa.setScaleType(ImageView.ScaleType.CENTER_CROP);
        musicaCapa.setBackground(Ui.caixa(0x33FFFFFF, 12));
        musicaCapa.setClipToOutline(true);
        cartaoMusica.addView(musicaCapa, Ui.lp(Ui.dp(64), Ui.dp(64)));
        LinearLayout mt = Ui.coluna(this);
        musicaTitulo = Ui.texto(this, "", 14, 0xFFFFFFFF, true);
        musicaTitulo.setSingleLine(); musicaTitulo.setEllipsize(TextUtils.TruncateAt.END);
        musicaArtista = Ui.texto(this, "", 12, 0xBBFFFFFF, false);
        musicaArtista.setSingleLine(); musicaArtista.setEllipsize(TextUtils.TruncateAt.END);
        mt.addView(musicaTitulo);
        mt.addView(musicaArtista, Ui.lp(-1, -2, 0, Ui.dp(4), 0, Ui.dp(8)));
        LinearLayout bts = Ui.linha(this);
        Icone ant = botaoIcone(Icone.ANTERIOR, 30, new View.OnClickListener() { public void onClick(View v) { if (controle != null) controle.getTransportControls().skipToPrevious(); } });
        musicaPlay = botaoIcone(Icone.PLAY, 30, new View.OnClickListener() {
            public void onClick(View v) {
                if (controle == null) return;
                PlaybackState s = controle.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) controle.getTransportControls().pause();
                else controle.getTransportControls().play();
            }
        });
        Icone prox = botaoIcone(Icone.PROXIMA, 30, new View.OnClickListener() { public void onClick(View v) { if (controle != null) controle.getTransportControls().skipToNext(); } });
        bts.addView(ant); bts.addView(musicaPlay); bts.addView(prox);
        mt.addView(bts);
        cartaoMusica.addView(mt, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(14); }});
        mus.addView(cartaoMusica);
        mus.setVisibility(View.GONE);
        cartaoMusica.setTag(mus);
        col.addView(mus, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(14)));

        col.addView(sistema(cor), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(14)));
        atualizarMusica();
    }

    View calendario(int cor) {
        Fundo.Mica m = new Fundo.Mica(this, 22, 0x33000000);
        LinearLayout c = Ui.coluna(this);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));
        Calendar hoje = Calendar.getInstance();
        String mes = new SimpleDateFormat("MMMM 'de' yyyy", new Locale("pt", "BR")).format(hoje.getTime());
        c.addView(Ui.texto(this, mes.substring(0, 1).toUpperCase() + mes.substring(1), 15, 0xFFFFFFFF, true));
        LinearLayout cab = Ui.linha(this);
        String[] dias = {"D", "S", "T", "Q", "Q", "S", "S"};
        for (String d : dias) {
            TextView t = Ui.texto(this, d, 11, 0x99FFFFFF, true);
            t.setGravity(Gravity.CENTER);
            cab.addView(t, new LinearLayout.LayoutParams(0, Ui.dp(26), 1));
        }
        c.addView(cab, Ui.lp(-1, -2, 0, Ui.dp(10), 0, 0));
        Calendar k = (Calendar) hoje.clone();
        k.set(Calendar.DAY_OF_MONTH, 1);
        int vazio = k.get(Calendar.DAY_OF_WEEK) - 1, total = k.getActualMaximum(Calendar.DAY_OF_MONTH), dia = 1;
        for (int sem = 0; sem < 6 && dia <= total; sem++) {
            LinearLayout l = Ui.linha(this);
            for (int i = 0; i < 7; i++) {
                TextView t = Ui.texto(this, "", 12, 0xFFFFFFFF, false);
                t.setGravity(Gravity.CENTER);
                if ((sem > 0 || i >= vazio) && dia <= total) {
                    t.setText(String.valueOf(dia));
                    if (dia == hoje.get(Calendar.DAY_OF_MONTH)) {
                        t.setBackground(Ui.caixa(cor, 13));
                        t.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    } else if (i == 0) t.setTextColor(0x99FFFFFF);
                    dia++;
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Ui.dp(26), 1);
                lp.setMargins(Ui.dp(3), Ui.dp(2), Ui.dp(3), Ui.dp(2));
                l.addView(t, lp);
            }
            c.addView(l);
        }
        m.addView(c);
        return m;
    }

    View sistema(int cor) {
        Fundo.Mica m = new Fundo.Mica(this, 22, 0x33000000);
        LinearLayout c = Ui.linha(this);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));
        Anel anel = new Anel(this, cor);
        anel.setTag("anel");
        c.addView(anel, Ui.lp(Ui.dp(78), Ui.dp(78)));
        LinearLayout info = Ui.coluna(this);
        StatFs st = new StatFs(Environment.getDataDirectory().getPath());
        long tot = st.getTotalBytes(), livre = st.getAvailableBytes();
        info.addView(barraInfo("Armazenamento", (tot - livre) / (float) tot,
                String.format(new Locale("pt", "BR"), "%.0f GB livres de %.0f GB", livre / 1e9, tot / 1e9), cor));
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
        info.addView(barraInfo("Memória", (mi.totalMem - mi.availMem) / (float) mi.totalMem,
                String.format(new Locale("pt", "BR"), "%.1f GB livres de %.1f GB", mi.availMem / 1e9, mi.totalMem / 1e9), cor),
                Ui.lp(-1, -2, 0, Ui.dp(12), 0, 0));
        c.addView(info, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(16); }});
        m.addView(c);
        return m;
    }

    View barraInfo(String nome, float frac, String det, int cor) {
        LinearLayout l = Ui.coluna(this);
        l.addView(Ui.texto(this, nome, 13, 0xFFFFFFFF, true));
        Barrinha b = new Barrinha(this, frac, cor);
        l.addView(b, Ui.lp(-1, Ui.dp(6), 0, Ui.dp(6), 0, Ui.dp(4)));
        l.addView(Ui.texto(this, det, 11, 0xAAFFFFFF, false));
        return l;
    }

    /** Anel da bateria. */
    final class Anel extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final int cor; final RectF r = new RectF();
        Anel(Context c, int cor) { super(c); this.cor = cor; }
        @Override protected void onDraw(Canvas k) {
            float s = Math.min(getWidth(), getHeight()), e = Ui.dp(7);
            r.set(e / 2, e / 2, s - e / 2, s - e / 2);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(e); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x26FFFFFF); k.drawArc(r, 0, 360, false, p);
            p.setColor(bateria <= 15 && !carregando ? 0xFFFF5A5F : (carregando ? 0xFF4CD964 : cor));
            k.drawArc(r, -90, 360 * bateria / 100f, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Ui.dp(17)); p.setFakeBoldText(true);
            k.drawText(bateria + "%", s / 2, s / 2 + Ui.dp(2), p);
            p.setTextSize(Ui.dp(9)); p.setFakeBoldText(false); p.setColor(0xAAFFFFFF);
            k.drawText(carregando ? "carregando" : "bateria", s / 2, s / 2 + Ui.dp(15), p);
        }
    }

    static final class Barrinha extends View {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); final float f; final int cor; final RectF r = new RectF();
        Barrinha(Context c, float f, int cor) { super(c); this.f = Math.max(0, Math.min(1, f)); this.cor = cor; }
        @Override protected void onDraw(Canvas k) {
            float h = getHeight();
            r.set(0, 0, getWidth(), h); p.setColor(0x26FFFFFF); k.drawRoundRect(r, h / 2, h / 2, p);
            r.set(0, 0, Math.max(h, getWidth() * f), h); p.setColor(cor); k.drawRoundRect(r, h / 2, h / 2, p);
        }
    }

    // ---------------- música (sessões de mídia, via acesso a notificações) ----------------
    void iniciarMusica() {
        try {
            sessoes = (MediaSessionManager) getSystemService(MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(this, Avisos.class);
            sessoes.addOnActiveSessionsChangedListener(aoMudarSessoes, cn);
            escolherSessao(sessoes.getActiveSessions(cn));
        } catch (Exception e) { sessoes = null; }
    }

    void escolherSessao(List<MediaController> l) {
        if (controle != null) controle.unregisterCallback(aoTocar);
        controle = null;
        if (l != null) for (MediaController m : l) {
            PlaybackState s = m.getPlaybackState();
            if (controle == null || (s != null && s.getState() == PlaybackState.STATE_PLAYING)) controle = m;
        }
        if (controle != null) controle.registerCallback(aoTocar, h);
        atualizarMusica();
    }

    void atualizarMusica() {
        if (cartaoMusica == null) return;
        View card = (View) cartaoMusica.getTag();
        MediaMetadata md = controle == null ? null : controle.getMetadata();
        if (md == null || md.getString(MediaMetadata.METADATA_KEY_TITLE) == null) { card.setVisibility(View.GONE); return; }
        card.setVisibility(View.VISIBLE);
        musicaTitulo.setText(md.getString(MediaMetadata.METADATA_KEY_TITLE));
        String art = md.getString(MediaMetadata.METADATA_KEY_ARTIST);
        if (art == null) art = Apps.porPacote.containsKey(controle.getPackageName()) ? Apps.porPacote.get(controle.getPackageName()).nome : "";
        musicaArtista.setText(art);
        Bitmap capa = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (capa == null) capa = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (capa != null) musicaCapa.setImageBitmap(capa);
        else {
            Apps.App a = Apps.porPacote.get(controle.getPackageName());
            musicaCapa.setImageDrawable(a == null ? null : a.icone);
        }
        PlaybackState s = controle.getPlaybackState();
        musicaPlay.tipo(s != null && s.getState() == PlaybackState.STATE_PLAYING ? Icone.PAUSA : Icone.PLAY);
    }

    // ======================================================================
    // Barra de tarefas (janela sobreposta, sempre visível)
    // ======================================================================
    WindowManager.LayoutParams params(int w, int h, int gravidade, boolean focavel, boolean tocavel) {
        int f = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
                | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!focavel) f |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        if (!tocavel) f |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h,
                tipoCamada, f, PixelFormat.TRANSLUCENT);
        lp.gravity = gravidade;
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        if (Build.VERSION.SDK_INT >= 30) { lp.setFitInsetsTypes(0); lp.setFitInsetsSides(0); }
        return lp;
    }

    void montarBarra() {
        tirar(barra);
        int cor = destaque();
        barra = new Fundo.Mica(oc, 0, 0x8C0D0E16);
        barra.borda = 0;
        LinearLayout l = Ui.linha(oc);
        l.setPadding(Ui.dp(8), 0, 0, 0);
        barra.addView(l, new FrameLayout.LayoutParams(-1, -1));
        View linhaTopo = new View(oc);
        linhaTopo.setBackgroundColor(0x1FFFFFFF);
        barra.addView(linhaTopo, new FrameLayout.LayoutParams(-1, Math.max(1, Ui.dp(1)), Gravity.TOP));

        int ic = modo == M_TABLET ? 40 : 34;
        barraEsq = Ui.linha(oc);
        // botão iniciar: quadrado com degradê da cor de destaque
        FrameLayout iniciar = new FrameLayout(oc);
        View bg = new View(oc);
        bg.setBackground(Ui.degrade(cor, Ui.mistura(cor, 0xFFFFFFFF, .35f), 10));
        iniciar.addView(bg, new FrameLayout.LayoutParams(Ui.dp(ic), Ui.dp(ic), Gravity.CENTER));
        Icone ia = new Icone(oc, Icone.APPS);
        iniciar.addView(ia, new FrameLayout.LayoutParams(Ui.dp(ic - 14), Ui.dp(ic - 14), Gravity.CENTER));
        iniciar.setBackground(Ui.realce(12));
        iniciar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { alternarLaunchpad(false); } });
        dicaNoMouse(iniciar, "Launchpad (Win)");
        Ui.crescerNoMouse(bg, 1.08f);
        barraEsq.addView(iniciar, Ui.lp(Ui.dp(ic + 12), Ui.dp(ic + 12)));
        if (Apps.prefs(this).getBoolean("nav", true)) {
            // navegação do Android: Voltar, Início (área de trabalho) e Recentes (janelas abertas)
            barraEsq.addView(botaoBarra(Icone.VOLTAR, "Voltar (Esc)", new View.OnClickListener() { public void onClick(View v) { voltar(); } }));
            View inicioNav = botaoBarra(Icone.INICIO, "Início: mostra a área de trabalho (segure para o Launchpad)", new View.OnClickListener() { public void onClick(View v) { rodar(ACAO_MESA); } });
            inicioNav.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { alternarLaunchpad(false); return true; } });
            barraEsq.addView(inicioNav);
            barraEsq.addView(botaoBarra(Icone.RECENTES, "Recentes (Alt+Tab)", new View.OnClickListener() { public void onClick(View v) { recentes(); } }));
            View sepNav = new View(oc);
            sepNav.setBackgroundColor(0x33FFFFFF);
            barraEsq.addView(sepNav, Ui.lp(Math.max(1, Ui.dp(1)), Ui.dp(24), Ui.dp(6), 0, Ui.dp(6), 0));
        }
        barraEsq.addView(botaoBarra(Icone.BUSCA, "Pesquisar (Win+S)", new View.OnClickListener() { public void onClick(View v) { alternarLaunchpad(true); } }));
        barraEsq.addView(Janelas.seletor(this));
        barraEsq.addView(botaoBarra(MODOS_ICONE[modo], "Modo: " + MODOS[modo], new View.OnClickListener() { public void onClick(View v) { menuModos(v); } }));
        View sep = new View(oc);
        sep.setBackgroundColor(0x33FFFFFF);
        barraEsq.addView(sep, Ui.lp(Math.max(1, Ui.dp(1)), Ui.dp(24), Ui.dp(8), 0, Ui.dp(6), 0));
        l.addView(barraEsq, Ui.lp(-2, -1));

        boolean centro = Apps.prefs(this).getBoolean("centro", false);
        espacoA = new View(oc);
        l.addView(espacoA, new LinearLayout.LayoutParams(0, 1, centro ? 1 : 0));
        barraApps = Ui.linha(oc);
        HorizontalScrollView hs = new HorizontalScrollView(oc);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(barraApps);
        l.addView(hs, Ui.lp(-2, -1));
        l.addView(new View(oc), new LinearLayout.LayoutParams(0, 1, 1));

        // bandeja
        bandeja = Ui.linha(oc);
        icMapa = new Icone(oc, Icone.JOGO);
        FrameLayout bm = envolver(icMapa, 20);
        bm.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { rodar(ACAO_MAPA); } });
        bm.setOnContextClickListener(new View.OnContextClickListener() { public boolean onContextClick(View v) { Mapa.ligado = !Mapa.ligado; atualizarBandeja(); aviso(Mapa.ligado ? "Mapa de teclas ligado" : "Mapa de teclas desligado"); return true; } });
        dicaNoMouse(bm, "Mapa de teclas (Win+K) · botão direito liga/desliga");
        bm.setTag("mapa");
        bandeja.addView(bm, Ui.lp(-2, -1));
        Icone vol = new Icone(oc, Icone.VOLUME);
        icWifi = new Icone(oc, Icone.WIFI);
        icBateria = new Icone(oc, Icone.BATERIA);
        bateriaTexto = Ui.texto(oc, "", 12, 0xFFFFFFFF, false);
        LinearLayout grupo = Ui.linha(oc);
        grupo.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        grupo.setBackground(Ui.realce(10));
        grupo.addView(icWifi, Ui.lp(Ui.dp(18), Ui.dp(18)));
        grupo.addView(vol, Ui.lp(Ui.dp(18), Ui.dp(18), Ui.dp(10), 0, 0, 0));
        grupo.addView(icBateria, Ui.lp(Ui.dp(22), Ui.dp(22), Ui.dp(10), 0, Ui.dp(4), 0));
        grupo.addView(bateriaTexto);
        grupo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { alternar(ACAO_CENTRAL); } });
        dicaNoMouse(grupo, "Central de controle (Win+A)");
        bandeja.addView(grupo, Ui.lp(-2, Ui.dp(40)));
        LinearLayout hora = Ui.coluna(oc);
        hora.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        hora.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        hora.setBackground(Ui.realce(10));
        horaBarra = Ui.texto(oc, "", 13, 0xFFFFFFFF, true);
        dataBarra = Ui.texto(oc, "", 11, 0xCCFFFFFF, false);
        hora.addView(horaBarra);
        hora.addView(dataBarra, Ui.lp(-2, -2, 0, Ui.dp(3), 0, 0));
        hora.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { alternar(ACAO_AVISOS); } });
        bandeja.addView(hora, Ui.lp(-2, Ui.dp(40), Ui.dp(4), 0, 0, 0));
        FrameLayout sino = new FrameLayout(oc);
        Icone isn = new Icone(oc, Icone.SINO);
        sino.addView(isn, new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER));
        selo = Ui.texto(oc, "", 9, 0xFFFFFFFF, true);
        selo.setGravity(Gravity.CENTER);
        selo.setBackground(Ui.caixa(cor, 8));
        selo.setPadding(Ui.dp(4), Ui.dp(1), Ui.dp(4), Ui.dp(1));
        FrameLayout.LayoutParams ps = new FrameLayout.LayoutParams(-2, Ui.dp(15), Gravity.TOP | Gravity.END);
        ps.topMargin = Ui.dp(6); ps.rightMargin = Ui.dp(4);
        sino.addView(selo, ps);
        sino.setBackground(Ui.realce(10));
        sino.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { alternar(ACAO_AVISOS); } });
        dicaNoMouse(sino, "Notificações (Win+N)");
        bandeja.addView(sino, Ui.lp(Ui.dp(40), Ui.dp(40), Ui.dp(2), 0, 0, 0));
        bandeja.addView(botaoBarra(Icone.CENTRAL, "Central de controle (Win+A)", new View.OnClickListener() { public void onClick(View v) { alternar(ACAO_CENTRAL); } }));
        // faixa "mostrar área de trabalho"
        View faixa = new View(oc);
        faixa.setBackground(Ui.realce(0));
        faixa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { rodar(ACAO_MESA); } });
        dicaNoMouse(faixa, "Mostrar área de trabalho (Win+D)");
        View linha = new View(oc);
        linha.setBackgroundColor(0x33FFFFFF);
        bandeja.addView(linha, Ui.lp(Math.max(1, Ui.dp(1)), Ui.dp(26), Ui.dp(6), 0, 0, 0));
        bandeja.addView(faixa, Ui.lp(Ui.dp(10), -1));
        l.addView(bandeja, Ui.lp(-2, -1));

        WindowManager.LayoutParams lp = params(-1, barraH, Gravity.BOTTOM | Gravity.START, false, true);
        lp.setTitle("Xerife Desk barra");
        wm.addView(barra, lp);
        atualizarBarra();
        atualizarBandeja();
        atualizarRelogio();
        atualizarSino();
    }

    FrameLayout envolver(View ic, int tam) {
        FrameLayout f = new FrameLayout(oc);
        f.addView(ic, new FrameLayout.LayoutParams(Ui.dp(tam), Ui.dp(tam), Gravity.CENTER));
        f.setBackground(Ui.realce(10));
        f.setLayoutParams(Ui.lp(Ui.dp(40), Ui.dp(40)));
        return f;
    }

    View botaoBarra(int tipo, String dicaTexto, View.OnClickListener l) {
        FrameLayout f = envolver(new Icone(oc, tipo), 20);
        f.setOnClickListener(l);
        dicaNoMouse(f, dicaTexto);
        LinearLayout.LayoutParams p = Ui.lp(Ui.dp(40), Ui.dp(40), Ui.dp(2), 0, Ui.dp(2), 0);
        f.setLayoutParams(p);
        return f;
    }

    Icone botaoIcone(int tipo, int tam, View.OnClickListener l) {
        Icone i = new Icone(this, tipo);
        i.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        i.setBackground(Ui.realce(15));
        i.setOnClickListener(l);
        i.setLayoutParams(Ui.lp(Ui.dp(tam), Ui.dp(tam), 0, 0, Ui.dp(8), 0));
        return i;
    }

    /** Apps da barra: fixados + janelas abertas, com marca de aberto/em foco/minimizado. */
    void atualizarBarra() {
        if (barraApps == null) return;
        barraApps.removeAllViews();
        List<String> ordem = new ArrayList<>(Apps.fixados(this));
        boolean motor = MotorCliente.ligado();
        if (motor) { for (MotorCliente.Janela j : janelas) if (Janelas.visivelNaBarra(j) && !ordem.contains(j.pacote)) ordem.add(j.pacote); }
        else for (String p : lancados) if (!ordem.contains(p)) ordem.add(p);
        int ic = modo == M_TABLET ? 36 : 30, cel = ic + 16;
        int cor = destaque();
        for (final String pk : ordem) {
            final Apps.App a = Apps.porPacote.get(pk);
            if (a == null) continue;
            MotorCliente.Janela j = janelaDe(pk);
            FrameLayout f = new FrameLayout(oc);
            f.setBackground(Ui.realce(10));
            ImageView im = new ImageView(oc);
            im.setImageDrawable(a.icone);
            if (j != null && j.minimizada) im.setAlpha(.55f);
            f.addView(im, new FrameLayout.LayoutParams(Ui.dp(ic), Ui.dp(ic), Gravity.CENTER));
            if (j != null || (!motor && lancados.contains(pk))) {
                View marca = new View(oc);
                boolean foco = j != null && j.foco && !j.minimizada;
                marca.setBackground(Ui.caixa(foco ? cor : 0xAAFFFFFF, 2));
                FrameLayout.LayoutParams pm = new FrameLayout.LayoutParams(Ui.dp(foco ? 18 : 6), Ui.dp(3), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                pm.bottomMargin = Ui.dp(2);
                f.addView(marca, pm);
                if (foco) f.setBackground(Ui.caixa(0x1FFFFFFF, 10));
            }
            f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cliqueBarra(a); } });
            f.setOnContextClickListener(new View.OnContextClickListener() { public boolean onContextClick(View v) { menuApp(a, false); return true; } });
            f.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View v) { menuApp(a, false); return true; } });
            dicaNoMouse(f, a.nome + (j == null ? "" : (j.minimizada ? " · minimizado" : (j.foco ? " · em uso" : " · aberto"))));
            Ui.crescerNoMouse(im, 1.12f);
            barraApps.addView(f, Ui.lp(Ui.dp(cel), Ui.dp(cel), Ui.dp(2), 0, Ui.dp(2), 0));
        }
    }

    void atualizarBandeja() {
        if (bandeja == null) return;
        View m = bandeja.findViewWithTag("mapa");
        MotorCliente.Janela f = focada();
        boolean temPerfil = f != null && !Mapa.perfil(this, f.pacote).isEmpty();
        if (m != null) m.setVisibility(modo == M_JOGO || temPerfil ? View.VISIBLE : View.GONE);
        if (icMapa != null) icMapa.cor(Mapa.ligado && temPerfil ? destaque() : 0xFFFFFFFF);
        if (icBateria != null) {
            icBateria.nivel = bateria / 100f;
            icBateria.carregando = carregando;
            icBateria.invalidate();
            bateriaTexto.setText(bateria + "%" + (modo == M_JOGO && temperatura > 0 ? String.format(new Locale("pt", "BR"), "  %.0f°C", temperatura) : ""));
        }
        if (icWifi != null) {
            boolean wifi = false;
            try {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
                wifi = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            } catch (Exception ignored) {}
            icWifi.tipo(wifi ? Icone.WIFI : Icone.SEM_WIFI);
        }
    }

    void atualizarSino() {
        if (selo == null) return;
        int n = Avisos.lista().size();
        selo.setText(n > 9 ? "9+" : String.valueOf(n));
        selo.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
    }

    final Runnable relogio = new Runnable() {
        public void run() { atualizarRelogio(); h.postDelayed(this, 15000); }
    };

    void atualizarRelogio() {
        Calendar c = Calendar.getInstance();
        Locale br = new Locale("pt", "BR");
        String hm = new SimpleDateFormat("HH:mm", br).format(c.getTime());
        if (horaBarra != null) { horaBarra.setText(hm); dataBarra.setText(new SimpleDateFormat("dd/MM/yyyy", br).format(c.getTime())); }
        if (relogioGrande != null) {
            relogioGrande.setText(hm);
            String d = new SimpleDateFormat("EEEE, d 'de' MMMM", br).format(c.getTime());
            relogioData.setText(d.substring(0, 1).toUpperCase() + d.substring(1));
            int hr = c.get(Calendar.HOUR_OF_DAY);
            relogioSaudacao.setText(hr < 5 ? "Boa madrugada" : hr < 12 ? "Bom dia" : hr < 18 ? "Boa tarde" : "Boa noite");
        }
    }

    // ---------------- dica ao passar o mouse ----------------
    void dicaNoMouse(final View v, final String texto) {
        v.setOnHoverListener(new View.OnHoverListener() {
            public boolean onHover(View x, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_HOVER_ENTER) mostrarDica(x, texto);
                else if (e.getAction() == MotionEvent.ACTION_HOVER_EXIT) esconderDica();
                return false;
            }
        });
    }

    final Runnable some = new Runnable() { public void run() { tirar(dica); dica = null; } };

    void mostrarDica(View alvo, String texto) {
        h.removeCallbacks(some);
        tirar(dica);
        TextView t = Ui.texto(oc, texto, 12, 0xFFFFFFFF, false);
        t.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        t.setBackground(Ui.caixa(0xF0181A24, 8, 0x33FFFFFF));
        t.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int[] loc = new int[2];
        alvo.getLocationOnScreen(loc);
        WindowManager.LayoutParams lp = params(-2, -2, Gravity.TOP | Gravity.START, false, false);
        lp.x = Math.max(Ui.dp(4), Math.min(W - t.getMeasuredWidth() - Ui.dp(4), loc[0] + alvo.getWidth() / 2 - t.getMeasuredWidth() / 2));
        lp.y = H - barraH - t.getMeasuredHeight() - Ui.dp(8);
        dica = t;
        t.setAlpha(0f);
        try { wm.addView(t, lp); t.animate().alpha(1f).setDuration(Ui.leve ? 0 : 120).setStartDelay(Ui.leve ? 0 : 250).start(); } catch (Exception ignored) {}
    }

    void esconderDica() { h.removeCallbacks(some); h.postDelayed(some, 60); }

    void aviso(String s) {
        tirar(toast);
        if (!podeCamada()) return;
        TextView t = Ui.texto(oc, s, 14, 0xFFFFFFFF, true);
        t.setPadding(Ui.dp(18), Ui.dp(10), Ui.dp(18), Ui.dp(10));
        t.setBackground(Ui.caixa(0xF0181A24, 20, Ui.alfa(destaque(), 0x88)));
        WindowManager.LayoutParams lp = params(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, false, false);
        lp.y = barraH + Ui.dp(18);
        toast = t;
        try { wm.addView(t, lp); } catch (Exception ignored) {}
        final View este = t;
        h.postDelayed(new Runnable() { public void run() { if (toast == este) { tirar(toast); toast = null; } } }, 2200);
    }

    void tirar(View v) {
        if (v == null) return;
        try { wm.removeViewImmediate(v); } catch (Exception ignored) {}
    }

    // ======================================================================
    // Janelas
    // ======================================================================
    String ultimoModoJogo;

    @Override
    public void janelas(List<MotorCliente.Janela> l) {
        // ignora a própria área de trabalho
        List<MotorCliente.Janela> f = new ArrayList<>();
        for (MotorCliente.Janela j : l) if (!j.pacote.equals(getPackageName())) f.add(j);
        boolean mudou = f.size() != janelas.size();
        if (!mudou) for (int i = 0; i < f.size(); i++) {
            MotorCliente.Janela a = f.get(i), b = janelas.get(i);
            if (a.id != b.id || a.foco != b.foco || a.minimizada != b.minimizada || !a.limites.equals(b.limites)) { mudou = true; break; }
        }
        janelas = f;
        if (mudou) { atualizarBarra(); atualizarBandeja(); }
        // tela cheia: a barra some enquanto o app em tela inteira estiver na frente
        if (barra != null) {
            MotorCliente.Janela fo = focada();
            int vis = fo != null && fo.foco && cheia(fo) ? View.GONE : View.VISIBLE;
            if (barra.getVisibility() != vis) barra.setVisibility(vis);
        }
        Janelas.atualizar(this, f);
        Mapa.sincronizarMotor(this);
        // modo desempenho: liga o modo de jogo do Android no app que está na frente
        if (Apps.prefs(this).getBoolean("desempenho", false)) {
            MotorCliente.Janela fo = focada();
            if (fo != null && !fo.pacote.equals(ultimoModoJogo)) { ultimoModoJogo = fo.pacote; MotorCliente.mandar("JOGO_MODO " + fo.pacote); }
        }
    }

    @Override
    public void estado(boolean ligado) {
        atualizarBarra();
        if (ligado && Apps.prefs(this).getBoolean("leve", false) && !Fundo.modoLeve(this)) MotorCliente.mandar("LEVE 1");
        if (ligado && Apps.prefs(this).getBoolean("desempenho", false)) { MotorCliente.mandar("DESEMPENHO 1"); ultimoModoJogo = null; }
        int esc = Apps.prefs(this).getInt("escala", 100);
        if (ligado && esc > 100) MotorCliente.mandar("ESCALA " + tela() + " " + esc);
    }

    MotorCliente.Janela janelaDe(String pk) {
        for (MotorCliente.Janela j : janelas) if (j.pacote.equals(pk)) return j;
        return null;
    }

    MotorCliente.Janela focada() {
        for (MotorCliente.Janela j : janelas) if (j.foco && !j.minimizada) return j;
        for (MotorCliente.Janela j : janelas) if (j.visivel && !j.minimizada) return j;
        return null;
    }

    void cliqueBarra(Apps.App a) {
        fecharPainel();
        MotorCliente.Janela j = MotorCliente.ligado() ? janelaDe(a.pacote) : null;
        if (j == null) { abrir(a, J_AUTO); return; }
        if (j.foco && !j.minimizada) MotorCliente.minimizar(j.id);
        else MotorCliente.frente(j.id);
    }

    Rect limitesPara(int jeito) {
        Rect u = areaUtil();
        if (jeito == J_AUTO) {
            if (modo == M_TABLET || modo == M_JOGO) jeito = J_CHEIA;
            else if (modo == M_LADO) {
                boolean esq = false;
                for (MotorCliente.Janela j : janelas) if (!j.minimizada && j.limites.left == 0 && j.limites.right <= W / 2 + 2) esq = true;
                jeito = esq ? J_DIR : J_ESQ;
            } else jeito = J_JANELA;
        }
        switch (jeito) {
            case J_CHEIA: return u;
            case J_ESQ: return new Rect(0, 0, W / 2, u.bottom);
            case J_DIR: return new Rect(W / 2, 0, W, u.bottom);
            default:
                int w = Math.min(Ui.dp(1280), W * 2 / 3), hh = Math.min(Ui.dp(800), u.height() * 5 / 6);
                int x = (W - w) / 2 - Ui.dp(96) + (cascata % 6) * Ui.dp(36), y = Ui.dp(40) + (cascata % 6) * Ui.dp(30);
                cascata++;
                return new Rect(x, y, x + w, Math.min(u.bottom, y + hh));
        }
    }

    void abrir(Apps.App a, int jeito) {
        MenuIniciar.registrarUso(this, a.pacote);
        fecharPainel();
        MotorCliente.Janela j = MotorCliente.ligado() ? janelaDe(a.pacote) : null;
        if (j != null) {
            if (jeito == J_AUTO) MotorCliente.frente(j.id);
            else MotorCliente.limites(j.id, limitesPara(jeito));
            return;
        }
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(a.cn)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        iniciar(i, limitesPara(jeito));
        if (!lancados.contains(a.pacote)) lancados.add(a.pacote);
        atualizarBarra();
    }

    void iniciar(Intent i, Rect limites) {
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(tela());
        if (limites != null) o.setLaunchBounds(limites);
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle()); }
        catch (Exception e) { aviso("Não deu para abrir: " + e.getMessage()); }
    }

    /** Ações dos atalhos de teclado (vêm do serviço Teclas) e dos menus. */
    void rodar(final int acao) {
        h.post(new Runnable() { public void run() { executar(acao); } });
    }

    void executar(int acao) {
        try { executar2(acao); } catch (Throwable t) { android.util.Log.e("XerifeDesk", "erro na acao " + acao, t); aviso("Erro: " + t.getMessage()); }
    }

    void executar2(int acao) {
        MotorCliente.Janela f = focada();
        boolean motor = MotorCliente.ligado();
        switch (acao) {
            case ACAO_LAUNCHPAD: alternarLaunchpad(false); break;
            case ACAO_BUSCA: alternarLaunchpad(true); break;
            case ACAO_CENTRAL: case ACAO_AVISOS: alternar(acao); break;
            case ACAO_MESA:
                fecharPainel();
                if (motor) for (MotorCliente.Janela j : janelas) if (!j.minimizada) MotorCliente.minimizar(j.id);
                if (!motor) iniciar(new Intent(this, Desk.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT), null);
                break;
            case ACAO_MAXIMIZAR: if (f != null && motor) { if (cheia(f)) telaCheia(f); else MotorCliente.maximizar(f.id, areaUtil()); } else semMotor(); break;
            case ACAO_TELA_CHEIA: if (f != null && motor) telaCheia(f); else semMotor(); break;
            case ACAO_MINIMIZAR: if (f != null && motor) MotorCliente.minimizar(f.id); else semMotor(); break;
            case ACAO_ESQUERDA: if (f != null && motor) MotorCliente.limites(f.id, limitesPara(J_ESQ)); else semMotor(); break;
            case ACAO_DIREITA: if (f != null && motor) MotorCliente.limites(f.id, limitesPara(J_DIR)); else semMotor(); break;
            case ACAO_FECHAR: if (f != null && motor) MotorCliente.fechar(f.id); else semMotor(); break;
            case ACAO_ALT_TAB:
                if (motor) { Janelas.altTab(this); break; }
                if (motor && janelas.size() > 1) {
                    // traz a janela que estava logo atrás da atual
                    MotorCliente.Janela alvo = null;
                    boolean passou = false;
                    for (MotorCliente.Janela j : janelas) {
                        if (j == f) { passou = true; continue; }
                        if (passou || f == null) { alvo = j; break; }
                    }
                    if (alvo == null) alvo = janelas.get(janelas.size() - 1);
                    MotorCliente.frente(alvo.id);
                    Apps.App a = Apps.porPacote.get(alvo.pacote);
                    if (a != null) aviso(a.nome);
                }
                break;
            case ACAO_MAPA:
                if (f == null) { aviso("Abra um jogo primeiro"); break; }
                if (!motor) { semMotor(); break; }
                abrirEditorMapa(f);
                break;
            case ACAO_ARQUIVOS: abrirArquivos(); break;
        }
    }

    void semMotor() {
        if (!MotorCliente.ligado()) aviso("Motor de janelas desligado: abra o Xerife Desk pelo atalho do PC");
    }

    void abrirArquivos() {
        if (!Apps.prefs(this).getBoolean("arquivos_do_sistema", false)) { iniciar(new Intent(this, Explorador.class), limitesPara(J_JANELA)); return; }
        String[] ops = {"com.google.android.documentsui", "com.android.documentsui", "com.google.android.apps.nbu.files"};
        for (String p : ops) { Apps.App a = Apps.porPacote.get(p); if (a != null) { abrir(a, J_JANELA); return; } }
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(Uri.parse("content://com.android.externalstorage.documents/root/primary"), "vnd.android.document/root");
        iniciar(i, limitesPara(J_JANELA));
    }

    void abrirEditorMapa(final MotorCliente.Janela j) {
        tirar(editorMapa);
        fecharPainel();
        Mapa.soltar(this);
        editorMapa = Mapa.editor(this, j, new Runnable() {
            public void run() { tirar(editorMapa); editorMapa = null; atualizarBandeja(); }
        });
        WindowManager.LayoutParams lp = params(j.limites.width(), j.limites.height(), Gravity.TOP | Gravity.START, false, true);
        lp.x = j.limites.left; lp.y = j.limites.top;
        wm.addView(editorMapa, lp);
    }

    // ======================================================================
    // Painéis: Launchpad, central, avisos, menus
    // ======================================================================
    void alternar(int tipo) {
        if (painel != null && painelTipo == tipo) { fecharPainel(); return; }
        if (tipo == ACAO_CENTRAL) abrirCentral(); else abrirAvisos();
    }

    void fecharPainel() {
        if (painel == null) return;
        final View v = painel;
        painel = null;
        painelTipo = 0;
        v.animate().alpha(0f).setDuration(Ui.leve ? 0 : 110).withEndAction(new Runnable() { public void run() { tirar(v); } }).start();
    }

    /** Põe o conteúdo numa camada que cobre a tela (menos a barra); clicar fora fecha. */
    FrameLayout abrirPainel(int tipo, View conteudo, FrameLayout.LayoutParams pos, boolean focavel, int corFundo) {
        if (painel != null) { tirar(painel); painel = null; }
        esconderDica();
        final FrameLayout capa = new FrameLayout(oc) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_ESCAPE || e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) fecharPainel();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        capa.setBackgroundColor(corFundo);
        capa.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharPainel(); } });
        conteudo.setClickable(true);
        capa.addView(conteudo, pos);
        WindowManager.LayoutParams lp = params(-1, H - barraH, Gravity.TOP | Gravity.START, focavel, true);
        if (focavel) lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE;
        painel = capa;
        painelTipo = tipo;
        capa.setAlpha(0f);
        wm.addView(capa, lp);
        capa.animate().alpha(1f).setDuration(Ui.leve ? 0 : 140).start();
        conteudo.setTranslationY(Ui.dp(14));
        conteudo.animate().translationY(0).setDuration(Ui.leve ? 0 : 200).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        return capa;
    }

    // ---------------- Launchpad ----------------
    int abaLaunchpad;

    void alternarLaunchpad(final boolean buscar) {
        if (MenuIniciar.usarMenu(this)) { MenuIniciar.alternar(this); return; }
        if (painel != null && painelTipo == ACAO_LAUNCHPAD) { fecharPainel(); return; }
        abrirLaunchpad(buscar);
    }

    void abrirLaunchpad(boolean buscar) {
        final int cor = destaque();
        Fundo.Mica fundo = new Fundo.Mica(oc, 0, 0x59000000);
        fundo.borda = 0;
        LinearLayout col = Ui.coluna(oc);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(0, Ui.dp(36), 0, 0);
        fundo.addView(col, new FrameLayout.LayoutParams(-1, -1));

        // busca
        LinearLayout caixa = Ui.linha(oc);
        caixa.setPadding(Ui.dp(16), 0, Ui.dp(16), 0);
        caixa.setBackground(Ui.caixa(0x33FFFFFF, 22, 0x33FFFFFF));
        Icone lupa = new Icone(oc, Icone.BUSCA);
        lupa.cor(0xCCFFFFFF);
        caixa.addView(lupa, Ui.lp(Ui.dp(18), Ui.dp(18)));
        final EditText busca = new EditText(oc);
        busca.setHint("Pesquisar apps");
        busca.setHintTextColor(0x99FFFFFF);
        busca.setTextColor(0xFFFFFFFF);
        busca.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(15));
        busca.setBackground(null);
        busca.setSingleLine();
        busca.setImeOptions(EditorInfo.IME_ACTION_GO);
        caixa.addView(busca, new LinearLayout.LayoutParams(0, -1, 1) {{ leftMargin = Ui.dp(10); }});
        col.addView(caixa, Ui.lp(Ui.dp(520), Ui.dp(44)));

        // abas
        final LinearLayout abas = Ui.linha(oc);
        col.addView(abas, Ui.lp(-2, -2, 0, Ui.dp(18), 0, Ui.dp(10)));

        final ScrollView sv = new ScrollView(oc);
        sv.setVerticalScrollBarEnabled(false);
        final LinearLayout grade = Ui.coluna(oc);
        grade.setGravity(Gravity.CENTER_HORIZONTAL);
        grade.setPadding(0, Ui.dp(8), 0, Ui.dp(24));
        sv.addView(grade);
        col.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));

        final Runnable[] preencher = new Runnable[1];
        final Runnable desenharAbas = new Runnable() {
            public void run() {
                abas.removeAllViews();
                for (int i = 0; i < Apps.CATEGORIAS.length; i++) {
                    final int n = i;
                    TextView t = Ui.texto(oc, Apps.CATEGORIAS[i], 13, 0xFFFFFFFF, i == abaLaunchpad);
                    t.setPadding(Ui.dp(16), Ui.dp(7), Ui.dp(16), Ui.dp(7));
                    t.setBackground(i == abaLaunchpad ? Ui.caixa(Ui.alfa(cor, 0xCC), 16) : Ui.realce(16));
                    t.setOnClickListener(new View.OnClickListener() {
                        public void onClick(View v) { abaLaunchpad = n; preencher[0].run(); }
                    });
                    abas.addView(t, Ui.lp(-2, -2, Ui.dp(4), 0, Ui.dp(4), 0));
                }
            }
        };
        final List<Apps.App> resultado = new ArrayList<>();
        preencher[0] = new Runnable() {
            public void run() {
                desenharAbas.run();
                grade.removeAllViews();
                resultado.clear();
                String q = busca.getText().toString().trim().toLowerCase(new Locale("pt", "BR"));
                for (Apps.App a : Apps.todos) {
                    if (q.length() > 0) { if (!semAcento(a.nome.toLowerCase()).contains(semAcento(q))) continue; }
                    else if (!Apps.naAba(a, abaLaunchpad)) continue;
                    resultado.add(a);
                }
                int cel = Ui.dp(128), cols = Math.max(4, Math.min(9, (W - Ui.dp(160)) / cel));
                LinearLayout ln = null;
                for (int i = 0; i < resultado.size(); i++) {
                    if (i % cols == 0) { ln = Ui.linha(oc); ln.setGravity(Gravity.CENTER_HORIZONTAL); grade.addView(ln, Ui.lp(cols * cel, -2)); }
                    ln.addView(iconeLaunchpad(resultado.get(i), cel, i == 0 && q.length() > 0));
                }
                if (resultado.isEmpty()) grade.addView(Ui.texto(oc, "Nada encontrado", 15, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(40), 0, 0));
            }
        };
        busca.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { preencher[0].run(); sv.scrollTo(0, 0); }
        });
        busca.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (!resultado.isEmpty()) abrir(resultado.get(0), J_AUTO);
                return true;
            }
        });
        preencher[0].run();

        FrameLayout capa = abrirPainel(ACAO_LAUNCHPAD, fundo, new FrameLayout.LayoutParams(-1, -1), true, 0);
        capa.setBackgroundColor(0);
        fundo.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharPainel(); } });
        fundo.setScaleX(1.04f); fundo.setScaleY(1.04f);
        fundo.animate().scaleX(1f).scaleY(1f).setDuration(Ui.leve ? 0 : 220).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
        busca.requestFocus();
        if (buscar) {
            busca.postDelayed(new Runnable() { public void run() {
                InputMethodManager imm = (InputMethodManager) oc.getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.showSoftInput(busca, 0);
            } }, 150);
        }
    }

    static String semAcento(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    View iconeLaunchpad(final Apps.App a, int cel, boolean primeiro) {
        LinearLayout v = Ui.coluna(oc);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        v.setPadding(Ui.dp(6), Ui.dp(12), Ui.dp(6), Ui.dp(6));
        v.setBackground(primeiro ? Ui.caixa(0x26FFFFFF, 16) : Ui.realce(16));
        ImageView im = new ImageView(oc);
        im.setImageDrawable(a.icone);
        v.addView(im, Ui.lp(Ui.dp(64), Ui.dp(64)));
        TextView t = Ui.texto(oc, a.nome, 13, 0xFFFFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setShadowLayer(Ui.dp(2), 0, Ui.dp(1), 0x99000000);
        v.addView(t, Ui.lp(-1, -2, 0, Ui.dp(8), 0, 0));
        v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { abrir(a, J_AUTO); } });
        v.setOnContextClickListener(new View.OnContextClickListener() { public boolean onContextClick(View x) { menuApp(a, false); return true; } });
        v.setOnLongClickListener(new View.OnLongClickListener() { public boolean onLongClick(View x) { menuApp(a, false); return true; } });
        Ui.crescerNoMouse(im, 1.1f);
        v.setLayoutParams(Ui.lp(cel, cel, 0, 0, 0, 0));
        return v;
    }

    // ---------------- Central de controle ----------------
    void abrirCentral() {
        final int cor = destaque();
        Fundo.Mica m = new Fundo.Mica(oc, 22, 0xB3101119);
        LinearLayout c = Ui.coluna(oc);
        c.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(18));
        ScrollView sv = new ScrollView(oc);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(c);
        m.addView(sv);

        LinearLayout cab = Ui.linha(oc);
        cab.addView(Ui.texto(oc, "Central de controle", 17, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView st = Ui.texto(oc, MotorCliente.ligado() ? "● motor ligado" : "● motor desligado", 11,
                MotorCliente.ligado() ? 0xFF4CD964 : 0xFFFFB020, true);
        cab.addView(st);
        c.addView(cab);

        // modos 2x2
        c.addView(titulo("Modo de operar"));
        for (int lnI = 0; lnI < 2; lnI++) {
            LinearLayout ln = Ui.linha(oc);
            for (int k = 0; k < 2; k++) {
                final int md = lnI * 2 + k;
                LinearLayout t = Ui.linha(oc);
                t.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
                t.setBackground(md == modo ? Ui.caixa(Ui.alfa(cor, 0xD9), 14) : Ui.caixa(0x1FFFFFFF, 14));
                Icone ic = new Icone(oc, MODOS_ICONE[md]);
                t.addView(ic, Ui.lp(Ui.dp(22), Ui.dp(22)));
                LinearLayout tx = Ui.coluna(oc);
                tx.addView(Ui.texto(oc, MODOS[md], 13, 0xFFFFFFFF, true));
                tx.addView(Ui.texto(oc, MODOS_DESC[md], 10, 0xCCFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(3), 0, 0));
                t.addView(tx, Ui.lp(-2, -2, Ui.dp(10), 0, 0, 0));
                t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { mudarModo(md); } });
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, Ui.dp(64), 1);
                pl.setMargins(k == 0 ? 0 : Ui.dp(5), Ui.dp(5), k == 0 ? Ui.dp(5) : 0, Ui.dp(5));
                ln.addView(t, pl);
            }
            c.addView(ln);
        }

        // volume
        c.addView(titulo("Volume"));
        LinearLayout lv = Ui.linha(oc);
        Icone iv = new Icone(oc, Icone.VOLUME);
        lv.addView(iv, Ui.lp(Ui.dp(20), Ui.dp(20)));
        final AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
        SeekBar sb = new SeekBar(oc);
        sb.setMax(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        sb.setProgress(am.getStreamVolume(AudioManager.STREAM_MUSIC));
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(cor));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { if (u) am.setStreamVolume(AudioManager.STREAM_MUSIC, p, 0); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        lv.addView(sb, new LinearLayout.LayoutParams(0, -2, 1));
        c.addView(lv);

        // atalhos
        c.addView(titulo("Controles"));
        c.addView(Controles.grade(this));
        c.addView(titulo("Atalhos"));
        LinearLayout at = Ui.linha(oc);
        at.addView(atalho(Icone.WIFI, "Wi-Fi", new Runnable() { public void run() { iniciar(new Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY), null); } }));
        at.addView(atalho(Icone.BLUETOOTH, "Bluetooth", new Runnable() { public void run() { iniciar(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS), limitesPara(J_JANELA)); } }));
        at.addView(atalho(Icone.PASTA, "Arquivos", new Runnable() { public void run() { abrirArquivos(); } }));
        at.addView(atalho(Icone.JOGO, Mapa.ligado ? "Mapa: sim" : "Mapa: não", new Runnable() { public void run() { Mapa.ligado = !Mapa.ligado; atualizarBandeja(); abrirCentral(); } }));
        at.addView(atalho(Icone.ENGRENAGEM, "Ajustes", new Runnable() { public void run() { iniciar(new Intent(Settings.ACTION_SETTINGS), limitesPara(J_JANELA)); } }));
        c.addView(at);
        LinearLayout at2 = Ui.linha(oc);
        at2.addView(atalho(Icone.RAIO, "Ferramentas", new Runnable() { public void run() { Ferramentas.abrir(Desk.this); } }));
        at2.addView(atalho(Icone.IMAGEM, "Limpeza", new Runnable() { public void run() { Ferramentas.abrir(Desk.this, 0); } }));
        at2.addView(atalho(Icone.APPS, "Tarefas", new Runnable() { public void run() { Ferramentas.abrir(Desk.this, 2); } }));
        at2.addView(atalho(Icone.JOGO, "Desempenho", new Runnable() { public void run() { Ferramentas.abrir(Desk.this, 3); } }));
        c.addView(at2);

        // papel de parede
        c.addView(titulo("Papel de parede (" + MODOS[modo] + ")"));
        c.addView(Galeria.painel(this));
        c.addView(opcao("Iniciar como menu (em vez do Launchpad)", MenuIniciar.usarMenu(this), new Runnable() { public void run() { MenuIniciar.definirEstilo(Desk.this, !MenuIniciar.usarMenu(Desk.this)); abrirCentral(); } }));

        // cor
        c.addView(titulo("Cor de destaque"));
        LinearLayout cs = Ui.linha(oc);
        for (final int k : CORES) {
            View b = new View(oc);
            b.setBackground(k == cor ? Ui.caixa(k, 14, 0xFFFFFFFF) : Ui.caixa(k, 14));
            b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                Apps.prefs(Desk.this).edit().putInt("cor_" + modo, k).apply(); refazer(); abrirCentral();
            } });
            cs.addView(b, Ui.lp(Ui.dp(28), Ui.dp(28), 0, 0, Ui.dp(10), 0));
        }
        c.addView(cs);

        // opções
        c.addView(titulo("Aparência"));
        c.addView(opcao("Ícones da barra no centro", Apps.prefs(this).getBoolean("centro", false), new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putBoolean("centro", !Apps.prefs(Desk.this).getBoolean("centro", false)).apply(); refazer(); abrirCentral();
        } }));
        c.addView(opcao("Widgets na área de trabalho", Apps.prefs(this).getBoolean("widgets", true), new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putBoolean("widgets", !Apps.prefs(Desk.this).getBoolean("widgets", true)).apply(); desenharMesa(); abrirCentral();
        } }));
        c.addView(opcao("Botões de navegação na barra (◁ ○ □)", Apps.prefs(this).getBoolean("nav", true), new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putBoolean("nav", !Apps.prefs(Desk.this).getBoolean("nav", true)).apply(); refazer(); abrirCentral(); } }));
        c.addView(opcao("Balões de notificação", Apps.prefs(this).getBoolean("baloes", true), new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putBoolean("baloes", !Apps.prefs(Desk.this).getBoolean("baloes", true)).apply(); abrirCentral(); } }));
        c.addView(opcao("Descanso de tela (10 min)", Apps.prefs(this).getInt("descanso_min", 10) > 0, new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putInt("descanso_min", Apps.prefs(Desk.this).getInt("descanso_min", 10) > 0 ? 0 : 10).apply(); abrirCentral(); } }));
        c.addView(opcao("Contador de FPS no canto", Apps.prefs(this).getBoolean("fps_canto", false), new Runnable() { public void run() {
            Ferramentas.contadorFps(Desk.this, !Apps.prefs(Desk.this).getBoolean("fps_canto", false)); abrirCentral(); } }));

        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(400), Math.min(Ui.dp(760), H - barraH - Ui.dp(24)), Gravity.BOTTOM | Gravity.END);
        p.rightMargin = Ui.dp(12); p.bottomMargin = Ui.dp(12);
        abrirPainel(ACAO_CENTRAL, m, p, false, 0);
    }

    TextView titulo(String s) {
        TextView t = Ui.texto(oc, s.toUpperCase(new Locale("pt", "BR")), 11, 0x99FFFFFF, true);
        t.setLetterSpacing(.08f);
        t.setLayoutParams(Ui.lp(-2, -2, 0, Ui.dp(18), 0, Ui.dp(8)));
        return t;
    }

    View atalho(int tipo, String nome, final Runnable r) {
        LinearLayout v = Ui.coluna(oc);
        v.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout b = new FrameLayout(oc);
        b.setBackground(Ui.caixa(0x1FFFFFFF, 14));
        b.addView(new Icone(oc, tipo), new FrameLayout.LayoutParams(Ui.dp(22), Ui.dp(22), Gravity.CENTER));
        v.addView(b, Ui.lp(Ui.dp(52), Ui.dp(46)));
        TextView t = Ui.texto(oc, nome, 11, 0xDDFFFFFF, false);
        v.addView(t, Ui.lp(-2, -2, 0, Ui.dp(6), 0, 0));
        v.setOnClickListener(new View.OnClickListener() { public void onClick(View x) { fecharPainel(); r.run(); } });
        Ui.crescerNoMouse(b, 1.06f);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        return v;
    }

    View opcao(String nome, boolean ligado, final Runnable r) {
        LinearLayout l = Ui.linha(oc);
        l.setPadding(Ui.dp(4), Ui.dp(8), Ui.dp(4), Ui.dp(8));
        l.setBackground(Ui.realce(8));
        l.addView(Ui.texto(oc, nome, 13, 0xFFFFFFFF, false), new LinearLayout.LayoutParams(0, -2, 1));
        FrameLayout ch = new FrameLayout(oc);
        ch.setBackground(Ui.caixa(ligado ? destaque() : 0x33FFFFFF, 11));
        View bola = new View(oc);
        bola.setBackground(Ui.caixa(0xFFFFFFFF, 8));
        ch.addView(bola, new FrameLayout.LayoutParams(Ui.dp(16), Ui.dp(16), Gravity.CENTER_VERTICAL | (ligado ? Gravity.END : Gravity.START)) {{ leftMargin = Ui.dp(3); rightMargin = Ui.dp(3); }});
        l.addView(ch, Ui.lp(Ui.dp(40), Ui.dp(22)));
        l.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { r.run(); } });
        return l;
    }

    // ---------------- notificações ----------------
    void abrirAvisos() {
        Fundo.Mica m = new Fundo.Mica(oc, 22, 0xB3101119);
        m.addView(Balao.central(this));
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(Ui.dp(400), H - barraH - Ui.dp(24), Gravity.BOTTOM | Gravity.END);
        p.rightMargin = Ui.dp(12); p.bottomMargin = Ui.dp(12);
        abrirPainel(ACAO_AVISOS, m, p, false, 0);
    }

    View cartaoAviso(final StatusBarNotification s) {
        Notification n = s.getNotification();
        LinearLayout v = Ui.linha(oc);
        v.setGravity(Gravity.TOP);
        v.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(8), Ui.dp(12));
        v.setBackground(Ui.caixa(0x1AFFFFFF, 14));
        ImageView im = new ImageView(oc);
        Apps.App a = Apps.porPacote.get(s.getPackageName());
        Drawable ic = null;
        try { if (n.getLargeIcon() != null) ic = n.getLargeIcon().loadDrawable(this); } catch (Exception ignored) {}
        if (ic == null && a != null) ic = a.icone;
        im.setImageDrawable(ic);
        im.setClipToOutline(true);
        im.setBackground(Ui.caixa(0x00000000, 10));
        v.addView(im, Ui.lp(Ui.dp(36), Ui.dp(36)));
        LinearLayout tx = Ui.coluna(oc);
        String app = a != null ? a.nome : s.getPackageName();
        CharSequence quando = DateUtils.getRelativeTimeSpanString(s.getPostTime(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        tx.addView(Ui.texto(oc, app + " · " + quando, 11, 0x99FFFFFF, false));
        CharSequence ti = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence te = n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (te == null) te = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        TextView tt = Ui.texto(oc, ti == null ? "" : ti.toString(), 13, 0xFFFFFFFF, true);
        tx.addView(tt, Ui.lp(-2, -2, 0, Ui.dp(4), 0, 0));
        if (te != null) {
            TextView tb = Ui.texto(oc, te.toString(), 12, 0xDDFFFFFF, false);
            tb.setMaxLines(3);
            tb.setEllipsize(TextUtils.TruncateAt.END);
            tb.setLineSpacing(Ui.dp(2), 1f);
            tx.addView(tb, Ui.lp(-2, -2, 0, Ui.dp(4), 0, 0));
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
                PendingIntent pi = s.getNotification().contentIntent;
                if (pi == null) return;
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setLaunchDisplayId(tela());
                o.setLaunchBounds(limitesPara(J_AUTO));
                try { pi.send(Desk.this, 0, null, null, null, null, o.toBundle()); } catch (Exception ignored) {}
                if ((s.getNotification().flags & Notification.FLAG_AUTO_CANCEL) != 0) Avisos.apagar(s);
                fecharPainel();
            }
        });
        return v;
    }

    // ---------------- menus de contexto ----------------
    static final class Item {
        final String nome; final Runnable r; final boolean perigo;
        Item(String n, Runnable r, boolean p) { nome = n; this.r = r; perigo = p; }
    }

    void menu(List<Item> itens, float x, float y, boolean acimaDaBarra) {
        Fundo.Mica m = new Fundo.Mica(oc, 14, 0xD9141520);
        LinearLayout c = Ui.coluna(oc);
        c.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        m.addView(c);
        for (final Item it : itens) {
            if (it == null) {
                View s = new View(oc);
                s.setBackgroundColor(0x22FFFFFF);
                c.addView(s, Ui.lp(-1, Math.max(1, Ui.dp(1)), Ui.dp(8), Ui.dp(4), Ui.dp(8), Ui.dp(4)));
                continue;
            }
            TextView t = Ui.texto(oc, it.nome, 13, it.perigo ? 0xFFFF6B6B : 0xFFFFFFFF, false);
            t.setPadding(Ui.dp(12), Ui.dp(9), Ui.dp(24), Ui.dp(9));
            t.setBackground(Ui.realce(8));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharPainel(); it.r.run(); } });
            c.addView(t, Ui.lp(-1, -2));
        }
        c.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int mw = Math.max(Ui.dp(220), c.getMeasuredWidth()), mh = c.getMeasuredHeight();
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(mw, mh, Gravity.TOP | Gravity.START);
        p.leftMargin = (int) Math.max(Ui.dp(6), Math.min(W - mw - Ui.dp(6), x));
        int ymax = H - barraH - mh - Ui.dp(6);
        p.topMargin = (int) Math.max(Ui.dp(6), Math.min(ymax, acimaDaBarra ? ymax : y));
        abrirPainel(99, m, p, false, 0);
    }

    void menuApp(final Apps.App a, final boolean daMesa) {
        List<Item> l = new ArrayList<>();
        final MotorCliente.Janela j = MotorCliente.ligado() ? janelaDe(a.pacote) : null;
        if (j != null) {
            l.add(new Item("Trazer para frente", new Runnable() { public void run() { MotorCliente.frente(j.id); } }, false));
            l.add(new Item("Tamanho fixo...", new Runnable() { public void run() { Janelas.menuTamanhos(Desk.this, j, ultimoXTela(), ultimoYTela()); } }, false));
            for (int ar = 0; ar < 4; ar++) {
                if (ar == Janelas.atual) continue;
                final int alvoArea = ar;
                l.add(new Item("Mover para a área " + (ar + 1), new Runnable() { public void run() { Janelas.moverPara(j.id, alvoArea); Janelas.irPara(Desk.this, Janelas.atual); } }, false));
            }
            l.add(new Item(j.minimizada ? "Restaurar" : "Minimizar", new Runnable() { public void run() { if (j.minimizada) MotorCliente.frente(j.id); else MotorCliente.minimizar(j.id); } }, false));
            l.add(new Item("Maximizar / restaurar tamanho", new Runnable() { public void run() { MotorCliente.maximizar(j.id, areaUtil()); } }, false));
            l.add(new Item(cheia(j) ? "Sair da tela cheia (F11)" : "Tela cheia (F11)", new Runnable() { public void run() { telaCheia(j); } }, false));
            l.add(new Item("Encaixar à esquerda", new Runnable() { public void run() { MotorCliente.limites(j.id, limitesPara(J_ESQ)); } }, false));
            l.add(new Item("Encaixar à direita", new Runnable() { public void run() { MotorCliente.limites(j.id, limitesPara(J_DIR)); } }, false));
            l.add(new Item("Janela no centro", new Runnable() { public void run() { MotorCliente.limites(j.id, limitesPara(J_JANELA)); } }, false));
            l.add(new Item("Mapear teclas deste app", new Runnable() { public void run() { MotorCliente.frente(j.id); abrirEditorMapa(j); } }, false));
            l.add(null);
        } else {
            l.add(new Item("Abrir", new Runnable() { public void run() { abrir(a, J_AUTO); } }, false));
            l.add(new Item("Abrir em janela", new Runnable() { public void run() { abrir(a, J_JANELA); } }, false));
            l.add(new Item("Abrir em tela inteira", new Runnable() { public void run() { abrir(a, J_CHEIA); } }, false));
            l.add(new Item("Abrir na metade esquerda", new Runnable() { public void run() { abrir(a, J_ESQ); } }, false));
            l.add(new Item("Abrir na metade direita", new Runnable() { public void run() { abrir(a, J_DIR); } }, false));
            l.add(null);
        }
        final boolean fixado = Apps.fixados(this).contains(a.pacote);
        l.add(new Item(fixado ? "Desafixar da barra" : "Fixar na barra", new Runnable() { public void run() { Apps.alternar(Desk.this, "fixados", a.pacote); atualizarBarra(); if (modo == M_TABLET) desenharMesa(); } }, false));
        final boolean naMesa = Apps.mesa(this).contains(a.pacote);
        l.add(new Item(naMesa ? "Tirar da área de trabalho" : "Pôr na área de trabalho", new Runnable() { public void run() { Apps.alternar(Desk.this, "mesa", a.pacote); desenharMesa(); } }, false));
        l.add(new Item("Informações do app", new Runnable() { public void run() {
            iniciar(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pacote)), limitesPara(J_JANELA)); } }, false));
        if (j != null) {
            l.add(null);
            l.add(new Item("Fechar janela", new Runnable() { public void run() { MotorCliente.fechar(j.id); } }, true));
        }
        boolean naBarra = !daMesa && (painel == null || painelTipo != ACAO_LAUNCHPAD);
        menu(l, ultimoXTela(), ultimoYTela(), naBarra);
    }

    float ultimoXTela() { return Fundo.Mica.px >= 0 ? Fundo.Mica.px : ultimoX; }

    float ultimoYTela() { return Fundo.Mica.py >= 0 ? Fundo.Mica.py : ultimoY; }

    void menuMesa() {
        List<Item> l = new ArrayList<>();
        l.add(new Item("Abrir Launchpad", new Runnable() { public void run() { alternarLaunchpad(false); } }, false));
        l.add(new Item("Adicionar widget...", new Runnable() { public void run() { Widgets.abrirEscolhedor(Desk.this); } }, false));
        l.add(new Item("Ferramentas (limpeza, tarefas, desempenho)", new Runnable() { public void run() { Ferramentas.abrir(Desk.this); } }, false));
        l.add(new Item("Central de controle e papel de parede", new Runnable() { public void run() { abrirCentral(); } }, false));
        l.add(null);
        for (int i = 0; i < MODOS.length; i++) {
            final int md = i;
            l.add(new Item((i == modo ? "✓  " : "     ") + "Modo " + MODOS[i], new Runnable() { public void run() { mudarModo(md); } }, false));
        }
        l.add(null);
        final boolean w = Apps.prefs(this).getBoolean("widgets", true);
        l.add(new Item(w ? "Ocultar widgets" : "Mostrar widgets", new Runnable() { public void run() {
            Apps.prefs(Desk.this).edit().putBoolean("widgets", !w).apply(); desenharMesa(); } }, false));
        l.add(new Item("Atualizar", new Runnable() { public void run() { Apps.carregar(Desk.this); refazer(); } }, false));
        menu(l, ultimoX, ultimoY, false);
    }

    void menuModos(View ancora) {
        int[] loc = new int[2];
        ancora.getLocationOnScreen(loc);
        List<Item> l = new ArrayList<>();
        for (int i = 0; i < MODOS.length; i++) {
            final int md = i;
            l.add(new Item((i == modo ? "✓  " : "     ") + MODOS[i] + "  ·  " + MODOS_DESC[i], new Runnable() { public void run() { mudarModo(md); } }, false));
        }
        menu(l, loc[0], 0, true);
    }

    // ======================================================================
    // Modo, fundo, cor
    // ======================================================================
    void mudarModo(int md) {
        fecharPainel();
        if (md == modo) return;
        modo = md;
        Apps.prefs(this).edit().putInt("modo", md).apply();
        barraH = Ui.dp(56);
        Fundo.carregar(this, fundoAtual(), W, H);
        imgFundo.setImageBitmap(Fundo.tela);
        refazer();
        // reorganiza as janelas abertas para o novo modo
        if (MotorCliente.ligado()) {
            int n = 0;
            for (MotorCliente.Janela j : janelas) {
                if (j.minimizada) continue;
                Rect r;
                if (modo == M_LADO) r = limitesPara(n % 2 == 0 ? J_ESQ : J_DIR);
                else if (modo == M_DESKTOP) r = limitesPara(J_JANELA);
                else r = areaUtil();
                MotorCliente.limites(j.id, r);
                n++;
            }
        }
        aviso("Modo " + MODOS[md]);
    }

    void mudarFundo(String nome) {
        Apps.prefs(this).edit().putString("fundo_" + modo, nome).apply();
        Fundo.carregar(this, nome, W, H);
        imgFundo.setImageBitmap(Fundo.tela);
        refazer();
        abrirCentral();
    }

    void refazer() {
        desenharMesa();
        if (podeCamada()) montarBarra();
    }

    static final int PEDIR_IMAGEM = 7;

    void escolherImagem() {
        fecharPainel();
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        ActivityOptions o = ActivityOptions.makeBasic();
        o.setLaunchDisplayId(tela());
        o.setLaunchBounds(limitesPara(J_JANELA));
        try { startActivityForResult(i, PEDIR_IMAGEM, o.toBundle()); } catch (Exception e) { aviso("Sem app para escolher imagem"); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (Galeria.aoResultado(this, req, res, data)) return;
        if (Widgets.aoResultado(this, req, res, data)) return;
        if (req != PEDIR_IMAGEM || res != RESULT_OK || data == null || data.getData() == null) return;
        try {
            String nome = Fundo.salvarProprio(this, getContentResolver().openInputStream(data.getData()));
            if (nome != null) mudarFundo(nome); else aviso("Não deu para usar essa imagem");
        } catch (Exception e) { aviso("Não deu para usar essa imagem"); }
    }

    // ======================================================================
    final BroadcastReceiver receptor = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_BATTERY_CHANGED.equals(i.getAction())) {
                int lv = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                bateria = Math.round(lv * 100f / Math.max(1, sc));
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0);
                carregando = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                temperatura = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f;
                View anel = raiz == null ? null : raiz.findViewWithTag("anel");
                if (anel != null) anel.invalidate();
            } else if (Intent.ACTION_TIME_TICK.equals(i.getAction())) {
                atualizarRelogio();
            }
            atualizarBandeja();
        }
    };

    final BroadcastReceiver pacotes = new BroadcastReceiver() {
        public void onReceive(Context c, Intent i) { Apps.carregar(Desk.this); refazer(); }
    };
}
