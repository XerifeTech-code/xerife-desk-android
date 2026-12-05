package br.com.xerifetech.desk;

import android.content.Context;
import android.hardware.camera2.CameraManager;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Seção extra da Central de controle: botões-interruptor grandes e escala da tela. */
final class Controles {
    private static boolean lanterna;
    private static boolean telaCelularApagada;
    private static boolean desempenho;

    private static final int COLUNAS = 3;

    /** Um botão-interruptor: quadrado arredondado com ícone e nome; aceso na cor de destaque quando ligado. */
    private static final class Botao {
        final LinearLayout v;
        final Icone ic;
        final TextView nome;
        final int cor;
        boolean ligado;
        boolean precisaMotor;

        Botao(Desk d, int tipo, String texto, boolean precisaMotor) {
            this.cor = d.destaque();
            this.precisaMotor = precisaMotor;
            v = Ui.coluna(d.oc);
            v.setGravity(Gravity.CENTER);
            v.setPadding(Ui.dp(6), Ui.dp(10), Ui.dp(6), Ui.dp(10));
            ic = new Icone(d.oc, tipo);
            v.addView(ic, Ui.lp(Ui.dp(26), Ui.dp(26)));
            nome = Ui.texto(d.oc, texto, 11, 0xFFFFFFFF, true);
            nome.setGravity(Gravity.CENTER);
            nome.setMaxLines(2);
            v.addView(nome, Ui.lp(-2, -2, 0, Ui.dp(7), 0, 0));
            Ui.crescerNoMouse(v, 1.04f);
            pintar();
        }

        void definir(boolean l) { ligado = l; pintar(); }

        void pintar() {
            v.setBackground(ligado ? Ui.caixa(Ui.alfa(cor, 0xE0), 18) : Ui.caixa(0x26FFFFFF, 18));
            ic.cor(0xFFFFFFFF);
            nome.setTextColor(ligado ? 0xFFFFFFFF : 0xDDFFFFFF);
        }

        void sem(boolean semMotor) {
            if (!precisaMotor) return;
            v.setAlpha(semMotor ? 0.4f : 1f);
            if (android.os.Build.VERSION.SDK_INT >= 26) v.setTooltipText(semMotor ? "precisa do motor (abra pelo PC)" : null);
        }
    }

    interface Acao { void ao(Botao b, boolean novo); }

    private static void ligar(final Desk d, final Botao b, final Acao a, final boolean interruptor, final boolean[] motorOk) {
        b.v.setOnClickListener(new View.OnClickListener() {
            public void onClick(View x) {
                if (b.precisaMotor && !motorOk[0]) { d.aviso("precisa do motor (abra pelo PC)"); return; }
                boolean novo = interruptor ? !b.ligado : b.ligado;
                if (interruptor) b.definir(novo);
                a.ao(b, novo);
            }
        });
    }

    static View grade(final Desk d) {
        final Context c = d.oc;
        final boolean[] motorOk = {true};
        LinearLayout raiz = Ui.coluna(c);
        final List<Botao> todos = new ArrayList<>();

        // ordem: wifi, bt, dnd, lanterna, noite, economia, tela celular, desempenho, leve, captura, gravar
        final Botao wifi = new Botao(d, Icone.WIFI, "Wi-Fi", true);
        final Botao bt = new Botao(d, Icone.BLUETOOTH, "Bluetooth", true);
        final Botao dnd = new Botao(d, Icone.SINO, "Não perturbe", true);
        final Botao lan = new Botao(d, Icone.RAIO, "Lanterna", false);
        final Botao noite = new Botao(d, Icone.LADO, "Modo escuro", true);
        final Botao eco = new Botao(d, Icone.BATERIA, "Economia de bateria", true);
        final Botao tela = new Botao(d, Icone.TABLET, "Tela do celular apagada", true);
        final Botao des = new Botao(d, Icone.JOGO, "Modo desempenho", true);
        final Botao leve = new Botao(d, Icone.MESA, "Modo leve", true);
        final Botao cap = new Botao(d, Icone.IMAGEM, "Captura de tela", false);
        final Botao gra = new Botao(d, Icone.PLAY, "Gravar tela", false);
        Botao[] ordem = {wifi, bt, dnd, lan, noite, eco, tela, des, leve, cap, gra};
        for (Botao b : ordem) todos.add(b);

        lan.definir(lanterna);
        tela.definir(telaCelularApagada);
        des.definir(Apps.prefs(c).getBoolean("desempenho", false));
        leve.definir(Apps.prefs(c).getBoolean("leve", false));

        ligar(d, wifi, new Acao() { public void ao(Botao b, boolean n) { MotorCliente.mandar("WIFI " + (n ? 1 : 0)); } }, true, motorOk);
        ligar(d, bt, new Acao() { public void ao(Botao b, boolean n) { MotorCliente.mandar("BT " + (n ? 1 : 0)); } }, true, motorOk);
        ligar(d, dnd, new Acao() { public void ao(Botao b, boolean n) { MotorCliente.mandar("DND " + (n ? 1 : 0)); } }, true, motorOk);
        ligar(d, noite, new Acao() { public void ao(Botao b, boolean n) { MotorCliente.mandar("NOITE " + (n ? 1 : 0)); } }, true, motorOk);
        ligar(d, eco, new Acao() { public void ao(Botao b, boolean n) { MotorCliente.mandar("ECONOMIA " + (n ? 1 : 0)); } }, true, motorOk);
        ligar(d, lan, new Acao() { public void ao(Botao b, boolean n) { torch(d, b, n); } }, true, motorOk);
        ligar(d, tela, new Acao() { public void ao(Botao b, boolean n) {
            telaCelularApagada = n;
            // TELA_CELULAR 1 = ligada, 0 = apagada
            MotorCliente.mandar("TELA_CELULAR " + (n ? 0 : 1));
            d.aviso(n ? "A tela do celular apaga, o monitor continua" : "Tela do celular ligada");
        } }, true, motorOk);
        ligar(d, des, new Acao() { public void ao(Botao b, boolean n) {
            desempenho = n;
            Apps.prefs(d).edit().putBoolean("desempenho", n).apply();
            MotorCliente.mandar("DESEMPENHO " + (n ? 1 : 0));
            d.ultimoModoJogo = null;
            d.janelas(d.janelas);
            d.aviso(n ? "Modo desempenho: o celular usa tudo que tem (esquenta e gasta mais bateria)" : "Modo desempenho desligado");
        } }, true, motorOk);
        ligar(d, leve, new Acao() { public void ao(Botao b, boolean n) {
            Apps.prefs(d).edit().putBoolean("leve", n).apply();
            MotorCliente.mandar("LEVE " + (n ? 1 : 0));
            d.aviso(n ? "Modo leve ligado. Algumas mudanças valem ao reabrir o Desk" : "Modo leve desligado. Algumas mudanças valem ao reabrir o Desk");
        } }, true, motorOk);
        ligar(d, cap, new Acao() { public void ao(Botao b, boolean n) { d.aviso("Use Ctrl+Alt+S no PC para capturar a tela"); } }, false, motorOk);
        ligar(d, gra, new Acao() { public void ao(Botao b, boolean n) { d.aviso("Use Ctrl+Alt+R no PC para gravar ou parar a gravação"); } }, false, motorOk);

        for (int i = 0; i < ordem.length; i += COLUNAS) {
            LinearLayout ln = Ui.linha(c);
            for (int k = 0; k < COLUNAS; k++) {
                int idx = i + k;
                LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, Ui.dp(84), 1);
                pl.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
                if (idx < ordem.length) ln.addView(ordem[idx].v, pl);
                else ln.addView(new View(c), pl);
            }
            raiz.addView(ln);
        }

        // escala da tela
        final int cor = d.destaque();
        LinearLayout esc = Ui.linha(c);
        esc.setPadding(Ui.dp(4), Ui.dp(12), Ui.dp(4), Ui.dp(4));
        final int escSalva = Math.max(100, Math.min(200, Apps.prefs(c).getInt("escala", 100)));
        final TextView rot = Ui.texto(c, "Escala da tela: " + escSalva + "%", 12, 0xDDFFFFFF, false);
        LinearLayout colEsc = Ui.coluna(c);
        colEsc.addView(rot);
        final SeekBar sb = new SeekBar(c);
        sb.setMax(10);   // 100%..200% de 10 em 10
        sb.setProgress((escSalva - 100) / 10);
        sb.setProgressTintList(android.content.res.ColorStateList.valueOf(cor));
        sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        colEsc.addView(sb, Ui.lp(-1, -2, 0, Ui.dp(6), 0, 0));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { rot.setText("Escala da tela: " + (100 + 10 * p) + "%" + (p == 0 ? " (normal)" : "")); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {
                if (!motorOk[0]) { d.aviso("precisa do motor (abra pelo PC)"); return; }
                int pct = 100 + 10 * s.getProgress();
                Apps.prefs(d).edit().putInt("escala", pct).apply();
                MotorCliente.mandar("ESCALA " + d.tela() + " " + pct);
                d.aviso("Escala " + pct + "%: tudo fica maior, o Desk se reorganiza");
            }
        });
        esc.addView(colEsc, new LinearLayout.LayoutParams(0, -2, 1));
        raiz.addView(esc);

        // estado inicial pelo motor
        MotorCliente.consultar("ESTADOS", false, new MotorCliente.Resposta() {
            public void chegou(List<String> l) {
                boolean sem = l == null || l.isEmpty();
                motorOk[0] = !sem;
                for (Botao b : todos) b.sem(sem);
                sb.setAlpha(sem ? 0.4f : 1f);
                if (sem) return;
                String[] p = l.get(0).trim().split("\\|");
                if (p.length >= 5) {
                    wifi.definir(p[0].equals("1"));
                    bt.definir(p[1].equals("1"));
                    dnd.definir(p[2].equals("1"));
                    noite.definir(p[3].equals("1"));
                    eco.definir(p[4].equals("1"));
                }
            }
        });
        return raiz;
    }

    private static void torch(Desk d, Botao b, boolean ligar) {
        try {
            CameraManager cm = (CameraManager) d.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean tem = cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (tem != null && tem) {
                    cm.setTorchMode(id, ligar);
                    lanterna = ligar;
                    return;
                }
            }
            b.definir(false);
            d.aviso("Este aparelho não tem lanterna");
        } catch (Exception e) {
            b.definir(!ligar);
            d.aviso("Não deu para usar a lanterna");
        }
    }

    private Controles() {}
}
