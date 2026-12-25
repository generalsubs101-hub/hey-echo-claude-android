package com.momen.heyecho;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Settings, kept on the phone. Same choices as the laptop's settings window. */
final class Prefs {
    private static final Set<String> RESERVED = new HashSet<>(Arrays.asList("thank", "thanks", "goodbye", "bye", "eyes", "up"));
    private static final Set<String> COMMON = new HashSet<>(Arrays.asList(("hey hi hello okay the a and i you it is what "
            + "this that go yes no check call phone let get can do there guys everyone sir man please now here we my me "
            + "so to of in on").split(" ")));

    private final SharedPreferences p;

    Prefs(Context c) { p = c.getSharedPreferences("echo", Context.MODE_PRIVATE); }

    boolean wakeOn() { return p.getBoolean("wake_on", true); }
    String phrase() { return p.getString("phrase", "hey echo"); }
    boolean greet() { return p.getBoolean("greet", true); }
    void setGreet(boolean v) { p.edit().putBoolean("greet", v).apply(); }
    boolean control() { return p.getBoolean("control", false); }
    void setControl(boolean v) { p.edit().putBoolean("control", v).apply(); }

    /** On: a spoken yes before each send, post, call or delete. Off: having asked for it is enough. */
    boolean askFirst() { return p.getBoolean("ask_first", false); }
    void setAskFirst(boolean v) { p.edit().putBoolean("ask_first", v).apply(); }

    /**
     * Welcome home: the addresses of the user's other phone on the home Wi-Fi, separated by spaces, and in the same order its hardware
     * address there once it was seen, or "-". More than one, because Android shows another hardware address to each Wi-Fi name.
     */
    boolean welcome() { return p.getBoolean("welcome", false) && !homePhone().isEmpty(); }
    void setWelcome(boolean v) { p.edit().putBoolean("welcome", v).apply(); }
    /** Also greet after an hour without anybody in front of the phone. */
    boolean quiet() { return p.getBoolean("quiet", false); }
    void setQuiet(boolean v) { p.edit().putBoolean("quiet", v).apply(); }
    String homePhone() { return p.getString("home_phone", ""); }
    String homeId() { return p.getString("home_id", ""); }
    void setHome(String addresses, String ids) { p.edit().putString("home_phone", addresses).putString("home_id", ids).apply(); }
    /** The addresses the user typed. One that was there before keeps the hardware address learned for it. */
    void setHomePhone(String addresses) {
        java.util.List<String> old = java.util.Arrays.asList(homePhone().split(" "));
        String[] ids = homeId().split(" "), now = addresses.split(" ");
        for (int i = 0; i < now.length; i++) {
            int at = old.indexOf(now[i]);
            now[i] = at >= 0 && at < ids.length && !ids[at].isEmpty() ? ids[at] : "-";
        }
        setHome(addresses, String.join(" ", now));
    }

    /** The secret Claude needs to reach this phone; made on the phone the first time it is asked for. */
    synchronized String key() {
        String k = p.getString("key", "");
        return k.isEmpty() ? newKey() : k;
    }

    synchronized String newKey() {
        byte[] b = new byte[32];
        new java.security.SecureRandom().nextBytes(b);
        String k = android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING | android.util.Base64.NO_WRAP);
        p.edit().putString("key", k).commit();
        return k;
    }

    /** The user's own ngrok address (host only) and token, kept in this app's private storage. */
    String address() { return p.getString("address", ""); }
    String token() { return p.getString("token", ""); }
    void setInternet(String address, String token) {
        SharedPreferences.Editor e = p.edit().putString("address", address);
        if (!token.isEmpty()) e.putString("token", token);
        e.apply();
    }

    void setWakeOn(boolean v) { p.edit().putBoolean("wake_on", v).apply(); }
    void setPhrase(String v) { p.edit().putString("phrase", clean(v)).apply(); }

    /** Other ways the full dictionary writes this phrase when the user says it, learned from "Try it". */
    Set<String> taught(String phrase) { return new HashSet<>(p.getStringSet("sounds " + phrase, new HashSet<>())); }
    void teach(String phrase, String sound) {
        Set<String> s = taught(phrase);
        s.add(sound);
        p.edit().putStringSet("sounds " + phrase, s).apply();
    }

    /** Height of the status bar clock on this screen, last time it was seen (see ClaudeUi.camera). */
    float clockY(String screen) { return p.getFloat("clock " + screen, 0); }
    void setClockY(String screen, float y) { p.edit().putFloat("clock " + screen, y).apply(); }

    static String clean(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z' ]", " ").trim().replaceAll("\\s+", " ");
    }

    /** Why this phrase cannot be used, or null if it is fine (the vocabulary is checked separately). */
    static String problem(String typed) {
        if (!typed.matches("[A-Za-z' ,.!-]*")) return "Use English letters only.";
        String[] words = clean(typed).split(" ");
        if (words.length < 2 || words.length > 4) return "Use 2 to 4 words.";
        boolean common = true;
        for (String w : words) {
            if (RESERVED.contains(w)) return "\"" + w + "\" is already used for something else.";
            common &= COMMON.contains(w);
        }
        return common ? "Too common. Add a less ordinary word, like a name." : null;
    }
}
