package br.com.xerifetech.desk;

import android.content.Context;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Descanso de tela: depois de "descanso_min" minutos (padrão 10, 0 = desligado) sem toque/mouse/tecla e sem
 * música ou vídeo tocando, cobre a tela externa com o fundo escurecido, relógio, data e avisos em miniatura.
 * Qualquer toque ou movimento fecha. Modo leve (Settings.Global xerife_desk_leve = 1): sem animação.
 */
final class Descanso {
    private static Desk d;
    private static long ultimo = SystemClock.uptimeMillis();
    private static long abriuEm;
    private static boolean rodando;
    private static View capa;          // a janela que cobre a tela
    private static View vigia;         // janela invisível 1x1 que escuta toques fora dela
    private static TextView hora, data;
    private static LinearLayout avisos;
    private static ImageView foto;
    private static float baseX = Float.NaN, baseY = Float.NaN;

    private static final Runnable teste = new Runnable() {
        public void run() {
            Desk x = d;
            if (!rodando || x == null) return;
            try {
                int min = Apps.prefs(x).getInt("descanso_min", 10);
                if (capa == null && min > 0 && SystemClock.uptimeMillis() - ultimo >= min * 60000L && !tocandoMidia(x)) cobrir(x);
                else if (capa != null) atualizarCapa(x);
            } catch (Exception ignored) {}
            x.h.postDelayed(this, capa != null ? 20000 : 10000);
        }
    };

    private static boolean tocandoMidia(Desk x) {
        try {
            AudioManager am = (AudioManager) x.getSystemService(Context.AUDIO_SERVICE);
            return am != null && am.isMusicActive();
        } catch (Exception e) { return false; }
    }

    /** Chame em qualquer toque, mouse ou tecla. */
    static void tocou(Desk desk) {
        ultimo = SystemClock.uptimeMillis();
        if (capa != null && ultimo - abriuEm > 800) fechar();
    }

    static void iniciar(Desk desk) {
        parar();
        d = desk;
        rodando = true;
        ultimo = SystemClock.uptimeMillis();
        try {
            View v = new View(d.oc);
            v.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View x, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_OUTSIDE) tocou(d);
                    return false;
                }
            });
            WindowManager.LayoutParams lp = d.params(1, 1, Gravity.TOP | Gravity.START, false, true);
            lp.flags |= WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH;
            d.wm.addView(v, lp);
            vigia = v;
        } catch (Exception e) { vigia = null; }
        d.h.postDelayed(teste, 10000);
    }

    /** Desliga tudo (chame no onDestroy do Desk). */
    static void parar() {
        rodando = false;
        Desk x = d;
        if (x != null) x.h.removeCallbacks(teste);
        fechar();
        if (x != null && vigia != null) try { x.wm.removeView(vigia); } catch (Exception ignored) {}
        vigia = null;
        d = null;
    }

    // ------------------------------------------------------------------ a capa
    private static void cobrir(final Desk x) {
        final boolean leve = Balao.leve(x);
        FrameLayout raiz = new FrameLayout(x.oc);
        raiz.setBackgroundColor(0xFF000000);

        foto = new ImageView(x.oc);
        foto.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (Fundo.tela != null) foto.setImageBitmap(Fundo.tela);
        raiz.addView(foto, new FrameLayout.LayoutParams(-1, -1));
        View escuro = new View(x.oc);
        escuro.setBackgroundColor(0xB0000000);
        raiz.addView(escuro, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout c = Ui.coluna(x.oc);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        hora = Ui.fino(x.oc, "", 150, 0xFFFFFFFF);
        c.addView(hora);
        data = Ui.texto(x.oc, "", 22, 0xCCFFFFFF, false);
        c.addView(data, Ui.lp(-2, -2, 0, Ui.dp(8), 0, Ui.dp(36)));
        avisos = Ui.coluna(x.oc);
        c.addView(avisos, Ui.lp(Ui.dp(420), -2));
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        raiz.addView(c, cp);

        View.OnTouchListener toque = new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) { if (SystemClock.uptimeMillis() - abriuEm > 800) fechar(); return true; }
        };
        raiz.setOnTouchListener(toque);
        raiz.setOnGenericMotionListener(new View.OnGenericMotionListener() {
            public boolean onGenericMotion(View v, MotionEvent e) {
                if (e.getActionMasked() == MotionEvent.ACTION_HOVER_MOVE || e.getActionMasked() == MotionEvent.ACTION_SCROLL
                        || e.getActionMasked() == MotionEvent.ACTION_HOVER_ENTER) {
                    if (Float.isNaN(baseX)) { baseX = e.getRawX(); baseY = e.getRawY(); return true; }
                    float dx = e.getRawX() - baseX, dy = e.getRawY() - baseY;
                    if (e.getActionMasked() == MotionEvent.ACTION_SCROLL || dx * dx + dy * dy > Ui.dp(8) * Ui.dp(8)) {
                        if (SystemClock.uptimeMillis() - abriuEm > 800) fechar();
                    }
                }
                return true;
            }
        });

        WindowManager.LayoutParams lp = x.params(-1, -1, Gravity.TOP | Gravity.START, false, true);
        lp.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
        lp.format = PixelFormat.OPAQUE;
        baseX = Float.NaN; baseY = Float.NaN;
        try { x.wm.addView(raiz, lp); } catch (Exception e) { return; }
        capa = raiz;
        abriuEm = SystemClock.uptimeMillis();
        atualizarCapa(x);

        if (!leve) {
            raiz.setAlpha(0f);
            raiz.animate().alpha(1f).setDuration(900).start();
            foto.setScaleX(1.0f); foto.setScaleY(1.0f);
            foto.animate().scaleX(1.14f).scaleY(1.14f).translationX(-Ui.dp(40)).translationY(-Ui.dp(20))
                    .setDuration(45000).setInterpolator(new android.view.animation.LinearInterpolator()).start();
        }
    }

    private static void atualizarCapa(Desk x) {
        if (capa == null) return;
        Calendar c = Calendar.getInstance();
        Locale br = new Locale("pt", "BR");
        hora.setText(new SimpleDateFormat("HH:mm", br).format(c.getTime()));
        String dt = new SimpleDateFormat("EEEE, d 'de' MMMM", br).format(c.getTime());
        data.setText(dt.substring(0, 1).toUpperCase() + dt.substring(1));
        avisos.removeAllViews();
        if (Avisos.ativo == null) return;
        List<StatusBarNotification> l = Avisos.lista();
        int n = 0;
        for (StatusBarNotification s : l) {
            if (n >= 3) break;
            CharSequence ti = s.getNotification().extras == null ? null : s.getNotification().extras.getCharSequence(android.app.Notification.EXTRA_TITLE);
            Apps.App a = Apps.porPacote.get(s.getPackageName());
            LinearLayout linha = Ui.linha(x.oc);
            linha.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            linha.setBackground(Ui.caixa(0x22FFFFFF, 12));
            ImageView im = new ImageView(x.oc);
            if (a != null && a.icone != null) {
                android.graphics.drawable.Drawable.ConstantState cs = a.icone.getConstantState();
                im.setImageDrawable(cs != null ? cs.newDrawable().mutate() : a.icone);
            }
            linha.addView(im, Ui.lp(Ui.dp(22), Ui.dp(22)));
            TextView t = Ui.texto(x.oc, (a != null ? a.nome : s.getPackageName()) + "  ·  " + (ti == null ? "" : ti), 13, 0xDDFFFFFF, false);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            linha.addView(t, new LinearLayout.LayoutParams(0, -2, 1) {{ leftMargin = Ui.dp(10); }});
            avisos.addView(linha, Ui.lp(-1, -2, 0, 0, 0, Ui.dp(6)));
            n++;
        }
    }

    private static void fechar() {
        View v = capa;
        capa = null;
        ultimo = SystemClock.uptimeMillis();
        if (v == null) return;
        if (foto != null) foto.animate().cancel();
        foto = null; hora = null; data = null; avisos = null;
        Desk x = d;
        if (x != null) try { x.wm.removeView(v); } catch (Exception ignored) {}
    }

    private Descanso() {}
}
