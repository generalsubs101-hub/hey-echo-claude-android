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
 * If the user wants it, a quiet hour counts as well: a short look every 3 minutes finds out whether anybody is around, and after an
 * hour with nobody the camera stays on until somebody comes. Not at night, and not while the other phone is away.
 * The camera is off at all other times. Its pictures are compared in memory and never kept or sent.
 *
 * A phone that sleeps may ignore pings but still answers for its hardware address, so the network's own list of
 * neighbours (read through Shizuku) counts too. It also finds the phone when the router gave it another address.
 * A home with two Wi-Fi names knows the phone by two hardware addresses, so the user can give one address for each.
 */
class HomeWatch {
    private static final String TAG = "HeyEcho";
    static final long EVERY = 20_000, GONE = 15 * 60_000, SEARCH = 2 * 60_000, WAIT = 30 * 60_000,
            QUIET = 60 * 60_000, PEEK = 3 * 60_000, GLANCE = 12_000;

    private final EchoService service;
    private final Prefs prefs;
    private final Presence presence = new Presence(GONE);
    private volatile boolean closed;
    private long searched = -SEARCH;
    private Movement movement, quietLook;
    private final Quiet quiet = new Quiet();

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

    /** When to look after a quiet hour. Kept apart from Android so it can be tried on a computer. */
    static final class Quiet {
        static final int OFF = 0, GLANCE = 1, WATCH = 2;
        private long since = -1, glanced = -PEEK;

        /** Somebody is here: the hour starts again. */
        void somebody(long now) { since = now; }

        /** What the camera should do now. The night counts as quiet, so the first one up is greeted in the morning. */
        int next(boolean wanted, boolean away, boolean busy, int hour, long now) {
            if (since < 0 || !wanted || away || busy) since = now;   // away: coming home has its own greeting
            if (!wanted || away || busy || hour < 7 || hour >= 23) return OFF;
            if (now - since >= QUIET) return WATCH;
            if (now - glanced < PEEK) return OFF;
            glanced = now;
            return GLANCE;
        }
    }

    synchronized void close() {
        closed = true;
        stopQuiet();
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
                lookAfterQuiet();
            } catch (RuntimeException e) { Log.w(TAG, "welcome home", e); }
            EchoService.sleep(EVERY);
        }
    }

    /** Opens the camera until something moves, then starts the brief. Also the "Try it now" button. */
    synchronized void awaitMovement() {
        if (closed || movement != null) return;
        stopQuiet();   // one camera, one watcher
        Log.i(TAG, "welcome home: waiting for movement");
        movement = new Movement(service, WAIT, seen -> {
            stopWaiting();
            Log.i(TAG, "welcome home: " + (seen ? "movement" : "nobody came by"));
            if (seen) greet("home");
        });
        movement.start();
    }

    private void greet(String ask) {
        synchronized (this) { quiet.somebody(SystemClock.elapsedRealtime()); }
        if (closed || service.busy()) return;   // busy: the user already talks to Claude
        ClaudeUi ui = ClaudeUi.instance;
        if (ui != null) ui.connecting();
        service.wake(ask);
    }

    private synchronized void lookAfterQuiet() {
        if (closed || movement != null) return;
        int hour = java.time.LocalTime.now().getHour();
        int todo = quiet.next(prefs.quiet(), presence.away(), service.busy(), hour, SystemClock.elapsedRealtime());
        if (todo == Quiet.OFF && (service.busy() || presence.away() || !prefs.quiet() || hour < 7 || hour >= 23)) stopQuiet();
        if (todo == Quiet.OFF || quietLook != null) return;
        boolean watch = todo == Quiet.WATCH;
        if (watch) Log.i(TAG, "quiet hour over: waiting for somebody");
        Movement[] me = new Movement[1];
        me[0] = quietLook = new Movement(service, watch ? WAIT : GLANCE, seen -> {
            synchronized (this) {
                if (quietLook != me[0]) return;   // stopped in the meantime
                quietLook = null;
                if (!watch && (seen || !me[0].watched())) quiet.somebody(SystemClock.elapsedRealtime());
            }
            if (watch && seen) {
                Log.i(TAG, "quiet hour over: movement");
                greet("back");
            }
        });
        quietLook.start();
    }

    synchronized void stopQuiet() {
        if (quietLook != null) quietLook.close();
        quietLook = null;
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
        String before = prefs.homePhone(), idsBefore = prefs.homeId();
        String[] at = before.split(" "), ids = java.util.Arrays.copyOf(idsBefore.split(" "), at.length);
        boolean[] answers = new boolean[at.length];
        for (int i = 0; i < at.length; i++) answers[i] = ping(at[i]);
        boolean there = known(at, ids, answers, neighbours());
        if (!there && learned(ids) && SystemClock.elapsedRealtime() - searched >= SEARCH) {
            searched = SystemClock.elapsedRealtime();
            knock(wifi);
            EchoService.sleep(3000);
            there = known(at, ids, new boolean[at.length], neighbours());
        }
        String now = String.join(" ", at), idsNow = String.join(" ", ids);
        // Not when the user typed another address in the meantime.
        if ((!now.equals(before) || !idsNow.equals(idsBefore)) && prefs.homePhone().equals(before)) prefs.setHome(now, idsNow);
        return there;
    }

    private static boolean learned(String[] ids) {
        for (String id : ids) if (!id.equals("-")) return true;
        return false;
    }

    /**
     * Whether the phone is there under any of its addresses. Fills in a hardware address seen for the first time ("-" until then),
     * and the new address of one that moved.
     */
    static boolean known(String[] at, String[] ids, boolean[] answers, String list) {
        boolean there = false, sure = false;
        for (int i = 0; i < at.length; i++) sure |= answers[i] && ids[i] != null && !ids[i].isEmpty() && ids[i].equals(find(list, at[i], null));
        for (int i = 0; i < at.length; i++) {
            if (ids[i] == null || ids[i].isEmpty()) ids[i] = "-";
            String idAt = find(list, at[i], null);
            if (answers[i] && ids[i].equals("-")) {
                // Another address is known already: only believe this one is the same phone while that one is silent.
                if (idAt != null && !sure) ids[i] = idAt;
                there |= idAt == null || ids[i].equals(idAt);
            } else if (answers[i] && (idAt == null || idAt.equals(ids[i]))) there = true;   // else the router gave this address to something else
            else if (!ids[i].equals("-")) {
                String now = find(list, null, ids[i]);
                if (now == null) continue;
                at[i] = now;
                there = true;
            }
        }
        return there;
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
