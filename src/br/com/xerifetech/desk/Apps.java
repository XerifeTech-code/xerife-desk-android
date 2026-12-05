package br.com.xerifetech.desk;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Lista de apps instalados, ícones em cache e o que a pessoa guardou (fixados, área de trabalho, modo). */
final class Apps {
    static final class App {
        String nome, pacote;
        ComponentName cn;
        int categoria = -1;
        boolean jogo;
        Drawable icone;
    }

    static final String[] CATEGORIAS = {"Todos", "Jogos", "Social", "Vídeo e música", "Fotos", "Trabalho", "Ferramentas"};

    static List<App> todos = new ArrayList<>();
    static final Map<String, App> porPacote = new HashMap<>();

    static void carregar(Context c) {
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> rs = pm.queryIntentActivities(i, 0);
        List<App> lista = new ArrayList<>();
        porPacote.clear();
        for (ResolveInfo r : rs) {
            if (r.activityInfo == null) continue;
            String pk = r.activityInfo.packageName;
            if (pk.equals(c.getPackageName())) continue;
            App a = new App();
            a.pacote = pk;
            a.cn = new ComponentName(pk, r.activityInfo.name);
            a.nome = String.valueOf(r.loadLabel(pm));
            try { a.icone = r.loadIcon(pm); } catch (Exception e) { a.icone = null; }
            ApplicationInfo ai = r.activityInfo.applicationInfo;
            a.categoria = ai.category;
            a.jogo = ai.category == ApplicationInfo.CATEGORY_GAME || (ai.flags & ApplicationInfo.FLAG_IS_GAME) != 0;
            lista.add(a);
            if (!porPacote.containsKey(pk)) porPacote.put(pk, a);
        }
        final Collator col = Collator.getInstance(new Locale("pt", "BR"));
        Collections.sort(lista, new Comparator<App>() {
            public int compare(App x, App y) { return col.compare(x.nome, y.nome); }
        });
        todos = lista;
    }

    /** Índice da aba do Launchpad onde o app entra (0 = todos). */
    static boolean naAba(App a, int aba) {
        switch (aba) {
            case 0: return true;
            case 1: return a.jogo;
            case 2: return a.categoria == ApplicationInfo.CATEGORY_SOCIAL || a.categoria == ApplicationInfo.CATEGORY_NEWS;
            case 3: return a.categoria == ApplicationInfo.CATEGORY_VIDEO || a.categoria == ApplicationInfo.CATEGORY_AUDIO;
            case 4: return a.categoria == ApplicationInfo.CATEGORY_IMAGE;
            case 5: return a.categoria == ApplicationInfo.CATEGORY_PRODUCTIVITY;
            default:
                return !a.jogo && (a.categoria == ApplicationInfo.CATEGORY_UNDEFINED
                        || a.categoria == ApplicationInfo.CATEGORY_MAPS);
        }
    }

    static List<App> jogos() {
        List<App> l = new ArrayList<>();
        for (App a : todos) if (a.jogo) l.add(a);
        return l;
    }

    // ---------- preferências ----------
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("desk", Context.MODE_PRIVATE); }

    static List<String> lista(Context c, String chave, String[] padrao) {
        String s = prefs(c).getString(chave, null);
        List<String> out = new ArrayList<>();
        if (s == null) {
            for (String p : padrao) if (porPacote.containsKey(p) && !out.contains(p)) out.add(p);
            return out;
        }
        for (String p : s.split(",")) if (p.length() > 0 && porPacote.containsKey(p)) out.add(p);
        return out;
    }

    static void salvar(Context c, String chave, List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String p : l) { if (sb.length() > 0) sb.append(','); sb.append(p); }
        prefs(c).edit().putString(chave, sb.toString()).apply();
    }

    static final String[] FIXADOS_PADRAO = {
            "com.android.chrome", "com.google.android.youtube", "com.google.android.apps.docs.editors.docs",
            "com.whatsapp", "com.google.android.gm", "com.spotify.music", "com.google.android.apps.photos",
            "com.android.settings"};
    static final String[] MESA_PADRAO = {
            "com.google.android.documentsui", "com.android.documentsui",
            "com.android.chrome", "com.google.android.apps.photos", "com.android.gallery3d",
            "com.android.vending", "com.google.android.youtube", "com.android.settings", "com.android.camera2"};

    static List<String> fixados(Context c) { return lista(c, "fixados", FIXADOS_PADRAO); }

    static List<String> mesa(Context c) { return lista(c, "mesa", MESA_PADRAO); }

    static void alternar(Context c, String chave, String pacote) {
        List<String> l = "fixados".equals(chave) ? fixados(c) : mesa(c);
        if (l.contains(pacote)) l.remove(pacote); else l.add(pacote);
        salvar(c, chave, l);
    }

    private Apps() {}
}
