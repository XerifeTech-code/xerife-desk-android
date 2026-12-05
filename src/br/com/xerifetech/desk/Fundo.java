package br.com.xerifetech.desk;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.widget.FrameLayout;

import java.io.File;
import java.io.InputStream;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/** Papel de parede da tela externa e o material "Mica": vidro fosco feito do próprio fundo desfocado. */
final class Fundo {
    /** Ordem preferida; o que existir em assets/fundos entra (os que faltam são pulados). */
    static final String[] ORDEM = {"ambar", "ceu", "noite", "fluido", "fliperama", "aurora", "lago", "onda", "neon", "duna"};
    static String[] NOMES = ORDEM;

    static void listar(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        try {
            java.util.List<String> tem = java.util.Arrays.asList(c.getAssets().list(""));
            for (String n : ORDEM) if (tem.contains("fundo_" + n + ".jpg")) l.add(n);
            for (String t : tem) { if (!t.startsWith("fundo_")) continue; String n = t.substring(6).replace(".jpg", ""); if (!l.contains(n)) l.add(n); }
        } catch (Exception ignored) {}
        for (String n : proprios(c)) l.add(n);
        if (!l.isEmpty()) NOMES = l.toArray(new String[0]);
    }

    // ---------- fundos próprios (filesDir/fundos/<timestamp>.jpg, nome "p:<timestamp>") ----------
    static File pasta(Context c) { File f = new File(c.getFilesDir(), "fundos"); f.mkdirs(); return f; }

    static boolean ehProprio(String nome) { return nome != null && nome.startsWith("p:"); }

    /** Arquivo de um nome "p:<ts>" ou do antigo "proprio"; null se não for fundo próprio. */
    static File arquivoProprio(Context c, String nome) {
        if (nome == null) return null;
        if ("proprio".equals(nome)) return personalizado(c);
        if (!ehProprio(nome)) return null;
        String ts = nome.substring(2).replaceAll("[^0-9]", "");
        if (ts.isEmpty()) return null;
        return new File(pasta(c), ts + ".jpg");
    }

    /** Nomes "p:<ts>" dos fundos próprios, do mais antigo para o mais novo. */
    static java.util.List<String> proprios(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        File[] fs = new File(c.getFilesDir(), "fundos").listFiles();
        if (fs == null) return l;
        java.util.Arrays.sort(fs, new java.util.Comparator<File>() {
            public int compare(File a, File b) { return a.getName().compareTo(b.getName()); }
        });
        for (File f : fs) {
            String n = f.getName();
            if (n.endsWith(".jpg")) l.add("p:" + n.substring(0, n.length() - 4));
        }
        return l;
    }

    /** Guarda a imagem escolhida como novo fundo próprio (reduz a no máximo 3840 px e grava em JPEG). Devolve "p:<ts>" ou null. */
    static String salvarProprio(Context c, InputStream in) {
        File tmp = new File(c.getCacheDir(), "novo_fundo.bin");
        try {
            java.io.OutputStream o = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            o.close();
            in.close();
            BitmapFactory.Options op = new BitmapFactory.Options();
            op.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(tmp.getAbsolutePath(), op);
            if (op.outWidth <= 0) return null;
            int amostra = 1;
            while (Math.max(op.outWidth, op.outHeight) / (amostra * 2) >= 3840) amostra *= 2;
            op = new BitmapFactory.Options();
            op.inSampleSize = amostra;
            Bitmap b = BitmapFactory.decodeFile(tmp.getAbsolutePath(), op);
            if (b == null) return null;
            long ts = System.currentTimeMillis();
            File dest = new File(pasta(c), ts + ".jpg");
            java.io.OutputStream o2 = new java.io.FileOutputStream(dest);
            b.compress(Bitmap.CompressFormat.JPEG, 92, o2);
            o2.close();
            b.recycle();
            return "p:" + ts;
        } catch (Exception e) {
            return null;
        } finally {
            tmp.delete();
        }
    }

    static void excluirProprio(Context c, String nome) {
        File f = arquivoProprio(c, nome);
        if (f != null) f.delete();
    }

    static Bitmap tela;      // fundo já recortado no tamanho da tela
    static Bitmap fosco;     // versão pequena e desfocada
    static int largura = 1920, altura = 1080;
    private static final Set<Mica> vidros = Collections.newSetFromMap(new WeakHashMap<Mica, Boolean>());

    /** Fundos trocados: liberados só na troca seguinte (já não estão na tela). */
    static final java.util.List<Bitmap> velhas = new java.util.ArrayList<>();

    static void liberarVelhas() {
        for (int i = 0; i < velhas.size() - 1; i++) { Bitmap b = velhas.get(i); if (b != tela && !b.isRecycled()) b.recycle(); }
        if (velhas.size() > 1) { Bitmap ult = velhas.get(velhas.size() - 1); velhas.clear(); velhas.add(ult); }
    }

    static File personalizado(Context c) { return new File(c.getFilesDir(), "fundo_proprio.jpg"); }

    /** nome = um dos NOMES ou "proprio" (imagem escolhida pela pessoa). */
    static void carregar(Context c, String nome, int w, int h) {
        largura = w; altura = h;
        listar(c);
        Bitmap orig = null;
        try {
            File fp = arquivoProprio(c, nome);
            if (fp != null && fp.exists()) {
                BitmapFactory.Options op = new BitmapFactory.Options();
                op.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(fp.getAbsolutePath(), op);
                op.inSampleSize = 1;
                while (op.outWidth / (op.inSampleSize * 2) >= w && op.outHeight / (op.inSampleSize * 2) >= h) op.inSampleSize *= 2;
                op.inJustDecodeBounds = false;
                orig = BitmapFactory.decodeFile(fp.getAbsolutePath(), op);
            }
            if (orig == null) {
                String emb = contem(nome) && !ehProprio(nome) ? nome : NOMES[0];
                if (ehProprio(emb)) emb = ORDEM[0];
                InputStream in = c.getAssets().open("fundo_" + emb + ".jpg");
                orig = BitmapFactory.decodeStream(in);
                in.close();
            }
        } catch (Exception e) { orig = null; }
        if (orig == null) {
            orig = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
            orig.eraseColor(0xFF1B1830);
        }
        Bitmap velha = tela;
        tela = recortar(orig, w, h);
        if (orig != tela) orig.recycle();
        fosco = desfocar(tela);
        liberarVelhas();
        if (velha != null && velha != tela) velhas.add(velha);   // a ImageView ainda pode estar desenhando a antiga
        for (Mica m : vidros) if (m != null) m.invalidate();
    }


    // ---------- fundo animado (vídeo em laço, sem som) ----------
    static File video(Context c) { return new File(c.getFilesDir(), "fundo_video.mp4"); }

    static boolean animadoLigado(Context c) { return Apps.prefs(c).getBoolean("fundo_animado", false); }

    static boolean modoLeve(Context c) {
        try { return android.provider.Settings.Global.getInt(c.getContentResolver(), "xerife_desk_leve", 0) == 1; }
        catch (Exception e) { return false; }
    }

    /** Copia o vídeo escolhido para filesDir/fundo_video.mp4. */
    static boolean salvarVideo(Context c, InputStream in) {
        File tmp = new File(c.getFilesDir(), "fundo_video.tmp");
        try {
            java.io.OutputStream o = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
            o.close();
            in.close();
            File dest = video(c);
            dest.delete();
            return tmp.renameTo(dest);
        } catch (Exception e) {
            tmp.delete();
            return false;
        }
    }

    /** TextureView com o vídeo em laço cobrindo a tela (center-crop). Null se não houver vídeo, se o interruptor
     *  "fundo_animado" estiver desligado ou se o modo leve (settings global xerife_desk_leve = 1) estiver ligado. Tag: "fundo_animado". */
    static android.view.View vistaAnimada(final Context c) {
        if (!video(c).exists() || !animadoLigado(c) || modoLeve(c)) return null;
        final android.view.TextureView tv = new android.view.TextureView(c);
        tv.setTag("fundo_animado");
        final android.media.MediaPlayer[] mp = new android.media.MediaPlayer[1];
        final int[] vid = {0, 0};
        final Runnable cobrir = new Runnable() {
            public void run() {
                int vw = tv.getWidth(), vh = tv.getHeight();
                if (vw <= 0 || vh <= 0 || vid[0] <= 0 || vid[1] <= 0) return;
                float s = Math.max(vw / (float) vid[0], vh / (float) vid[1]);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setScale(s * vid[0] / vw, s * vid[1] / vh, vw / 2f, vh / 2f);
                tv.setTransform(m);
            }
        };
        tv.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int w, int h) {
                try {
                    android.media.MediaPlayer p = new android.media.MediaPlayer();
                    mp[0] = p;
                    p.setDataSource(video(c).getAbsolutePath());
                    p.setSurface(new android.view.Surface(st));
                    p.setLooping(true);
                    p.setVolume(0f, 0f);
                    p.setOnVideoSizeChangedListener(new android.media.MediaPlayer.OnVideoSizeChangedListener() {
                        public void onVideoSizeChanged(android.media.MediaPlayer q, int vw, int vh) { vid[0] = vw; vid[1] = vh; cobrir.run(); }
                    });
                    p.setOnPreparedListener(new android.media.MediaPlayer.OnPreparedListener() {
                        public void onPrepared(android.media.MediaPlayer q) {
                            vid[0] = q.getVideoWidth(); vid[1] = q.getVideoHeight();
                            cobrir.run();
                            q.start();
                        }
                    });
                    p.setOnErrorListener(new android.media.MediaPlayer.OnErrorListener() {
                        public boolean onError(android.media.MediaPlayer q, int a, int b) { return true; }
                    });
                    p.prepareAsync();
                } catch (Exception ignored) {}
            }
            public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int w, int h) { cobrir.run(); }
            public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) {
                if (mp[0] != null) { try { mp[0].release(); } catch (Exception ignored) {} mp[0] = null; }
                return true;
            }
            public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) {}
        });
        return tv;
    }

    static boolean contem(String n) {
        for (String s : NOMES) if (s.equals(n)) return true;
        return false;
    }

    static Bitmap miniatura(Context c, String nome) {
        try {
            File fp = arquivoProprio(c, nome);
            if (fp != null) {
                if (!fp.exists()) return null;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 8;
                return BitmapFactory.decodeFile(fp.getAbsolutePath(), o);
            }
            InputStream in = c.getAssets().open("fundo_" + nome + ".jpg");
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            in.close();
            return b;
        } catch (Exception e) { return null; }
    }

    private static Bitmap recortar(Bitmap b, int w, int h) {
        float alvo = w / (float) h, atual = b.getWidth() / (float) b.getHeight();
        Rect src;
        if (atual > alvo) {
            int nw = Math.round(b.getHeight() * alvo);
            int x = (b.getWidth() - nw) / 2;
            src = new Rect(x, 0, x + nw, b.getHeight());
        } else {
            int nh = Math.round(b.getWidth() / alvo);
            int y = (b.getHeight() - nh) / 2;
            src = new Rect(0, y, b.getWidth(), y + nh);
        }
        // fundo não tem transparência: no modo leve vai em 16 bits (metade da memória e mais rápido de desenhar)
        Bitmap out = Bitmap.createBitmap(w, h, Ui.leve ? Bitmap.Config.RGB_565 : Bitmap.Config.ARGB_8888);
        Paint pt = new Paint(Paint.FILTER_BITMAP_FLAG);
        pt.setDither(true);
        new Canvas(out).drawBitmap(b, src, new Rect(0, 0, w, h), pt);
        return out;
    }

    /** Desfoque barato: reduz muito e passa três vezes um borrão de caixa. */
    private static Bitmap desfocar(Bitmap b) {
        int w = 96, h = Math.max(1, Math.round(96f * b.getHeight() / b.getWidth()));
        Bitmap p = Bitmap.createScaledBitmap(b, w, h, true);
        int[] px = new int[w * h];
        p.getPixels(px, 0, w, 0, 0, w, h);
        for (int i = 0; i < 3; i++) { caixa(px, w, h, 3, true); caixa(px, w, h, 3, false); }
        // levemente mais escuro e saturado, para o texto branco ler bem
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            int r = (c >> 16) & 255, g = (c >> 8) & 255, bl = c & 255;
            int m = (r + g + bl) / 3;
            r = clamp((int) ((m + (r - m) * 1.35f) * 0.78f));
            g = clamp((int) ((m + (g - m) * 1.35f) * 0.78f));
            bl = clamp((int) ((m + (bl - m) * 1.35f) * 0.78f));
            px[i] = 0xFF000000 | (r << 16) | (g << 8) | bl;
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }

    private static void caixa(int[] px, int w, int h, int raio, boolean horizontal) {
        int[] tmp = new int[px.length];
        int linhas = horizontal ? h : w, comp = horizontal ? w : h;
        for (int l = 0; l < linhas; l++) {
            for (int i = 0; i < comp; i++) {
                int sr = 0, sg = 0, sb = 0, n = 0;
                for (int k = -raio; k <= raio; k++) {
                    int j = Math.min(comp - 1, Math.max(0, i + k));
                    int c = horizontal ? px[l * w + j] : px[j * w + l];
                    sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255; n++;
                }
                int idx = horizontal ? l * w + i : i * w + l;
                tmp[idx] = 0xFF000000 | ((sr / n) << 16) | ((sg / n) << 8) | (sb / n);
            }
        }
        System.arraycopy(tmp, 0, px, 0, px.length);
    }

    /** Painel de vidro fosco: desenha o pedaço do fundo desfocado que fica atrás dele. */
    static class Mica extends FrameLayout {
        float raio;
        int tinta;
        int borda = 0x26FFFFFF;
        private final Paint pb = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private final Paint pt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final RectF rr = new RectF();
        private final RectF dst = new RectF();
        private final int[] loc = new int[2];

        static float px = -1, py = -1;   // último ponto do mouse/dedo (para abrir menus ali)

        @Override
        public boolean dispatchTouchEvent(android.view.MotionEvent e) { px = e.getRawX(); py = e.getRawY(); return super.dispatchTouchEvent(e); }

        @Override
        public boolean dispatchGenericMotionEvent(android.view.MotionEvent e) { px = e.getRawX(); py = e.getRawY(); return super.dispatchGenericMotionEvent(e); }

        Mica(Context c, float raioDp, int tinta) {
            super(c);
            this.raio = Ui.dp(raioDp);
            this.tinta = tinta;
            setWillNotDraw(false);
            vidros.add(this);
        }

        @Override
        protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight();
            rr.set(0, 0, w, h);
            clip.reset();
            clip.addRoundRect(rr, raio, raio, Path.Direction.CW);
            k.save();
            k.clipPath(clip);
            if (fosco != null) {
                getLocationOnScreen(loc);
                dst.set(-loc[0], -loc[1], -loc[0] + largura, -loc[1] + altura);
                k.drawBitmap(fosco, null, dst, pb);
            }
            k.drawColor(tinta);
            k.restore();
            if (borda != 0) {
                pt.setStyle(Paint.Style.STROKE);
                pt.setStrokeWidth(Math.max(1, Ui.dp(1)));
                pt.setColor(borda);
                rr.inset(0.5f, 0.5f);
                k.drawRoundRect(rr, raio, raio, pt);
            }
        }
    }

    private Fundo() {}
}
