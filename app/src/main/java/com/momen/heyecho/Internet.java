package com.momen.heyecho;

import android.util.Log;

import com.ngrok.Forwarder;
import com.ngrok.Session;

import java.net.URL;
import java.time.Duration;

/**
 * Carries requests from the user's own ngrok address to PhoneLink on this phone, so Claude can reach it.
 * It opens no port and adds no rights: PhoneLink still wants the key, and Hands still wants a running call.
 *
 * One ngrok session serves the whole life of the app: in this library version a closed session connects again by itself
 * and keeps the address taken. Turning the link off takes the address down, so nothing can reach the phone.
 */
final class Internet {
    static volatile String status = "Not connected.";

    private static final Object LOCK = new Object();   // guards the three below
    private static Session session;
    private static String sessionToken, live;          // live: id of the forwarder that holds the address

    private volatile boolean open = true;
    private volatile String mine;

    Internet(String token, String address) {
        new Thread(() -> run(token, address), "HeyEchoInternet").start();
    }

    private void run(String token, String address) {
        int failed = 0;
        for (int wait = 5; open; wait = Math.min(300, wait * 2)) {
            status = "Connecting...";
            try {
                Forwarder.Endpoint f;
                synchronized (LOCK) {
                    if (!open) return;
                    if (session != null && (failed >= 5 || !token.equals(sessionToken))) {
                        takeDown();
                        try { session.close(); } catch (Exception ignored) { }
                        session = null;
                        failed = 0;
                    }
                    if (session == null) {
                        session = Session.withAuthtoken(token).heartbeatInterval(Duration.ofSeconds(45)).heartbeatTolerance(Duration.ofSeconds(20)).connect();
                        sessionToken = token;
                    }
                    takeDown();
                    f = session.httpEndpoint().domain(address).forward(new URL("http://127.0.0.1:" + PhoneLink.PORT));
                    live = mine = f.getId();
                    if (!open) { takeDown(); return; }
                    status = "Connected.";
                }
                wait = 5;
                failed = 0;
                Log.i(EchoService.TAG, "internet link is up");
                f.join();   // the library reconnects by itself; this returns only when the address is taken down
            } catch (Exception | LinkageError e) {
                failed++;
                String code = e instanceof com.ngrok.NgrokException ? String.valueOf(((com.ngrok.NgrokException) e).getCode()) : "";
                String why = String.valueOf(e.getMessage()).replace(token, "(token)");
                boolean badToken = why.contains("authtoken") || (why + code).matches("(?s).*ERR_NGROK_1(?!08)\\d\\d\\b.*");   // 108: too many sessions, passes
                if (open) status = badToken ? "ngrok did not accept the token. Copy it again and press Connect."
                        : "Could not connect: " + (why.length() > 160 ? why.substring(0, 160) : why);
                Log.w(EchoService.TAG, "internet link failed: " + e.getClass().getSimpleName() + " " + code);
                if (badToken) return;   // trying again cannot help
            }
            if (open) EchoService.sleep(wait * 1000L);
        }
    }

    void close() {
        open = false;
        status = "Not connected.";
        new Thread(() -> {
            synchronized (LOCK) { if (mine != null && mine.equals(live)) takeDown(); }
        }, "HeyEchoInternetOff").start();
    }

    /** Gives the address back. Goes through the session, since join() holds the forwarder itself. */
    private static void takeDown() {
        if (live == null || session == null) return;
        try { session.closeForwarder(live); Log.i(EchoService.TAG, "internet link is down"); }
        catch (Exception e) { Log.w(EchoService.TAG, "internet link did not close: " + e.getClass().getSimpleName()); }
        live = null;
    }
}
