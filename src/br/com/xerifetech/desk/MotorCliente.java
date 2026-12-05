package br.com.xerifetech.desk;

import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

/** Conversa com o Motor (que roda pela depuração). Sem o motor, o Desk funciona, só sem controlar janelas. */
final class MotorCliente {
    static final class Janela {
        int id, display, modo;
        String pacote;
        Rect limites = new Rect();
        boolean visivel, foco, minimizada;
    }

    interface Ouvinte { void janelas(List<Janela> lista); void estado(boolean ligado); }

    static String token = "";
    private static Socket sock;
    private static BufferedReader in;
    private static OutputStream out;
    private static final HandlerThread fio = new HandlerThread("motor");
    private static Handler h;
    private static final Handler principal = new Handler(Looper.getMainLooper());
    private static Ouvinte ouvinte;
    private static int tela = -1;
    private static boolean ligado;
    private static boolean rodando;

    static synchronized void iniciar(int display, Ouvinte o) {
        tela = display;
        ouvinte = o;
        if (h == null) { fio.start(); h = new Handler(fio.getLooper()); }
        if (!rodando) { rodando = true; h.post(ciclo); }
    }

    static void parar() { ouvinte = null; }

    static boolean ligado() { return ligado; }

    private static final Runnable ciclo = new Runnable() {
        public void run() {
            final List<Janela> l = listar();
            final boolean ok = l != null;
            principal.post(new Runnable() {
                public void run() {
                    Ouvinte o = ouvinte;
                    if (o == null) return;
                    if (ok != ligado || !ok) o.estado(ok);
                    if (ok) o.janelas(l);
                }
            });
            ligado = ok;
            // mais lento quando nada muda (economiza CPU no celular); volta a 400 ms quando algo mexe
            String assinatura = ok ? resumo(l) : "";
            if (!assinatura.equals(ultimaAssinatura)) { ultimaAssinatura = assinatura; parado = 0; } else parado++;
            long espera = !ok ? 3000 : parado < 6 ? 400 : parado < 30 ? 800 : 1500;
            if (pressa > 0) { pressa--; espera = 250; }
            h.postDelayed(this, espera);
        }
    };

    private static String ultimaAssinatura = "";
    private static int parado, pressa;

    private static String resumo(List<Janela> l) {
        StringBuilder sb = new StringBuilder();
        for (Janela j : l) sb.append(j.id).append(j.limites).append(j.foco).append(j.minimizada).append(';');
        return sb.toString();
    }

    /** Depois de um comando que mexe em janela, olha de novo logo (resposta visual rápida). */
    static void agitar() {
        pressa = 4; parado = 0;
        if (h != null) { h.removeCallbacks(ciclo); h.postDelayed(ciclo, 120); }
    }

    private static boolean conectar() {
        if (sock != null && sock.isConnected() && !sock.isClosed()) return true;
        try {
            Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", 47960), 600);
            s.setTcpNoDelay(true);
            s.setSoTimeout(2500);
            in = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            out = s.getOutputStream();
            out.write(("OLA " + token + "\n").getBytes("UTF-8"));
            out.flush();
            if (!"OK".equals(in.readLine())) { s.close(); return false; }
            sock = s;
            return true;
        } catch (Exception e) {
            sock = null;
            return false;
        }
    }

    /** Manda um comando e espera a resposta (uma linha, ou várias até FIM). Só no fio do motor. */
    private static synchronized List<String> pedir(String cmd, boolean multi) {
        if (!conectar()) return null;
        try {
            out.write((cmd + "\n").getBytes("UTF-8"));
            out.flush();
            List<String> r = new ArrayList<>();
            String l;
            while ((l = in.readLine()) != null) {
                if (multi && l.equals("FIM")) break;
                r.add(l);
                if (!multi) break;
            }
            if (l == null) throw new Exception("fechou");
            return r;
        } catch (Exception e) {
            try { sock.close(); } catch (Exception ignored) {}
            sock = null;
            return null;
        }
    }

    private static List<Janela> listar() {
        List<String> r = pedir("TAREFAS " + tela, true);
        if (r == null) return null;
        List<Janela> l = new ArrayList<>();
        for (String s : r) {
            String[] p = s.split("\\|");
            if (p.length < 8) continue;
            try {
                Janela j = new Janela();
                j.id = Integer.parseInt(p[0]);
                j.pacote = p[1];
                j.display = Integer.parseInt(p[2]);
                String[] b = p[3].split(",");
                j.limites.set(Integer.parseInt(b[0]), Integer.parseInt(b[1]), Integer.parseInt(b[2]), Integer.parseInt(b[3]));
                j.modo = Integer.parseInt(p[4]);
                j.visivel = p[5].equals("1");
                j.foco = p[6].equals("1");
                j.minimizada = p[7].equals("1");
                l.add(j);
            } catch (Exception ignored) {}
        }
        return l;
    }

    /** Envia sem esperar a interface (resposta vai para o fio do motor). */
    static void mandar(final String cmd) {
        if (h == null) return;
        h.post(new Runnable() { public void run() { pedir(cmd, false); } });
    }

    // ---- canal rápido dos toques/teclas: conexão própria, em ordem, sem esperar resposta ----
    private static HandlerThread fioToque;
    private static Handler hToque;
    private static Socket sockT;
    private static OutputStream outT;

    private static boolean conectarToque() {
        if (sockT != null && !sockT.isClosed()) return true;
        try {
            final Socket s = new Socket();
            s.connect(new InetSocketAddress("127.0.0.1", 47960), 600);
            s.setTcpNoDelay(true);
            outT = s.getOutputStream();
            outT.write(("OLA " + token + "\n").getBytes("UTF-8"));
            outT.flush();
            sockT = s;
            // descarta as respostas ("OK") para o buffer não encher
            new Thread(new Runnable() { public void run() {
                try { java.io.InputStream in = s.getInputStream(); byte[] b = new byte[512]; while (in.read(b) >= 0) { } } catch (Exception ignored) {}
            } }, "motor-toque-leitor").start();
            return true;
        } catch (Exception e) { sockT = null; return false; }
    }

    /** Toques e teclas: chegam na ordem, sem passar pela fila da lista de janelas. */
    static void toque(final String cmd) {
        synchronized (MotorCliente.class) {
            if (hToque == null) { fioToque = new HandlerThread("motor-toque", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY); fioToque.start(); hToque = new Handler(fioToque.getLooper()); }
        }
        hToque.post(new Runnable() { public void run() {
            for (int tent = 0; tent < 2; tent++) {
                if (!conectarToque()) return;
                try { outT.write((cmd + "\n").getBytes("UTF-8")); outT.flush(); return; }
                catch (Exception e) { try { sockT.close(); } catch (Exception ignored) {} sockT = null; }
            }
        } });
    }

    interface Resposta { void chegou(List<String> linhas); }   // null = motor desligado/erro

    /**
     * Pergunta algo ao motor numa conexão própria (comandos lentos como LIMPAR não travam a lista de janelas).
     * A resposta chega no fio principal. multi = várias linhas até FIM.
     */
    static void consultar(final String cmd, final boolean multi, final Resposta r) {
        new Thread(new Runnable() {
            public void run() {
                List<String> res = null;
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress("127.0.0.1", 47960), 800);
                    s.setSoTimeout(60000);
                    BufferedReader i = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                    OutputStream o = s.getOutputStream();
                    o.write(("OLA " + token + "\n" + cmd + "\n").getBytes("UTF-8"));
                    o.flush();
                    if ("OK".equals(i.readLine())) {
                        res = new ArrayList<>();
                        String l;
                        while ((l = i.readLine()) != null) {
                            if (multi && l.equals("FIM")) break;
                            res.add(l);
                            if (!multi) break;
                        }
                    }
                } catch (Exception ignored) { res = null; }
                try { s.close(); } catch (Exception ignored) {}
                final List<String> fim = res;
                if (r != null) principal.post(new Runnable() { public void run() { r.chegou(fim); } });
            }
        }, "motor-consulta").start();
    }

    static int tela() { return tela; }

    // ---- ouvir: teclas repassadas pelo PC (mouse preso) chegam aqui primeiro ----
    private static boolean ouvindo;
    private static final java.util.Set<Integer> apertadas = new java.util.HashSet<>();

    static synchronized void ouvir() {
        if (ouvindo) return;
        ouvindo = true;
        new Thread(new Runnable() { public void run() {
            while (ouvindo) {
                Socket s = new Socket();
                try {
                    s.connect(new InetSocketAddress("127.0.0.1", 47960), 800);
                    s.setTcpNoDelay(true);
                    OutputStream o = s.getOutputStream();
                    o.write(("OLA " + token + "\nOUVIR\n").getBytes("UTF-8"));
                    o.flush();
                    BufferedReader i = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                    if (!"OK".equals(i.readLine())) throw new Exception("token");
                    String l;
                    while ((l = i.readLine()) != null) {
                        if (!l.startsWith("TEC ")) continue;
                        final String[] p = l.split(" ");   // TEC tela keycode BAIXO|CIMA meta
                        principal.post(new Runnable() { public void run() { teclaDoPc(p); } });
                    }
                } catch (Exception ignored) {}
                try { s.close(); } catch (Exception ignored) {}
                try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
            }
        } }, "motor-ouvir").start();
    }

    private static void teclaDoPc(String[] p) {
        try {
            int k = Integer.parseInt(p[2]);
            boolean baixo = p[3].equals("BAIXO");
            int meta = p.length > 4 ? Integer.parseInt(p[4]) : 0;
            int rep = baixo && apertadas.contains(k) ? 1 : 0;
            if (baixo) apertadas.add(k); else apertadas.remove(k);
            long t = android.os.SystemClock.uptimeMillis();
            android.view.KeyEvent e = new android.view.KeyEvent(t, t, baixo ? android.view.KeyEvent.ACTION_DOWN : android.view.KeyEvent.ACTION_UP,
                    k, rep, meta, android.view.KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, android.view.InputDevice.SOURCE_KEYBOARD);
            Desk d = Desk.atual;
            if (d != null) Descanso.tocou(d);
            if (d != null && Teclas.deFora(d, e)) return;
            toque("INJETAR_TECLA " + p[1] + " " + k + " " + p[3] + " " + meta);
        } catch (Exception ignored) {}
    }

    static void frente(int id) { mandar("FRENTE " + id); agitar(); }
    static void minimizar(int id) { mandar("MIN " + id); agitar(); }
    static void fechar(int id) { mandar("FECHAR " + id); agitar(); }
    static void maximizar(int id, Rect a) { mandar("MAX " + id + " " + a.left + " " + a.top + " " + a.right + " " + a.bottom); agitar(); }
    static void cheia(int id, Rect a) { mandar("CHEIA " + id + " " + a.left + " " + a.top + " " + a.right + " " + a.bottom); agitar(); }
    static void limites(int id, Rect a) { mandar("LIMITES " + id + " " + a.left + " " + a.top + " " + a.right + " " + a.bottom); agitar(); }

    private MotorCliente() {}
}
