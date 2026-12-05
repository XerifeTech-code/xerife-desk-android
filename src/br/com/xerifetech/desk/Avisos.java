package br.com.xerifetech.desk;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/** Lê as notificações do celular para a central de avisos da tela externa (e libera o widget de música). */
public final class Avisos extends NotificationListenerService {
    static Avisos ativo;
    static Runnable aoMudar;
    /** Chamado só para notificação realmente nova (chave nova, ou mensagem nova numa conversa já aberta). */
    static Ouvinte aoChegar;

    interface Ouvinte { void chegou(StatusBarNotification s); }

    /** chave -> assinatura do último texto visto (para não repetir balão em simples atualização). */
    private static final java.util.Map<String, String> vistas = new java.util.HashMap<>();

    private static String assinatura(StatusBarNotification s) {
        Notification n = s.getNotification();
        if (n.extras == null) return "";
        CharSequence t = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence ti = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        return (ti == null ? "" : ti.toString()) + "\n" + (t == null ? "" : t.toString());
    }

    @Override
    public void onListenerConnected() {
        ativo = this;
        // o que já estava na barra ao ligar não vira balão
        synchronized (vistas) {
            vistas.clear();
            try { for (StatusBarNotification s : getActiveNotifications()) vistas.put(s.getKey(), assinatura(s)); } catch (Exception ignored) {}
        }
        avisar();
    }

    @Override
    public void onListenerDisconnected() { ativo = null; }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        boolean nova;
        synchronized (vistas) {
            String antes = vistas.get(sbn.getKey());
            String agora = assinatura(sbn);
            Notification n = sbn.getNotification();
            nova = antes == null
                    || (Notification.CATEGORY_MESSAGE.equals(n.category) && !antes.equals(agora));
            vistas.put(sbn.getKey(), agora);
        }
        avisar();
        Ouvinte o = aoChegar;
        if (nova && o != null) try { o.chegou(sbn); } catch (Exception ignored) {}
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        synchronized (vistas) { vistas.remove(sbn.getKey()); }
        avisar();
    }

    private static void avisar() { Runnable r = aoMudar; if (r != null) r.run(); }

    static List<StatusBarNotification> lista() {
        List<StatusBarNotification> l = new ArrayList<>();
        Avisos a = ativo;
        if (a == null) return l;
        try {
            for (StatusBarNotification s : a.getActiveNotifications()) {
                Notification n = s.getNotification();
                if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                if (n.extras == null || n.extras.getCharSequence(Notification.EXTRA_TITLE) == null) continue;
                if (s.getPackageName().equals("android") && !s.isClearable()) continue;
                l.add(s);
            }
        } catch (Exception ignored) {}
        java.util.Collections.sort(l, new java.util.Comparator<StatusBarNotification>() {
            public int compare(StatusBarNotification x, StatusBarNotification y) { return Long.compare(y.getPostTime(), x.getPostTime()); }
        });
        return l;
    }

    static void apagar(StatusBarNotification s) {
        Avisos a = ativo;
        if (a != null) try { a.cancelNotification(s.getKey()); } catch (Exception ignored) {}
    }

    static void apagarTudo() {
        Avisos a = ativo;
        if (a != null) try { a.cancelAllNotifications(); } catch (Exception ignored) {}
    }
}
