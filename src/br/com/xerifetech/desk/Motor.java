package br.com.xerifetech.desk;

import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Motor do Xerife Desk. Roda com a permissão da depuração (usuário "shell"), iniciado pelo PC:
 *   CLASSPATH=$(pm path br.com.xerifetech.desk | cut -d: -f2) app_process / br.com.xerifetech.desk.Motor TOKEN
 * Faz o que um app comum não pode: listar, trazer à frente, minimizar, maximizar, redimensionar e fechar
 * janelas de outros apps, e injetar toques (mapeamento de teclas para jogos).
 * Protocolo: TCP 127.0.0.1:47960, uma linha por comando; a primeira linha é "OLA <token>".
 */
public final class Motor {
    static final int PORTA = 47960;
    static String token = "";
    static Object atm, organizador, inputManager;
    static Method mInject, mSetDisplay;
    static final Map<Integer, Rect> antes = new HashMap<>();      // tamanho antes de maximizar
    static final Map<Integer, Boolean> minimizadas = new HashMap<>();
    static final List<OutputStream> ouvintes = new ArrayList<>();
    static final List<OutputStream> pcs = new ArrayList<>();        // .exe do PC esperando EVENTO JOGO

    /** Avisa o .exe do PC se ha perfil de jogo ligado (ele passa a mandar teclas e mouse cru direto ao motor). */
    static void avisarPcs(String linha) {
        synchronized (pcs) {
            java.util.Iterator<OutputStream> it = pcs.iterator();
            while (it.hasNext()) {
                OutputStream o = it.next();
                try { synchronized (o) { o.write((linha + "\n").getBytes("UTF-8")); o.flush(); } }
                catch (Exception e) { it.remove(); }
            }
        }
    }

    /** Manda uma linha a quem está ouvindo (o Desk). Devolve false se ninguém ouviu. */
    static boolean avisar(String linha) {
        boolean alguem = false;
        synchronized (ouvintes) {
            java.util.Iterator<OutputStream> it = ouvintes.iterator();
            while (it.hasNext()) {
                OutputStream o = it.next();
                try { o.write((linha + "\n").getBytes("UTF-8")); o.flush(); alguem = true; }
                catch (Exception e) { it.remove(); }
            }
        }
        return alguem;
    }

    public static void main(String[] args) throws Exception {
        token = args.length > 0 ? args[0] : "";
        preparar();
        ServerSocket srv = new ServerSocket(PORTA, 4, InetAddress.getByName("127.0.0.1"));
        System.out.println("MOTOR_PRONTO " + PORTA);
        while (true) {
            final Socket s = srv.accept();
            new Thread(new Runnable() { public void run() { atender(s); } }).start();
        }
    }

    static void preparar() throws Exception {
        atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
        organizador = atm.getClass().getMethod("getWindowOrganizerController").invoke(atm);
        Class<?> im = Class.forName("android.hardware.input.InputManager");
        try {
            inputManager = im.getMethod("getInstance").invoke(null);
        } catch (Exception e) {
            // Android 14+: InputManagerGlobal
            Class<?> g = Class.forName("android.hardware.input.InputManagerGlobal");
            inputManager = g.getMethod("getInstance").invoke(null);
        }
        mInject = inputManager.getClass().getMethod("injectInputEvent", InputEvent.class, int.class);
        mSetDisplay = InputEvent.class.getMethod("setDisplayId", int.class);
    }

    static void atender(Socket s) {
        try {
            s.setTcpNoDelay(true);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            OutputStream out = s.getOutputStream();
            String ola = in.readLine();
            if (ola == null || !ola.equals("OLA " + token)) { s.close(); return; }
            out.write("OK\n".getBytes("UTF-8"));
            String l;
            while ((l = in.readLine()) != null) {
                if (l.trim().equals("OUVIR")) { synchronized (ouvintes) { ouvintes.add(out); } continue; }
                if (l.trim().equals("JOGO_OUVIR")) {
                    synchronized (pcs) { pcs.add(out); }
                    synchronized (out) { out.write(("EVENTO JOGO " + (Jogo.els != null ? 1 : 0) + "\n").getBytes("UTF-8")); out.flush(); }
                    continue;
                }
                conexao.set(out);
                String r;
                try { r = comando(l.trim()); } catch (Throwable t) { r = "ERRO " + t; }
                if (r != null) synchronized (out) { out.write((r + "\n").getBytes("UTF-8")); out.flush(); }
            }
        } catch (Exception ignored) {
        } finally {
            synchronized (ouvintes) { ouvintes.removeIf(o -> { try { return o == s.getOutputStream(); } catch (Exception e) { return true; } }); }
            synchronized (pcs) { pcs.removeIf(o -> { try { return o == s.getOutputStream(); } catch (Exception e) { return true; } }); }
            try { s.close(); } catch (Exception ignored) {}
        }
    }

    static String comando(String l) throws Exception {
        String[] p = l.split(" ");
        switch (p[0]) {
            case "TAREFAS": return tarefas(Integer.parseInt(p[1]));
            case "FRENTE": return frente(Integer.parseInt(p[1]));
            case "MIN": return minimizar(Integer.parseInt(p[1]));
            case "MAX": return maximizar(Integer.parseInt(p[1]), rect(p, 2));
            case "LIMITES": return limites(Integer.parseInt(p[1]), rect(p, 2));
            case "CHEIA": return cheia(Integer.parseInt(p[1]), p.length >= 6 ? rect(p, 2) : null);
            case "FECHAR":
                call(atm, "removeTask", Integer.parseInt(p[1]));
                return "OK";
            case "DEDO": return dedo(p);
            case "SOLTAR_TUDO": soltarTudo(); return "OK";
            case "PING": return "PONG";
            case "PERFIL": return Jogo.perfil(l);
            case "PERFIL_OFF": Jogo.desligar(); return "OK";
            case "MIRA_OFF": Jogo.miraOff(); return "OK";
            case "MOUSE": Jogo.mouse(Float.parseFloat(p[1]), Float.parseFloat(p[2])); return null;   // sem resposta: vem muitas vezes por segundo
            case "BOTAO": Jogo.botao(p[1].equals("DIR") ? -101 : -100, p[2].equals("BAIXO")); return null;
            case "TECLA": {
                // mapa de jogo resolvido aqui mesmo (sem ida e volta ao Desk): menor atraso possível
                if (Jogo.tecla(Integer.parseInt(p[2]), p[3].equals("BAIXO"))) return "OK";
                // com o Desk ouvindo, a tecla vai para ele primeiro (atalhos e mapa de jogo); ele devolve o que não usar
                if (avisar("TEC " + l.substring(6))) return "OK";
                return tecla(p);
            }
            case "INJETAR_TECLA": return tecla(p);
            case "ROLAR": return rolar(p);
            case "CLIQUE": return clique(p);
            case "PAIRAR": {   // PAIRAR <tela> x y : move o ponteiro do mouse sem clicar
                long t = SystemClock.uptimeMillis();
                injetar(mouse(t, MotionEvent.ACTION_HOVER_MOVE, Float.parseFloat(p[2]), Float.parseFloat(p[3]), 0, 0), Integer.parseInt(p[1]));
                return "OK";
            }
            case "MINIATURA": return miniatura(Integer.parseInt(p[1]));
            case "TELA_CELULAR": return telaCelular(p[1].equals("1"));
            case "LAYOUT_BR": return layoutBr();
            case "SISTEMA": return sistema();
            case "FPS": return fps(pacote(p[1]));
            case "PROCESSOS": return processos();
            case "PARAR": exec("am force-stop " + pacote(p[1])); return "OK";
            case "OTIMIZAR": return otimizar(p.length > 1 ? p[1] : "");
            case "LIMPAR": return limpar();
            case "LIMITE_PROC": return limiteProc(Integer.parseInt(p[1]));
            case "LEVE": return leve(p[1].equals("1"));
            // interruptores da central: "1" liga, "0" desliga
            case "WIFI": exec("svc wifi " + (um(p) ? "enable" : "disable")); return "OK";
            case "BT": exec("svc bluetooth " + (um(p) ? "enable" : "disable") + " || cmd bluetooth_manager " + (um(p) ? "enable" : "disable")); return "OK";
            case "DND": exec("cmd notification set_dnd " + (um(p) ? "priority" : "off")); return "OK";
            case "NOITE": exec("cmd uimode night " + (um(p) ? "yes" : "no")); return "OK";
            case "ECONOMIA": exec("settings put global low_power " + (um(p) ? 1 : 0) + "; cmd power set-mode " + (um(p) ? 1 : 0)); return "OK";
            case "DESEMPENHO": return desempenho(um(p));
            case "JOGO_MODO": exec("cmd game mode performance " + pacote(p[1])); return "OK";   // modo de jogo do Android 12+ no app da frente
            case "DENSIDADE": {   // DENSIDADE <tela> <dpi|0=padrão>
                int tela = Integer.parseInt(p[1]), dpi = Integer.parseInt(p[2]);
                exec("wm density " + (dpi > 0 ? String.valueOf(dpi) : "reset") + " -d " + tela);
                return "OK";
            }
            case "ESCALA": {   // ESCALA <tela> <porcentagem 100..200>: sobre a densidade com que a tela foi aberta
                int tela = Integer.parseInt(p[1]), pct = Math.max(100, Math.min(200, Integer.parseInt(p[2])));
                String w = exec("wm density -d " + tela);
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("Physical density: (\\d+)").matcher(w);
                if (!m.find()) return "ERRO densidade";
                int base = Integer.parseInt(m.group(1));
                exec("wm density " + (pct == 100 ? "reset" : String.valueOf(Math.round(base * pct / 100f))) + " -d " + tela);
                return "OK " + base;
            }
            case "ESTADOS": return estados();
        }
        return "ERRO comando";
    }

    static Rect rect(String[] p, int i) {
        return new Rect(Integer.parseInt(p[i]), Integer.parseInt(p[i + 1]), Integer.parseInt(p[i + 2]), Integer.parseInt(p[i + 3]));
    }

    // ---------------- janelas ----------------
    static Method mTarefas;

    static List<?> listar() throws Exception {
        for (Method m : mTarefas != null ? new Method[]{mTarefas} : atm.getClass().getMethods()) {
            if (!m.getName().equals("getTasks")) continue;
            mTarefas = m;
            Class<?>[] t = m.getParameterTypes();
            Object[] a = new Object[t.length];
            boolean primeiroInt = true;
            for (int i = 0; i < t.length; i++) {
                if (t[i] == int.class) { a[i] = primeiroInt ? 64 : -1; primeiroInt = false; }
                else if (t[i] == boolean.class) a[i] = false;
                else a[i] = null;
            }
            return (List<?>) m.invoke(atm, a);
        }
        return new ArrayList<>();
    }

    /** Campos achados por reflexão ficam guardados: a lista de janelas roda várias vezes por segundo. */
    static final Map<String, Field> campos = new java.util.concurrent.ConcurrentHashMap<>();

    static Object campo(Object o, String nome) {
        if (o == null) return null;
        try {
            String chave = o.getClass().getName() + "#" + nome;
            Field f = campos.get(chave);
            if (f == null) {
                Class<?> c = o.getClass();
                while (c != null && f == null) {
                    try { f = c.getDeclaredField(nome); f.setAccessible(true); }
                    catch (NoSuchFieldException e) { c = c.getSuperclass(); }
                }
                if (f == null) return null;
                campos.put(chave, f);
            }
            return f.get(o);
        } catch (Exception ignored) {}
        return null;
    }

    static Object info(int id) throws Exception {
        for (Object t : listar()) if (((Integer) campo(t, "taskId")) == id) return t;
        return null;
    }

    /** Uma linha por janela: id|pacote|display|l,t,r,b|modo|visivel|foco|minimizada ; termina com FIM. */
    static String tarefas(int display) throws Exception {
        StringBuilder sb = new StringBuilder();
        for (Object t : listar()) {
            Object d = campo(t, "displayId");
            int disp = d == null ? -1 : (Integer) d;
            if (display >= 0 && disp != display) continue;
            android.content.ComponentName cn = (android.content.ComponentName) campo(t, "baseActivity");
            if (cn == null) cn = (android.content.ComponentName) campo(t, "topActivity");
            if (cn == null) continue;
            int id = (Integer) campo(t, "taskId");
            Object conf = campo(t, "configuration");
            Object wc = conf == null ? null : campo(conf, "windowConfiguration");
            Rect b = wc == null ? new Rect() : (Rect) call(wc, "getBounds");
            int modo = wc == null ? 0 : (Integer) call(wc, "getWindowingMode");
            int tipo = wc == null ? 1 : (Integer) call(wc, "getActivityType");
            if (tipo != 1 && tipo != 0) continue;   // só apps comuns (sem tela inicial, recentes, assistente)
            Object vis = campo(t, "isVisible"), foco = campo(t, "isFocused");
            sb.append(id).append('|').append(cn.getPackageName()).append('|').append(disp).append('|')
                    .append(b.left).append(',').append(b.top).append(',').append(b.right).append(',').append(b.bottom)
                    .append('|').append(modo).append('|').append(Boolean.TRUE.equals(vis) ? 1 : 0)
                    .append('|').append(Boolean.TRUE.equals(foco) ? 1 : 0)
                    .append('|').append(Boolean.TRUE.equals(minimizadas.get(id)) ? 1 : 0).append('\n');
        }
        sb.append("FIM");
        return sb.toString();
    }

    static Object novaTransacao() throws Exception {
        return Class.forName("android.window.WindowContainerTransaction").getConstructor().newInstance();
    }

    static void aplicar(Object wct) throws Exception {
        Class<?> w = Class.forName("android.window.WindowContainerTransaction");
        organizador.getClass().getMethod("applyTransaction", w).invoke(organizador, wct);
    }

    /** mudança de tamanho/modo: no Android 14+ precisa ir como transição, senão o app continua desenhando no tamanho antigo */
    static void aplicarMudanca(Object wct) throws Exception {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            try {
                Class<?> w = Class.forName("android.window.WindowContainerTransaction");
                organizador.getClass().getMethod("startNewTransition", int.class, w).invoke(organizador, 6 /* TRANSIT_CHANGE */, wct);
                return;
            } catch (Exception e) { /* aparelho sem transições: jeito antigo */ }
        }
        aplicar(wct);
    }

    static Object fichaDe(int id) throws Exception {
        Object t = info(id);
        return t == null ? null : campo(t, "token");
    }

    static final Map<String, Method> metodos = new java.util.concurrent.ConcurrentHashMap<>();

    static Method metodo(Object o, String nome, int n) {
        String chave = o.getClass().getName() + "#" + nome + "/" + n;
        Method achado = metodos.get(chave);
        if (achado != null) return achado;
        for (Method m : o.getClass().getMethods()) if (m.getName().equals(nome) && m.getParameterTypes().length == n) { metodos.put(chave, m); return m; }
        return null;
    }

    static Object call(Object o, String nome, Object... a) throws Exception {
        Method m = metodo(o, nome, a.length);
        if (m == null) throw new NoSuchMethodException(nome);
        return m.invoke(o, a);
    }

    static String frente(int id) throws Exception {
        Object tk = fichaDe(id);
        if (tk == null) return "ERRO sem janela";
        Object wct = novaTransacao();
        call(wct, "reorder", tk, true);
        aplicar(wct);
        try { call(atm, "setFocusedTask", id); } catch (Exception ignored) {}
        minimizadas.remove(id);
        return "OK";
    }

    static String minimizar(int id) throws Exception {
        Object tk = fichaDe(id);
        if (tk == null) return "ERRO sem janela";
        Object wct = novaTransacao();
        call(wct, "reorder", tk, false);
        aplicar(wct);
        minimizadas.put(id, true);
        return "OK";
    }

    static String limites(int id, Rect r) throws Exception {
        Object t = info(id);
        if (t == null) return "ERRO sem janela";
        Object tk = campo(t, "token");
        Object wct = novaTransacao();
        // saindo da tela cheia de verdade: volta a ser janela livre antes de ganhar o tamanho
        if (modoDe(t) == 1) {
            // em dois passos: o Android devolve a posição antiga ao sair da tela cheia e só depois aceita a nova
            Object volta = novaTransacao();
            call(volta, "setWindowingMode", tk, 5);
            aplicarMudanca(volta);
        }
        call(wct, "setBounds", tk, r);
        call(wct, "reorder", tk, true);
        aplicarMudanca(wct);
        minimizadas.remove(id);
        return "OK";
    }

    static int modoDe(Object t) {
        try {
            Object wc = campo(campo(t, "configuration"), "windowConfiguration");
            return (Integer) call(wc, "getWindowingMode");
        } catch (Exception e) { return 0; }
    }

    /** CHEIA id [l t r b] : tela cheia de verdade, preenchendo tudo (inclusive apps como a Play Store).
     *  Se o Android pôs a barra de navegação dele nesta tela (ex.: Android 13 no modo computador), a janela esticada
     *  deixaria uma faixa preta embaixo: aí o app vai para o modo tela inteira do Android. Senão, a janela é esticada
     *  na tela toda (no Android 15 da Samsung o modo tela inteira deixa o app no tamanho antigo).
     *  LIMITES/MAX depois devolvem à janela livre. */
    static final Map<Integer, Boolean> barraNaTela = new java.util.concurrent.ConcurrentHashMap<>();
    static boolean temBarraDoSistema(int disp) {
        Boolean b = barraNaTela.get(disp);
        if (b == null) {
            b = exec("dumpsys window windows | grep -c 'NavigationBar" + disp + "}'").trim().matches("[1-9][0-9]*");
            barraNaTela.put(disp, b);
        }
        return b;
    }

    static String cheia(int id, Rect tela) throws Exception {
        Object t = info(id);
        if (t == null) return "ERRO sem janela";
        Object d = campo(t, "displayId");
        int disp = d == null ? 0 : (Integer) d;
        if (tela != null && !temBarraDoSistema(disp)) return limites(id, tela);
        Object tk = campo(t, "token");
        Object wct = novaTransacao();
        call(wct, "setWindowingMode", tk, 1);
        call(wct, "setBounds", tk, new Rect());
        call(wct, "reorder", tk, true);
        aplicarMudanca(wct);
        try { call(atm, "setFocusedTask", id); } catch (Exception ignored) {}
        minimizadas.remove(id);
        return "OK";
    }

    /** MAX id l t r b : alterna entre maximizada (na área dada) e o tamanho anterior. */
    static String maximizar(int id, Rect area) throws Exception {
        Object t = info(id);
        if (t == null) return "ERRO sem janela";
        Object wc = campo(campo(t, "configuration"), "windowConfiguration");
        Rect b = (Rect) call(wc, "getBounds");
        if (b.equals(area) && antes.containsKey(id)) {
            limites(id, antes.remove(id));
            return "RESTAURADA";
        }
        antes.put(id, new Rect(b));
        limites(id, area);
        return "MAXIMIZADA";
    }

    // ---------------- toques (mapeamento de teclas) ----------------
    static final int MAX = 10;
    static final float[][] dedos = new float[MAX][];   // null = dedo levantado
    static long inicio;
    static int telaToque = 0;

    /** DEDO <tela> <n> BAIXO|MOVE|CIMA x y */
    static synchronized String dedo(String[] p) throws Exception {
        telaToque = Integer.parseInt(p[1]);
        int n = Integer.parseInt(p[2]);
        if (n < 0 || n >= MAX) return "ERRO dedo";
        String acao = p[3];
        float x = p.length > 4 ? Float.parseFloat(p[4]) : 0, y = p.length > 5 ? Float.parseFloat(p[5]) : 0;
        int ativos = 0;
        for (float[] d : dedos) if (d != null) ativos++;
        if (acao.equals("BAIXO")) {
            if (dedos[n] != null) { dedos[n][0] = x; dedos[n][1] = y; enviar(MotionEvent.ACTION_MOVE, -1); return "OK"; }
            dedos[n] = new float[]{x, y};
            if (ativos == 0) { inicio = SystemClock.uptimeMillis(); enviar(MotionEvent.ACTION_DOWN, n); }
            else enviar(MotionEvent.ACTION_POINTER_DOWN, n);
        } else if (acao.equals("MOVE")) {
            if (dedos[n] == null) return "OK";
            dedos[n][0] = x; dedos[n][1] = y;
            enviar(MotionEvent.ACTION_MOVE, -1);
        } else {
            if (dedos[n] == null) return "OK";
            enviar(ativos == 1 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_POINTER_UP, n);
            dedos[n] = null;
        }
        return "OK";
    }

    static synchronized void soltarTudo() throws Exception {
        for (int i = 0; i < MAX; i++) if (dedos[i] != null) {
            int ativos = 0;
            for (float[] d : dedos) if (d != null) ativos++;
            enviar(ativos == 1 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_POINTER_UP, i);
            dedos[i] = null;
        }
    }

    static void enviar(int acao, int dedo) throws Exception {
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < MAX; i++) if (dedos[i] != null) ids.add(i);
        int n = ids.size();
        MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[n];
        MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[n];
        int indice = 0;
        for (int i = 0; i < n; i++) {
            int id = ids.get(i);
            pp[i] = new MotionEvent.PointerProperties();
            pp[i].id = id;
            pp[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            pc[i] = new MotionEvent.PointerCoords();
            pc[i].x = dedos[id][0];
            pc[i].y = dedos[id][1];
            pc[i].pressure = 1f;
            pc[i].size = 1f;
            if (id == dedo) indice = i;
        }
        if (acao == MotionEvent.ACTION_POINTER_DOWN || acao == MotionEvent.ACTION_POINTER_UP) {
            acao |= indice << MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        }
        MotionEvent e = MotionEvent.obtain(inicio, SystemClock.uptimeMillis(), acao, n, pp, pc, 0, 0, 1f, 1f,
                0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        mSetDisplay.invoke(e, telaToque);
        mInject.invoke(inputManager, e, 0);
        e.recycle();
    }

    // ---------------- sistema (só comandos fixos, nada de shell livre) ----------------
    /** Aceita só nome de pacote válido (letras, números, ponto e _). */
    static String pacote(String s) {
        if (!s.matches("[A-Za-z0-9_.]{1,200}")) throw new IllegalArgumentException("pacote");
        return s;
    }

    /** Roda um comando FIXO montado aqui dentro e devolve a saída. */
    static String exec(String cmd) {
        try {
            Process pr = new ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start();
            BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = r.readLine()) != null) sb.append(l).append('\n');
            pr.waitFor();
            return sb.toString();
        } catch (Exception e) { return ""; }
    }

    /** TECLA <tela> <keycode> BAIXO|CIMA <metaState> */
    static String tecla(String[] p) throws Exception {
        int tela = Integer.parseInt(p[1]), k = Integer.parseInt(p[2]);
        boolean baixo = p[3].equals("BAIXO");
        int meta = p.length > 4 ? Integer.parseInt(p[4]) : 0;
        long t = SystemClock.uptimeMillis();
        android.view.KeyEvent e = new android.view.KeyEvent(t, t, baixo ? android.view.KeyEvent.ACTION_DOWN : android.view.KeyEvent.ACTION_UP,
                k, 0, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD);
        mSetDisplay.invoke(e, tela);
        mInject.invoke(inputManager, e, 0);
        return "OK";
    }

    static MotionEvent mouse(long baixo, int acao, float x, float y, int botoes, int botaoAcao) throws Exception {
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0; pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = x; pc[0].y = y; pc[0].pressure = 1;
        MotionEvent e = MotionEvent.obtain(baixo, SystemClock.uptimeMillis(), acao, 1, pp, pc, 0, botoes, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        if (botaoAcao != 0) MotionEvent.class.getMethod("setActionButton", int.class).invoke(e, botaoAcao);
        return e;
    }

    static void injetar(MotionEvent e, int tela) throws Exception { mSetDisplay.invoke(e, tela); mInject.invoke(inputManager, e, 0); e.recycle(); }

    /** ROLAR <tela> x y vertical horizontal */
    static String rolar(String[] p) throws Exception {
        int tela = Integer.parseInt(p[1]);
        MotionEvent.PointerProperties[] pp = {new MotionEvent.PointerProperties()};
        pp[0].id = 0; pp[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords[] pc = {new MotionEvent.PointerCoords()};
        pc[0].x = Float.parseFloat(p[2]); pc[0].y = Float.parseFloat(p[3]);
        pc[0].setAxisValue(MotionEvent.AXIS_VSCROLL, Float.parseFloat(p[4]));
        pc[0].setAxisValue(MotionEvent.AXIS_HSCROLL, Float.parseFloat(p[5]));
        long t = SystemClock.uptimeMillis();
        injetar(MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, 1, pp, pc, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_MOUSE, 0), tela);
        return "OK";
    }

    /** CLIQUE <tela> x y ESQ|DIR */
    static String clique(String[] p) throws Exception {
        int tela = Integer.parseInt(p[1]);
        float x = Float.parseFloat(p[2]), y = Float.parseFloat(p[3]);
        int b = p[4].equals("DIR") ? MotionEvent.BUTTON_SECONDARY : MotionEvent.BUTTON_PRIMARY;
        long t = SystemClock.uptimeMillis();
        injetar(mouse(t, MotionEvent.ACTION_DOWN, x, y, b, 0), tela);
        injetar(mouse(t, MotionEvent.ACTION_BUTTON_PRESS, x, y, b, b), tela);
        injetar(mouse(t, MotionEvent.ACTION_BUTTON_RELEASE, x, y, 0, b), tela);
        injetar(mouse(t, MotionEvent.ACTION_UP, x, y, 0, 0), tela);
        return "OK";
    }

    /** Miniatura da janela (JPEG em base64, uma linha) para o Alt+Tab. */
    static String miniatura(int id) throws Exception {
        Object snap = null;
        for (Method m : atm.getClass().getMethods()) {
            if (!m.getName().equals("getTaskSnapshot")) continue;
            Class<?>[] t = m.getParameterTypes();
            Object[] a = new Object[t.length];
            for (int i = 0; i < t.length; i++) a[i] = t[i] == int.class ? (Object) id : (t[i] == boolean.class ? (Object) Boolean.TRUE : null);
            snap = m.invoke(atm, a);
            break;
        }
        if (snap == null) return "VAZIO";
        android.hardware.HardwareBuffer hb = (android.hardware.HardwareBuffer) call(snap, "getHardwareBuffer");
        android.graphics.ColorSpace cs = (android.graphics.ColorSpace) call(snap, "getColorSpace");
        android.graphics.Bitmap b = hb == null ? null : android.graphics.Bitmap.wrapHardwareBuffer(hb, cs);
        if (b == null) return "VAZIO";
        android.graphics.Bitmap sw = b.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        int w = 360, h = Math.max(1, sw.getHeight() * w / Math.max(1, sw.getWidth()));
        android.graphics.Bitmap pq = android.graphics.Bitmap.createScaledBitmap(sw, w, h, true);
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        pq.compress(android.graphics.Bitmap.CompressFormat.JPEG, 70, bo);
        return android.util.Base64.encodeToString(bo.toByteArray(), android.util.Base64.NO_WRAP);
    }

    /** Liga/desliga só o painel do celular (a tela do monitor continua). */
    static String telaCelular(boolean ligar) throws Exception {
        Class<?> sc = Class.forName("android.view.SurfaceControl");
        Object tk;
        try { tk = sc.getMethod("getInternalDisplayToken").invoke(null); }
        catch (Exception e) {
            long[] ids = (long[]) sc.getMethod("getPhysicalDisplayIds").invoke(null);
            tk = sc.getMethod("getPhysicalDisplayToken", long.class).invoke(null, ids[0]);
        }
        sc.getMethod("setDisplayPowerMode", android.os.IBinder.class, int.class).invoke(null, tk, ligar ? 2 : 0);
        return "OK";
    }

    /** Põe o layout ABNT2 nos teclados físicos (inclui o teclado do scrcpy). */
    static String layoutBr() throws Exception {
        Object[] lays = (Object[]) inputManager.getClass().getMethod("getKeyboardLayouts").invoke(inputManager);
        String desc = null;
        for (Object k : lays) {
            String rot = String.valueOf(call(k, "getLabel")).toLowerCase(), d = String.valueOf(call(k, "getDescriptor"));
            if (rot.contains("brasil") || rot.contains("brazil") || rot.contains("portuguese (brazil)") || d.toLowerCase().contains("brazil")) { desc = d; break; }
        }
        if (desc == null) return "ERRO sem layout";
        int n = 0;
        int[] ids = (int[]) inputManager.getClass().getMethod("getInputDeviceIds").invoke(inputManager);
        for (int id : ids) {
            InputDevice d = (InputDevice) inputManager.getClass().getMethod("getInputDevice", int.class).invoke(inputManager, id);
            if (d == null || d.isVirtual() || d.getKeyboardType() != InputDevice.KEYBOARD_TYPE_ALPHABETIC) continue;
            Object ident = call(d, "getIdentifier");
            for (Method m : inputManager.getClass().getMethods()) {
                if (m.getName().equals("setCurrentKeyboardLayoutForInputDevice") && m.getParameterTypes().length == 2) {
                    try { m.invoke(inputManager, ident, desc); n++; } catch (Exception ignored) {}
                }
            }
        }
        return "OK " + n;
    }

    /** Lê as primeiras linhas de um arquivo do sistema sem abrir processo (bem mais leve que sh + cat). */
    static String ler(String arq, int linhas) {
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new java.io.FileReader(arq))) {
            String l;
            for (int i = 0; i < linhas && (l = r.readLine()) != null; i++) sb.append(l).append('\n');
        } catch (Exception ignored) {}
        return sb.toString();
    }

    static String termicoCache = "";
    static long termicoEm;

    /** dumpsys thermalservice é caro: no máximo a cada 15 s. */
    static String termico() {
        long agora = SystemClock.uptimeMillis();
        if (agora - termicoEm > 15000 || termicoCache.isEmpty()) { termicoCache = exec("dumpsys thermalservice"); termicoEm = agora; }
        return termicoCache;
    }

    static long[] cpuAntes;

    /** cpu%|ramUsadaMB|ramTotalMB|tempC */
    static String sistema() throws Exception {
        String[] c = ler("/proc/stat", 1).trim().split("\\s+");
        long ocioso = Long.parseLong(c[4]) + Long.parseLong(c[5]), total = 0;
        for (int i = 1; i < Math.min(c.length, 9); i++) total += Long.parseLong(c[i]);
        int cpu = 0;
        if (cpuAntes != null && total > cpuAntes[1]) cpu = (int) (100 - 100 * (ocioso - cpuAntes[0]) / (total - cpuAntes[1]));
        cpuAntes = new long[]{ocioso, total};
        long memTotal = 0, memLivre = 0;
        for (String l : ler("/proc/meminfo", 8).split("\n")) {
            if (l.startsWith("MemTotal:")) memTotal = Long.parseLong(l.replaceAll("\\D", ""));
            if (l.startsWith("MemAvailable:")) memLivre = Long.parseLong(l.replaceAll("\\D", ""));
        }
        float temp = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("mValue=([0-9.]+), mName=([^,]+), mType=(\\d+)")
                .matcher(termico());
        while (m.find()) {
            int tipo = Integer.parseInt(m.group(3));
            if (tipo != 0 && tipo != 1 && tipo != 2) continue;   // CPU, GPU, bateria
            try { float v = Float.parseFloat(m.group(1)); if (v < 150) temp = Math.max(temp, v); } catch (Exception ignored) {}
        }
        return Math.max(0, Math.min(100, cpu)) + "|" + (memTotal - memLivre) / 1024 + "|" + memTotal / 1024 + "|" + Math.round(temp);
    }

    /** FPS do app: quadros novos da camada dele no último segundo. */
    static String fps(String pacote) {
        int melhor = 0;
        for (String camada : exec("dumpsys SurfaceFlinger --list").split("\n")) {
            camada = camada.trim();
            if (!camada.contains(pacote) || camada.contains("Background") || camada.contains("'")) continue;
            String[] ls = exec("dumpsys SurfaceFlinger --latency '" + camada + "'").split("\n");
            if (ls.length < 3) continue;
            long ultimo = 0;
            List<Long> ts = new ArrayList<>();
            for (int i = 1; i < ls.length; i++) {
                String[] v = ls[i].trim().split("\\s+");
                if (v.length < 3) continue;
                try { long t = Long.parseLong(v[1]); if (t > 0 && t < Long.MAX_VALUE / 2) { ts.add(t); ultimo = Math.max(ultimo, t); } } catch (Exception ignored) {}
            }
            int n = 0;
            for (long t : ts) if (ultimo - t < 1_000_000_000L) n++;
            melhor = Math.max(melhor, n);
        }
        return String.valueOf(melhor);
    }

    /** Apps em execução com memória: pacote|MB|pid ; termina com FIM */
    static String processos() {
        StringBuilder sb = new StringBuilder();
        boolean dentro = false;
        java.util.regex.Pattern pt = java.util.regex.Pattern.compile("([\\d,]+)K: ([\\w.:]+) \\(pid (\\d+)");
        for (String l : exec("dumpsys meminfo").split("\n")) {
            if (l.startsWith("Total PSS by process") || l.startsWith("Total RSS by process")) { dentro = true; continue; }
            if (!dentro) continue;
            if (l.trim().isEmpty()) break;
            java.util.regex.Matcher m = pt.matcher(l);
            if (m.find()) sb.append(m.group(2)).append('|').append(Long.parseLong(m.group(1).replace(",", "")) / 1024).append('|').append(m.group(3)).append('\n');
        }
        sb.append("FIM");
        return sb.toString();
    }

    static long memLivreMB() {
        for (String l : ler("/proc/meminfo", 8).split("\n"))
            if (l.startsWith("MemAvailable:")) return Long.parseLong(l.replaceAll("\\D", "")) / 1024;
        return 0;
    }

    /** OTIMIZAR [pacotes,mantidos] : fecha apps em segundo plano e devolve "OK <MB liberados>". */
    static String otimizar(String manter) {
        long antes = memLivreMB();
        exec("am kill-all");
        exec("am send-trim-memory --user 0 all RUNNING_LOW 2>/dev/null");
        long depois = memLivreMB();
        return "OK " + Math.max(0, depois - antes);
    }

    static long livreDados() {
        String[] ls = exec("df -k /data").trim().split("\n");
        String[] v = ls[ls.length - 1].trim().split("\\s+");
        try { return Long.parseLong(v[3]); } catch (Exception e) { return 0; }
    }

    /** LIMPAR : cache de todos os apps + miniaturas e temporários. Devolve "OK <MB liberados>". */
    static String limpar() {
        long antes = livreDados();
        exec("pm trim-caches 9999G");
        exec("rm -rf /sdcard/Android/data/*/cache/* /sdcard/DCIM/.thumbnails/* /sdcard/Pictures/.thumbnails/* /data/local/tmp/*.tmp 2>/dev/null");
        long depois = livreDados();
        return "OK " + Math.max(0, (depois - antes) / 1024);
    }

    static String limiteProc(int n) throws Exception {
        Object am = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null);
        am.getClass().getMethod("setProcessLimit", int.class).invoke(am, n);
        return "OK";
    }

    static final ThreadLocal<OutputStream> conexao = new ThreadLocal<>();

    static void tocar(int tela, int n, String acao, float x, float y) {
        try { dedo(new String[]{"DEDO", String.valueOf(tela), String.valueOf(n), acao, String.valueOf(x), String.valueOf(y)}); } catch (Exception ignored) {}
    }

    /**
     * Mapa de teclas dentro do motor. O Desk manda o perfil já em pixels da tela (PERFIL ...) sempre que o jogo em foco,
     * a posição da janela ou o perfil mudam; as teclas que chegam do PC (TECLA) viram toque aqui mesmo.
     * Elementos: T:tecla:x:y:dedo  D:x:y:raio  M:x:y:raio  (mira, dedo 8; mouse cru chega por MOUSE dx dy).
     */
    static final class Jogo {
        static final class El { char tipo; int tecla, dedo; float x, y, r; }
        static volatile List<El> els;
        static int tela;
        static float sensMira = 1, sensDir = 1;
        static int teclaMira = -1, teclaMira2 = -1;
        static boolean w, a, s, d, dirBaixo, miraOn, miraBaixo;
        static float dirX, dirY, mx, my;
        static long ultMouse;
        static OutputStream avisarPc;
        static final Object trava = new Object();
        static Thread relogio;

        /** PERFIL tela sensMira sensDir teclaMira teclaMira2 el,el,... */
        static String perfil(String l) {
            String[] p = l.split(" ");
            List<El> lista = new ArrayList<>();
            if (p.length > 6 && !p[6].isEmpty()) for (String e : p[6].split(",")) {
                String[] v = e.split(":");
                El el = new El();
                el.tipo = v[0].charAt(0);
                if (el.tipo == 'T') { el.tecla = Integer.parseInt(v[1]); el.x = Float.parseFloat(v[2]); el.y = Float.parseFloat(v[3]); el.dedo = Integer.parseInt(v[4]); }
                else { el.x = Float.parseFloat(v[1]); el.y = Float.parseFloat(v[2]); el.r = Float.parseFloat(v[3]); }
                lista.add(el);
            }
            synchronized (trava) {
                soltarTudoJogo();
                tela = Integer.parseInt(p[1]);
                sensMira = Float.parseFloat(p[2]); sensDir = Float.parseFloat(p[3]);
                teclaMira = Integer.parseInt(p[4]); teclaMira2 = Integer.parseInt(p[5]);
                els = lista;
            }
            iniciarRelogio();
            avisarPcs("EVENTO JOGO 1");
            return "OK";
        }

        static void desligar() { boolean tinha = els != null; synchronized (trava) { soltarTudoJogo(); els = null; } if (tinha) avisarPcs("EVENTO JOGO 0"); }

        static void soltarTudoJogo() {
            if (miraOn) { miraOn = false; avisar(false); }
            w = a = s = d = false; dirBaixo = false; miraBaixo = false;
            try { soltarTudo(); } catch (Exception ignored) {}
        }

        static void miraOff() {
            synchronized (trava) {
                if (!miraOn) return;
                miraOn = false;
                if (miraBaixo) { tocar(tela, 8, "CIMA", 0, 0); miraBaixo = false; }
            }
            avisar(false);
        }

        static El achar(char tipo) { List<El> l = els; if (l != null) for (El e : l) if (e.tipo == tipo) return e; return null; }

        static boolean tecla(int k, boolean baixo) {
            List<El> l = els;
            if (l == null) return false;
            synchronized (trava) {
                if (achar('M') != null && (k == teclaMira || k == teclaMira2)) {
                    if (baixo) { miraOn = !miraOn; if (!miraOn && miraBaixo) { tocar(tela, 8, "CIMA", 0, 0); miraBaixo = false; } avisarPc = conexao.get(); avisar(miraOn); }
                    return true;
                }
                for (El e : l) if (e.tipo == 'T' && e.tecla == k) { tocar(tela, e.dedo, baixo ? "BAIXO" : "CIMA", e.x, e.y); return true; }
                El dir = achar('D');
                if (dir != null && (k == 51 || k == 29 || k == 47 || k == 32)) {   // W A S D
                    if (k == 51) w = baixo; if (k == 29) a = baixo; if (k == 47) s = baixo; if (k == 32) d = baixo;
                    if ((w || a || s || d) && !dirBaixo) { dirX = dir.x; dirY = dir.y; tocar(tela, 0, "BAIXO", dirX, dirY); dirBaixo = true; }
                    trava.notifyAll();
                    return true;
                }
            }
            return false;
        }

        static void botao(int qual, boolean baixo) {
            if (!miraOn) return;
            synchronized (trava) {
                List<El> l = els;
                if (l != null) for (El e : l) if (e.tipo == 'T' && e.tecla == qual) { tocar(tela, e.dedo, baixo ? "BAIXO" : "CIMA", e.x, e.y); return; }
            }
        }

        static void mouse(float dx, float dy) {
            if (!miraOn) return;
            synchronized (trava) {
                El m = achar('M');
                if (m == null) return;
                if (!miraBaixo) { mx = m.x; my = m.y; tocar(tela, 8, "BAIXO", mx, my); miraBaixo = true; }
                mx += dx * sensMira; my += dy * sensMira;
                if (Math.hypot(mx - m.x, my - m.y) > m.r) {   // passou do raio: levanta e recomeça do centro
                    tocar(tela, 8, "CIMA", 0, 0);
                    mx = m.x + dx * sensMira; my = m.y + dy * sensMira;
                    tocar(tela, 8, "BAIXO", m.x, m.y);
                }
                tocar(tela, 8, "MOVE", mx, my);
                ultMouse = SystemClock.uptimeMillis();
                trava.notifyAll();
            }
        }

        static void avisar(boolean on) {
            OutputStream o = avisarPc;
            if (o == null) return;
            try { synchronized (o) { o.write(("EVENTO MIRA " + (on ? 1 : 0) + "\n").getBytes("UTF-8")); o.flush(); } } catch (Exception ignored) {}
        }

        /** Relógio de 8 ms só enquanto há direcional ou mira ativos; parado (wait) no resto do tempo. */
        static synchronized void iniciarRelogio() {
            if (relogio != null) return;
            relogio = new Thread(new Runnable() { public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY);
                while (true) {
                    synchronized (trava) {
                        try {
                            boolean ativo = dirBaixo || miraBaixo;
                            if (!ativo) { trava.wait(); continue; }
                            if (dirBaixo) passoDir();
                            if (miraBaixo && SystemClock.uptimeMillis() - ultMouse > 250) { tocar(tela, 8, "CIMA", 0, 0); miraBaixo = false; }
                        } catch (InterruptedException e) { return; }
                    }
                    try { Thread.sleep(8); } catch (InterruptedException e) { return; }
                }
            } }, "motor-jogo");
            relogio.start();
        }

        static void passoDir() {
            El el = achar('D');
            if (el == null) { tocar(tela, 0, "CIMA", 0, 0); dirBaixo = false; return; }
            float r = el.r * sensDir;
            float vx = (d ? 1 : 0) - (a ? 1 : 0), vy = (s ? 1 : 0) - (w ? 1 : 0);
            float tx = el.x, ty = el.y;
            if (vx != 0 || vy != 0) { float n = (float) Math.hypot(vx, vy); tx += vx / n * r; ty += vy / n * r; }
            float dx = tx - dirX, dy = ty - dirY, dist = (float) Math.hypot(dx, dy);
            float passo = Math.max(r * .5f, 6f);   // chega ao alvo em 2 passos (16 ms)
            if (dist > .5f) {
                if (dist <= passo) { dirX = tx; dirY = ty; } else { dirX += dx / dist * passo; dirY += dy / dist * passo; }
                tocar(tela, 0, "MOVE", dirX, dirY);
            } else if (vx == 0 && vy == 0) { tocar(tela, 0, "CIMA", 0, 0); dirBaixo = false; }
        }
    }

    static boolean um(String[] p) { return p.length > 1 && p[1].equals("1"); }

    /**
     * Modo desempenho (opcional): processador sem freio de economia, desempenho fixo quando o aparelho aceita,
     * tela na maior taxa de quadros, apps parados em segundo plano liberados. Desligar volta tudo ao normal.
     */
    static String desempenho(boolean ligar) {
        exec("cmd power set-fixed-performance-mode-enabled " + ligar);
        exec("cmd power set-adaptive-power-saver-enabled " + !ligar);
        if (ligar) {
            exec("settings put global low_power 0; cmd power set-mode 0");
            exec("settings put system min_refresh_rate 240");   // o sistema limita ao máximo que a tela tem
            exec("am kill-all");
        } else {
            exec("settings delete system min_refresh_rate");
        }
        exec("settings put global xerife_desk_desempenho " + (ligar ? 1 : 0));
        return "OK";
    }

    /** wifi|bt|dnd|noite|economia (1/0) para a central mostrar os interruptores certos. */
    static String estados() {
        String wifi = exec("settings get global wifi_on").trim(), bt = exec("settings get global bluetooth_on").trim();
        String zen = exec("settings get global zen_mode").trim(), noite = exec("cmd uimode night").trim();
        String eco = exec("settings get global low_power").trim();
        return (wifi.equals("0") ? 0 : 1) + "|" + (bt.equals("1") ? 1 : 0) + "|" + (zen.equals("0") || zen.equals("null") ? 0 : 1)
                + "|" + (noite.contains("yes") ? 1 : 0) + "|" + (eco.equals("1") ? 1 : 0);
    }

    /** Modo leve: animações pela metade e menos apps guardados em segundo plano. */
    static String leve(boolean ligar) throws Exception {
        String esc = ligar ? "0.5" : "1";
        exec("settings put global window_animation_scale " + esc + "; settings put global transition_animation_scale " + esc
                + "; settings put global animator_duration_scale " + esc + "; settings put global xerife_desk_leve " + (ligar ? 1 : 0));
        try { limiteProc(ligar ? 4 : -1); } catch (Exception ignored) {}
        return "OK";
    }
}
