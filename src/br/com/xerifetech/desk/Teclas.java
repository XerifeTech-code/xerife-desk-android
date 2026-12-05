package br.com.xerifetech.desk;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Serviço de acessibilidade do Xerife Desk: só lê o teclado.
 * - Atalhos globais (Win abre o Launchpad, Win+setas encaixam janelas, Alt+Tab, Alt+F4...).
 * - Mapeamento de teclas para toques nos jogos (repassa ao Mapa, que injeta pelo Motor).
 * Fica inerte quando a área de trabalho externa não está aberta.
 */
public final class Teclas extends AccessibilityService {
    static Teclas ativo;
    private static boolean metaSozinha;

    @Override
    protected void onServiceConnected() {
        ativo = this;
        AccessibilityServiceInfo i = getServiceInfo();
        if (i != null) {
            i.flags |= AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS;
            setServiceInfo(i);
        }
        Extras.vigiarTelas(this);
    }

    @Override
    public void onDestroy() { ativo = null; super.onDestroy(); }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {}

    @Override
    public void onInterrupt() {}

    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        final Desk d = Desk.atual;
        android.util.Log.d("XerifeDesk", "tecla " + e.getKeyCode() + " acao " + e.getAction() + " meta " + e.getMetaState() + " desk " + (d != null));
        if (d == null) return false;
        Descanso.tocou(d);
        try { return tratar(d, e); } catch (Throwable t) { android.util.Log.e("XerifeDesk", "erro na tecla", t); return false; }
    }

    /** Teclas que o programa do PC repassa com o mouse preso (Ctrl+1): mesma lógica dos atalhos e do mapa. */
    static boolean deFora(Desk d, KeyEvent e) {
        try { return tratar(d, e); } catch (Throwable t) { android.util.Log.e("XerifeDesk", "erro na tecla do PC", t); return false; }
    }

    private static boolean tratar(final Desk d, KeyEvent e) {
        int k = e.getKeyCode();
        boolean baixo = e.getAction() == KeyEvent.ACTION_DOWN;

        // editor do mapa esperando uma tecla
        if (Mapa.esperandoTecla != null) {
            if (!baixo) return true;
            if (k == KeyEvent.KEYCODE_ESCAPE) { Mapa.esperandoTecla.tecla(-1); return true; }
            Mapa.esperandoTecla.tecla(k);
            return true;
        }

        // teclas mapeadas no jogo em foco
        if (Mapa.trata(d, e)) return true;

        boolean meta = e.isMetaPressed();
        if (k == KeyEvent.KEYCODE_META_LEFT || k == KeyEvent.KEYCODE_META_RIGHT) {
            if (baixo) { if (e.getRepeatCount() == 0) metaSozinha = true; }
            else if (metaSozinha) { metaSozinha = false; d.rodar(Desk.ACAO_LAUNCHPAD); }
            return true;
        }
        if (baixo && meta) metaSozinha = false;

        // Alt solto confirma o Alt+Tab
        if (!baixo && (k == KeyEvent.KEYCODE_ALT_LEFT || k == KeyEvent.KEYCODE_ALT_RIGHT) && Janelas.altAberto()) {
            Janelas.soltarAlt(d);
            return false;
        }
        // Win+Ctrl+setas / Win+Ctrl+1..4 = áreas de trabalho; Win+Shift+1..4 = mover janela
        if (baixo && meta && e.getRepeatCount() == 0 && e.isCtrlPressed()) {
            if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { Janelas.trocar(d, +1); return true; }
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { Janelas.trocar(d, -1); return true; }
            if (k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_4) { Janelas.irPara(d, k - KeyEvent.KEYCODE_1); return true; }
        }
        if (baixo && meta && e.getRepeatCount() == 0 && e.isShiftPressed() && k >= KeyEvent.KEYCODE_1 && k <= KeyEvent.KEYCODE_4) {
            for (MotorCliente.Janela j : d.janelas) if (j.foco) { Janelas.moverPara(j.id, k - KeyEvent.KEYCODE_1); Janelas.irPara(d, Janelas.atual); break; }
            return true;
        }

        if (baixo && e.getRepeatCount() == 0) {
            if (meta) {
                switch (k) {
                    case KeyEvent.KEYCODE_D: d.rodar(Desk.ACAO_MESA); return true;
                    case KeyEvent.KEYCODE_DPAD_UP: d.rodar(Desk.ACAO_MAXIMIZAR); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN: d.rodar(Desk.ACAO_MINIMIZAR); return true;
                    case KeyEvent.KEYCODE_DPAD_LEFT: d.rodar(Desk.ACAO_ESQUERDA); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: d.rodar(Desk.ACAO_DIREITA); return true;
                    case KeyEvent.KEYCODE_A: d.rodar(Desk.ACAO_CENTRAL); return true;
                    case KeyEvent.KEYCODE_N: d.rodar(Desk.ACAO_AVISOS); return true;
                    case KeyEvent.KEYCODE_K: d.rodar(Desk.ACAO_MAPA); return true;
                    case KeyEvent.KEYCODE_E: d.rodar(Desk.ACAO_ARQUIVOS); return true;
                    case KeyEvent.KEYCODE_S: d.rodar(Desk.ACAO_BUSCA); return true;
                }
            }
            if (k == KeyEvent.KEYCODE_F11 && !meta && !e.isAltPressed() && !e.isCtrlPressed() && d.focada() != null && MotorCliente.ligado()) {
                d.rodar(Desk.ACAO_TELA_CHEIA); return true;
            }
            if (e.isAltPressed()) {
                if (k == KeyEvent.KEYCODE_TAB) { d.rodar(Desk.ACAO_ALT_TAB); return true; }
                if (k == KeyEvent.KEYCODE_F4) { d.rodar(Desk.ACAO_FECHAR); return true; }
            }
        }
        if (e.isAltPressed() && (k == KeyEvent.KEYCODE_TAB || k == KeyEvent.KEYCODE_F4)) return true;
        return false;
    }
}
