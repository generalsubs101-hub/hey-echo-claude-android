package com.momen.heyecho;

import android.content.pm.PackageManager;
import android.util.Log;

import rikka.shizuku.Shizuku;

/** Runs commands with shell rights through Shizuku (optional: everything else works without it). */
public final class Shell {
    static final String TAG = "HeyEcho";

    private Shell() { }

    public static boolean ready() {
        try {
            return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean running() {
        try { return Shizuku.pingBinder(); } catch (Throwable t) { return false; }
    }

    public static void askPermission() {
        try {
            if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED)
                Shizuku.requestPermission(7);
        } catch (Throwable ignored) { }
    }

    /** Starts a shell process (Shizuku.newProcess is private in API 13, so it is reached by reflection). */
    public static Process start(String... cmd) throws Exception {
        java.lang.reflect.Method m = Shizuku.class.getDeclaredMethod(
                "newProcess", String[].class, String[].class, String.class);
        m.setAccessible(true);
        return (Process) m.invoke(null, cmd, null, null);
    }

    /** The app on screen, to return to it after a call opens; null for the home screen or if unknown. */
    static String frontApp() {
        if (!ready()) return null;
        try {
            String s = new String(start("sh", "-c", "dumpsys window | grep mCurrentFocus").getInputStream().readAllBytes());
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("u0 ([a-zA-Z0-9_.]+)/").matcher(s);
            String app = m.find() ? m.group(1) : null;
            return app == null || app.contains("launcher") || app.startsWith("com.anthropic.") ? null : app;
        } catch (Exception e) {
            return null;
        }
    }

    /** Runs a command and waits; true on exit code 0. */
    public static boolean run(String... cmd) {
        if (!ready()) return false;
        try {
            return start(cmd).waitFor() == 0;
        } catch (Exception e) {
            Log.e(TAG, "shell failed: " + String.join(" ", cmd), e);
            return false;
        }
    }
}
