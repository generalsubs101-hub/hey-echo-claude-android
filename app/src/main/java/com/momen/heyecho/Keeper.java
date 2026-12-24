package com.momen.heyecho;

import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import rikka.shizuku.Shizuku;

/**
 * Keeps Shizuku running. Looks when it stops, after an unlock, when Wi-Fi connects and every 5 minutes, and if it is
 * off opens Shizuku for a moment and presses its own "Start via Wireless debugging" button. That needs Wi-Fi and an
 * unlocked screen, so otherwise it waits for them. One notification if it cannot be started.
 */
class Keeper extends BroadcastReceiver {
    private static final String TAG = "HeyEcho";
    private static final long EVERY = 5 * 60_000, REST = 30 * 60_000;

    private final EchoService service;
    private final HandlerThread thread = new HandlerThread("HeyEchoKeeper");
    private final Handler handler;
    private final Shizuku.OnBinderDeadListener died = () -> soon("it stopped", 1500);
    private final ConnectivityManager.NetworkCallback wifi = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) { failures = 0; soon("Wi-Fi connected", 8000); }
    };
    private volatile int failures;      // in a row; after two it rests, so the screen is not taken over again and again
    private volatile long lastTry;
    private boolean told;

    Keeper(EchoService s) {
        service = s;
        thread.start();
        handler = new Handler(thread.getLooper());
        s.registerReceiver(this, new IntentFilter(Intent.ACTION_USER_PRESENT), Context.RECEIVER_NOT_EXPORTED);
        s.getSystemService(ConnectivityManager.class).registerNetworkCallback(
                new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), wifi);
        Shizuku.addBinderDeadListener(died);
        handler.postDelayed(this::eyes, 4000);
        handler.postDelayed(this::tick, 20_000);   // Shizuku may still be starting by itself after a phone restart
    }

    void close() {
        service.unregisterReceiver(this);
        service.getSystemService(ConnectivityManager.class).unregisterNetworkCallback(wifi);
        Shizuku.removeBinderDeadListener(died);
        thread.quitSafely();
    }

    @Override
    public void onReceive(Context c, Intent i) { soon("phone unlocked", 3000); }

    private void soon(String why, long delay) { handler.postDelayed(() -> check(why), delay); }

    /** The circle and eyes come back by themselves if Android stopped them. */
    private void eyes() {
        if (ClaudeUi.instance == null && Shell.eyesAllowed(service) && Shell.ready()) {
            boolean ok = Shell.restartEyes(service);
            EchoService.sleep(3000);
            Log.i(TAG, "eyes were stopped, restarted=" + (ok && ClaudeUi.instance != null));
        }
        handler.postDelayed(this::eyes, 30_000);
    }

    private void tick() {
        check("regular check");
        handler.postDelayed(this::tick, EVERY);
    }

    /** True if Shizuku runs, or was started now. */
    synchronized boolean check(String why) {
        if (Shell.running()) { failures = 0; if (told) { told = false; service.clearAlert(); } return true; }
        ClaudeUi ui = ClaudeUi.instance;
        if (ui == null || !onWifi() || service.getSystemService(KeyguardManager.class).isKeyguardLocked()
                || !service.getSystemService(PowerManager.class).isInteractive()) {
            Log.i(TAG, "Shizuku is off (" + why + "), waiting for Wi-Fi and an unlocked screen");
            return false;
        }
        if (failures >= 2 && SystemClock.elapsedRealtime() - lastTry < REST) return false;
        lastTry = SystemClock.elapsedRealtime();
        boolean ok = ui.startShizuku();
        Log.i(TAG, "Shizuku was off (" + why + "), started again=" + ok);
        failures = ok ? 0 : failures + 1;
        if (!ok && !told) { told = true; service.alert("Shizuku is off", "Hey Echo could not start it. Tap to open it and press Start."); }
        else if (ok && told) { told = false; service.clearAlert(); }
        return ok;
    }

    private boolean onWifi() {
        ConnectivityManager cm = service.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return true;
        }
        return false;
    }
}
