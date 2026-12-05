package br.com.xerifetech.desk;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Mapeamento de teclas e mouse para toques, por app. Posições em fração da janela do jogo.
 * Tipos: TOQUE (tecla segura = dedo apoiado), DIRECIONAL (WASD, dedo 0), MIRA (mouse vira câmera, dedo 8),
 * MACRO (uma tecla dispara uma sequência de toques). Cada elemento tem seu dedo fixo (1..7, depois 9).
 * Cliques do mouse: use as "teclas" especiais MOUSE_ESQ / MOUSE_DIR (só valem com a mira ligada).
 * Perfis em prefs "mapa_<pacote>" (JSON v2; o formato antigo, uma lista, continua sendo lido).
 */
final class Mapa {
    static final int TOQUE = 0, DIRECIONAL = 1, MIRA = 2, MACRO = 3;
    static final int MOUSE_ESQ = -100, MOUSE_DIR = -101;
    private static final int DEDO_DIR = 0, DEDO_MIRA = 8;

    static final class Elem {
        int tipo, tecla = -1;
        float fx = .5f, fy = .5f, raio = .14f;
        List<float[]> pontos = new ArrayList<>();   // MACRO: {fx, fy, atraso em ms antes deste toque}
        int dedo;                                    // calculado ao carregar o perfil

        Elem copia() {
            Elem e = new Elem();
            e.tipo = tipo; e.tecla = tecla; e.fx = fx; e.fy = fy; e.raio = raio;
            for (float[] p : pontos) e.pontos.add(p.clone());
            return e;
        }
    }

    static final class Perfil {
        List<Elem> el = new ArrayList<>();
        float sensMira = 1f, sensDir = 1f;
        int teclaMira = KeyEvent.KEYCODE_GRAVE;   // com o padrão, F1 também liga/desliga
    }

    interface Espera { void tecla(int k); }

    static Espera esperandoTecla;
    static boolean ligado = true;

    // ---------- perfis ----------
    static Perfil carregar(Context c, String pacote) {
        try {
            String s = Apps.prefs(c).getString("mapa_" + pacote, null);
            if (s != null) return doJson(s);
        } catch (Exception ignored) {}
        Perfil p = pronto(pacote);
        return p != null ? p : new Perfil();
    }

    /** Lista de elementos do app (salvos ou prontos). Usada pelo Desk para saber se há perfil. */
    static List<Elem> perfil(Context c, String pacote) { return carregar(c, pacote).el; }

    static void salvar(Context c, String pacote, Perfil p) {
        try { Apps.prefs(c).edit().putString("mapa_" + pacote, paraJson(p)).apply(); } catch (Exception ignored) {}
        cachePacote = null;
        dicasPacote = null;
    }

    static String paraJson(Perfil p) throws Exception {
        JSONObject o = new JSONObject();
        o.put("v", 2); o.put("sm", p.sensMira); o.put("sd", p.sensDir); o.put("tm", p.teclaMira);
        JSONArray a = new JSONArray();
        for (Elem e : p.el) {
            JSONObject j = new JSONObject();
            j.put("t", e.tipo); j.put("k", e.tecla); j.put("x", e.fx); j.put("y", e.fy); j.put("r", e.raio);
            if (!e.pontos.isEmpty()) {
                JSONArray pa = new JSONArray();
                for (float[] q : e.pontos) pa.put(new JSONArray().put(q[0]).put(q[1]).put(q[2]));
                j.put("p", pa);
            }
            a.put(j);
        }
        o.put("e", a);
        return o.toString();
    }

    static Perfil doJson(String s) throws Exception {
        s = s.trim();
        Perfil p = new Perfil();
        JSONArray a;
        if (s.startsWith("[")) a = new JSONArray(s);
        else {
            JSONObject o = new JSONObject(s);
            p.sensMira = (float) o.optDouble("sm", 1);
            p.sensDir = (float) o.optDouble("sd", 1);
            p.teclaMira = o.optInt("tm", KeyEvent.KEYCODE_GRAVE);
            a = o.getJSONArray("e");
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Elem e = new Elem();
            e.tipo = o.getInt("t"); e.tecla = o.getInt("k");
            e.fx = (float) o.getDouble("x"); e.fy = (float) o.getDouble("y"); e.raio = (float) o.optDouble("r", .14);
            JSONArray pa = o.optJSONArray("p");
            if (pa != null) for (int k = 0; k < pa.length(); k++) {
                JSONArray q = pa.getJSONArray(k);
                e.pontos.add(new float[]{(float) q.getDouble(0), (float) q.getDouble(1), (float) q.getDouble(2)});
            }
            p.el.add(e);
        }
        return p;
    }

    /** Cada elemento ganha seu dedo: direcional 0, mira 8, o resto 1..7 (se passar, divide o 9). */
    private static void atribuirDedos(Perfil p) {
        int n = 1;
        for (Elem e : p.el) {
            if (e.tipo == DIRECIONAL) e.dedo = DEDO_DIR;
            else if (e.tipo == MIRA) e.dedo = DEDO_MIRA;
            else e.dedo = n <= 7 ? n++ : 9;
        }
    }

    // ---------- perfis prontos (posições aproximadas, tela paisagem) ----------
    private static final int K_SPC = KeyEvent.KEYCODE_SPACE, K_C = KeyEvent.KEYCODE_C, K_R = KeyEvent.KEYCODE_R,
            K_1 = KeyEvent.KEYCODE_1, K_2 = KeyEvent.KEYCODE_2, K_3 = KeyEvent.KEYCODE_3, K_G = KeyEvent.KEYCODE_G,
            K_F = KeyEvent.KEYCODE_F, K_M = KeyEvent.KEYCODE_M, K_TAB = KeyEvent.KEYCODE_TAB;

    /** pos: {tecla, x, y} por linha. */
    private static Perfil montar(float miraX, float miraY, float[][] pos) {
        Perfil p = new Perfil();
        Elem d = new Elem(); d.tipo = DIRECIONAL; d.tecla = KeyEvent.KEYCODE_W; d.fx = .16f; d.fy = .70f; d.raio = .13f;
        p.el.add(d);
        Elem m = new Elem(); m.tipo = MIRA; m.fx = miraX; m.fy = miraY; m.raio = .22f;
        p.el.add(m);
        for (float[] q : pos) {
            Elem e = new Elem(); e.tipo = TOQUE; e.tecla = (int) q[0]; e.fx = q[1]; e.fy = q[2];
            p.el.add(e);
        }
        return p;
    }

    static Perfil pronto(String pacote) {
        if (pacote == null) return null;
        switch (pacote) {
            case "com.dts.freefireth":
            case "com.dts.freefiremax":
                return montar(.60f, .40f, new float[][]{
                        {MOUSE_ESQ, .87f, .66f}, {MOUSE_DIR, .77f, .52f}, {K_SPC, .93f, .50f}, {K_C, .93f, .80f},
                        {K_R, .70f, .84f}, {K_1, .50f, .90f}, {K_2, .57f, .90f}, {K_3, .64f, .90f},
                        {K_G, .70f, .27f}, {K_F, .78f, .30f}, {K_M, .14f, .12f}, {K_TAB, .90f, .10f}});
            case "com.activision.callofduty.shooter":
                return montar(.62f, .42f, new float[][]{
                        {MOUSE_ESQ, .88f, .60f}, {MOUSE_DIR, .79f, .48f}, {K_SPC, .93f, .42f}, {K_C, .93f, .78f},
                        {K_R, .74f, .82f}, {K_1, .46f, .90f}, {K_2, .54f, .90f}, {K_3, .62f, .90f},
                        {K_G, .70f, .25f}, {K_F, .80f, .30f}, {K_M, .12f, .14f}, {K_TAB, .90f, .10f}});
            case "com.tencent.ig":
                return montar(.62f, .40f, new float[][]{
                        {MOUSE_ESQ, .86f, .62f}, {MOUSE_DIR, .74f, .46f}, {K_SPC, .93f, .56f}, {K_C, .93f, .78f},
                        {K_R, .78f, .84f}, {K_1, .44f, .92f}, {K_2, .52f, .92f}, {K_3, .60f, .92f},
                        {K_G, .66f, .20f}, {K_F, .80f, .32f}, {K_M, .10f, .22f}, {K_TAB, .92f, .12f}});
            case "com.axlebolt.standoff2":
                return montar(.62f, .42f, new float[][]{
                        {MOUSE_ESQ, .88f, .58f}, {MOUSE_DIR, .78f, .42f}, {K_SPC, .93f, .70f}, {K_C, .93f, .86f},
                        {K_R, .80f, .86f}, {K_1, .46f, .92f}, {K_2, .54f, .92f}, {K_3, .62f, .92f},
                        {K_G, .70f, .30f}, {K_F, .80f, .28f}, {K_M, .12f, .10f}, {K_TAB, .90f, .08f}});
        }
        return null;
    }

    // ---------- nomes de teclas ----------
    static String nomeTecla(int k) {
        if (k == MOUSE_ESQ) return "Mouse E";
        if (k == MOUSE_DIR) return "Mouse D";
        if (k < 0) return "?";
        String s = KeyEvent.keyCodeToString(k).replace("KEYCODE_", "");
        switch (s) {
            case "SPACE": return "Espaço";
            case "SHIFT_LEFT": return "Shift";
            case "CTRL_LEFT": return "Ctrl";
            case "ENTER": return "Enter";
            case "TAB": return "Tab";
            case "GRAVE": return "`";
        }
        return s.length() > 6 ? s.substring(0, 6) : s;
    }

    // ======================================================================
    // Uso no jogo
    // ======================================================================
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final boolean[] baixo = new boolean[10];

    private static String cachePacote, pacoteAtivo;
    private static Perfil cache = new Perfil();
    private static Desk deskAtivo;
    private static final Rect limAtual = new Rect();

    private static boolean w, a, s, dd, dirDown;
    private static float curX, curY;

    private static boolean miraOn, modoAbsoluto, capturando;
    private static float accX, accY;
    private static long ultimoMouse;
    private static int botoesAnt;
    private static View camadaMira;

    private static boolean dicasLigadas, dicasCarregado;
    private static int teclaDicas = -2;
    private static View dicasView;
    private static String dicasPacote;
    private static final Rect dicasRect = new Rect();

    private static final int STEP_RAPIDO = 16, STEP_LENTO = 300;

    // --- envio ao motor (mandar = fila em ordem; "toque" iria à frente da fila e poderia inverter BAIXO/MOVE) ---
    private static void env(String cmd) { MotorCliente.toque(cmd); }

    private static void dedoBaixo(Desk d, int n, float x, float y) {
        baixo[n] = true;
        env("DEDO " + d.tela() + " " + n + " BAIXO " + Math.round(x) + " " + Math.round(y));
    }

    private static void dedoMove(Desk d, int n, float x, float y) {
        if (!baixo[n]) return;
        env("DEDO " + d.tela() + " " + n + " MOVE " + Math.round(x) + " " + Math.round(y));
    }

    private static void dedoCima(Desk d, int n) {
        if (!baixo[n]) return;
        baixo[n] = false;
        env("DEDO " + d.tela() + " " + n + " CIMA");
    }

    private static boolean ativo() {
        if (dirDown || miraOn) return true;
        for (boolean b : baixo) if (b) return true;
        return false;
    }

    private static MotorCliente.Janela sincronizar(Desk d) {
        MotorCliente.Janela j = d.focada();
        if (j == null || j.limites.isEmpty()) {
            if (pacoteAtivo != null) { soltar(d); pacoteAtivo = null; cachePacote = null; cache = new Perfil(); }
            return null;
        }
        if (!j.pacote.equals(cachePacote)) {
            soltar(d);
            cache = carregar(d, j.pacote);
            atribuirDedos(cache);
            cachePacote = j.pacote;
        }
        pacoteAtivo = j.pacote;
        limAtual.set(j.limites);
        deskAtivo = d;
        return j;
    }

    static boolean trata(Desk d, KeyEvent e) {
        if (!MotorCliente.ligado()) return false;
        if (!ligado) { if (ativo()) soltar(d); return false; }
        MotorCliente.Janela j = sincronizar(d);
        if (j == null || cache.el.isEmpty()) return false;
        int k = e.getKeyCode();
        boolean press = e.getAction() == KeyEvent.ACTION_DOWN;
        boolean rep = press && e.getRepeatCount() > 0;

        if (k == teclaDicas(d)) { if (press && !rep) alternarDicas(d); return true; }
        if (temElem(MIRA) && (k == cache.teclaMira || (cache.teclaMira == KeyEvent.KEYCODE_GRAVE && k == KeyEvent.KEYCODE_F1))) {
            if (press && !rep) alternarMira(d);
            return true;
        }

        for (Elem el : cache.el) {
            if ((el.tipo == TOQUE || el.tipo == MACRO) && el.tecla == k) {
                if (rep) return true;
                if (el.tipo == MACRO) { if (press) executarMacro(d, el); }
                else if (press) dedoBaixo(d, el.dedo, limAtual.left + el.fx * limAtual.width(), limAtual.top + el.fy * limAtual.height());
                else dedoCima(d, el.dedo);
                return true;
            }
            if (el.tipo == DIRECIONAL && (k == KeyEvent.KEYCODE_W || k == KeyEvent.KEYCODE_A || k == KeyEvent.KEYCODE_S || k == KeyEvent.KEYCODE_D)) {
                if (rep) return true;
                if (k == KeyEvent.KEYCODE_W) w = press;
                if (k == KeyEvent.KEYCODE_A) a = press;
                if (k == KeyEvent.KEYCODE_S) s = press;
                if (k == KeyEvent.KEYCODE_D) dd = press;
                if ((w || a || s || dd) && !dirDown) {
                    curX = limAtual.left + el.fx * limAtual.width();
                    curY = limAtual.top + el.fy * limAtual.height();
                    dedoBaixo(d, DEDO_DIR, curX, curY);
                    dirDown = true;
                }
                agendar(STEP_RAPIDO);
                return true;
            }
        }
        return false;
    }

    private static boolean temElem(int tipo) { return elem(tipo) != null; }

    private static Elem elem(int tipo) {
        for (Elem e : cache.el) if (e.tipo == tipo) return e;
        return null;
    }

    private static void agendar(int ms) {
        H.removeCallbacks(passo);
        H.postDelayed(passo, ms);
    }

    /** Relógio: movimento suave do direcional (~16 ms), mira, e vigia de foco/dicas (~300 ms). */
    private static final Runnable passo = new Runnable() {
        public void run() {
            Desk d = deskAtivo;
            if (d == null || Desk.atual != d) { soltar(d); return; }
            if (!ligado) { soltar(d); atualizarDicas(d, null); return; }
            MotorCliente.Janela j = sincronizar(d);
            if (j == null || cache.el.isEmpty()) { soltar(d); atualizarDicas(d, null); return; }
            boolean rapido = false;
            if (dirDown) rapido |= passoDir(d);
            if (miraOn) { passoMira(d); rapido = true; }
            atualizarDicas(d, j);
            if (rapido) agendar(STEP_RAPIDO);
            else if (dicasLigadas) agendar(STEP_LENTO);
        }
    };

    private static boolean passoDir(Desk d) {
        Elem el = elem(DIRECIONAL);
        if (el == null) { dedoCima(d, DEDO_DIR); dirDown = false; return false; }
        float cx = limAtual.left + el.fx * limAtual.width(), cy = limAtual.top + el.fy * limAtual.height();
        float r = el.raio * limAtual.height() * cache.sensDir;
        float vx = (dd ? 1 : 0) - (a ? 1 : 0), vy = (s ? 1 : 0) - (w ? 1 : 0);
        float tx = cx, ty = cy;
        if (vx != 0 || vy != 0) {
            float n = (float) Math.hypot(vx, vy);
            tx += vx / n * r; ty += vy / n * r;
        }
        float dx = tx - curX, dy = ty - curY, dist = (float) Math.hypot(dx, dy);
        float passo = Math.max(r * .3f, 6f);
        if (dist > .5f) {
            if (dist <= passo) { curX = tx; curY = ty; }
            else { curX += dx / dist * passo; curY += dy / dist * passo; }
            dedoMove(d, DEDO_DIR, curX, curY);
        } else if (vx == 0 && vy == 0) {
            dedoCima(d, DEDO_DIR);
            dirDown = false;
            return false;
        }
        return true;
    }

    // ---------- mira ----------
    private static void alternarMira(Desk d) {
        if (miraOn) { desligarMira(d, true); return; }
        miraOn = true; modoAbsoluto = false; capturando = false; accX = accY = 0; botoesAnt = 0;
        mostrarCamadaMira(d);
        d.aviso("Mira ligada");
        agendar(STEP_RAPIDO);
    }

    private static void desligarMira(Desk d, boolean avisar) {
        miraOn = false;
        accX = accY = 0;
        if (d != null) {
            dedoCima(d, DEDO_MIRA);
            for (Elem e : cache.el) if (e.tecla == MOUSE_ESQ || e.tecla == MOUSE_DIR) dedoCima(d, e.dedo);
        }
        botoesAnt = 0;
        tirarCamadaMira();
        if (avisar && d != null) d.aviso("Mira desligada");
    }

    private static void passoMira(Desk d) {
        Elem el = elem(MIRA);
        if (el == null) return;
        float dx = accX, dy = accY;
        accX = accY = 0;
        float cx = limAtual.left + el.fx * limAtual.width(), cy = limAtual.top + el.fy * limAtual.height();
        float R = el.raio * limAtual.height();
        long agora = SystemClock.uptimeMillis();
        if (dx != 0 || dy != 0) {
            if (!baixo[DEDO_MIRA]) { curMx = cx; curMy = cy; dedoBaixo(d, DEDO_MIRA, cx, cy); }
            float nx = curMx + dx, ny = curMy + dy;
            if (Math.hypot(nx - cx, ny - cy) > R) {
                // saiu do raio: levanta o dedo, põe de novo no centro e segue dali
                dedoCima(d, DEDO_MIRA);
                dedoBaixo(d, DEDO_MIRA, cx, cy);
                nx = cx + dx; ny = cy + dy;
                float dist = (float) Math.hypot(nx - cx, ny - cy);
                if (dist > R) { nx = cx + (nx - cx) / dist * R * .9f; ny = cy + (ny - cy) / dist * R * .9f; }
            }
            curMx = nx; curMy = ny;
            dedoMove(d, DEDO_MIRA, nx, ny);
            ultimoMouse = agora;
        } else if (baixo[DEDO_MIRA] && agora - ultimoMouse > 250) {
            dedoCima(d, DEDO_MIRA);   // parado: solta; o próximo movimento recomeça do centro
        }
    }

    private static float curMx, curMy;

    /** Movimento do mouse (relativo). */
    static void mouseDelta(float dx, float dy) {
        if (!miraOn) return;
        accX += dx * cache.sensMira;
        accY += dy * cache.sensMira;
    }

    /** Estado dos botões do mouse (MotionEvent.getButtonState): dispara os elementos MOUSE_ESQ / MOUSE_DIR. */
    static void mouseBotoes(int botoes) {
        Desk d = deskAtivo;
        if (!miraOn || d == null) { botoesAnt = botoes; return; }
        int mudou = botoes ^ botoesAnt;
        botoesAnt = botoes;
        botaoMouse(d, mudou, botoes, MotionEvent.BUTTON_PRIMARY, MOUSE_ESQ);
        botaoMouse(d, mudou, botoes, MotionEvent.BUTTON_SECONDARY, MOUSE_DIR);
    }

    private static void botaoMouse(Desk d, int mudou, int botoes, int mascara, int tecla) {
        if ((mudou & mascara) == 0) return;
        boolean press = (botoes & mascara) != 0;
        for (Elem el : cache.el) {
            if (el.tecla != tecla) continue;
            if (el.tipo == TOQUE) {
                if (press) dedoBaixo(d, el.dedo, limAtual.left + el.fx * limAtual.width(), limAtual.top + el.fy * limAtual.height());
                else dedoCima(d, el.dedo);
            } else if (el.tipo == MACRO && press) executarMacro(d, el);
        }
    }

    // ---------- macros ----------
    private static void executarMacro(final Desk d, Elem el) {
        if (el.pontos.isEmpty()) return;
        final Rect lim = new Rect(limAtual);
        final int dedo = el.dedo;
        long t = 0;
        for (final float[] p : el.pontos) {
            t += Math.max(0, (long) p[2]);
            final float x = lim.left + p[0] * lim.width(), y = lim.top + p[1] * lim.height();
            H.postDelayed(new Runnable() { public void run() { dedoBaixo(d, dedo, x, y); } }, t);
            t += 35;   // tempo do dedo apoiado
            H.postDelayed(new Runnable() { public void run() { dedoCima(d, dedo); } }, t);
        }
    }

    // ---------- soltar tudo ----------
    // ---------- mapa dentro do motor (teclas do PC com o mouse preso: sem passar pelo Desk) ----------
    private static String perfilEnviado = "";
    private static String motorPacote, motorJson;
    private static Perfil motorPerfil;

    /** Chamado a cada lista de janelas: manda ao motor o perfil do jogo em foco, já em pixels da tela. */
    static void sincronizarMotor(Desk d) {
        if (!MotorCliente.ligado()) { perfilEnviado = ""; return; }
        MotorCliente.Janela j = d.focada();
        String linha = "PERFIL_OFF";
        if (ligado && j != null && !j.limites.isEmpty() && !j.minimizada) {
            String json = Apps.prefs(d).getString("mapa_" + j.pacote, null);
            if (!j.pacote.equals(motorPacote) || (json == null ? motorJson != null : !json.equals(motorJson))) {
                motorPerfil = carregar(d, j.pacote);
                atribuirDedos(motorPerfil);
                motorPacote = j.pacote; motorJson = json;
            }
            if (!motorPerfil.el.isEmpty()) {
                Rect L = j.limites;
                StringBuilder sb = new StringBuilder();
                for (Elem e : motorPerfil.el) {
                    float x = L.left + e.fx * L.width(), y = L.top + e.fy * L.height(), r = e.raio * L.height();
                    if (sb.length() > 0 && (e.tipo == TOQUE || e.tipo == DIRECIONAL || e.tipo == MIRA)) sb.append(',');
                    if (e.tipo == TOQUE && e.tecla != -1) sb.append("T:").append(e.tecla).append(':').append(Math.round(x)).append(':').append(Math.round(y)).append(':').append(e.dedo);
                    else if (e.tipo == DIRECIONAL) sb.append("D:").append(Math.round(x)).append(':').append(Math.round(y)).append(':').append(Math.round(r));
                    else if (e.tipo == MIRA) sb.append("M:").append(Math.round(x)).append(':').append(Math.round(y)).append(':').append(Math.round(r));
                }
                String els = sb.toString().replaceAll("^,|,,+", "").replaceAll(",$", "");
                int tm = motorPerfil.teclaMira, tm2 = tm == KeyEvent.KEYCODE_GRAVE ? KeyEvent.KEYCODE_F1 : -1;
                linha = "PERFIL " + d.tela() + " " + motorPerfil.sensMira + " " + motorPerfil.sensDir + " " + tm + " " + tm2 + " " + els;
            }
        }
        if (!linha.equals(perfilEnviado)) { perfilEnviado = linha; MotorCliente.mandar(linha); }
    }

    static void soltar(Desk d) {
        w = a = s = dd = false;
        H.removeCallbacksAndMessages(null);
        boolean algum = false;
        for (boolean b : baixo) algum |= b;
        if (algum || dirDown || miraOn) env("SOLTAR_TUDO");
        java.util.Arrays.fill(baixo, false);
        dirDown = false;
        accX = accY = 0;
        if (miraOn) { miraOn = false; tirarCamadaMira(); }
        botoesAnt = 0;
        if (dicasLigadas && d != null && Desk.atual == d) agendar(STEP_LENTO);
    }

    // ---------- camada da mira (captura do ponteiro) ----------
    private static void mostrarCamadaMira(final Desk d) {
        tirarCamadaMira();
        final Captura v = new Captura(d.oc, d);
        camadaMira = v;
        try {
            // focável (precisa de foco para capturar o mouse) e NÃO tocável: os toques injetados atravessam até o jogo
            d.wm.addView(v, d.params(-1, -1, Gravity.TOP | Gravity.START, true, false));
        } catch (Exception ex) { camadaMira = null; miraOn = false; d.aviso("Não deu para ligar a mira"); }
    }

    private static void tirarCamadaMira() {
        View v = camadaMira;
        camadaMira = null;
        Desk d = deskAtivo;
        if (v == null || d == null) return;
        try { d.wm.removeViewImmediate(v); } catch (Exception ignored) {}
    }

    /** Janela transparente que recebe o mouse. Captura de ponteiro; se falhar, hover absoluto com recentragem. */
    private static final class Captura extends View {
        final Desk d;
        float ultX, ultY; boolean temUlt;
        Captura(Context c, Desk d) {
            super(c);
            this.d = d;
            setFocusable(true);
            setFocusableInTouchMode(true);
            setOnCapturedPointerListener(new View.OnCapturedPointerListener() {
                public boolean onCapturedPointer(View v, MotionEvent e) {
                    capturando = true;
                    if (e.getActionMasked() == MotionEvent.ACTION_MOVE || e.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE)
                        mouseDelta(e.getX(), e.getY());
                    mouseBotoes(e.getButtonState());
                    return true;
                }
            });
        }

        @Override public void onWindowFocusChanged(boolean tem) {
            super.onWindowFocusChanged(tem);
            if (tem) tentar();
        }

        @Override public void onPointerCaptureChange(boolean tem) {
            super.onPointerCaptureChange(tem);
            capturando = tem;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            postDelayed(new Runnable() { public void run() { tentar(); } }, 150);
            postDelayed(new Runnable() { public void run() { if (miraOn && !capturando && !modoAbsoluto) fallback(); } }, 900);
        }

        void tentar() {
            if (!miraOn) return;
            requestFocus();
            requestPointerCapture();
        }

        void fallback() {
            modoAbsoluto = true;
            try {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) getLayoutParams();
                lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;   // agora recebe o mouse (mas segura os toques injetados)
                d.wm.updateViewLayout(this, lp);
            } catch (Exception ignored) {}
            d.aviso("Sem captura do mouse: modo absoluto (limitado)");
        }

        void mover(float x, float y) {
            if (temUlt) mouseDelta(x - ultX, y - ultY);
            ultX = x; ultY = y; temUlt = true;
            float cx = d.W / 2f, cy = d.H / 2f, lim = Math.min(d.W, d.H) * .3f;
            if (Math.hypot(x - cx, y - cy) > lim) {
                env("PAIRAR " + d.tela() + " " + Math.round(cx) + " " + Math.round(cy));
                temUlt = false;
            }
        }

        @Override public boolean onGenericMotionEvent(MotionEvent e) {
            if (!modoAbsoluto) return super.onGenericMotionEvent(e);
            if (e.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE) mover(e.getX(), e.getY());
            mouseBotoes(e.getButtonState());
            return true;
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!modoAbsoluto) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) mover(e.getX(), e.getY());
            int act = e.getActionMasked();
            mouseBotoes(act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL ? 0 : e.getButtonState());
            return true;
        }
    }

    // ---------- dicas na tela ----------
    private static void carregarDicas(Context c) {
        if (dicasCarregado) return;
        dicasCarregado = true;
        dicasLigadas = Apps.prefs(c).getBoolean("mapa_dicas", false);
        teclaDicas = Apps.prefs(c).getInt("mapa_tecla_dicas", KeyEvent.KEYCODE_F2);
    }

    static int teclaDicas(Context c) { carregarDicas(c); return teclaDicas; }

    static void definirTeclaDicas(Context c, int k) {
        carregarDicas(c);
        teclaDicas = k;
        Apps.prefs(c).edit().putInt("mapa_tecla_dicas", k).apply();
    }

    /** Mostra/oculta os rótulos das teclas por cima do jogo (também ligado à tecla F2 por padrão). */
    static void alternarDicas(Desk d) {
        carregarDicas(d);
        dicasLigadas = !dicasLigadas;
        Apps.prefs(d).edit().putBoolean("mapa_dicas", dicasLigadas).apply();
        deskAtivo = d;
        MotorCliente.Janela j = sincronizar(d);
        atualizarDicas(d, j);
        d.aviso(dicasLigadas ? "Teclas na tela: ligado" : "Teclas na tela: desligado");
        if (dicasLigadas) agendar(STEP_LENTO);
    }

    private static void atualizarDicas(Desk d, MotorCliente.Janela j) {
        boolean quer = dicasLigadas && j != null && !cache.el.isEmpty() && d.editorMapa == null;
        if (!quer) {
            if (dicasView != null) { d.tirar(dicasView); dicasView = null; dicasPacote = null; }
            return;
        }
        if (dicasView != null && j.pacote.equals(dicasPacote) && dicasRect.equals(j.limites)) return;
        if (dicasView != null) d.tirar(dicasView);
        Dicas v = new Dicas(d.oc, cache, d.destaque(), j.limites.width(), j.limites.height());
        WindowManager.LayoutParams lp = d.params(j.limites.width(), j.limites.height(), Gravity.TOP | Gravity.START, false, false);
        lp.x = j.limites.left; lp.y = j.limites.top;
        try { d.wm.addView(v, lp); dicasView = v; dicasPacote = j.pacote; dicasRect.set(j.limites); }
        catch (Exception ex) { dicasView = null; }
    }

    private static final class Dicas extends View {
        final Perfil p; final int cor, W, H;
        final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        Dicas(Context c, Perfil p, int cor, int w, int h) { super(c); this.p = p; this.cor = cor; W = w; H = h; }
        @Override protected void onDraw(Canvas k) {
            for (Elem e : p.el) {
                float x = e.fx * W, y = e.fy * H;
                float r = (e.tipo == DIRECIONAL || e.tipo == MIRA) ? e.raio * H : Ui.dp(22);
                pt.setStyle(Paint.Style.FILL); pt.setColor(Ui.alfa(e.tipo == MIRA ? cor : 0xFF000000, 0x44));
                k.drawCircle(x, y, r, pt);
                pt.setStyle(Paint.Style.STROKE); pt.setStrokeWidth(Ui.dp(2)); pt.setColor(Ui.alfa(0xFFFFFFFF, 0x99));
                k.drawCircle(x, y, r, pt);
                pt.setStyle(Paint.Style.FILL); pt.setColor(0xCCFFFFFF); pt.setTextAlign(Paint.Align.CENTER);
                pt.setFakeBoldText(true);
                pt.setTextSize(Ui.dp(e.tipo == DIRECIONAL || e.tipo == MIRA ? 15 : 12));
                String t = e.tipo == DIRECIONAL ? "WASD" : e.tipo == MIRA ? "MIRA " + nomeTecla(p.teclaMira) : nomeTecla(e.tecla);
                k.drawText(t, x, y + pt.getTextSize() / 3, pt);
            }
        }
    }

    // ======================================================================
    // Editor
    // ======================================================================
    /** Tela de edição posta por cima da janela do jogo. fechar.run() é chamado ao salvar ou cancelar. */
    static View editor(final Desk d, final MotorCliente.Janela j, final Runnable fechar) {
        final Context c = d;
        final Perfil pf = carregar(c, j.pacote);
        final List<Elem> lista = pf.el;
        final FrameLayout raiz = new FrameLayout(c);
        raiz.setBackgroundColor(0x66000000);
        final Elem[] sel = new Elem[1];
        final boolean[] gravando = new boolean[1];
        final long[] ultimo = new long[1];
        final TextView dica = Ui.texto(c, "Arraste os círculos para os botões do jogo. Toque num círculo e depois em \"Tecla\".",
                13, 0xFFFFFFFF, false);
        final TextView[] sens = new TextView[2];
        final TextView[] bGravar = new TextView[1];
        final Runnable[] redesenhar = new Runnable[1];

        redesenhar[0] = new Runnable() {
            public void run() {
                for (int i = raiz.getChildCount() - 1; i >= 0; i--) if ("m".equals(raiz.getChildAt(i).getTag())) raiz.removeViewAt(i);
                for (final Elem el : lista) {
                    final Marca m = new Marca(c, el, el == sel[0], d.destaque(), pf);
                    m.setTag("m");
                    int tam = (el.tipo == DIRECIONAL || el.tipo == MIRA) ? Math.round(el.raio * j.limites.height() * 2) : Ui.dp(56);
                    FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(tam, tam);
                    p.leftMargin = Math.round(el.fx * j.limites.width()) - tam / 2;
                    p.topMargin = Math.round(el.fy * j.limites.height()) - tam / 2;
                    raiz.addView(m, p);
                    if (gravando[0]) continue;   // gravando: toques passam para o fundo e viram pontos da macro
                    m.setOnTouchListener(new View.OnTouchListener() {
                        float ox, oy; boolean moveu;
                        public boolean onTouch(View v, MotionEvent e) {
                            switch (e.getActionMasked()) {
                                case MotionEvent.ACTION_DOWN: ox = e.getRawX(); oy = e.getRawY(); moveu = false; return true;
                                case MotionEvent.ACTION_MOVE:
                                    float dx = e.getRawX() - ox, dy = e.getRawY() - oy;
                                    if (Math.abs(dx) + Math.abs(dy) > 4) moveu = true;
                                    v.setTranslationX(dx); v.setTranslationY(dy);
                                    return true;
                                case MotionEvent.ACTION_UP:
                                    if (moveu) {
                                        el.fx = Math.max(0, Math.min(1, el.fx + (e.getRawX() - ox) / j.limites.width()));
                                        el.fy = Math.max(0, Math.min(1, el.fy + (e.getRawY() - oy) / j.limites.height()));
                                    }
                                    sel[0] = el;
                                    redesenhar[0].run();
                                    return true;
                            }
                            return false;
                        }
                    });
                }
                if (sel[0] != null && sel[0].tipo == MACRO && !sel[0].pontos.isEmpty()) {
                    View pv = new Pontos(c, sel[0], d.destaque());
                    pv.setTag("m");
                    raiz.addView(pv, new FrameLayout.LayoutParams(-1, -1));
                }
                sens[0].setText("Mira " + String.format(java.util.Locale.US, "%.1f", pf.sensMira));
                sens[1].setText("Direcional " + String.format(java.util.Locale.US, "%.1f", pf.sensDir));
                bGravar[0].setText(gravando[0] ? "Parar gravação" : "Gravar macro");
            }
        };

        // gravação de macro: cada toque no fundo vira um ponto com o atraso real desde o toque anterior
        raiz.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                if (!gravando[0] || e.getActionMasked() != MotionEvent.ACTION_DOWN || sel[0] == null || sel[0].tipo != MACRO) return false;
                long agora = SystemClock.uptimeMillis();
                float atraso = sel[0].pontos.isEmpty() ? 0 : Math.min(3000, Math.max(30, Math.round((agora - ultimo[0]) / 10f) * 10));
                ultimo[0] = agora;
                sel[0].pontos.add(new float[]{Math.max(0, Math.min(1, e.getX() / raiz.getWidth())),
                        Math.max(0, Math.min(1, e.getY() / raiz.getHeight())), atraso});
                dica.setText("Macro: " + sel[0].pontos.size() + " ponto(s). Continue tocando ou \"Parar gravação\".");
                redesenhar[0].run();
                return true;
            }
        });

        LinearLayout l1 = Ui.linha(c), l2 = Ui.linha(c), l3 = Ui.linha(c), l4 = Ui.linha(c);
        for (LinearLayout l : new LinearLayout[]{l1, l2, l3, l4}) l.setGravity(Gravity.CENTER);

        l1.addView(botao(c, "+ Toque", new View.OnClickListener() {
            public void onClick(View v) {
                Elem e = new Elem(); e.tipo = TOQUE; lista.add(e); sel[0] = e;
                pedirTecla(d, dica, "Aperte a tecla para este toque (Esc cancela)", new Aplicar() { public void k(int k) { if (sel[0] != null) sel[0].tecla = k; } }, redesenhar[0]);
            }
        }));
        l1.addView(botao(c, "+ Direcional WASD", new View.OnClickListener() {
            public void onClick(View v) {
                for (Elem x : lista) if (x.tipo == DIRECIONAL) { d.aviso("Já existe um direcional"); return; }
                Elem e = new Elem(); e.tipo = DIRECIONAL; e.fx = .16f; e.fy = .70f; e.raio = .13f; e.tecla = KeyEvent.KEYCODE_W;
                lista.add(e); sel[0] = e; redesenhar[0].run();
            }
        }));
        l1.addView(botao(c, "+ Mira (mouse)", new View.OnClickListener() {
            public void onClick(View v) {
                for (Elem x : lista) if (x.tipo == MIRA) { d.aviso("Já existe uma mira"); return; }
                Elem e = new Elem(); e.tipo = MIRA; e.fx = .62f; e.fy = .42f; e.raio = .22f;
                lista.add(e); sel[0] = e; redesenhar[0].run();
            }
        }));
        l1.addView(botao(c, "+ Macro", new View.OnClickListener() {
            public void onClick(View v) {
                Elem e = new Elem(); e.tipo = MACRO; lista.add(e); sel[0] = e;
                pedirTecla(d, dica, "Aperte a tecla da macro. Depois use \"Gravar macro\" e toque nos pontos em ordem.",
                        new Aplicar() { public void k(int k) { if (sel[0] != null) sel[0].tecla = k; } }, redesenhar[0]);
            }
        }));

        l2.addView(botao(c, "Tecla", new View.OnClickListener() {
            public void onClick(View v) {
                if (sel[0] != null && (sel[0].tipo == TOQUE || sel[0].tipo == MACRO))
                    pedirTecla(d, dica, "Aperte a tecla (Esc cancela)", new Aplicar() { public void k(int k) { if (sel[0] != null) sel[0].tecla = k; } }, redesenhar[0]);
            }
        }));
        l2.addView(botao(c, "Mouse esq.", new View.OnClickListener() {
            public void onClick(View v) {
                if (sel[0] != null && (sel[0].tipo == TOQUE || sel[0].tipo == MACRO)) { sel[0].tecla = MOUSE_ESQ; redesenhar[0].run(); }
            }
        }));
        l2.addView(botao(c, "Mouse dir.", new View.OnClickListener() {
            public void onClick(View v) {
                if (sel[0] != null && (sel[0].tipo == TOQUE || sel[0].tipo == MACRO)) { sel[0].tecla = MOUSE_DIR; redesenhar[0].run(); }
            }
        }));
        l2.addView(botao(c, "Maior", new View.OnClickListener() {
            public void onClick(View v) { if (sel[0] != null) { sel[0].raio = Math.min(.4f, sel[0].raio + .02f); redesenhar[0].run(); } }
        }));
        l2.addView(botao(c, "Menor", new View.OnClickListener() {
            public void onClick(View v) { if (sel[0] != null) { sel[0].raio = Math.max(.06f, sel[0].raio - .02f); redesenhar[0].run(); } }
        }));
        bGravar[0] = botao(c, "Gravar macro", new View.OnClickListener() {
            public void onClick(View v) {
                if (gravando[0]) { gravando[0] = false; dica.setText("Gravação encerrada."); redesenhar[0].run(); return; }
                if (sel[0] == null || sel[0].tipo != MACRO) { d.aviso("Selecione uma macro (ou crie com \"+ Macro\")"); return; }
                sel[0].pontos.clear();
                gravando[0] = true; ultimo[0] = SystemClock.uptimeMillis();
                dica.setText("Gravando: toque nos pontos do jogo em sequência (o tempo entre os toques é guardado).");
                redesenhar[0].run();
            }
        });
        l2.addView(bGravar[0]);
        l2.addView(botao(c, "Remover", new View.OnClickListener() {
            public void onClick(View v) { if (sel[0] != null) { lista.remove(sel[0]); sel[0] = null; gravando[0] = false; redesenhar[0].run(); } }
        }));

        l3.addView(botao(c, "-", new View.OnClickListener() {
            public void onClick(View v) { pf.sensMira = Math.max(.2f, Math.round((pf.sensMira - .1f) * 10) / 10f); redesenhar[0].run(); }
        }));
        sens[0] = Ui.texto(c, "", 13, 0xFFFFFFFF, true);
        l3.addView(sens[0]);
        l3.addView(botao(c, "+", new View.OnClickListener() {
            public void onClick(View v) { pf.sensMira = Math.min(5f, Math.round((pf.sensMira + .1f) * 10) / 10f); redesenhar[0].run(); }
        }));
        l3.addView(Ui.espaco(c, 0), Ui.lp(Ui.dp(16), 1));
        l3.addView(botao(c, "-", new View.OnClickListener() {
            public void onClick(View v) { pf.sensDir = Math.max(.5f, Math.round((pf.sensDir - .1f) * 10) / 10f); redesenhar[0].run(); }
        }));
        sens[1] = Ui.texto(c, "", 13, 0xFFFFFFFF, true);
        l3.addView(sens[1]);
        l3.addView(botao(c, "+", new View.OnClickListener() {
            public void onClick(View v) { pf.sensDir = Math.min(2f, Math.round((pf.sensDir + .1f) * 10) / 10f); redesenhar[0].run(); }
        }));
        l3.addView(botao(c, "Tecla da mira", new View.OnClickListener() {
            public void onClick(View v) {
                pedirTecla(d, dica, "Aperte a tecla que liga/desliga a mira (Esc cancela)", new Aplicar() {
                    public void k(int k) { if (k >= 0) pf.teclaMira = k; }
                }, redesenhar[0]);
            }
        }));
        l3.addView(botao(c, "Tecla das dicas", new View.OnClickListener() {
            public void onClick(View v) {
                pedirTecla(d, dica, "Aperte a tecla que mostra/oculta as teclas na tela (Esc cancela)", new Aplicar() {
                    public void k(int k) { if (k >= 0) definirTeclaDicas(d, k); }
                }, redesenhar[0]);
            }
        }));

        l4.addView(botao(c, "Perfil pronto", new View.OnClickListener() {
            public void onClick(View v) {
                Perfil pr = pronto(j.pacote);
                if (pr == null) { d.aviso("Não há perfil pronto para este app"); return; }
                lista.clear(); lista.addAll(pr.el);
                pf.sensMira = pr.sensMira; pf.sensDir = pr.sensDir; pf.teclaMira = pr.teclaMira;
                sel[0] = null; gravando[0] = false;
                dica.setText("Perfil pronto restaurado. Ajuste e salve.");
                redesenhar[0].run();
            }
        }));
        l4.addView(botao(c, "Exportar", new View.OnClickListener() {
            public void onClick(View v) { exportar(d, j.pacote, pf); }
        }));
        l4.addView(botao(c, "Importar", new View.OnClickListener() {
            public void onClick(View v) {
                importar(d, raiz, j.pacote, new Aplicar2() {
                    public void json(String s) {
                        try {
                            Perfil n = doJson(s);
                            lista.clear(); lista.addAll(n.el);
                            pf.sensMira = n.sensMira; pf.sensDir = n.sensDir; pf.teclaMira = n.teclaMira;
                            sel[0] = null; gravando[0] = false;
                            dica.setText("Perfil importado. Ajuste e salve.");
                            redesenhar[0].run();
                        } catch (Exception ex) { d.aviso("O texto copiado não é um perfil válido"); }
                    }
                });
            }
        }));
        TextView salvar = botao(c, "Salvar", new View.OnClickListener() {
            public void onClick(View v) {
                salvar(c, j.pacote, pf); esperandoTecla = null; fechar.run(); d.aviso("Mapa de teclas salvo");
            }
        });
        salvar.setBackground(Ui.caixa(d.destaque(), 10));
        l4.addView(salvar);
        l4.addView(botao(c, "Cancelar", new View.OnClickListener() {
            public void onClick(View v) { esperandoTecla = null; fechar.run(); }
        }));

        LinearLayout barra = Ui.coluna(c);
        barra.setPadding(Ui.dp(10), Ui.dp(6), Ui.dp(10), Ui.dp(6));
        barra.setBackground(Ui.caixa(0xE6141520, 16, 0x33FFFFFF));
        barra.addView(l1); barra.addView(l2); barra.addView(l3); barra.addView(l4);

        LinearLayout topo = Ui.coluna(c);
        topo.setGravity(Gravity.CENTER_HORIZONTAL);
        topo.addView(barra);
        dica.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        dica.setBackground(Ui.caixa(0xCC000000, 10));
        topo.addView(dica, Ui.lp(-2, -2, 0, Ui.dp(8), 0, 0));
        FrameLayout.LayoutParams pt = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        pt.topMargin = Ui.dp(24);
        raiz.addView(topo, pt);
        redesenhar[0].run();
        return raiz;
    }

    private interface Aplicar { void k(int k); }
    private interface Aplicar2 { void json(String s); }

    private static void pedirTecla(final Desk d, final TextView dica, String msg, final Aplicar ap, final Runnable redesenhar) {
        dica.setText(msg);
        redesenhar.run();
        esperandoTecla = new Espera() {
            public void tecla(final int k) {
                d.runOnUiThread(new Runnable() {
                    public void run() {
                        esperandoTecla = null;
                        if (k >= 0) ap.k(k);
                        dica.setText("Pronto. Arraste para o lugar certo e salve.");
                        redesenhar.run();
                    }
                });
            }
        };
    }

    // ---------- exportar / importar ----------
    private static File arquivoPerfil(Desk d, String pacote) {
        File dir = d.getExternalFilesDir(null);
        return dir == null ? null : new File(dir, "mapa_" + pacote + ".json");
    }

    private static void exportar(Desk d, String pacote, Perfil pf) {
        try {
            String js = paraJson(pf);
            ClipboardManager cm = (ClipboardManager) d.getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("mapa " + pacote, js));
            String extra = "";
            try {
                File f = arquivoPerfil(d, pacote);
                if (f != null) { FileOutputStream o = new FileOutputStream(f); o.write(js.getBytes("UTF-8")); o.close(); extra = " e salvo em arquivo"; }
            } catch (Exception ignored) {}
            d.aviso("Perfil copiado" + extra);
        } catch (Exception ex) { d.aviso("Não deu para exportar o perfil"); }
    }

    /** Lê da área de transferência (a janela precisa de foco por um instante); se não der, tenta o arquivo do export. */
    private static void importar(final Desk d, final View raiz, final String pacote, final Aplicar2 ap) {
        WindowManager.LayoutParams lp = null;
        final int flagsAntes;
        try { lp = (WindowManager.LayoutParams) raiz.getLayoutParams(); } catch (Exception ignored) {}
        if (lp != null) {
            flagsAntes = lp.flags;
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            try { d.wm.updateViewLayout(raiz, lp); } catch (Exception ignored) {}
        } else flagsAntes = 0;
        final WindowManager.LayoutParams lpf = lp;
        d.h.postDelayed(new Runnable() {
            public void run() {
                String texto = null;
                try {
                    ClipboardManager cm = (ClipboardManager) d.getSystemService(Context.CLIPBOARD_SERVICE);
                    ClipData cd = cm.getPrimaryClip();
                    if (cd != null && cd.getItemCount() > 0 && cd.getItemAt(0).getText() != null) texto = cd.getItemAt(0).getText().toString();
                } catch (Exception ignored) {}
                if (lpf != null) {
                    lpf.flags = flagsAntes;
                    try { d.wm.updateViewLayout(raiz, lpf); } catch (Exception ignored) {}
                }
                if (texto == null || !texto.trim().startsWith("{") && !texto.trim().startsWith("[")) {
                    try {
                        File f = arquivoPerfil(d, pacote);
                        if (f != null && f.exists()) {
                            FileInputStream in = new FileInputStream(f);
                            byte[] b = new byte[(int) f.length()];
                            int n = 0, r;
                            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                            in.close();
                            texto = new String(b, 0, n, "UTF-8");
                        }
                    } catch (Exception ignored) {}
                }
                if (texto == null) { d.aviso("Nada para importar (copie um perfil exportado)"); return; }
                ap.json(texto);
            }
        }, 300);
    }

    private static TextView botao(Context c, String s, View.OnClickListener l) {
        TextView t = Ui.texto(c, s, 12, 0xFFFFFFFF, true);
        t.setPadding(Ui.dp(10), Ui.dp(7), Ui.dp(10), Ui.dp(7));
        t.setBackground(Ui.realce(10));
        t.setOnClickListener(l);
        t.setLayoutParams(Ui.lp(-2, -2, Ui.dp(2), Ui.dp(2), Ui.dp(2), Ui.dp(2)));
        return t;
    }

    /** Círculo do editor com o nome da tecla. */
    static final class Marca extends View {
        final Elem e; final boolean sel; final int cor; final Perfil pf;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Marca(Context c, Elem e, boolean sel, int cor, Perfil pf) { super(c); this.e = e; this.sel = sel; this.cor = cor; this.pf = pf; }
        @Override protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight(), r = Math.min(w, h) / 2f - Ui.dp(2);
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.alfa(sel ? cor : 0xFF000000, sel ? 0x99 : 0x88));
            k.drawCircle(w / 2, h / 2, r, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Ui.dp(2)); p.setColor(sel ? 0xFFFFFFFF : Ui.alfa(cor, 0xEE));
            k.drawCircle(w / 2, h / 2, r, p);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER);
            boolean grande = e.tipo == DIRECIONAL || e.tipo == MIRA;
            p.setTextSize(Ui.dp(grande ? 16 : 13)); p.setFakeBoldText(true);
            String t;
            if (e.tipo == DIRECIONAL) t = "WASD";
            else if (e.tipo == MIRA) t = "MIRA " + nomeTecla(pf.teclaMira);
            else if (e.tipo == MACRO) t = nomeTecla(e.tecla) + " x" + e.pontos.size();
            else t = nomeTecla(e.tecla);
            k.drawText(t, w / 2, h / 2 + p.getTextSize() / 3, p);
        }
    }

    /** Pontos numerados de uma macro, por cima do jogo (só no editor; não recebe toque). */
    private static final class Pontos extends View {
        final Elem e; final int cor;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Pontos(Context c, Elem e, int cor) { super(c); this.e = e; this.cor = cor; setClickable(false); }
        @Override protected void onDraw(Canvas k) {
            int i = 1;
            for (float[] q : e.pontos) {
                float x = q[0] * getWidth(), y = q[1] * getHeight();
                p.setStyle(Paint.Style.FILL); p.setColor(Ui.alfa(cor, 0xCC));
                k.drawCircle(x, y, Ui.dp(14), p);
                p.setColor(0xFFFFFFFF); p.setTextAlign(Paint.Align.CENTER); p.setTextSize(Ui.dp(12)); p.setFakeBoldText(true);
                k.drawText(String.valueOf(i++), x, y + p.getTextSize() / 3, p);
            }
        }
    }

    static Rect area(MotorCliente.Janela j) { return j.limites; }

    private Mapa() {}
}
