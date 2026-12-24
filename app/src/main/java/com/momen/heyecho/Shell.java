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

    /** True if the user has switched on Hey Echo's accessibility service, whether or not Android is running it now. */
    static boolean eyesAllowed(android.content.Context c) {
        String on = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_accessibility_services");
        return on != null && on.contains(c.getPackageName() + "/");
    }

    /**
     * Android sometimes leaves the accessibility service stopped although the user has it on (after an app update, or
     * a phone-testing tool). Taking it off the list and putting the same list back starts it again. Never adds it.
     */
    static boolean restartEyes(android.content.Context c) {
        if (ClaudeUi.instance != null || !eyesAllowed(c)) return false;
        return run("sh", "-c", "k=enabled_accessibility_services; a=$(settings get secure $k); case \"$a\" in *com.momen.heyecho/*) ;; *) exit 1;; esac; "
                + "r=$(echo \"$a\" | tr ':' '\\n' | grep -v '^com.momen.heyecho/' | tr '\\n' ':' | sed 's/:$//'); "
                + "if [ -n \"$r\" ]; then settings put secure $k \"$r\"; else settings delete secure $k; fi; "
                + "sleep 1; settings put secure $k \"$a\"; settings put secure accessibility_enabled 1");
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
