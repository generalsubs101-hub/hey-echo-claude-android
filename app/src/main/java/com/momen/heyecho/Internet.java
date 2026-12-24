package com.momen.heyecho;

import android.util.Log;

import com.ngrok.Forwarder;
import com.ngrok.Session;

import java.net.URL;
import java.time.Duration;

/**
 * Carries requests from the user's own ngrok address to PhoneLink on this phone, so Claude can reach it.
 * It opens no port and adds no rights: PhoneLink still wants the key, and Hands still wants a running call.
 */
final class Internet {
    static volatile String status = "Not connected.";

    private volatile boolean open = true;
    private Session session;

    Internet(String token, String address) {
        new Thread(() -> run(token, address), "HeyEchoInternet").start();
    }

    private void run(String token, String address) {
        for (int wait = 5; open; wait = Math.min(300, wait * 2)) {
            status = "Connecting...";
            try {
                Session s = Session.withAuthtoken(token).heartbeatInterval(Duration.ofSeconds(45)).heartbeatTolerance(Duration.ofSeconds(20)).connect();
                synchronized (this) { if (!open) { s.close(); return; } session = s; }
                Forwarder.Endpoint f = s.httpEndpoint().domain(address).forward(new URL("http://127.0.0.1:" + PhoneLink.PORT));
                wait = 5;
                status = "Connected.";
                Log.i(EchoService.TAG, "internet link is up");
                f.join();   // the library reconnects by itself; this returns only when the link is closed
            } catch (Exception | LinkageError e) {
                String why = String.valueOf(e.getMessage()).replace(token, "(token)");
                boolean badToken = why.contains("authtoken") || why.matches("(?s).*ERR_NGROK_1\\d\\d\\b.*");
                status = badToken ? "ngrok did not accept the token. Copy it again and press Connect."
                        : "Could not connect: " + (why.length() > 160 ? why.substring(0, 160) : why);
                Log.w(EchoService.TAG, "internet link failed: " + e.getClass().getSimpleName());
                if (badToken) { drop(); return; }   // trying again cannot help
            }
            drop();
            if (open) EchoService.sleep(wait * 1000L);
        }
    }

    void close() {
        open = false;
        status = "Not connected.";
        new Thread(this::drop).start();
    }

    private synchronized void drop() {
        try { if (session != null) session.close(); } catch (Exception ignored) { }
        session = null;
    }
}
