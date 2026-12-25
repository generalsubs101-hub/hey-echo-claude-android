package com.momen.heyecho;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Map;

/** The strip for the home screen: what Hey Echo is doing, and one button that fits it (Talk, End or Turn on). */
public class StripWidget extends AppWidgetProvider {
    private static final String TALK = "com.momen.heyecho.TALK", END = "com.momen.heyecho.END", ON = "com.momen.heyecho.ON";

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) { paint(c); }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = String.valueOf(i.getAction());
        if (!a.equals(TALK) && !a.equals(END) && !a.equals(ON)) { super.onReceive(c, i); return; }
        Log.i(EchoService.TAG, "widget: " + a.substring(a.lastIndexOf('.') + 1));
        EchoService s = EchoService.instance;
        ClaudeUi ui = ClaudeUi.instance;
        if (a.equals(END)) {
            if (ui != null) new Thread(ui::endCall, "HeyEchoEnd").start();
            else CallNotice.end();
        } else if (a.equals(TALK) && s != null) {
            if (ui != null && !s.busy()) ui.connecting();
            s.wake(false);
        } else {   // turned off, or the phone closed the listener
            new Prefs(c).setWakeOn(true);
            try {   // a tap on a widget is one of the few things that may start the microphone from the background
                c.startForegroundService(new Intent(c, EchoService.class));
            } catch (RuntimeException e) {
                Log.w(EchoService.TAG, "opening the app to start listening", e);
                (ui != null ? ui : c).startActivity(new Intent(c, MainActivity.class).putExtra("quiet", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            }
        }
        paint(c);
    }

    /** Draws every placed strip again. Called whenever what it shows has changed. */
    static void paint(Context c) {
        try {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            ComponentName me = new ComponentName(c, StripWidget.class);
            if (m == null || m.getAppWidgetIds(me).length == 0) return;
            m.updateAppWidget(me, new RemoteViews(Map.of(
                    new SizeF(180, 40), views(c, R.layout.strip_narrow),
                    new SizeF(290, 40), views(c, R.layout.strip))));
        } catch (RuntimeException e) {   // never let the widget disturb a call
            Log.w(EchoService.TAG, "widget not drawn", e);
        }
    }

    private static RemoteViews views(Context c, int layout) {
        Prefs prefs = new Prefs(c);
        EchoService s = EchoService.instance;
        boolean on = s != null && prefs.wakeOn();
        long since = on ? s.callSince() : 0;
        boolean call = since > 0, opening = on && !call && s.busy();
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        if (layout == R.layout.strip) v.setImageViewResource(R.id.face, call ? R.drawable.strip_call : on ? R.drawable.ui_face_on : R.drawable.ui_face_off);
        v.setTextViewText(R.id.top, call ? "On a call" : opening ? "Calling" : on ? "Listening for" : "Hey Echo");
        v.setTextViewText(R.id.words, opening ? "Claude" : on ? MainActivity.title(prefs.phrase()) : prefs.wakeOn() ? "Stopped" : "Off");
        v.setViewVisibility(R.id.words, call ? View.GONE : View.VISIBLE);
        v.setViewVisibility(R.id.time, call ? View.VISIBLE : View.GONE);
        v.setChronometer(R.id.time, since, null, call);
        v.setViewVisibility(R.id.button, opening ? View.INVISIBLE : View.VISIBLE);
        v.setImageViewResource(R.id.sign, call ? R.drawable.strip_end : on ? R.drawable.strip_talk : R.drawable.strip_on);
        v.setTextViewText(R.id.does, call ? "End" : on ? "Talk" : "Turn on");
        v.setTextColor(R.id.does, on ? MainActivity.INK : MainActivity.TEXT);
        v.setInt(R.id.button, "setBackgroundResource", on ? R.drawable.strip_main : R.drawable.strip_calm);
        v.setOnClickPendingIntent(R.id.button, PendingIntent.getBroadcast(c, 0, new Intent(c, StripWidget.class)
                .setAction(call ? END : on ? TALK : ON).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE));
        v.setOnClickPendingIntent(android.R.id.background, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
        return v;
    }
}
