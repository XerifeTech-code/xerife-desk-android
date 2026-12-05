package br.com.xerifetech.desk;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Ícones desenhados em traço (sem imagens): cada tipo é um desenho simples em uma caixa 24x24. */
final class Icone extends View {
    static final int APPS = 0, BUSCA = 1, SINO = 2, CENTRAL = 3, WIFI = 4, BATERIA = 5, VOLUME = 6,
            JANELA = 7, TABLET = 8, LADO = 9, JOGO = 10, IMAGEM = 11, ENGRENAGEM = 12, FECHAR = 13,
            MESA = 14, MAIS = 15, PLAY = 16, PAUSA = 17, PROXIMA = 18, ANTERIOR = 19, BLUETOOTH = 20,
            PASTA = 21, SEM_WIFI = 22, RAIO = 23, VOLTAR = 24, INICIO = 25, RECENTES = 26;

    int tipo;
    int cor = 0xFFFFFFFF;
    float nivel = 1f;          // bateria (0..1)
    boolean carregando;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path c = new Path();
    private final RectF r = new RectF();

    Icone(Context ctx, int tipo) {
        super(ctx);
        this.tipo = tipo;
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    void tipo(int t) { tipo = t; invalidate(); }

    void cor(int c) { cor = c; invalidate(); }

    @Override
    protected void onDraw(Canvas k) {
        float w = getWidth(), h = getHeight();
        float s = Math.min(w, h) / 24f;
        k.save();
        k.translate((w - 24 * s) / 2f, (h - 24 * s) / 2f);
        k.scale(s, s);
        p.setColor(cor);
        p.setStrokeWidth(1.8f);
        p.setStyle(Paint.Style.STROKE);
        c.reset();
        switch (tipo) {
            case APPS:
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
                    r.set(3.5f + i * 6.5f, 3.5f + j * 6.5f, 7.5f + i * 6.5f, 7.5f + j * 6.5f);
                    k.drawRoundRect(r, 1.4f, 1.4f, p);
                }
                break;
            case BUSCA:
                k.drawCircle(10.5f, 10.5f, 6.2f, p);
                k.drawLine(15.2f, 15.2f, 20.5f, 20.5f, p);
                break;
            case SINO:
                c.moveTo(6, 17); c.lineTo(6, 11); c.cubicTo(6, 7, 8.5f, 4.6f, 12, 4.6f);
                c.cubicTo(15.5f, 4.6f, 18, 7, 18, 11); c.lineTo(18, 17); c.close();
                k.drawPath(c, p);
                k.drawLine(4.5f, 17, 19.5f, 17, p);
                k.drawLine(10.5f, 20, 13.5f, 20, p);
                break;
            case CENTRAL:
                k.drawLine(4, 7, 20, 7, p); k.drawLine(4, 12, 20, 12, p); k.drawLine(4, 17, 20, 17, p);
                p.setStyle(Paint.Style.FILL);
                k.drawCircle(15, 7, 2.3f, p); k.drawCircle(8, 12, 2.3f, p); k.drawCircle(13, 17, 2.3f, p);
                break;
            case WIFI:
            case SEM_WIFI:
                r.set(2.5f, 5.5f, 21.5f, 24.5f); k.drawArc(r, 225, 90, false, p);
                r.set(6, 9, 18, 21); k.drawArc(r, 225, 90, false, p);
                p.setStyle(Paint.Style.FILL);
                k.drawCircle(12, 18.2f, 1.6f, p);
                if (tipo == SEM_WIFI) { p.setStyle(Paint.Style.STROKE); k.drawLine(4, 4, 20, 20, p); }
                break;
            case BATERIA:
                r.set(2.5f, 7, 19.5f, 17); k.drawRoundRect(r, 2.5f, 2.5f, p);
                k.drawLine(21.5f, 10.5f, 21.5f, 13.5f, p);
                p.setStyle(Paint.Style.FILL);
                r.set(4.6f, 9.1f, 4.6f + 12.8f * Math.max(0.06f, nivel), 14.9f);
                if (nivel < 0.16f && !carregando) p.setColor(0xFFFF5A5F);
                k.drawRoundRect(r, 1.2f, 1.2f, p);
                if (carregando) {
                    p.setColor(0xFF111111);
                    c.moveTo(12, 8.2f); c.lineTo(8.6f, 12.4f); c.lineTo(11.4f, 12.4f); c.lineTo(10.4f, 15.8f);
                    c.lineTo(14, 11.4f); c.lineTo(11.2f, 11.4f); c.close();
                    k.drawPath(c, p);
                }
                break;
            case VOLUME:
                c.moveTo(4, 9.5f); c.lineTo(8, 9.5f); c.lineTo(12.5f, 5.5f); c.lineTo(12.5f, 18.5f);
                c.lineTo(8, 14.5f); c.lineTo(4, 14.5f); c.close();
                k.drawPath(c, p);
                r.set(11, 8, 18, 16); k.drawArc(r, -50, 100, false, p);
                r.set(11, 4.5f, 21.5f, 19.5f); k.drawArc(r, -50, 100, false, p);
                break;
            case JANELA:
                r.set(3, 4.5f, 21, 16.5f); k.drawRoundRect(r, 2, 2, p);
                k.drawLine(9, 20, 15, 20, p); k.drawLine(12, 16.5f, 12, 20, p);
                break;
            case TABLET:
                r.set(5, 3, 19, 21); k.drawRoundRect(r, 2.5f, 2.5f, p);
                k.drawLine(10.5f, 18, 13.5f, 18, p);
                break;
            case LADO:
                r.set(3, 5, 21, 19); k.drawRoundRect(r, 2, 2, p);
                k.drawLine(12, 5, 12, 19, p);
                break;
            case JOGO:
                c.moveTo(7, 8); c.lineTo(17, 8); c.cubicTo(20.5f, 8, 22, 15, 20.5f, 17.5f);
                c.cubicTo(19, 19.5f, 16.5f, 17, 15, 15.5f); c.lineTo(9, 15.5f);
                c.cubicTo(7.5f, 17, 5, 19.5f, 3.5f, 17.5f); c.cubicTo(2, 15, 3.5f, 8, 7, 8); c.close();
                k.drawPath(c, p);
                k.drawLine(6.5f, 11.8f, 9.5f, 11.8f, p); k.drawLine(8, 10.3f, 8, 13.3f, p);
                p.setStyle(Paint.Style.FILL);
                k.drawCircle(15.5f, 11, 1.1f, p); k.drawCircle(17.3f, 12.8f, 1.1f, p);
                break;
            case IMAGEM:
                r.set(3, 4.5f, 21, 19.5f); k.drawRoundRect(r, 2, 2, p);
                c.moveTo(3.5f, 17); c.lineTo(9, 11.5f); c.lineTo(13, 15.5f); c.lineTo(15.5f, 13); c.lineTo(20.5f, 18);
                k.drawPath(c, p);
                k.drawCircle(15.5f, 8.8f, 1.6f, p);
                break;
            case ENGRENAGEM:
                k.drawCircle(12, 12, 3, p);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI / 4 * i;
                    k.drawLine(12 + (float) Math.cos(a) * 6, 12 + (float) Math.sin(a) * 6,
                            12 + (float) Math.cos(a) * 8.6f, 12 + (float) Math.sin(a) * 8.6f, p);
                }
                k.drawCircle(12, 12, 6.2f, p);
                break;
            case FECHAR:
                k.drawLine(6, 6, 18, 18, p); k.drawLine(18, 6, 6, 18, p);
                break;
            case MESA:
                r.set(3, 4, 21, 17); k.drawRoundRect(r, 2, 2, p);
                p.setStyle(Paint.Style.FILL);
                r.set(5.5f, 6.5f, 9.5f, 10); k.drawRoundRect(r, 1, 1, p);
                r.set(5.5f, 11.5f, 9.5f, 15); k.drawRoundRect(r, 1, 1, p);
                p.setStyle(Paint.Style.STROKE);
                k.drawLine(7, 20.5f, 17, 20.5f, p);
                break;
            case MAIS:
                k.drawLine(12, 5, 12, 19, p); k.drawLine(5, 12, 19, 12, p);
                break;
            case PLAY:
                p.setStyle(Paint.Style.FILL);
                c.moveTo(8, 5.5f); c.lineTo(19, 12); c.lineTo(8, 18.5f); c.close();
                k.drawPath(c, p);
                break;
            case PAUSA:
                p.setStyle(Paint.Style.FILL);
                r.set(6.5f, 5.5f, 10, 18.5f); k.drawRoundRect(r, 1, 1, p);
                r.set(14, 5.5f, 17.5f, 18.5f); k.drawRoundRect(r, 1, 1, p);
                break;
            case PROXIMA:
            case ANTERIOR:
                if (tipo == ANTERIOR) { k.scale(-1, 1, 12, 12); }
                p.setStyle(Paint.Style.FILL);
                c.moveTo(6, 6); c.lineTo(15, 12); c.lineTo(6, 18); c.close();
                k.drawPath(c, p);
                r.set(16, 6, 18.5f, 18); k.drawRect(r, p);
                break;
            case BLUETOOTH:
                c.moveTo(7, 7.5f); c.lineTo(16.5f, 16); c.lineTo(12, 20); c.lineTo(12, 4); c.lineTo(16.5f, 8);
                c.lineTo(7, 16.5f);
                k.drawPath(c, p);
                break;
            case PASTA:
                c.moveTo(3, 7); c.lineTo(3, 18.5f); c.lineTo(21, 18.5f); c.lineTo(21, 8.5f); c.lineTo(11.5f, 8.5f);
                c.lineTo(9.5f, 6); c.lineTo(3, 6); c.close();
                k.drawPath(c, p);
                break;
            case RAIO:
                p.setStyle(Paint.Style.FILL);
                c.moveTo(13.5f, 2.5f); c.lineTo(5.5f, 13.5f); c.lineTo(11, 13.5f); c.lineTo(9.5f, 21.5f);
                c.lineTo(18.5f, 10); c.lineTo(12.8f, 10); c.close();
                k.drawPath(c, p);
                break;
            case VOLTAR:   // triângulo apontando para a esquerda, só contorno
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeJoin(Paint.Join.ROUND);
                c.moveTo(17, 5); c.lineTo(6.5f, 12); c.lineTo(17, 19); c.close();
                k.drawPath(c, p);
                break;
            case INICIO:   // círculo
                p.setStyle(Paint.Style.STROKE);
                k.drawCircle(12, 12, 7, p);
                break;
            case RECENTES: // quadrado arredondado
                p.setStyle(Paint.Style.STROKE);
                r.set(5.5f, 5.5f, 18.5f, 18.5f); k.drawRoundRect(r, 2.5f, 2.5f, p);
                break;
        }
        k.restore();
    }
}
