package br.com.xerifetech.desk;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Atalhos de interface: medidas, caixas arredondadas, textos e efeito de passar o mouse. */
final class Ui {
    /** Modo leve: sem animações e efeitos (celular fraco ou PC fraco). */
    static boolean leve;

    static float d = 1f;

    static int dp(float v) { return Math.round(v * d); }

    static int alfa(int cor, int a) { return (cor & 0x00FFFFFF) | (a << 24); }

    static int mistura(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    static GradientDrawable caixa(int cor, float raio) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(cor);
        g.setCornerRadius(dp(raio));
        return g;
    }

    static GradientDrawable caixa(int cor, float raio, int corBorda) {
        GradientDrawable g = caixa(cor, raio);
        g.setStroke(Math.max(1, dp(1)), corBorda);
        return g;
    }

    static GradientDrawable degrade(int a, int b, float raio) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(dp(raio));
        return g;
    }

    /** Fundo que acende ao passar o mouse e ao apertar. */
    static StateListDrawable realce(float raio) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, caixa(0x33FFFFFF, raio));
        s.addState(new int[]{android.R.attr.state_hovered}, caixa(0x1FFFFFFF, raio));
        s.addState(new int[]{android.R.attr.state_selected}, caixa(0x26FFFFFF, raio));
        s.addState(new int[]{}, caixa(0x00000000, raio));
        return s;
    }

    static TextView texto(Context c, String s, float tam, int cor, boolean negrito) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(cor);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(tam));
        t.setTypeface(Typeface.create(negrito ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        t.setIncludeFontPadding(false);
        return t;
    }

    static TextView fino(Context c, String s, float tam, int cor) {
        TextView t = texto(c, s, tam, cor, false);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        return t;
    }

    static LinearLayout linha(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout coluna(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    static LinearLayout.LayoutParams lp(int w, int h, int ml, int mt, int mr, int mb) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(ml, mt, mr, mb);
        return p;
    }

    static View espaco(Context c, float peso) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 1, peso));
        return v;
    }

    /** Leve aumento ao passar o mouse (usado nos ícones). */
    static void crescerNoMouse(final View v, final float escala) {
        v.setOnHoverListener(new View.OnHoverListener() {
            public boolean onHover(View x, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_HOVER_ENTER) {
                    x.animate().scaleX(escala).scaleY(escala).setDuration(leve ? 0 : 140).start();
                } else if (e.getAction() == MotionEvent.ACTION_HOVER_EXIT) {
                    x.animate().scaleX(1f).scaleY(1f).setDuration(leve ? 0 : 160).start();
                }
                return false;
            }
        });
    }

    private Ui() {}
}
