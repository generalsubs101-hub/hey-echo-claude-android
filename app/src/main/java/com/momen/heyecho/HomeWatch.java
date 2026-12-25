package com.momen.heyecho;

import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.SystemClock;
import android.util.Log;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;

/**
 * Welcome home, for a phone that always stays there. Looks every 20 s whether the user's other phone is on this Wi-Fi.
 * Once it was gone for 15 minutes and is back, the front camera waits for movement, and then a call opens with a short brief.
 * The camera is off at all other times. Its pictures are compared in memory and never kept or sent.
 *
 * A phone that sleeps may ignore pings but still answers for its hardware address, so the network's own list of
 * neighbours (read through Shizuku) counts too. It also finds the phone when the router gave it another address.
 */
class HomeWatch {
    private static final String TAG = "HeyEcho";
    static final long EVERY = 20_000, GONE = 15 * 60_000, SEARCH = 2 * 60_000, WAIT = 30 * 60_000;

    private final EchoService service;
    private final Prefs prefs;
    private final Presence presence = new Presence(GONE);
    private volatile boolean closed;
    private long searched = -SEARCH;
    private Movement movement;

    HomeWatch(EchoService s, Prefs p) {
        service = s;
        prefs = p;
        new Thread(this::loop, "HeyEchoHome").start();
    }

    /** Remembers when the phone was last there. Kept apart from Android so it can be tried on a computer. */
    static final class Presence {
        private final long gone;
        private long last = -1;
        private boolean away;

        Presence(long gone) { this.gone = gone; }

        /** True at the moment the phone is back. While this phone has no Wi-Fi itself it knows nothing, and the clock stands still. */
        boolean look(boolean online, boolean there, long now) {
            if (last < 0 || (!online && !away)) last = now;
            if (!online) return false;
            if (there) {
                boolean back = away;
                away = false;
                last = now;
                return back;
            }
            if (now - last >= gone) away = true;
            return false;
        }

        boolean away() { return away; }
    }

    synchronized void close() {
        closed = true;
        if (movement != null) movement.close();
        movement = null;
    }

    private void loop() {
        boolean was = false;
        while (!closed) {
            try {
                Network wifi = wifi();
                boolean back = presence.look(wifi != null, wifi != null && there(wifi), SystemClock.elapsedRealtime());
                if (presence.away() != was) {
                    was = presence.away();
                    Log.i(TAG, "welcome home: the other phone " + (was ? "left" : "is back"));
                    if (was) stopWaiting();   // left again before anybody walked by
                }
                if (back) awaitMovement();
            } catch (RuntimeException e) { Log.w(TAG, "welcome home", e); }
            EchoService.sleep(EVERY);
        }
    }

    /** Opens the camera until something moves, then starts the brief. Also the "Try it now" button. */
    synchronized void awaitMovement() {
        if (closed || movement != null) return;
        Log.i(TAG, "welcome home: waiting for movement");
        movement = new Movement(service, WAIT, seen -> {
            stopWaiting();
            Log.i(TAG, "welcome home: " + (seen ? "movement" : "nobody came by"));
            if (!seen || closed || service.busy()) return;   // busy: the user already talks to Claude
            ClaudeUi ui = ClaudeUi.instance;
            if (ui != null) ui.connecting();
            service.wake("home");
        });
        movement.start();
    }

    private synchronized void stopWaiting() {
        if (movement != null) movement.close();
        movement = null;
    }

    // ------------------------------------------------------------ is the phone there

    private Network wifi() {
        ConnectivityManager cm = service.getSystemService(ConnectivityManager.class);
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return n;
        }
        return null;
    }

    private boolean there(Network wifi) {
        String at = prefs.homePhone(), id = prefs.homeId();
        boolean answers = ping(at);
        String list = neighbours();
        String idAt = find(list, at, null);
        if (answers) {
            if (id.isEmpty()) { if (idAt != null) prefs.setHomeId(idAt); return true; }
            if (idAt == null || idAt.equals(id)) return true;   // else the router gave this address to something else
        }
        if (id.isEmpty() || list.isEmpty()) return false;
        String now = find(list, null, id);
        if (now == null && SystemClock.elapsedRealtime() - searched >= SEARCH) {
            searched = SystemClock.elapsedRealtime();
            knock(wifi);
            EchoService.sleep(3000);
            now = find(neighbours(), null, id);
        }
        if (now == null) return false;
        if (!now.equals(at)) prefs.moveHomePhone(now);
        return true;
    }

    /** In Android's list of neighbours: the hardware address at this address, or the address where this hardware address answered just now. */
    static String find(String list, String address, String id) {
        for (String line : list.split("\n")) {
            String[] w = line.trim().split("\\s+");
            int hw = java.util.Arrays.asList(w).indexOf("lladdr") + 1;
            if (hw == 0 || hw >= w.length || !w[0].matches("[0-9.]+")) continue;
            if (address != null && w[0].equals(address)) return w[hw];
            if (id != null && w[hw].equals(id) && w[w.length - 1].equals("REACHABLE")) return w[0];
        }
        return null;
    }

    private static boolean ping(String address) {
        try {
            Process p = new ProcessBuilder("/system/bin/ping", "-c", "2", "-W", "2", address).redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (java.io.IOException | InterruptedException e) { return false; }
    }

    private static String neighbours() {
        if (!Shell.ready()) return "";
        try { return new String(Shell.start("ip", "neigh", "show").getInputStream().readAllBytes()); }
        catch (Exception e) { return ""; }
    }

    /** One empty packet to each address of the home network, so that every device in it has to say it is there. */
    private void knock(Network wifi) {
        LinkProperties lp = service.getSystemService(ConnectivityManager.class).getLinkProperties(wifi);
        if (lp == null) return;
        for (LinkAddress a : lp.getLinkAddresses()) {
            if (!(a.getAddress() instanceof Inet4Address) || !a.getAddress().isSiteLocalAddress()) continue;
            try (DatagramSocket s = new DatagramSocket()) {
                wifi.bindSocket(s);
                byte[] to = a.getAddress().getAddress();
                for (int i = 1; i < 255; i++) {
                    to[3] = (byte) i;
                    try { s.send(new DatagramPacket(new byte[0], 0, InetAddress.getByAddress(to), 9)); } catch (java.io.IOException ignored) { }
                    if (i % 32 == 0) EchoService.sleep(50);
                }
            } catch (java.io.IOException e) { Log.w(TAG, "welcome home: could not search", e); }
            return;
        }
    }
}
