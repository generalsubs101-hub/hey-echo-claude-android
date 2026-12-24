package com.momen.heyecho;

import android.app.Notification;
import android.app.PendingIntent;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

/**
 * Claude's own "Ongoing call" notification: the only place to mute, unmute or hang up while its window is hidden.
 * Notifications from every other app are ignored: never read, kept or logged.
 */
public class CallNotice extends NotificationListenerService {
    private static volatile boolean connected;
    private static volatile String key;
    private static volatile PendingIntent mute, unmute, hangUp;

    static boolean ready() { return connected; }
    static boolean inCall() { return key != null; }
    static boolean muted() { return unmute != null; }
    static boolean pressMute() { return press(mute); }
    static boolean pressUnmute() { return press(unmute); }
    static boolean end() { return press(hangUp); }

    private static boolean press(PendingIntent p) {
        if (p == null) return false;
        try { p.send(); return true; }
        catch (PendingIntent.CanceledException e) { Log.w("HeyEcho", "call button expired"); return false; }
    }

    @Override
    public void onListenerConnected() {
        connected = true;
        for (StatusBarNotification s : getActiveNotifications()) onNotificationPosted(s);
    }

    @Override
    public void onListenerDisconnected() { connected = false; clear(); }

    @Override
    public void onNotificationPosted(StatusBarNotification s) {
        if (!ClaudeUi.CLAUDE.equals(s.getPackageName())) return;
        PendingIntent m = null, u = null, h = null;
        Notification.Action[] actions = s.getNotification().actions;
        if (actions != null) for (Notification.Action a : actions) {
            String t = String.valueOf(a.title).toLowerCase(java.util.Locale.ROOT);
            if (t.equals("mute")) m = a.actionIntent;
            else if (t.equals("unmute")) u = a.actionIntent;
            else if (t.equals("hang up")) h = a.actionIntent;
        }
        if (h == null) return;   // some other Claude notification
        key = s.getKey(); mute = m; unmute = u; hangUp = h;
        ClaudeUi ui = ClaudeUi.instance;
        if (ui != null) ui.update();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification s) { if (s.getKey().equals(key)) clear(); }

    private static void clear() { key = null; mute = unmute = hangUp = null; }
}
