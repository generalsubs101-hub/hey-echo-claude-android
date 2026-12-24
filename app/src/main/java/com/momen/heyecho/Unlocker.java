package com.momen.heyecho;

import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Opens the lock screen with the PIN the user typed into this app, when they say the wake phrase. The user asked for this
 * without a second secret, knowing that anyone who says the phrase near the phone can open it.
 * The PIN is encrypted with a key that never leaves the phone's keystore, and is never logged, shown or sent.
 * One wrong PIN switches this off, so it can never lock the user out.
 */
final class Unlocker {
    private static final String TAG = "HeyEcho", KEY = "unlock";

    private final Context c;
    private final SharedPreferences p;

    Unlocker(Context c) { this.c = c; p = c.getSharedPreferences("unlock", Context.MODE_PRIVATE); }

    boolean on() { return p.getBoolean("on", false) && hasPin(); }
    void setOn(boolean v) { p.edit().putBoolean("on", v).commit(); }
    boolean hasPin() { return p.contains("pin"); }

    boolean save(String pin) {
        try {
            KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            g.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.ENCRYPT_MODE, g.generateKey());
            return p.edit().putString("iv", Base64.encodeToString(x.getIV(), Base64.NO_WRAP))
                    .putString("pin", Base64.encodeToString(x.doFinal(pin.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP))
                    .putBoolean("on", true).commit();
        } catch (Exception e) {
            Log.w(TAG, "the PIN could not be saved: " + e.getClass().getSimpleName());
            return false;
        }
    }

    void forget() {
        p.edit().clear().commit();
        try { KeyStore k = KeyStore.getInstance("AndroidKeyStore"); k.load(null); k.deleteEntry(KEY); } catch (Exception ignored) { }
    }

    private String pin() {
        try {
            KeyStore k = KeyStore.getInstance("AndroidKeyStore");
            k.load(null);
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.DECRYPT_MODE, (SecretKey) k.getKey(KEY, null),
                    new GCMParameterSpec(128, Base64.decode(p.getString("iv", ""), Base64.NO_WRAP)));
            return new String(x.doFinal(Base64.decode(p.getString("pin", ""), Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Log.w(TAG, "the PIN could not be read: " + e.getClass().getSimpleName());
            return null;
        }
    }

    private boolean locked() { return c.getSystemService(KeyguardManager.class).isKeyguardLocked(); }

    private boolean opened(int ms) {
        for (int t = 0; t < ms; t += 100) { if (!locked()) return true; EchoService.sleep(100); }
        return !locked();
    }

    /** Lights the screen and brings up the number pad. True if the pad is there. */
    boolean showPad(ClaudeUi ui) {
        Shell.run("wm", "dismiss-keyguard");
        for (int i = 0; i < 25 && locked(); i++, EchoService.sleep(100)) if (ui.pinPad()) { EchoService.sleep(200); return locked(); }
        return false;
    }

    /** True if the phone is open afterwards. Takes a second or two. */
    synchronized boolean unlock(EchoService s, ClaudeUi ui) {
        if (!locked() && c.getSystemService(PowerManager.class).isInteractive()) return true;
        if (!on() || ui == null || !Shell.ready()) return false;
        s.screenOn();
        EchoService.sleep(300);
        if (!locked()) return true;
        if (!showPad(ui)) {
            Log.w(TAG, "no number pad on the lock screen, open=" + !locked());
            return !locked();
        }
        String pin = pin();
        if (pin == null || !pin.matches("[0-9]{4,16}")) { off(s); return false; }
        setOn(false);   // stays off unless this try works: a wrong PIN is typed only once
        StringBuilder keys = new StringBuilder("input keyevent");
        for (int i = 0; i < 6; i++) keys.append(" 67");                       // clear anything half typed
        for (char d : pin.toCharArray()) keys.append(' ').append(d - '0' + 7);
        keys.append(" 66\n");
        try {
            Process sh = Shell.start("sh");
            sh.getOutputStream().write(keys.toString().getBytes(StandardCharsets.US_ASCII));
            sh.getOutputStream().close();
            sh.waitFor();
        } catch (Exception e) {
            Log.w(TAG, "the number pad could not be used: " + e.getClass().getSimpleName());
        }
        if (!opened(3000)) { off(s); return false; }
        setOn(true);
        Log.i(TAG, "opened the lock screen");
        EchoService.sleep(400);   // let the unlock animation finish
        return true;
    }

    private void off(EchoService s) {
        setOn(false);
        Log.w(TAG, "the PIN did not open the phone, automatic unlock is off");
        s.alert("Automatic unlock is off", "The saved PIN didn't open the phone. Type it again in Hey Echo.", c.getPackageName());
    }
}
