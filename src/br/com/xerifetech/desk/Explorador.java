package br.com.xerifetech.desk;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentUris;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.media.ThumbnailUtils;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.StrictMode;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LruCache;
import android.util.Size;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.MimeTypeMap;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Explorador de arquivos estilo Windows para mouse e teclado: abas, barra lateral, lista/grade,
 * seleção com Ctrl/Shift, menu de botão direito, atalhos, copiar/mover com progresso e busca.
 */
public final class Explorador extends Activity {
    // ---------- cores ----------
    static final int BG = 0xFF12131C, PAINEL = 0xFF1A1C28, PAINEL2 = 0xFF242738, ACC = 0xFF8B6CFF;
    static final int TXT = 0xFFE8E8F2, TXT2 = 0xFF9A9CB4, LINHA = 0x22FFFFFF, BARRA = 0xFF0E0F16;
    static final Locale PT = new Locale("pt", "BR");

    // ---------- modelo ----------
    /** Um arquivo/pasta já medido (evita chamar o disco a cada desenho da lista). */
    static final class Item {
        final File f; final boolean dir; final long mod, len; final String nome, ext, pai;
        Item(File f, String pai) {
            this.f = f; this.dir = f.isDirectory(); this.mod = f.lastModified();
            this.len = dir ? 0 : f.length(); this.nome = f.getName();
            int p = nome.lastIndexOf('.');
            this.ext = (!dir && p > 0 && p < nome.length() - 1) ? nome.substring(p + 1).toLowerCase(Locale.ROOT) : "";
            this.pai = pai;
        }
        String path() { return f.getPath(); }
    }

    static final class Aba {
        File dir;
        final ArrayList<File> hist = new ArrayList<>();
        int pos = -1;
        String filtro = "";
        ArrayList<Item> todos = new ArrayList<>();
        ArrayList<Item> busca;            // resultado da busca recursiva (null = pasta normal)
        boolean buscando, negado;
        ArrayList<Item> itens = new ArrayList<>();
        final LinkedHashSet<String> sel = new LinkedHashSet<>();
        int ancora = -1, col = 0;
        boolean asc = true, grade;
        int geracao;
    }

    // ---------- estado ----------
    private final ArrayList<Aba> abas = new ArrayList<>();
    private int atual = 0;
    private File raiz;
    private static ArrayList<File> clip = new ArrayList<>();
    private static boolean clipCorte;
    private float ultimoX, ultimoY;
    private int ultimoMeta;
    private long ultimoCliqueT; private int ultimoCliqueI = -1;
    private boolean trocandoTexto;
    private volatile boolean ocupado, cancelar;

    // ---------- interface ----------
    private LinearLayout root, barraAbas, lateral, cabecalho, aviso;
    private ListView lv; private GridView gv;
    private FrameLayout host;
    private TextView vazio, txtStatus, btnCancelar;
    private EditText busca;
    private LinearLayout migalhas;
    private HorizontalScrollView migalhasRolagem;
    private View btnVoltar, btnAvancar, btnSubir, btnVisao;
    private ProgressBar prog;
    private TextView[] titulosCol = new TextView[4];
    private final ArrayList<File> lateralDestinos = new ArrayList<>();
    private final ArrayList<View> lateralViews = new ArrayList<>();
    private LinearLayout espacoBox;
    private Adp adLista, adGrade;
    private PopupWindow popup;

    private final LruCache<String, Bitmap> cache = new LruCache<>(400);
    private final ExecutorService miniaturas = Executors.newFixedThreadPool(3);

    // ===================== ciclo de vida =====================
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.d = getResources().getDisplayMetrics().density;
        try { StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder().build()); } catch (Throwable t) { }
        getWindow().setStatusBarColor(BARRA);
        getWindow().setNavigationBarColor(BG);
        getWindow().setBackgroundDrawable(new ColorDrawable(BG));
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        raiz = Environment.getExternalStorageDirectory();
        construir();
        String[] salvas = b == null ? null : b.getStringArray("abas");
        if (salvas != null && salvas.length > 0) {
            for (String s : salvas) {
                File d = new File(s);
                abas.add(novaAbaObj(d.isDirectory() ? d : raiz));
            }
            atual = Math.min(Math.max(0, b.getInt("atual", 0)), abas.size() - 1);
        } else {
            String pasta = getIntent() == null ? null : getIntent().getStringExtra("pasta");
            File ini = pasta == null ? null : new File(pasta);
            abas.add(novaAbaObj(ini != null && ini.isDirectory() ? ini : raiz));
        }
        for (Aba a : abas) carregar(a);
        atualizarTudo();
    }

    @Override
    protected void onSaveInstanceState(Bundle o) {
        super.onSaveInstanceState(o);
        String[] s = new String[abas.size()];
        for (int i = 0; i < s.length; i++) s[i] = abas.get(i).dir.getPath();
        o.putStringArray("abas", s);
        o.putInt("atual", atual);
    }

    @Override
    public void onConfigurationChanged(Configuration c) { super.onConfigurationChanged(c); }

    @Override
    protected void onResume() {
        super.onResume();
        boolean falta = Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager();
        boolean estava = aviso.getVisibility() == View.VISIBLE;
        aviso.setVisibility(falta ? View.VISIBLE : View.GONE);
        if (estava && !falta) { for (Aba a : abas) carregar(a); }
        montarLateral();
        atualizarEspaco();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        miniaturas.shutdownNow();
    }

    @Override
    public void onBackPressed() {
        Aba a = aba();
        if (a.busca != null) { a.busca = null; aplicar(a); return; }
        if (a.pos > 0) voltar(); else super.onBackPressed();
    }

    // ===================== entrada: mouse e teclado =====================
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            ultimoX = e.getRawX(); ultimoY = e.getRawY(); ultimoMeta = e.getMetaState();
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent e) {
        return super.dispatchGenericMotionEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) {
            // consome também o "soltar" das teclas que tratamos para não vazarem
            return super.dispatchKeyEvent(e);
        }
        int k = e.getKeyCode();
        boolean ctrl = e.isCtrlPressed(), shift = e.isShiftPressed(), alt = e.isAltPressed();
        if (ctrl && k == KeyEvent.KEYCODE_T) { novaAba(aba().dir); return true; }
        if (ctrl && k == KeyEvent.KEYCODE_W) { fecharAba(atual); return true; }
        if (ctrl && k == KeyEvent.KEYCODE_F) { busca.requestFocus(); busca.selectAll(); return true; }
        if (ctrl && k == KeyEvent.KEYCODE_L) { return true; }
        boolean editando = getCurrentFocus() instanceof EditText;
        if (editando) {
            if (k == KeyEvent.KEYCODE_ESCAPE) { busca.setText(""); foco(); return true; }
            return super.dispatchKeyEvent(e);
        }
        if (popup != null && popup.isShowing() && k == KeyEvent.KEYCODE_ESCAPE) { popup.dismiss(); return true; }
        switch (k) {
            case KeyEvent.KEYCODE_FORWARD_DEL: excluirSelecao(); return true;
            case KeyEvent.KEYCODE_DEL: subir(); return true;
            case KeyEvent.KEYCODE_F2: renomearSelecao(); return true;
            case KeyEvent.KEYCODE_F5: recarregarTodas(); return true;
            case KeyEvent.KEYCODE_ESCAPE: aba().sel.clear(); atualizarLista(); return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER: abrirSelecao(); return true;
            case KeyEvent.KEYCODE_C: if (ctrl) { copiar(false); return true; } break;
            case KeyEvent.KEYCODE_X: if (ctrl) { copiar(true); return true; } break;
            case KeyEvent.KEYCODE_V: if (ctrl) { colar(); return true; } break;
            case KeyEvent.KEYCODE_A:
                if (ctrl) {
                    Aba a = aba(); a.sel.clear();
                    for (Item i : a.itens) a.sel.add(i.path());
                    atualizarLista(); return true;
                }
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (alt) { voltar(); return true; }
                mover(-1, shift); return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (alt) { avancar(); return true; }
                mover(1, shift); return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (alt) { subir(); return true; }
                mover(aba().grade ? -colunas() : -1, shift); return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: mover(aba().grade ? colunas() : 1, shift); return true;
            case KeyEvent.KEYCODE_MOVE_HOME: irPara(0, shift); return true;
            case KeyEvent.KEYCODE_MOVE_END: irPara(aba().itens.size() - 1, shift); return true;
            default: break;
        }
        return super.dispatchKeyEvent(e);
    }

    private int colunas() { return Math.max(1, gv.getNumColumns()); }

    private void mover(int delta, boolean shift) {
        Aba a = aba();
        int n = a.itens.size();
        if (n == 0) return;
        int cur = a.ancora < 0 ? (delta > 0 ? -1 : n) : a.ancora;
        irPara(Math.max(0, Math.min(n - 1, cur + delta)), shift);
    }

    private void irPara(int i, boolean shift) {
        Aba a = aba();
        if (i < 0 || i >= a.itens.size()) return;
        int base = a.ancora < 0 ? i : a.ancora;
        a.sel.clear();
        if (shift) {
            for (int j = Math.min(base, i); j <= Math.max(base, i); j++) a.sel.add(a.itens.get(j).path());
        } else {
            a.sel.add(a.itens.get(i).path());
            a.ancora = i;
        }
        if (shift) { /* âncora permanece */ }
        atualizarLista();
        lista().smoothScrollToPosition(i);
    }

    private void foco() {
        View f = getCurrentFocus();
        if (f instanceof EditText) {
            InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(f.getWindowToken(), 0);
            root.requestFocus();
        }
    }

    // ===================== construção da interface =====================
    private void construir() {
        root = Ui.coluna(this);
        root.setBackgroundColor(BG);
        root.setFocusableInTouchMode(true);

        barraAbas = Ui.linha(this);
        barraAbas.setBackgroundColor(BARRA);
        barraAbas.setPadding(Ui.dp(8), Ui.dp(6), Ui.dp(8), 0);
        root.addView(barraAbas, Ui.lp(-1, Ui.dp(40)));

        // barra de ferramentas
        LinearLayout tb = Ui.linha(this);
        tb.setBackgroundColor(PAINEL);
        tb.setPadding(Ui.dp(10), 0, Ui.dp(10), 0);
        btnVoltar = botaoIcone(Icone.ANTERIOR, 0, new Runnable() { public void run() { voltar(); } });
        btnAvancar = botaoIcone(Icone.PROXIMA, 0, new Runnable() { public void run() { avancar(); } });
        btnSubir = botaoIcone(Icone.ANTERIOR, 90, new Runnable() { public void run() { subir(); } });
        tb.addView(btnVoltar, Ui.lp(Ui.dp(36), Ui.dp(36), 0, 0, Ui.dp(2), 0));
        tb.addView(btnAvancar, Ui.lp(Ui.dp(36), Ui.dp(36), 0, 0, Ui.dp(2), 0));
        tb.addView(btnSubir, Ui.lp(Ui.dp(36), Ui.dp(36), 0, 0, Ui.dp(8), 0));

        migalhasRolagem = new HorizontalScrollView(this);
        migalhasRolagem.setHorizontalScrollBarEnabled(false);
        migalhasRolagem.setBackground(Ui.caixa(PAINEL2, 8, LINHA));
        migalhas = Ui.linha(this);
        migalhas.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
        migalhasRolagem.addView(migalhas, new FrameLayout.LayoutParams(-2, -1));
        tb.addView(migalhasRolagem, Ui.lp(0, Ui.dp(36), 0, 0, Ui.dp(10), 0));
        ((LinearLayout.LayoutParams) migalhasRolagem.getLayoutParams()).weight = 1;

        LinearLayout caixaBusca = Ui.linha(this);
        caixaBusca.setBackground(Ui.caixa(PAINEL2, 8, LINHA));
        caixaBusca.setPadding(Ui.dp(10), 0, Ui.dp(8), 0);
        Icone lupa = new Icone(this, Icone.BUSCA); lupa.cor(TXT2);
        caixaBusca.addView(lupa, Ui.lp(Ui.dp(18), Ui.dp(18), 0, 0, Ui.dp(6), 0));
        busca = new EditText(this);
        busca.setHint("Filtrar (Enter busca nas subpastas)");
        busca.setHintTextColor(0xFF6E7088);
        busca.setTextColor(TXT);
        busca.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(14));
        busca.setSingleLine(true);
        busca.setBackground(null);
        busca.setPadding(0, 0, 0, 0);
        busca.setInputType(InputType.TYPE_CLASS_TEXT);
        busca.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        busca.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable s) {
                if (trocandoTexto) return;
                Aba a = aba();
                a.filtro = s.toString();
                a.busca = null; a.buscando = false; a.geracao++;
                aplicar(a);
            }
        });
        busca.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                buscarRecursivo(busca.getText().toString().trim());
                foco();
                return true;
            }
        });
        busca.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int k, KeyEvent ev) {
                if (k == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN) {
                    buscarRecursivo(busca.getText().toString().trim());
                    foco();
                    return true;
                }
                return false;
            }
        });
        caixaBusca.addView(busca, Ui.lp(0, -1));
        ((LinearLayout.LayoutParams) busca.getLayoutParams()).weight = 1;
        tb.addView(caixaBusca, Ui.lp(Ui.dp(300), Ui.dp(36), 0, 0, Ui.dp(10), 0));

        btnVisao = botaoIcone(Icone.APPS, 0, new Runnable() { public void run() { alternarVisao(); } });
        View btnNova = botaoIcone(Icone.MAIS, 0, new Runnable() { public void run() { novaPasta(); } });
        tb.addView(btnVisao, Ui.lp(Ui.dp(36), Ui.dp(36), 0, 0, Ui.dp(2), 0));
        tb.addView(btnNova, Ui.lp(Ui.dp(36), Ui.dp(36)));
        root.addView(tb, Ui.lp(-1, Ui.dp(52)));
        root.addView(linhaFina(), Ui.lp(-1, 1));

        // aviso de permissão
        aviso = Ui.linha(this);
        aviso.setBackgroundColor(0xFF4A3A12);
        aviso.setPadding(Ui.dp(14), Ui.dp(8), Ui.dp(14), Ui.dp(8));
        TextView av = Ui.texto(this, "O Xerife Desk precisa da permissão \"Acesso a todos os arquivos\" para mostrar suas pastas.", 14, 0xFFFFE6A8, false);
        aviso.addView(av, Ui.lp(0, -2));
        ((LinearLayout.LayoutParams) av.getLayoutParams()).weight = 1;
        TextView bt = Ui.texto(this, "Conceder permissão", 14, 0xFF1A1200, true);
        bt.setGravity(Gravity.CENTER);
        bt.setPadding(Ui.dp(14), Ui.dp(7), Ui.dp(14), Ui.dp(7));
        bt.setBackground(Ui.caixa(0xFFFFC857, 8));
        bt.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { pedirPermissao(); } });
        aviso.addView(bt, Ui.lp(-2, -2));
        aviso.setVisibility(View.GONE);
        root.addView(aviso, Ui.lp(-1, -2));

        // corpo
        LinearLayout corpo = Ui.linha(this);
        lateral = Ui.coluna(this);
        lateral.setBackgroundColor(PAINEL);
        lateral.setPadding(Ui.dp(8), Ui.dp(10), Ui.dp(8), Ui.dp(10));
        corpo.addView(lateral, Ui.lp(Ui.dp(220), -1));
        View sep = new View(this); sep.setBackgroundColor(LINHA);
        corpo.addView(sep, Ui.lp(1, -1));

        LinearLayout conteudo = Ui.coluna(this);
        cabecalho = Ui.linha(this);
        cabecalho.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        cabecalho.setBackgroundColor(BG);
        View esp = new View(this);
        cabecalho.addView(esp, Ui.lp(Ui.dp(38), 1));
        String[] nomes = {"Nome", "Data de modificação", "Tamanho", "Tipo"};
        int[] larg = {0, 160, 100, 180};
        for (int i = 0; i < 4; i++) {
            final int col = i;
            TextView t = Ui.texto(this, nomes[i], 13, TXT2, true);
            t.setGravity(Gravity.CENTER_VERTICAL | (i == 2 ? Gravity.RIGHT : Gravity.LEFT));
            t.setPadding(Ui.dp(4), 0, Ui.dp(i == 2 ? 14 : 4), 0);
            t.setBackground(Ui.realce(4));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { ordenar(col); } });
            titulosCol[i] = t;
            LinearLayout.LayoutParams p = Ui.lp(i == 0 ? 0 : Ui.dp(larg[i]), Ui.dp(30));
            if (i == 0) p.weight = 1;
            cabecalho.addView(t, p);
        }
        conteudo.addView(cabecalho, Ui.lp(-1, Ui.dp(30)));
        conteudo.addView(linhaFina(), Ui.lp(-1, 1));

        host = new FrameLayout(this);
        adLista = new Adp(false);
        adGrade = new Adp(true);
        lv = new ListView(this);
        lv.setDivider(null); lv.setDividerHeight(0);
        lv.setSelector(new ColorDrawable(0));
        lv.setFocusable(false);
        lv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lv.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        lv.setClipToPadding(false);
        lv.setAdapter(adLista);
        gv = new GridView(this);
        gv.setNumColumns(GridView.AUTO_FIT);
        gv.setColumnWidth(Ui.dp(150));
        gv.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gv.setVerticalSpacing(Ui.dp(6));
        gv.setHorizontalSpacing(Ui.dp(6));
        gv.setSelector(new ColorDrawable(0));
        gv.setFocusable(false);
        gv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        gv.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        gv.setClipToPadding(false);
        gv.setAdapter(adGrade);
        gv.setVisibility(View.GONE);
        View.OnContextClickListener fundoMenu = new View.OnContextClickListener() {
            public boolean onContextClick(View v) { menuFundo(ultimoX, ultimoY); return true; }
        };
        lv.setOnContextClickListener(fundoMenu);
        gv.setOnContextClickListener(fundoMenu);
        View.OnClickListener limpa = new View.OnClickListener() {
            public void onClick(View v) { foco(); Aba a = aba(); a.sel.clear(); atualizarLista(); }
        };
        host.setOnClickListener(limpa);
        host.addView(lv, new FrameLayout.LayoutParams(-1, -1));
        host.addView(gv, new FrameLayout.LayoutParams(-1, -1));
        vazio = Ui.texto(this, "Esta pasta está vazia", 16, TXT2, false);
        vazio.setGravity(Gravity.CENTER);
        vazio.setVisibility(View.GONE);
        vazio.setOnContextClickListener(fundoMenu);
        host.addView(vazio, new FrameLayout.LayoutParams(-1, -1));
        conteudo.addView(host, Ui.lp(-1, 0));
        ((LinearLayout.LayoutParams) host.getLayoutParams()).weight = 1;
        corpo.addView(conteudo, Ui.lp(0, -1));
        ((LinearLayout.LayoutParams) conteudo.getLayoutParams()).weight = 1;
        root.addView(corpo, Ui.lp(-1, 0));
        ((LinearLayout.LayoutParams) corpo.getLayoutParams()).weight = 1;

        // barra de status
        root.addView(linhaFina(), Ui.lp(-1, 1));
        LinearLayout st = Ui.linha(this);
        st.setBackgroundColor(PAINEL);
        st.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        txtStatus = Ui.texto(this, "", 13, TXT2, false);
        txtStatus.setSingleLine(true);
        txtStatus.setEllipsize(TextUtils.TruncateAt.END);
        st.addView(txtStatus, Ui.lp(0, -2));
        ((LinearLayout.LayoutParams) txtStatus.getLayoutParams()).weight = 1;
        prog = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        prog.setMax(1000);
        prog.setProgressTintList(ColorStateList.valueOf(ACC));
        prog.setProgressBackgroundTintList(ColorStateList.valueOf(0x33FFFFFF));
        prog.setVisibility(View.GONE);
        st.addView(prog, Ui.lp(Ui.dp(260), Ui.dp(8), 0, 0, Ui.dp(10), 0));
        btnCancelar = Ui.texto(this, "Cancelar", 13, 0xFFFF8A8A, true);
        btnCancelar.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(4));
        btnCancelar.setBackground(Ui.realce(6));
        btnCancelar.setVisibility(View.GONE);
        btnCancelar.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cancelar = true; } });
        st.addView(btnCancelar, Ui.lp(-2, -2));
        root.addView(st, Ui.lp(-1, Ui.dp(32)));

        setContentView(root);
    }

    private View linhaFina() {
        View v = new View(this);
        v.setBackgroundColor(LINHA);
        return v;
    }

    private View botaoIcone(int tipo, float rot, final Runnable acao) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.realce(8));
        Icone ic = new Icone(this, tipo);
        ic.cor(TXT);
        ic.setRotation(rot);
        f.addView(ic, new FrameLayout.LayoutParams(Ui.dp(20), Ui.dp(20), Gravity.CENTER));
        f.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { foco(); acao.run(); } });
        return f;
    }

    private void pedirPermissao() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i, opcoes());
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION), opcoes()); }
            catch (Exception e2) { aviso("Não foi possível abrir a tela de permissão."); }
        }
    }

    // ===================== barra lateral =====================
    private void montarLateral() {
        lateral.removeAllViews();
        lateralDestinos.clear(); lateralViews.clear();
        TextView cap = Ui.texto(this, "LOCAIS", 11, 0xFF6E7088, true);
        cap.setPadding(Ui.dp(10), 0, 0, Ui.dp(6));
        lateral.addView(cap, Ui.lp(-1, -2));
        itemLateral("Armazenamento interno", raiz, Icone.TABLET, 0xFF8B6CFF);
        itemLateral("Downloads", new File(raiz, "Download"), Icone.PASTA, 0xFF3FA9F5);
        itemLateral("Documentos", new File(raiz, "Documents"), Icone.PASTA, 0xFFFFC857);
        itemLateral("Imagens", new File(raiz, "Pictures"), Icone.IMAGEM, 0xFF4ADE80);
        itemLateral("Fotos (DCIM)", new File(raiz, "DCIM"), Icone.IMAGEM, 0xFF34D399);
        itemLateral("Vídeos", new File(raiz, "Movies"), Icone.PLAY, 0xFFFF6B8B);
        itemLateral("Música", new File(raiz, "Music"), Icone.VOLUME, 0xFFFF9F43);
        File[] vols = new File("/storage").listFiles();
        if (vols != null) {
            for (File v : vols) {
                String n = v.getName();
                if (n.equals("emulated") || n.equals("self") || !v.isDirectory() || !v.canRead()) continue;
                itemLateral("Cartão / USB (" + n + ")", v, Icone.TABLET, 0xFF9AA0C0);
            }
        }
        lateral.addView(new View(this), Ui.lp(1, 0));
        ((LinearLayout.LayoutParams) lateral.getChildAt(lateral.getChildCount() - 1).getLayoutParams()).weight = 1;

        espacoBox = Ui.coluna(this);
        espacoBox.setPadding(Ui.dp(10), Ui.dp(8), Ui.dp(10), Ui.dp(4));
        lateral.addView(espacoBox, Ui.lp(-1, -2));
        destacarLateral();
    }

    private void itemLateral(String nome, final File destino, int icone, int cor) {
        LinearLayout l = Ui.linha(this);
        l.setPadding(Ui.dp(10), 0, Ui.dp(8), 0);
        l.setBackground(Ui.realce(8));
        Icone ic = new Icone(this, icone); ic.cor(cor);
        l.addView(ic, Ui.lp(Ui.dp(20), Ui.dp(20), 0, 0, Ui.dp(10), 0));
        TextView t = Ui.texto(this, nome, 14, TXT, false);
        t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END);
        l.addView(t, Ui.lp(0, -2));
        ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
        l.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                foco();
                if (!destino.exists()) destino.mkdirs();
                ir(destino, true);
            }
        });
        lateral.addView(l, Ui.lp(-1, Ui.dp(38), 0, 0, 0, Ui.dp(2)));
        lateralDestinos.add(destino); lateralViews.add(l);
    }

    private void destacarLateral() {
        Aba a = aba();
        int melhor = -1, tam = -1;
        String cur = a.dir.getPath();
        for (int i = 0; i < lateralDestinos.size(); i++) {
            String p = lateralDestinos.get(i).getPath();
            if ((cur.equals(p) || cur.startsWith(p + "/")) && p.length() > tam) { melhor = i; tam = p.length(); }
        }
        for (int i = 0; i < lateralViews.size(); i++) {
            View v = lateralViews.get(i);
            if (i == melhor) v.setBackground(Ui.caixa(Ui.alfa(ACC, 0x44), 8));
            else v.setBackground(Ui.realce(8));
        }
    }

    private void atualizarEspaco() {
        if (espacoBox == null) return;
        espacoBox.removeAllViews();
        try {
            StatFs s = new StatFs(raiz.getPath());
            long total = s.getTotalBytes(), livre = s.getAvailableBytes();
            long usado = Math.max(0, total - livre);
            LinearLayout barra = new LinearLayout(this);
            barra.setBackground(Ui.caixa(0x33FFFFFF, 4));
            View u = new View(this);
            float frac = total > 0 ? (float) usado / total : 0;
            u.setBackground(Ui.caixa(frac > 0.9f ? 0xFFFF6B6B : ACC, 4));
            barra.addView(u, new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, frac)));
            barra.addView(new View(this), new LinearLayout.LayoutParams(0, -1, Math.max(0.001f, 1 - frac)));
            espacoBox.addView(barra, Ui.lp(-1, Ui.dp(6)));
            TextView t = Ui.texto(this, tamanho(livre) + " livres de " + tamanho(total), 12, TXT2, false);
            espacoBox.addView(t, Ui.lp(-2, -2, 0, Ui.dp(6), 0, 0));
        } catch (Exception e) { }
    }

    // ===================== abas =====================
    private Aba aba() { return abas.get(atual); }

    private Aba novaAbaObj(File d) {
        Aba a = new Aba();
        a.dir = d;
        a.hist.add(d);
        a.pos = 0;
        return a;
    }

    private void novaAba(File d) {
        Aba a = novaAbaObj(d.isDirectory() ? d : raiz);
        abas.add(a);
        atual = abas.size() - 1;
        carregar(a);
        atualizarTudo();
    }

    private void fecharAba(int i) {
        if (abas.size() <= 1) { finish(); return; }
        abas.get(i).geracao++;
        abas.remove(i);
        if (atual >= abas.size()) atual = abas.size() - 1;
        else if (i < atual) atual--;
        atualizarTudo();
    }

    private void selecionarAba(int i) {
        if (i == atual) return;
        atual = i;
        trocandoTexto = true; busca.setText(aba().filtro); trocandoTexto = false;
        atualizarTudo();
    }

    private String tituloAba(Aba a) {
        if (a.dir.equals(raiz)) return "Armazenamento interno";
        String n = a.dir.getName();
        return n.isEmpty() ? "/" : n;
    }

    private void montarAbas() {
        barraAbas.removeAllViews();
        for (int i = 0; i < abas.size(); i++) {
            final int idx = i;
            Aba a = abas.get(i);
            boolean ativa = i == atual;
            LinearLayout t = Ui.linha(this);
            t.setPadding(Ui.dp(12), 0, Ui.dp(6), 0);
            GradientDrawable g = new GradientDrawable();
            g.setColor(ativa ? PAINEL : 0x00000000);
            float r = Ui.dp(10);
            g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
            if (ativa) t.setBackground(g);
            else t.setBackground(Ui.realce(10));
            Icone ic = new Icone(this, Icone.PASTA); ic.cor(ativa ? ACC : TXT2);
            t.addView(ic, Ui.lp(Ui.dp(16), Ui.dp(16), 0, 0, Ui.dp(8), 0));
            TextView tx = Ui.texto(this, tituloAba(a), 13, ativa ? TXT : TXT2, ativa);
            tx.setSingleLine(true); tx.setEllipsize(TextUtils.TruncateAt.END);
            tx.setMaxWidth(Ui.dp(150));
            t.addView(tx, Ui.lp(-2, -2));
            FrameLayout x = new FrameLayout(this);
            x.setBackground(Ui.realce(10));
            Icone fx = new Icone(this, Icone.FECHAR); fx.cor(TXT2);
            x.addView(fx, new FrameLayout.LayoutParams(Ui.dp(14), Ui.dp(14), Gravity.CENTER));
            x.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { fecharAba(idx); } });
            t.addView(x, Ui.lp(Ui.dp(22), Ui.dp(22), Ui.dp(6), 0, 0, 0));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { foco(); selecionarAba(idx); } });
            barraAbas.addView(t, Ui.lp(-2, -1, 0, 0, Ui.dp(2), 0));
        }
        FrameLayout mais = new FrameLayout(this);
        mais.setBackground(Ui.realce(8));
        Icone im = new Icone(this, Icone.MAIS); im.cor(TXT2);
        mais.addView(im, new FrameLayout.LayoutParams(Ui.dp(16), Ui.dp(16), Gravity.CENTER));
        mais.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { novaAba(aba().dir); } });
        barraAbas.addView(mais, Ui.lp(Ui.dp(30), Ui.dp(28), Ui.dp(4), 0, 0, Ui.dp(4)));
    }

    // ===================== navegação =====================
    private void ir(File d, boolean empilhar) {
        Aba a = aba();
        if (!d.isDirectory()) { aviso("Pasta não encontrada."); return; }
        a.geracao++;
        a.busca = null; a.buscando = false; a.filtro = "";
        trocandoTexto = true; busca.setText(""); trocandoTexto = false;
        if (empilhar) {
            while (a.hist.size() > a.pos + 1) a.hist.remove(a.hist.size() - 1);
            a.hist.add(d);
            a.pos = a.hist.size() - 1;
        }
        a.dir = d;
        a.sel.clear(); a.ancora = -1;
        carregar(a);
        atualizarTudo();
    }

    private void voltar() {
        Aba a = aba();
        if (a.pos > 0) { a.pos--; ir(a.hist.get(a.pos), false); }
    }

    private void avancar() {
        Aba a = aba();
        if (a.pos < a.hist.size() - 1) { a.pos++; ir(a.hist.get(a.pos), false); }
    }

    private void subir() {
        Aba a = aba();
        File p = a.dir.getParentFile();
        if (p != null) ir(p, true);
    }

    private void atualizarTudo() {
        montarAbas();
        montarMigalhas();
        atualizarLista();
        destacarLateral();
        btnVoltar.setAlpha(aba().pos > 0 ? 1f : 0.35f);
        btnAvancar.setAlpha(aba().pos < aba().hist.size() - 1 ? 1f : 0.35f);
        btnSubir.setAlpha(aba().dir.getParentFile() != null ? 1f : 0.35f);
        btnVisao.setSelected(aba().grade);
        btnVisao.setBackground(aba().grade ? Ui.caixa(Ui.alfa(ACC, 0x55), 8) : Ui.realce(8));
        cabecalho.setVisibility(aba().grade ? View.GONE : View.VISIBLE);
        lv.setVisibility(aba().grade ? View.GONE : View.VISIBLE);
        gv.setVisibility(aba().grade ? View.VISIBLE : View.GONE);
        setTitle(tituloAba(aba()));
    }

    private void montarMigalhas() {
        migalhas.removeAllViews();
        Aba a = aba();
        ArrayList<File> partes = new ArrayList<>();
        for (File f = a.dir; f != null; f = f.getParentFile()) partes.add(0, f);
        int ini = 0;
        boolean sob = a.dir.getPath().equals(raiz.getPath()) || a.dir.getPath().startsWith(raiz.getPath() + "/");
        if (sob) {
            for (int i = 0; i < partes.size(); i++) if (partes.get(i).getPath().equals(raiz.getPath())) { ini = i; break; }
        }
        for (int i = ini; i < partes.size(); i++) {
            final File f = partes.get(i);
            String n = (sob && i == ini) ? "Armazenamento interno" : (f.getName().isEmpty() ? "/" : f.getName());
            if (i > ini || !sob) { }
            if (i > ini) {
                TextView s = Ui.texto(this, "›", 16, TXT2, false);
                migalhas.addView(s, Ui.lp(-2, -2, Ui.dp(2), 0, Ui.dp(2), 0));
            }
            TextView t = Ui.texto(this, n, 14, i == partes.size() - 1 && a.busca == null ? TXT : 0xFFC9C9DE, i == partes.size() - 1);
            t.setPadding(Ui.dp(8), Ui.dp(5), Ui.dp(8), Ui.dp(5));
            t.setBackground(Ui.realce(6));
            t.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { foco(); ir(f, true); } });
            migalhas.addView(t, Ui.lp(-2, -2));
        }
        if (a.busca != null) {
            migalhas.addView(Ui.texto(this, "›", 16, TXT2, false), Ui.lp(-2, -2, Ui.dp(2), 0, Ui.dp(2), 0));
            TextView r = Ui.texto(this, a.buscando ? "Buscando..." : "Resultados da busca", 14, ACC, true);
            r.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
            migalhas.addView(r, Ui.lp(-2, -2));
        }
        migalhasRolagem.post(new Runnable() { public void run() { migalhasRolagem.fullScroll(View.FOCUS_RIGHT); } });
    }

    private void alternarVisao() {
        Aba a = aba();
        a.grade = !a.grade;
        atualizarTudo();
    }

    // ===================== carregar / filtrar / ordenar =====================
    private void carregar(final Aba a) {
        final int g = ++a.geracao;
        a.busca = null; a.buscando = false;
        final File d = a.dir;
        new Thread(new Runnable() {
            public void run() {
                File[] f = d.listFiles();
                final ArrayList<Item> l = new ArrayList<>();
                if (f != null) for (File x : f) {
                    if (x.getName().startsWith(".")) continue;
                    l.add(new Item(x, null));
                }
                final boolean neg = f == null;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (g != a.geracao) return;
                        a.todos = l; a.negado = neg;
                        aplicar(a);
                    }
                });
            }
        }).start();
    }

    private void recarregarTodas() {
        for (Aba a : abas) carregar(a);
        atualizarEspaco();
    }

    private void aplicar(Aba a) {
        ArrayList<Item> fonte = a.busca != null ? a.busca : a.todos;
        ArrayList<Item> r = new ArrayList<>();
        String q = a.busca == null ? a.filtro.trim().toLowerCase(PT) : "";
        for (Item i : fonte) {
            if (q.isEmpty() || i.nome.toLowerCase(PT).contains(q)) r.add(i);
        }
        final int col = a.col; final boolean asc = a.asc;
        Collections.sort(r, new Comparator<Item>() {
            public int compare(Item x, Item y) {
                if (x.dir != y.dir) return x.dir ? -1 : 1;
                int c;
                switch (col) {
                    case 1: c = Long.compare(x.mod, y.mod); break;
                    case 2: c = Long.compare(x.len, y.len); break;
                    case 3: c = x.ext.compareTo(y.ext); if (c == 0) c = x.nome.compareToIgnoreCase(y.nome); break;
                    default: c = x.nome.compareToIgnoreCase(y.nome);
                }
                return asc ? c : -c;
            }
        });
        a.itens = r;
        // mantém só a seleção que ainda existe
        LinkedHashSet<String> existe = new LinkedHashSet<>();
        for (Item i : r) existe.add(i.path());
        a.sel.retainAll(existe);
        if (a == aba()) { atualizarLista(); montarMigalhas(); }
    }

    private void ordenar(int col) {
        Aba a = aba();
        if (a.col == col) a.asc = !a.asc;
        else { a.col = col; a.asc = !(col == 1 || col == 2); }
        aplicar(a);
    }

    private void buscarRecursivo(final String q) {
        final Aba a = aba();
        if (q.isEmpty()) { a.busca = null; aplicar(a); return; }
        final int g = ++a.geracao;
        a.busca = new ArrayList<>();
        a.buscando = true;
        a.sel.clear();
        final File base = a.dir;
        aplicar(a);
        final String ql = q.toLowerCase(PT);
        new Thread(new Runnable() {
            public void run() {
                ArrayList<File> pilha = new ArrayList<>();
                pilha.add(base);
                ArrayList<Item> lote = new ArrayList<>();
                int total = 0;
                long ultimo = System.currentTimeMillis();
                while (!pilha.isEmpty() && total < 5000) {
                    if (g != a.geracao) return;
                    File d = pilha.remove(pilha.size() - 1);
                    File[] fs = d.listFiles();
                    if (fs == null) continue;
                    for (File f : fs) {
                        if (f.getName().startsWith(".")) continue;
                        if (f.isDirectory()) pilha.add(f);
                        if (f.getName().toLowerCase(PT).contains(ql)) {
                            String pai = f.getParent();
                            String rel = pai != null && pai.startsWith(base.getPath()) ? pai.substring(base.getPath().length()) : pai;
                            if (rel == null || rel.isEmpty()) rel = "/";
                            lote.add(new Item(f, rel));
                            total++;
                        }
                    }
                    long agora = System.currentTimeMillis();
                    if (agora - ultimo > 300 && !lote.isEmpty()) {
                        final ArrayList<Item> l2 = lote; lote = new ArrayList<>(); ultimo = agora;
                        runOnUiThread(new Runnable() {
                            public void run() { if (g == a.geracao && a.busca != null) { a.busca.addAll(l2); aplicar(a); } }
                        });
                    }
                }
                final ArrayList<Item> fim = lote;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (g != a.geracao || a.busca == null) return;
                        a.busca.addAll(fim);
                        a.buscando = false;
                        aplicar(a);
                    }
                });
            }
        }).start();
    }

    // ===================== lista / grade =====================
    private AbsListView lista() { return aba().grade ? gv : lv; }

    private void atualizarLista() {
        Aba a = aba();
        adLista.notifyDataSetChanged();
        adGrade.notifyDataSetChanged();
        String[] nomes = {"Nome", "Data de modificação", "Tamanho", "Tipo"};
        for (int i = 0; i < 4; i++) {
            titulosCol[i].setText(nomes[i] + (a.col == i ? (a.asc ? "  ▲" : "  ▼") : ""));
            titulosCol[i].setTextColor(a.col == i ? TXT : TXT2);
        }
        String msg = null;
        if (a.negado && a.busca == null) msg = "Sem permissão para ler esta pasta";
        else if (a.itens.isEmpty()) msg = a.busca != null ? (a.buscando ? "Buscando..." : "Nada encontrado")
                : (a.filtro.trim().isEmpty() ? "Esta pasta está vazia" : "Nada com esse nome nesta pasta");
        vazio.setText(msg == null ? "" : msg);
        vazio.setVisibility(msg == null ? View.GONE : View.VISIBLE);
        if (!ocupado) atualizarStatus();
    }

    private void atualizarStatus() {
        Aba a = aba();
        int n = a.itens.size();
        StringBuilder s = new StringBuilder();
        s.append(n).append(n == 1 ? " item" : " itens");
        if (a.busca != null) s.append(a.buscando ? " (buscando...)" : " encontrados");
        if (!a.sel.isEmpty()) {
            long t = 0;
            for (Item i : a.itens) if (a.sel.contains(i.path())) t += i.len;
            s.append("   |   ").append(a.sel.size()).append(a.sel.size() == 1 ? " selecionado" : " selecionados");
            if (t > 0) s.append(" (").append(tamanho(t)).append(")");
        }
        if (!clip.isEmpty()) s.append("   |   ").append(clip.size()).append(clipCorte ? " para mover" : " copiado(s)");
        txtStatus.setText(s.toString());
    }

    /** Linha da lista e célula da grade. */
    private final class Holder {
        View v; int pos;
        Icone ic; ArqView doc; ImageView img; FrameLayout icone;
        TextView nome, data, tam, tipo;
    }

    private final class Adp extends BaseAdapter {
        final boolean grade;
        Adp(boolean g) { grade = g; }
        public int getCount() { return aba().itens.size(); }
        public Object getItem(int i) { return aba().itens.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int i, View cv, ViewGroup pai) {
            Holder h;
            if (cv == null) { h = criar(grade); cv = h.v; cv.setTag(h); }
            else h = (Holder) cv.getTag();
            h.pos = i;
            ligar(h, aba().itens.get(i), grade);
            return cv;
        }
    }

    private Holder criar(final boolean grade) {
        final Holder h = new Holder();
        h.icone = new FrameLayout(this);
        h.ic = new Icone(this, Icone.PASTA);
        h.doc = new ArqView(this);
        h.img = new ImageView(this);
        h.img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.icone.addView(h.ic, new FrameLayout.LayoutParams(-1, -1));
        h.icone.addView(h.doc, new FrameLayout.LayoutParams(-1, -1));
        h.icone.addView(h.img, new FrameLayout.LayoutParams(-1, -1));
        if (grade) {
            LinearLayout c = Ui.coluna(this);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            c.setPadding(Ui.dp(6), Ui.dp(8), Ui.dp(6), Ui.dp(6));
            c.addView(h.icone, Ui.lp(Ui.dp(110), Ui.dp(84)));
            h.nome = Ui.texto(this, "", 13, TXT, false);
            h.nome.setGravity(Gravity.CENTER);
            h.nome.setMaxLines(2); h.nome.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            c.addView(h.nome, Ui.lp(-1, -2, 0, Ui.dp(6), 0, 0));
            c.setMinimumHeight(Ui.dp(132));
            h.v = c;
        } else {
            LinearLayout r = Ui.linha(this);
            r.setPadding(Ui.dp(6), 0, Ui.dp(6), 0);
            r.addView(h.icone, Ui.lp(Ui.dp(28), Ui.dp(28), 0, 0, Ui.dp(10), 0));
            h.nome = Ui.texto(this, "", 14, TXT, false);
            h.nome.setSingleLine(true); h.nome.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            r.addView(h.nome, Ui.lp(0, -2));
            ((LinearLayout.LayoutParams) h.nome.getLayoutParams()).weight = 1;
            h.data = Ui.texto(this, "", 13, TXT2, false);
            r.addView(h.data, Ui.lp(Ui.dp(160), -2));
            h.tam = Ui.texto(this, "", 13, TXT2, false);
            h.tam.setGravity(Gravity.RIGHT);
            r.addView(h.tam, Ui.lp(Ui.dp(100), -2));
            h.tipo = Ui.texto(this, "", 13, TXT2, false);
            h.tipo.setSingleLine(true); h.tipo.setEllipsize(TextUtils.TruncateAt.END);
            h.tipo.setPadding(Ui.dp(14), 0, 0, 0);
            r.addView(h.tipo, Ui.lp(Ui.dp(180), -2));
            r.setMinimumHeight(Ui.dp(38));
            h.v = r;
        }
        h.v.setFocusable(false);
        h.v.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { cliqueItem(h.pos); } });
        h.v.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) { menuItem(h.pos, ultimoX, ultimoY); return true; }
        });
        h.v.setOnContextClickListener(new View.OnContextClickListener() {
            public boolean onContextClick(View v) { menuItem(h.pos, ultimoX, ultimoY); return true; }
        });
        return h;
    }

    private void ligar(Holder h, Item it, boolean grade) {
        Aba a = aba();
        boolean sel = a.sel.contains(it.path());
        h.v.setBackground(sel ? Ui.caixa(Ui.alfa(ACC, 0x55), 8, Ui.alfa(ACC, 0xAA)) : Ui.realce(8));
        h.nome.setText(it.nome);
        if (h.data != null) {
            h.data.setText(formatarData(it.mod));
            h.tam.setText(it.dir ? "" : tamanho(it.len));
            h.tipo.setText(it.pai != null ? it.pai : tipoDe(it));
        }
        h.img.setTag(it.path());
        h.img.setImageDrawable(null);
        h.img.setVisibility(View.GONE);
        h.ic.setVisibility(View.GONE);
        h.doc.setVisibility(View.GONE);
        int cat = categoria(it);
        if (it.dir) {
            h.ic.tipo(Icone.PASTA); h.ic.cor(0xFFFFC857); h.ic.setVisibility(View.VISIBLE);
        } else if (cat == 1 || (cat == 2 && grade)) {
            // imagem (lista e grade) ou vídeo (só grade): miniatura quando carregar; ícone até lá
            if (cat == 1) { h.ic.tipo(Icone.IMAGEM); h.ic.cor(0xFF4ADE80); }
            else { h.ic.tipo(Icone.PLAY); h.ic.cor(0xFFFF6B8B); }
            h.ic.setVisibility(View.VISIBLE);
            miniatura(it, h.img, h.ic, grade ? Ui.dp(220) : Ui.dp(56), cat == 2);
        } else if (cat == 2) {
            h.ic.tipo(Icone.PLAY); h.ic.cor(0xFFFF6B8B); h.ic.setVisibility(View.VISIBLE);
        } else {
            h.doc.config(it.ext, corCategoria(cat));
            h.doc.setVisibility(View.VISIBLE);
        }
    }

    // ---------- miniaturas ----------
    private void miniatura(final Item it, final ImageView iv, final View icone, final int px, final boolean video) {
        final String chave = it.path() + "@" + px;
        Bitmap b = cache.get(chave);
        if (b != null) { iv.setImageBitmap(b); iv.setVisibility(View.VISIBLE); icone.setVisibility(View.GONE); return; }
        miniaturas.execute(new Runnable() {
            public void run() {
                if (!it.path().equals(iv.getTag())) return;
                Bitmap r = null;
                try {
                    if (video) {
                        r = ThumbnailUtils.createVideoThumbnail(it.f, new Size(px, px), null);
                    } else {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeFile(it.path(), o);
                        int s = 1;
                        int menor = Math.min(o.outWidth, o.outHeight);
                        while (menor / (s * 2) >= px) s *= 2;
                        o = new BitmapFactory.Options();
                        o.inSampleSize = s;
                        r = BitmapFactory.decodeFile(it.path(), o);
                    }
                } catch (Throwable t) { }
                if (r == null) return;
                cache.put(chave, r);
                final Bitmap fr = r;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (it.path().equals(iv.getTag())) {
                            iv.setImageBitmap(fr); iv.setVisibility(View.VISIBLE); icone.setVisibility(View.GONE);
                        }
                    }
                });
            }
        });
    }

    // ===================== seleção e clique =====================
    private void cliqueItem(int i) {
        foco();
        Aba a = aba();
        if (i < 0 || i >= a.itens.size()) return;
        Item it = a.itens.get(i);
        boolean ctrl = (ultimoMeta & KeyEvent.META_CTRL_ON) != 0;
        boolean shift = (ultimoMeta & KeyEvent.META_SHIFT_ON) != 0;
        long agora = System.currentTimeMillis();
        boolean duplo = !ctrl && !shift && i == ultimoCliqueI && agora - ultimoCliqueT < ViewConfiguration.getDoubleTapTimeout();
        ultimoCliqueT = agora; ultimoCliqueI = i;
        if (duplo) { ultimoCliqueI = -1; abrir(it); return; }
        if (ctrl) {
            if (!a.sel.remove(it.path())) a.sel.add(it.path());
            a.ancora = i;
        } else if (shift && a.ancora >= 0) {
            a.sel.clear();
            for (int j = Math.min(a.ancora, i); j <= Math.max(a.ancora, i); j++) a.sel.add(a.itens.get(j).path());
        } else {
            a.sel.clear(); a.sel.add(it.path());
            a.ancora = i;
        }
        atualizarLista();
    }

    private ArrayList<Item> selecionados() {
        Aba a = aba();
        ArrayList<Item> r = new ArrayList<>();
        for (Item i : a.itens) if (a.sel.contains(i.path())) r.add(i);
        return r;
    }

    private ArrayList<File> arquivosSel() {
        ArrayList<File> r = new ArrayList<>();
        for (Item i : selecionados()) r.add(i.f);
        return r;
    }

    // ===================== abrir =====================
    private void abrirSelecao() {
        ArrayList<Item> s = selecionados();
        if (s.isEmpty()) return;
        abrir(s.get(0));
    }

    private void abrir(Item it) {
        if (it.dir) { ir(it.f, true); return; }
        abrirArquivo(it.f);
    }

    private Bundle opcoes() {
        ActivityOptions o = ActivityOptions.makeBasic();
        try { o.setLaunchDisplayId(idTela()); } catch (Throwable t) { }
        return o.toBundle();
    }

    private int idTela() {
        try {
            if (Build.VERSION.SDK_INT >= 30) return getDisplay().getDisplayId();
            return getWindowManager().getDefaultDisplay().getDisplayId();
        } catch (Throwable t) { return 0; }
    }

    private Uri uriDe(File f) {
        Cursor c = null;
        try {
            c = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                    new String[]{MediaStore.MediaColumns._ID}, MediaStore.MediaColumns.DATA + "=?",
                    new String[]{f.getAbsolutePath()}, null);
            if (c != null && c.moveToFirst()) {
                return ContentUris.withAppendedId(MediaStore.Files.getContentUri("external"), c.getLong(0));
            }
        } catch (Throwable t) {
        } finally { if (c != null) c.close(); }
        return Uri.fromFile(f);
    }

    private String mimeDe(File f) {
        String n = f.getName();
        int p = n.lastIndexOf('.');
        if (p > 0) {
            String m = MimeTypeMap.getSingleton().getMimeTypeFromExtension(n.substring(p + 1).toLowerCase(Locale.ROOT));
            if (m != null) return m;
        }
        return "*/*";
    }

    private void abrirArquivo(File f) {
        Uri u = uriDe(f);
        String mime = mimeDe(f);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(u, mime);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i, opcoes());
        } catch (ActivityNotFoundException e) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW);
                i.setDataAndType(u, "*/*");
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i, opcoes());
            } catch (Exception e2) { aviso("Nenhum app para abrir este arquivo."); }
        } catch (Exception e) { aviso("Não foi possível abrir: " + e.getMessage()); }
    }

    private void compartilhar() {
        ArrayList<Uri> us = new ArrayList<>();
        for (Item i : selecionados()) if (!i.dir) us.add(uriDe(i.f));
        if (us.isEmpty()) { aviso("Selecione arquivos (pastas não podem ser compartilhadas)."); return; }
        Intent i;
        if (us.size() == 1) {
            i = new Intent(Intent.ACTION_SEND);
            i.putExtra(Intent.EXTRA_STREAM, us.get(0));
        } else {
            i = new Intent(Intent.ACTION_SEND_MULTIPLE);
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, us);
        }
        i.setType("*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(Intent.createChooser(i, "Compartilhar"), opcoes()); }
        catch (Exception e) { aviso("Não foi possível compartilhar."); }
    }

    // ===================== menu de contexto =====================
    private final class Menu {
        final LinearLayout col = Ui.coluna(Explorador.this);
        Menu() {
            col.setBackground(Ui.caixa(0xFF262942, 12, 0x33FFFFFF));
            col.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
            col.setMinimumWidth(Ui.dp(240));
        }
        void add(String rot, String dica, boolean ativo, final Runnable acao) {
            LinearLayout l = Ui.linha(Explorador.this);
            l.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
            TextView t = Ui.texto(Explorador.this, rot, 14, ativo ? TXT : 0xFF6E7088, false);
            l.addView(t, Ui.lp(0, -2));
            ((LinearLayout.LayoutParams) t.getLayoutParams()).weight = 1;
            if (dica != null) l.addView(Ui.texto(Explorador.this, dica, 12, 0xFF7E8098, false), Ui.lp(-2, -2, Ui.dp(24), 0, 0, 0));
            if (ativo) {
                l.setBackground(Ui.realce(8));
                l.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { fechar(); acao.run(); }
                });
            }
            col.addView(l, Ui.lp(-1, Ui.dp(34)));
        }
        void sep() {
            View v = new View(Explorador.this); v.setBackgroundColor(LINHA);
            col.addView(v, Ui.lp(-1, 1, Ui.dp(8), Ui.dp(4), Ui.dp(8), Ui.dp(4)));
        }
        void mostrar(float x, float y) {
            fechar();
            col.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            int[] loc = new int[2];
            root.getLocationOnScreen(loc);
            int w = col.getMeasuredWidth(), h = col.getMeasuredHeight();
            int px = (int) x - loc[0], py = (int) y - loc[1];
            px = Math.max(Ui.dp(4), Math.min(px, root.getWidth() - w - Ui.dp(4)));
            py = Math.max(Ui.dp(4), Math.min(py, root.getHeight() - h - Ui.dp(4)));
            popup = new PopupWindow(col, -2, -2, true);
            popup.setBackgroundDrawable(new ColorDrawable(0));
            popup.setOutsideTouchable(true);
            popup.setElevation(Ui.dp(14));
            popup.showAtLocation(root, Gravity.TOP | Gravity.LEFT, px, py);
        }
    }

    private void fechar() { if (popup != null && popup.isShowing()) popup.dismiss(); }

    private void menuItem(int i, float x, float y) {
        Aba a = aba();
        if (i < 0 || i >= a.itens.size()) return;
        Item it = a.itens.get(i);
        if (!a.sel.contains(it.path())) {
            a.sel.clear(); a.sel.add(it.path()); a.ancora = i;
            atualizarLista();
        }
        int n = a.sel.size();
        Menu m = new Menu();
        m.add("Abrir", "Enter", true, new Runnable() { public void run() { abrirSelecao(); } });
        m.sep();
        m.add("Copiar", "Ctrl+C", true, new Runnable() { public void run() { copiar(false); } });
        m.add("Recortar", "Ctrl+X", true, new Runnable() { public void run() { copiar(true); } });
        m.add("Colar", "Ctrl+V", !clip.isEmpty(), new Runnable() { public void run() { colar(); } });
        m.sep();
        m.add("Renomear", "F2", n == 1, new Runnable() { public void run() { renomearSelecao(); } });
        m.add("Excluir", "Del", true, new Runnable() { public void run() { excluirSelecao(); } });
        m.sep();
        m.add("Nova pasta", null, true, new Runnable() { public void run() { novaPasta(); } });
        m.add("Compartilhar", null, true, new Runnable() { public void run() { compartilhar(); } });
        m.add("Propriedades", null, true, new Runnable() { public void run() { propriedades(); } });
        m.mostrar(x, y);
    }

    private void menuFundo(float x, float y) {
        Aba a = aba();
        a.sel.clear(); atualizarLista();
        Menu m = new Menu();
        m.add("Nova pasta", null, true, new Runnable() { public void run() { novaPasta(); } });
        m.add("Colar", "Ctrl+V", !clip.isEmpty(), new Runnable() { public void run() { colar(); } });
        m.sep();
        m.add(a.grade ? "Ver em lista" : "Ver em grade", null, true, new Runnable() { public void run() { alternarVisao(); } });
        m.add("Atualizar", "F5", true, new Runnable() { public void run() { recarregarTodas(); } });
        m.add("Nova aba aqui", "Ctrl+T", true, new Runnable() { public void run() { novaAba(aba().dir); } });
        m.sep();
        m.add("Propriedades", null, true, new Runnable() { public void run() { propriedades(); } });
        m.mostrar(x, y);
    }

    // ===================== ações de arquivo =====================
    private void copiar(boolean corte) {
        ArrayList<File> f = arquivosSel();
        if (f.isEmpty()) return;
        clip = f; clipCorte = corte;
        aviso(f.size() + (f.size() == 1 ? " item " : " itens ") + (corte ? "recortado(s)." : "copiado(s)."));
        atualizarStatus();
    }

    private void colar() {
        if (clip.isEmpty()) { aviso("Nada para colar."); return; }
        final ArrayList<File> orig = new ArrayList<>(clip);
        final boolean mover = clipCorte;
        if (mover) clip = new ArrayList<>();
        operar(orig, aba().dir, mover);
    }

    private AlertDialog.Builder dialogo() {
        return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert);
    }

    private void renomearSelecao() {
        ArrayList<Item> s = selecionados();
        if (s.size() != 1) { aviso("Selecione um item para renomear."); return; }
        final Item it = s.get(0);
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(it.nome);
        int fim = it.dir || it.ext.isEmpty() ? it.nome.length() : it.nome.length() - it.ext.length() - 1;
        e.setSelection(0, Math.max(0, fim));
        FrameLayout box = new FrameLayout(this);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        box.addView(e, new FrameLayout.LayoutParams(-1, -2));
        final AlertDialog d = dialogo().setTitle("Renomear").setView(box)
                .setPositiveButton("Renomear", null).setNegativeButton("Cancelar", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        final Runnable ok = new Runnable() {
            public void run() {
                String n = e.getText().toString().trim();
                if (n.isEmpty() || n.contains("/")) { aviso("Nome inválido."); return; }
                if (n.equals(it.nome)) { d.dismiss(); return; }
                File novo = new File(it.f.getParentFile(), n);
                if (novo.exists()) { aviso("Já existe um item com esse nome."); return; }
                if (it.f.renameTo(novo)) {
                    d.dismiss();
                    Aba a = aba();
                    a.sel.clear(); a.sel.add(novo.getPath());
                    recarregarTodas();
                } else aviso("Não foi possível renomear.");
            }
        };
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ok.run(); }
        });
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) { ok.run(); return true; }
        });
        e.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int k, KeyEvent ev) {
                if (k == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN) { ok.run(); return true; }
                return false;
            }
        });
    }

    private void novaPasta() {
        final File dir = aba().dir;
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setText(unico(dir, "Nova pasta").getName());
        e.selectAll();
        FrameLayout box = new FrameLayout(this);
        box.setPadding(Ui.dp(20), Ui.dp(8), Ui.dp(20), 0);
        box.addView(e, new FrameLayout.LayoutParams(-1, -2));
        final AlertDialog d = dialogo().setTitle("Nova pasta").setView(box)
                .setPositiveButton("Criar", null).setNegativeButton("Cancelar", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        d.show();
        final Runnable ok = new Runnable() {
            public void run() {
                String n = e.getText().toString().trim();
                if (n.isEmpty() || n.contains("/")) { aviso("Nome inválido."); return; }
                File novo = new File(dir, n);
                if (novo.exists()) { aviso("Já existe um item com esse nome."); return; }
                if (novo.mkdirs()) {
                    d.dismiss();
                    Aba a = aba();
                    a.sel.clear(); a.sel.add(novo.getPath());
                    recarregarTodas();
                } else aviso("Não foi possível criar a pasta.");
            }
        };
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { ok.run(); }
        });
        e.setOnKeyListener(new View.OnKeyListener() {
            public boolean onKey(View v, int k, KeyEvent ev) {
                if (k == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN) { ok.run(); return true; }
                return false;
            }
        });
    }

    private void excluirSelecao() {
        final ArrayList<File> fs = arquivosSel();
        if (fs.isEmpty()) return;
        String msg = fs.size() == 1 ? "Excluir \"" + fs.get(0).getName() + "\" para sempre?"
                : "Excluir " + fs.size() + " itens para sempre?";
        AlertDialog d = dialogo().setTitle("Excluir").setMessage(msg + "\nEsta ação não pode ser desfeita.")
                .setPositiveButton("Excluir", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface di, int w) { excluir(fs); }
                }).setNegativeButton("Cancelar", null).create();
        d.show();
    }

    private void excluir(final ArrayList<File> fs) {
        if (ocupado) { aviso("Aguarde a operação em andamento."); return; }
        iniciarOperacao("Excluindo...", false);
        new Thread(new Runnable() {
            public void run() {
                int erros = 0;
                for (File f : fs) {
                    if (cancelar) break;
                    if (!apagarRec(f)) erros++;
                }
                final int er = erros;
                runOnUiThread(new Runnable() {
                    public void run() {
                        terminarOperacao();
                        aba().sel.clear();
                        recarregarTodas();
                        aviso(er == 0 ? "Excluído." : er + " item(ns) não puderam ser excluídos.");
                    }
                });
            }
        }).start();
    }

    private boolean apagarRec(File f) {
        boolean ok = true;
        if (f.isDirectory() && !isLink(f)) {
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) { if (cancelar) return false; ok &= apagarRec(x); }
        }
        return f.delete() && ok;
    }

    private boolean isLink(File f) {
        try { return !f.getCanonicalPath().equals(new File(f.getParentFile().getCanonicalFile(), f.getName()).getPath()); }
        catch (Exception e) { return false; }
    }

    private void propriedades() {
        ArrayList<Item> s = selecionados();
        final ArrayList<File> fs = new ArrayList<>();
        for (Item i : s) fs.add(i.f);
        if (fs.isEmpty()) fs.add(aba().dir);
        final TextView t = Ui.texto(this, "", 14, TXT, false);
        t.setLineSpacing(Ui.dp(4), 1f);
        t.setPadding(Ui.dp(22), Ui.dp(10), Ui.dp(22), Ui.dp(4));
        t.setTextIsSelectable(true);
        final String base;
        if (fs.size() == 1) {
            File f = fs.get(0);
            Item it = new Item(f, null);
            base = "Nome:  " + (f.getName().isEmpty() ? "/" : f.getName())
                    + "\nTipo:  " + tipoDe(it)
                    + "\nLocal:  " + (f.getParent() == null ? "/" : f.getParent())
                    + "\nCaminho:  " + f.getPath()
                    + "\nModificado:  " + formatarData(f.lastModified());
        } else {
            base = fs.size() + " itens selecionados\nLocal:  " + fs.get(0).getParent();
        }
        t.setText(base + "\nTamanho:  calculando...");
        dialogo().setTitle("Propriedades").setView(t).setPositiveButton("Fechar", null).show();
        new Thread(new Runnable() {
            public void run() {
                final long[] c = new long[3];
                for (File f : fs) somar(f, c);
                runOnUiThread(new Runnable() {
                    public void run() {
                        String ex = (c[1] > 0 || c[2] > 0) ? "\nConteúdo:  " + c[1] + " arquivo(s), " + c[2] + " pasta(s)" : "";
                        t.setText(base + "\nTamanho:  " + tamanho(c[0]) + " (" + String.format(PT, "%,d", c[0]) + " bytes)" + ex);
                    }
                });
            }
        }).start();
    }

    /** c[0] = bytes, c[1] = arquivos, c[2] = pastas. */
    private void somar(File f, long[] c) {
        if (f.isDirectory()) {
            c[2]++;
            if (isLink(f)) return;
            File[] fs = f.listFiles();
            if (fs != null) for (File x : fs) somar(x, c);
        } else { c[0] += f.length(); c[1]++; }
    }

    // ===================== copiar/mover em segundo plano =====================
    private volatile long feito, totalOp;
    private long ultimoProg;

    private void iniciarOperacao(String texto, boolean comBarra) {
        ocupado = true; cancelar = false;
        txtStatus.setText(texto);
        prog.setIndeterminate(!comBarra);
        prog.setProgress(0);
        prog.setVisibility(View.VISIBLE);
        btnCancelar.setVisibility(View.VISIBLE);
    }

    private void terminarOperacao() {
        ocupado = false; cancelar = false;
        prog.setVisibility(View.GONE);
        btnCancelar.setVisibility(View.GONE);
        atualizarEspaco();
        atualizarStatus();
    }

    private long tamanhoRec(File f) {
        long[] c = new long[3];
        somar(f, c);
        return c[0];
    }

    private void operar(final ArrayList<File> orig, final File dest, final boolean mover) {
        if (ocupado) { aviso("Aguarde a operação em andamento."); return; }
        iniciarOperacao(mover ? "Movendo..." : "Copiando...", false);
        new Thread(new Runnable() {
            public void run() {
                long t = 0;
                final long[] tams = new long[orig.size()];
                for (int i = 0; i < tams.length; i++) { tams[i] = tamanhoRec(orig.get(i)); t += tams[i]; }
                totalOp = Math.max(1, t); feito = 0;
                runOnUiThread(new Runnable() { public void run() { prog.setIndeterminate(false); } });
                int ok = 0, erro = 0;
                for (int i = 0; i < orig.size(); i++) {
                    if (cancelar) break;
                    File f = orig.get(i);
                    try {
                        if (mover && dest.getAbsolutePath().equals(f.getParentFile() == null ? "" : f.getParentFile().getAbsolutePath())) {
                            ok++; feito += tams[i]; continue;           // já está nesta pasta
                        }
                        if (f.isDirectory() && dentro(dest, f)) { erro++; continue; }   // pasta dentro dela mesma
                        File alvo = unico(dest, f.getName());
                        if (mover && f.renameTo(alvo)) { feito += tams[i]; ok++; progresso(true); continue; }
                        copiarRec(f, alvo);
                        if (cancelar) { apagarRecSilencioso(alvo); break; }
                        if (mover) apagarRecSilencioso(f);
                        ok++;
                    } catch (Exception e) { erro++; }
                }
                final int fok = ok, ferro = erro; final boolean canc = cancelar;
                runOnUiThread(new Runnable() {
                    public void run() {
                        terminarOperacao();
                        recarregarTodas();
                        String m = (mover ? "Movido(s): " : "Copiado(s): ") + fok;
                        if (ferro > 0) m += "  |  com erro: " + ferro;
                        if (canc) m = "Operação cancelada. " + m;
                        aviso(m);
                    }
                });
            }
        }).start();
    }

    private void apagarRecSilencioso(File f) {
        boolean c = cancelar; cancelar = false;
        try { apagarRec(f); } finally { cancelar = c; }
    }

    private boolean dentro(File filho, File pai) {
        try {
            String a = filho.getCanonicalPath(), b = pai.getCanonicalPath();
            return a.equals(b) || a.startsWith(b + "/");
        } catch (Exception e) { return false; }
    }

    private void copiarRec(File src, File dst) throws Exception {
        if (cancelar) return;
        if (src.isDirectory()) {
            if (!dst.mkdirs() && !dst.isDirectory()) throw new Exception("pasta");
            File[] fs = src.listFiles();
            if (fs != null) for (File x : fs) { if (cancelar) return; copiarRec(x, new File(dst, x.getName())); }
            return;
        }
        InputStream in = new FileInputStream(src);
        OutputStream out = new FileOutputStream(dst);
        try {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (cancelar) return;
                out.write(buf, 0, n);
                feito += n;
                progresso(false);
            }
        } finally {
            try { in.close(); } catch (Exception e) { }
            try { out.close(); } catch (Exception e) { }
        }
        dst.setLastModified(src.lastModified());
    }

    private void progresso(boolean forcar) {
        long agora = System.currentTimeMillis();
        if (!forcar && agora - ultimoProg < 100) return;
        ultimoProg = agora;
        final int v = (int) Math.min(1000, feito * 1000 / totalOp);
        final String txt = "Processando... " + tamanho(feito) + " de " + tamanho(totalOp);
        runOnUiThread(new Runnable() {
            public void run() { if (ocupado) { prog.setProgress(v); txtStatus.setText(txt); } }
        });
    }

    // ===================== utilidades =====================
    private File unico(File dir, String nome) {
        File f = new File(dir, nome);
        if (!f.exists()) return f;
        int p = nome.lastIndexOf('.');
        String base = p > 0 ? nome.substring(0, p) : nome, ext = p > 0 ? nome.substring(p) : "";
        if (nome.equals("Nova pasta")) {
            for (int i = 2; ; i++) { f = new File(dir, "Nova pasta (" + i + ")"); if (!f.exists()) return f; }
        }
        f = new File(dir, base + " - cópia" + ext);
        for (int i = 2; f.exists(); i++) f = new File(dir, base + " - cópia (" + i + ")" + ext);
        return f;
    }

    private void aviso(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }

    static String tamanho(long b) {
        if (b < 1024) return b + " B";
        double k = b / 1024.0;
        if (k < 1024) return String.format(PT, "%.0f KB", k);
        double m = k / 1024.0;
        if (m < 1024) return String.format(PT, "%.1f MB", m);
        return String.format(PT, "%.2f GB", m / 1024.0);
    }

    static String formatarData(long t) {
        return new SimpleDateFormat("dd/MM/yyyy HH:mm", PT).format(new Date(t));
    }

    /** 0 outro, 1 imagem, 2 vídeo, 3 áudio, 4 documento, 5 compactado, 6 apk. */
    static int categoria(Item i) {
        if (i.dir) return 0;
        switch (i.ext) {
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "bmp": case "heic": case "heif": return 1;
            case "mp4": case "mkv": case "avi": case "mov": case "webm": case "3gp": case "m4v": case "ts": case "flv": return 2;
            case "mp3": case "wav": case "flac": case "ogg": case "m4a": case "aac": case "opus": case "wma": return 3;
            case "pdf": case "doc": case "docx": case "xls": case "xlsx": case "ppt": case "pptx": case "txt": case "csv": case "odt": case "rtf": case "md": return 4;
            case "zip": case "rar": case "7z": case "tar": case "gz": case "xz": return 5;
            case "apk": case "xapk": case "apks": return 6;
            default: return 0;
        }
    }

    static int corCategoria(int c) {
        switch (c) {
            case 3: return 0xFF2FBF8F;
            case 4: return 0xFF3F7FF5;
            case 5: return 0xFFE08A2E;
            case 6: return 0xFF6BC24A;
            default: return 0xFF6C7AA0;
        }
    }

    static String tipoDe(Item i) {
        if (i.dir) return "Pasta de arquivos";
        String e = i.ext.toUpperCase(Locale.ROOT);
        switch (categoria(i)) {
            case 1: return "Imagem " + e;
            case 2: return "Vídeo " + e;
            case 3: return "Áudio " + e;
            case 4: return e.equals("PDF") ? "Documento PDF" : "Documento " + e;
            case 5: return "Arquivo compactado " + e;
            case 6: return "Pacote Android";
            default: return e.isEmpty() ? "Arquivo" : "Arquivo " + e;
        }
    }

    // ===================== ícone de arquivo genérico (folha com dobra e extensão) =====================
    static final class ArqView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path c = new Path();
        private String rot = ""; private int cor = 0xFF6C7AA0;
        ArqView(android.content.Context ctx) {
            super(ctx);
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextAlign(Paint.Align.CENTER);
        }
        void config(String ext, int cor) {
            this.rot = ext.length() > 4 ? ext.substring(0, 4).toUpperCase(Locale.ROOT) : ext.toUpperCase(Locale.ROOT);
            this.cor = cor;
            invalidate();
        }
        @Override
        protected void onDraw(Canvas k) {
            float w = getWidth(), h = getHeight();
            float lado = Math.min(w, h * 0.78f);
            float pw = lado * 0.78f, ph = Math.min(h * 0.94f, pw * 1.28f);
            float l = (w - pw) / 2, t = (h - ph) / 2, r = l + pw, b = t + ph, f = pw * 0.32f;
            c.reset();
            c.moveTo(l, t); c.lineTo(r - f, t); c.lineTo(r, t + f); c.lineTo(r, b); c.lineTo(l, b); c.close();
            p.setStyle(Paint.Style.FILL);
            p.setColor(cor);
            k.drawPath(c, p);
            c.reset();
            c.moveTo(r - f, t); c.lineTo(r - f, t + f); c.lineTo(r, t + f); c.close();
            p.setColor(0x66FFFFFF);
            k.drawPath(c, p);
            if (!rot.isEmpty()) {
                p.setColor(0xFFFFFFFF);
                p.setTextSize(Math.min(pw * 0.30f, ph * 0.2f));
                k.drawText(rot, (l + r) / 2, b - ph * 0.14f, p);
            }
        }
    }
}
