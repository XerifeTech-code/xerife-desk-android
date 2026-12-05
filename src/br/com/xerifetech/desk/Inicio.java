package br.com.xerifetech.desk;

import android.app.Activity;
import android.app.ActivityOptions;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Tela do Xerife Desk no próprio celular: mostra o que está liberado e abre a área de trabalho numa tela externa. */
public final class Inicio extends Activity implements DisplayManager.DisplayListener {
    private LinearLayout col;
    private DisplayManager dm;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.d = getResources().getDisplayMetrics().density;
        dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        ScrollView sv = new ScrollView(this);
        sv.setBackground(Ui.degrade(0xFF17122E, 0xFF0B0C14, 0));
        col = Ui.coluna(this);
        col.setPadding(Ui.dp(24), Ui.dp(48), Ui.dp(24), Ui.dp(32));
        sv.addView(col);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        dm.registerDisplayListener(this, null);
        montar();
    }

    @Override
    protected void onPause() { dm.unregisterDisplayListener(this); super.onPause(); }

    public void onDisplayAdded(int id) { montar(); }
    public void onDisplayRemoved(int id) { montar(); }
    public void onDisplayChanged(int id) {}

    private void montar() {
        col.removeAllViews();
        TextView t = Ui.texto(this, "Xerife Desk", 30, 0xFFFFFFFF, true);
        col.addView(t);
        col.addView(Ui.texto(this, "Modo PC para qualquer Android", 15, 0xAAFFFFFF, false), Ui.lp(-2, -2, 0, Ui.dp(6), 0, Ui.dp(24)));

        Display externa = null;
        for (Display d : dm.getDisplays()) if (d.getDisplayId() != Display.DEFAULT_DISPLAY) externa = d;
        if (externa != null) {
            final Display alvo = externa;
            col.addView(botao("Abrir na tela externa (" + externa.getName() + ")", 0xFF8B6CFF, new View.OnClickListener() {
                public void onClick(View v) {
                    ActivityOptions o = ActivityOptions.makeBasic();
                    o.setLaunchDisplayId(alvo.getDisplayId());
                    startActivity(new Intent(Inicio.this, Desk.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), o.toBundle());
                }
            }));
        } else {
            col.addView(cartao("Nenhuma tela externa agora",
                    "No PC, abra o atalho \"Xerife Desk\": ele liga tudo e mostra a área de trabalho no monitor.\n\n"
                            + "Celulares com saída de vídeo pela USB-C (DisplayPort) também funcionam direto na dock HDMI, "
                            + "e a transmissão sem fio (Miracast) também cria uma tela externa."));
        }

        col.addView(Ui.texto(this, "SEM O PC", 12, 0x99FFFFFF, true), Ui.lp(-2, -2, 0, Ui.dp(28), 0, Ui.dp(10)));
        col.addView(botao("Espelhar na TV (Miracast)", 0xFF2EC4B6, new View.OnClickListener() {
            public void onClick(View v) {
                try { startActivity(new Intent(Settings.ACTION_CAST_SETTINGS)); }
                catch (Exception e) {
                    try { startActivity(new Intent("android.settings.WIFI_DISPLAY_SETTINGS")); } catch (Exception ignored) {}
                }
            }
        }), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));
        col.addView(botao("Usar o celular como touchpad", 0xFF5B46C8, new View.OnClickListener() {
            public void onClick(View v) { startActivity(new Intent(Inicio.this, Touchpad.class)); }
        }), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));
        col.addView(Ui.texto(this, "Sem o PC, o motor de janelas não roda: não dá para minimizar nem fechar janelas pelo Desk "
                + "e o mapa de teclas dos jogos não funciona. O resto (barra, Launchpad, avisos, arquivos) funciona normalmente.",
                12, 0x99FFFFFF, false), Ui.lp(-1, -2, 0, 0, 0, Ui.dp(10)));
        col.addView(alternar("Abrir o Desk sozinho em tela sem fio/HDMI", "auto_tela_externa"));
        col.addView(alternar("Teclado ABNT2 (Brasil)", "layout_br"));

        col.addView(Ui.texto(this, "PERMISSÕES", 12, 0x99FFFFFF, true), Ui.lp(-2, -2, 0, Ui.dp(28), 0, Ui.dp(10)));
        col.addView(item("Sobreposição (barra de tarefas)", Settings.canDrawOverlays(this),
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))));
        col.addView(item("Atalhos de teclado e mapa de teclas", acessibilidade(),
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        col.addView(item("Notificações e música", Avisos.ativo != null || notificacoes(),
                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        col.addView(item("Motor de janelas (vem do PC)", MotorCliente.ligado(), null));
        col.addView(Ui.texto(this, "O atalho do PC libera tudo isso sozinho pela depuração USB/Wi-Fi.", 12, 0x88FFFFFF, false),
                Ui.lp(-2, -2, 0, Ui.dp(10), 0, 0));
    }

    private boolean acessibilidade() {
        String s = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return s != null && s.contains(getPackageName() + "/");
    }

    private boolean notificacoes() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(new ComponentName(this, Avisos.class).flattenToString());
    }

    private View botao(String s, int cor, View.OnClickListener l) {
        TextView t = Ui.texto(this, s, 16, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        t.setBackground(Ui.degrade(cor, Ui.mistura(cor, 0xFF3FA9F5, .6f), 16));
        t.setOnClickListener(l);
        return t;
    }

    private View cartao(String titulo, String texto) {
        LinearLayout c = Ui.coluna(this);
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));
        c.setBackground(Ui.caixa(0x1FFFFFFF, 16, 0x26FFFFFF));
        c.addView(Ui.texto(this, titulo, 16, 0xFFFFFFFF, true));
        TextView t = Ui.texto(this, texto, 13, 0xCCFFFFFF, false);
        t.setLineSpacing(Ui.dp(3), 1f);
        c.addView(t, Ui.lp(-2, -2, 0, Ui.dp(8), 0, 0));
        return c;
    }

    /** Linha com liga/desliga guardado nas preferências (padrão ligado). */
    private View alternar(String nome, final String chave) {
        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setChecked(Apps.prefs(this).getBoolean(chave, true));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                Apps.prefs(Inicio.this).edit().putBoolean(chave, on).apply();
            }
        });
        LinearLayout l = Ui.linha(this);
        l.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(10));
        l.setBackground(Ui.caixa(0x14FFFFFF, 12));
        l.addView(Ui.texto(this, nome, 14, 0xFFFFFFFF, false), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(sw);
        l.setLayoutParams(Ui.lp(-1, -2, 0, 0, 0, Ui.dp(8)));
        return l;
    }

    private View item(String nome, boolean ok, final Intent abrir) {
        LinearLayout l = Ui.linha(this);
        l.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
        l.setBackground(Ui.caixa(0x14FFFFFF, 12));
        l.addView(Ui.texto(this, nome, 14, 0xFFFFFFFF, false), new LinearLayout.LayoutParams(0, -2, 1));
        l.addView(Ui.texto(this, ok ? "ligado" : "desligado", 12, ok ? 0xFF4CD964 : 0xFFFFB020, true));
        if (abrir != null && !ok) l.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { try { startActivity(abrir); } catch (Exception ignored) {} }
        });
        LinearLayout.LayoutParams p = Ui.lp(-1, -2, 0, 0, 0, Ui.dp(8));
        l.setLayoutParams(p);
        return l;
    }

    static boolean temTela(Context c) { return false; }
}
