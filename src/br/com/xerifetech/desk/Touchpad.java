package br.com.xerifetech.desk;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** O celular vira touchpad (e controle de jogo) para a tela externa onde o Desk está aberto. */
public final class Touchpad extends Activity {
    // posição do ponteiro na tela externa (compartilhada com o cursor)
    private static float px = -1, py = -1;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Pad pad;
    private LinearLayout controle;
    private TextView aviso, btnModo;
    private EditText digitar;
    private boolean modoControle, ignorarTexto;
    private int sens = 5;

    // ---------------------------------------------------------------- cursor próprio na tela externa
    private static View cursorView;
    private static Desk cursorDono;
    private static WindowManager.LayoutParams cursorLp;
    private static final Runnable esconder = new Runnable() { public void run() { tirarCursor(); } };

    private static final class Seta extends View {
        private final Path caminho = new Path();
        private final Paint pBranco = new Paint(Paint.ANTI_ALIAS_FLAG), pBorda = new Paint(Paint.ANTI_ALIAS_FLAG);

        Seta(Context c) {
            super(c);
            float e = Ui.dp(1.5f);
            caminho.moveTo(1 * e, 1 * e);
            caminho.lineTo(1 * e, 17 * e);
            caminho.lineTo(5 * e, 13 * e);
            caminho.lineTo(8 * e, 19.5f * e);
            caminho.lineTo(10.5f * e, 18.5f * e);
            caminho.lineTo(7.5f * e, 12.2f * e);
            caminho.lineTo(13 * e, 12.2f * e);
            caminho.close();
            pBranco.setColor(0xFFFFFFFF);
            pBranco.setStyle(Paint.Style.FILL);
            pBorda.setColor(0xFF111118);
            pBorda.setStyle(Paint.Style.STROKE);
            pBorda.setStrokeWidth(Math.max(2, Ui.dp(1.4f)));
            pBorda.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas c) {
            c.drawPath(caminho, pBranco);
            c.drawPath(caminho, pBorda);
        }
    }

    /** Cria ou atualiza o cursor (janela sobreposta pequena, não tocável); some 3 s depois do último movimento. */
    static void cursor(Desk d, float x, float y) {
        try {
            if (cursorView == null || cursorDono != d || cursorView.getParent() == null) {
                tirarCursor();
                cursorView = new Seta(d.oc);
                cursorLp = d.params(Ui.dp(24), Ui.dp(32), Gravity.TOP | Gravity.LEFT, false, false);
                cursorLp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                cursorLp.x = Math.round(x);
                cursorLp.y = Math.round(y);
                d.wm.addView(cursorView, cursorLp);
                cursorDono = d;
            } else {
                cursorLp.x = Math.round(x);
                cursorLp.y = Math.round(y);
                d.wm.updateViewLayout(cursorView, cursorLp);
            }
            d.h.removeCallbacks(esconder);
            d.h.postDelayed(esconder, 3000);
        } catch (Throwable t) {
            android.util.Log.e("XerifeDesk", "cursor", t);
        }
    }

    static void tirarCursor() {
        try {
            if (cursorView != null && cursorDono != null) cursorDono.wm.removeViewImmediate(cursorView);
        } catch (Throwable ignored) {}
        if (cursorDono != null) cursorDono.h.removeCallbacks(esconder);
        cursorView = null;
        cursorDono = null;
    }

    // ---------------------------------------------------------------- área do touchpad
    private final class Pad extends View {
        private final Paint tinta = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float ultX, ultY, cx0, cy0, ultCx, ultCy, acumV, acumH;
        private long ultT, inicioT, ultEnvio;
        private boolean moveu, doisDedos, arrastando, rolou;
        private int maxDedos;
        private final Runnable segurar = new Runnable() {
            public void run() {
                if (moveu || doisDedos || arrastando) return;
                Desk d = Desk.atual;
                if (d == null) return;
                arrastando = true;
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                MotorCliente.toque("DEDO " + d.tela() + " 0 BAIXO " + (int) px + " " + (int) py);
                cursor(d, px, py);
            }
        };

        Pad(Context c) {
            super(c);
            setBackground(Ui.caixa(0xFF161824, 22, 0x33FFFFFF));
            tinta.setTextAlign(Paint.Align.CENTER);
            tinta.setColor(0x55FFFFFF);
            tinta.setTextSize(Ui.dp(14));
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            Desk d = Desk.atual;
            String t = d == null ? "Abra o Desk no PC primeiro"
                    : "1 dedo move  -  toque clica  -  2 dedos: rolar / botão direito  -  segure e arraste";
            // quebra em duas linhas para caber
            if (d == null) c.drawText(t, getWidth() / 2f, getHeight() / 2f, tinta);
            else {
                c.drawText("1 dedo move, toque clica", getWidth() / 2f, getHeight() / 2f - Ui.dp(10), tinta);
                c.drawText("2 dedos rolam; toque com 2 = botão direito", getWidth() / 2f, getHeight() / 2f + Ui.dp(10), tinta);
                c.drawText("segure e arraste para mover janelas", getWidth() / 2f, getHeight() / 2f + Ui.dp(30), tinta);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            final Desk d = Desk.atual;
            if (d == null) {
                aviso.setVisibility(View.VISIBLE);
                invalidate();
                return true;
            }
            aviso.setVisibility(View.GONE);
            if (px < 0 || px > d.W || py < 0 || py > d.H) { px = d.W / 2f; py = d.H / 2f; }
            final int tela = d.tela();
            long agora = SystemClock.uptimeMillis();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    moveu = doisDedos = arrastando = rolou = false;
                    maxDedos = 1;
                    inicioT = agora;
                    ultX = e.getX();
                    ultY = e.getY();
                    ultT = agora;
                    h.postDelayed(segurar, 380);
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (arrastando) break;
                    h.removeCallbacks(segurar);
                    doisDedos = true;
                    maxDedos = Math.max(maxDedos, e.getPointerCount());
                    cx0 = ultCx = (e.getX(0) + e.getX(1)) / 2;
                    cy0 = ultCy = (e.getY(0) + e.getY(1)) / 2;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (doisDedos && e.getPointerCount() >= 2) {
                        float cx = (e.getX(0) + e.getX(1)) / 2, cy = (e.getY(0) + e.getY(1)) / 2;
                        if (!rolou && Math.hypot(cx - cx0, cy - cy0) < Ui.dp(8)) break;
                        rolou = true;
                        acumV += (cy - ultCy) / Ui.dp(22);
                        acumH += -(cx - ultCx) / Ui.dp(22);
                        ultCx = cx;
                        ultCy = cy;
                        int v = (int) acumV, hh = (int) acumH;
                        if ((v != 0 || hh != 0) && agora - ultEnvio >= 16) {
                            MotorCliente.toque("ROLAR " + tela + " " + (int) px + " " + (int) py + " " + v + " " + hh);
                            acumV -= v;
                            acumH -= hh;
                            ultEnvio = agora;
                        }
                        break;
                    }
                    if (doisDedos) break;
                    float dx = e.getX() - ultX, dy = e.getY() - ultY;
                    if (!moveu && Math.hypot(e.getX() - ultX, e.getY() - ultY) < Ui.dp(4) && !arrastando) break;
                    long dt = Math.max(1, agora - ultT);
                    // aceleração: quanto mais rápido o dedo, mais o ponteiro anda
                    float vel = (float) Math.hypot(dx, dy) / dt / Ui.dp(0.6f);
                    float ganho = (0.6f + sens * 0.18f) * (1f + Math.min(3f, vel));
                    if (!moveu) { moveu = true; h.removeCallbacks(segurar); }
                    px = Math.max(0, Math.min(d.W - 1, px + dx * ganho));
                    py = Math.max(0, Math.min(d.H - 1, py + dy * ganho));
                    ultX = e.getX();
                    ultY = e.getY();
                    ultT = agora;
                    if (agora - ultEnvio >= 8) {
                        if (arrastando) MotorCliente.toque("DEDO " + tela + " 0 MOVE " + (int) px + " " + (int) py);
                        else MotorCliente.toque("PAIRAR " + tela + " " + (int) px + " " + (int) py);
                        ultEnvio = agora;
                    }
                    cursor(d, px, py);
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    h.removeCallbacks(segurar);
                    long dur = agora - inicioT;
                    if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        if (arrastando) {
                            MotorCliente.toque("DEDO " + tela + " 0 CIMA " + (int) px + " " + (int) py);
                        } else if (doisDedos) {
                            if (!rolou && dur < 450) { MotorCliente.toque("CLIQUE " + tela + " " + (int) px + " " + (int) py + " DIR"); cursor(d, px, py); }
                        } else if (!moveu && dur < 300) {
                            MotorCliente.toque("CLIQUE " + tela + " " + (int) px + " " + (int) py + " ESQ");
                            cursor(d, px, py);
                        }
                    } else if (arrastando) {
                        MotorCliente.toque("DEDO " + tela + " 0 CIMA " + (int) px + " " + (int) py);
                    }
                    arrastando = false;
                    doisDedos = false;
                    acumV = acumH = 0;
                    break;
            }
            return true;
        }
    }

    // ---------------------------------------------------------------- atividade
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.d = getResources().getDisplayMetrics().density;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        sens = Apps.prefs(this).getInt("touchpad_sens", 5);

        LinearLayout raiz = Ui.coluna(this);
        raiz.setBackgroundColor(0xFF0B0C14);
        raiz.setPadding(Ui.dp(12), Ui.dp(36), Ui.dp(12), Ui.dp(12));

        // topo: título e sensibilidade
        LinearLayout topo = Ui.linha(this);
        topo.addView(Ui.texto(this, "Touchpad", 16, 0xFFFFFFFF, true), new LinearLayout.LayoutParams(0, -2, 1));
        topo.addView(Ui.texto(this, "Sensib.", 12, 0x99FFFFFF, false), Ui.lp(-2, -2, 0, 0, Ui.dp(8), 0));
        SeekBar sb = new SeekBar(this);
        sb.setMax(9);
        sb.setProgress(sens - 1);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                sens = p + 1;
                Apps.prefs(Touchpad.this).edit().putInt("touchpad_sens", sens).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        topo.addView(sb, Ui.lp(Ui.dp(130), -2));
        raiz.addView(topo, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));

        // centro: touchpad e, por cima, o texto de aviso; ou os botões de controle
        FrameLayout centro = new FrameLayout(this);
        pad = new Pad(this);
        centro.addView(pad, new FrameLayout.LayoutParams(-1, -1));
        aviso = Ui.texto(this, "Abra o Desk no PC primeiro", 16, 0xFFFFB020, true);
        aviso.setGravity(Gravity.CENTER);
        centro.addView(aviso, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        controle = montarControle();
        controle.setVisibility(View.GONE);
        centro.addView(controle, new FrameLayout.LayoutParams(-1, -1));
        raiz.addView(centro, new LinearLayout.LayoutParams(-1, 0, 1));

        // campo invisível que recebe o teclado do celular
        digitar = new EditText(this);
        digitar.setBackground(null);
        digitar.setTextColor(0x00000000);
        digitar.setCursorVisible(false);
        digitar.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        digitar.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_FULLSCREEN | EditorInfo.IME_ACTION_SEND);
        digitar.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable s) {
                if (ignorarTexto || s.length() == 0) return;
                String t = s.toString();
                ignorarTexto = true;
                s.clear();
                ignorarTexto = false;
                for (int i = 0; i < t.length(); i++) enviarChar(t.charAt(i));
            }
        });
        digitar.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int code, KeyEvent ev) {
                if (code == KeyEvent.KEYCODE_DEL || code == KeyEvent.KEYCODE_ENTER || (code >= KeyEvent.KEYCODE_DPAD_UP && code <= KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    if (ev.getAction() == KeyEvent.ACTION_DOWN) tecla(code, true);
                    else if (ev.getAction() == KeyEvent.ACTION_UP) tecla(code, false);
                    return true;
                }
                return false;
            }
        });
        digitar.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int a, KeyEvent ev) { toque(KeyEvent.KEYCODE_ENTER); return true; }
        });
        raiz.addView(digitar, Ui.lp(Ui.dp(1), Ui.dp(1)));

        // barra de baixo
        LinearLayout barra = Ui.linha(this);
        barra.addView(botao("Esq", 0xFF2A2D42, new Runnable() { public void run() { clicar("ESQ"); } }), peso());
        barra.addView(botao("Dir", 0xFF2A2D42, new Runnable() { public void run() { clicar("DIR"); } }), peso());
        barra.addView(botao("Teclado", 0xFF2A2D42, new Runnable() { public void run() { abrirTeclado(); } }), peso());
        barra.addView(botao("Voltar", 0xFF2A2D42, new Runnable() { public void run() { toque(KeyEvent.KEYCODE_BACK); } }), peso());
        barra.addView(botao("Início", 0xFF2A2D42, new Runnable() {
            public void run() { Desk d = Desk.atual; if (d != null) d.rodar(Desk.ACAO_LAUNCHPAD); }
        }), peso());
        btnModo = botao("Controle", 0xFF5B46C8, new Runnable() { public void run() { alternarModo(); } });
        barra.addView(btnModo, peso());
        raiz.addView(barra, Ui.lp(-1, Ui.dp(52), 0, Ui.dp(10), 0, 0));

        setContentView(raiz);
    }

    private LinearLayout.LayoutParams peso() {
        LinearLayout.LayoutParams p = Ui.lp(0, -1, Ui.dp(2), 0, Ui.dp(2), 0);
        p.weight = 1;
        return p;
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        aviso.setVisibility(Desk.atual == null ? View.VISIBLE : View.GONE);
        pad.invalidate();
    }

    @Override
    protected void onPause() {
        soltarTudo();
        tirarCursor();
        super.onPause();
    }

    private void soltarTudo() {
        if (Desk.atual != null && MotorCliente.ligado()) MotorCliente.toque("SOLTAR_TUDO");
    }

    // ---------------------------------------------------------------- botões e comandos
    private TextView botao(String s, int cor, final Runnable acao) {
        TextView t = Ui.texto(this, s, 12, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.caixa(cor, 14));
        t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { acao.run(); } });
        return t;
    }

    private int tela() { Desk d = Desk.atual; return d != null ? d.tela() : 0; }

    private void clicar(String lado) {
        Desk d = Desk.atual;
        if (d == null) { aviso.setVisibility(View.VISIBLE); return; }
        if (px < 0) { px = d.W / 2f; py = d.H / 2f; }
        MotorCliente.toque("CLIQUE " + d.tela() + " " + (int) px + " " + (int) py + " " + lado);
        cursor(d, px, py);
    }

    private void tecla(int code, boolean baixo) { tecla(code, baixo, 0); }

    private void tecla(int code, boolean baixo, int meta) {
        if (Desk.atual == null) return;
        MotorCliente.toque("TECLA " + tela() + " " + code + (baixo ? " BAIXO " : " CIMA ") + meta);
    }

    private void toque(int code) { tecla(code, true); tecla(code, false); }

    /** Converte o caractere em teclas (com Shift quando precisa) e manda ao motor. */
    private void enviarChar(char c) {
        if (c == '\n') { toque(KeyEvent.KEYCODE_ENTER); return; }
        KeyEvent[] ev = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(new char[]{c});
        if (ev == null) return;
        for (KeyEvent k : ev) tecla(k.getKeyCode(), k.getAction() == KeyEvent.ACTION_DOWN, k.getMetaState());
    }

    private void abrirTeclado() {
        digitar.requestFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        imm.showSoftInput(digitar, InputMethodManager.SHOW_FORCED);
    }

    private void alternarModo() {
        modoControle = !modoControle;
        soltarTudo();
        pad.setVisibility(modoControle ? View.GONE : View.VISIBLE);
        controle.setVisibility(modoControle ? View.VISIBLE : View.GONE);
        if (modoControle) aviso.setVisibility(View.GONE);
        else onResume();
        btnModo.setText(modoControle ? "Touchpad" : "Controle");
    }

    // ---------------------------------------------------------------- modo controle (direcional + A/B/X/Y)
    private LinearLayout montarControle() {
        LinearLayout c = Ui.coluna(this);
        c.setGravity(Gravity.CENTER);
        c.setBackground(Ui.caixa(0xFF161824, 22, 0x33FFFFFF));
        LinearLayout linha = Ui.linha(this);
        linha.setGravity(Gravity.CENTER);

        // direcional em cruz
        LinearLayout cruz = Ui.coluna(this);
        cruz.setGravity(Gravity.CENTER_HORIZONTAL);
        cruz.addView(tecla("▲", KeyEvent.KEYCODE_DPAD_UP, 0xFF2A2D42, 64), Ui.lp(Ui.dp(64), Ui.dp(64)));
        LinearLayout meio = Ui.linha(this);
        meio.addView(tecla("◀", KeyEvent.KEYCODE_DPAD_LEFT, 0xFF2A2D42, 64), Ui.lp(Ui.dp(64), Ui.dp(64)));
        meio.addView(new View(this), Ui.lp(Ui.dp(40), Ui.dp(64)));
        meio.addView(tecla("▶", KeyEvent.KEYCODE_DPAD_RIGHT, 0xFF2A2D42, 64), Ui.lp(Ui.dp(64), Ui.dp(64)));
        cruz.addView(meio);
        cruz.addView(tecla("▼", KeyEvent.KEYCODE_DPAD_DOWN, 0xFF2A2D42, 64), Ui.lp(Ui.dp(64), Ui.dp(64)));

        // botões de ação em losango: Y em cima, A embaixo, X à esquerda, B à direita
        LinearLayout acoes = Ui.coluna(this);
        acoes.setGravity(Gravity.CENTER_HORIZONTAL);
        acoes.addView(tecla("Y", KeyEvent.KEYCODE_BUTTON_Y, 0xFFB38A00, 60), Ui.lp(Ui.dp(60), Ui.dp(60)));
        LinearLayout m2 = Ui.linha(this);
        m2.addView(tecla("X", KeyEvent.KEYCODE_BUTTON_X, 0xFF2D6DC4, 60), Ui.lp(Ui.dp(60), Ui.dp(60)));
        m2.addView(new View(this), Ui.lp(Ui.dp(36), Ui.dp(60)));
        m2.addView(tecla("B", KeyEvent.KEYCODE_BUTTON_B, 0xFFC4372D, 60), Ui.lp(Ui.dp(60), Ui.dp(60)));
        acoes.addView(m2);
        acoes.addView(tecla("A", KeyEvent.KEYCODE_BUTTON_A, 0xFF2E9A4A, 60), Ui.lp(Ui.dp(60), Ui.dp(60)));

        linha.addView(cruz, Ui.lp(-2, -2, 0, 0, Ui.dp(30), 0));
        linha.addView(acoes);
        c.addView(linha);
        c.addView(Ui.texto(this, "Os botões mandam teclas de controle para a tela externa", 12, 0x77FFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(24), 0, 0));
        return c;
    }

    /** Botão que mantém a tecla apertada enquanto o dedo está nele. */
    private View tecla(String rotulo, final int code, int cor, float tam) {
        TextView t = Ui.texto(this, rotulo, 20, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        final android.graphics.drawable.GradientDrawable fundo = Ui.caixa(cor, tam / 2);
        t.setBackground(fundo);
        final int corBase = cor;
        t.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        fundo.setColor(Ui.mistura(corBase, 0xFFFFFFFF, .35f));
                        v.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP);
                        tecla(code, true);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        fundo.setColor(corBase);
                        tecla(code, false);
                        return true;
                }
                return true;
            }
        });
        return t;
    }
}
