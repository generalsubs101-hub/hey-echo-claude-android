package com.momen.heyecho;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Looper;

import java.io.InputStream;

/**
 * Runs as a shell process (app_process, through Shizuku), not inside the app. Feeds the greeting request into
 * the microphone stream of one app only (Claude), so nothing is played out loud. The real microphone comes
 * back when it ends, also if this process dies.
 * Arguments: uid of the app to feed, name of the recording (cue or eyes). Prints "ready", waits for a line on stdin, plays, prints "done".
 *
 * Claude hears nothing until its microphone is linked to the call (0.5 to 2 s after it opens), and that moment differs from
 * call to call. Claude's app writes it to the system log, which the shell may read, so the request goes out exactly then.
 */
@SuppressLint({"PrivateApi", "BlockedPrivateApi", "SoonBlockedPrivateApi"})
public final class Inject {
    static final int RATE = 48000, MIX_ROLE_INJECTOR = 1, RULE_MATCH_UID = 4, LOOP_BACK = 2;

    /** A context that identifies itself as the shell app, which Android's audio service checks. */
    static Context shellContext() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Object thread = at.getMethod("systemMain").invoke(null);
        Context shell = new android.content.ContextWrapper((Context) at.getMethod("getSystemContext").invoke(thread)) {
            @Override public String getPackageName() { return "com.android.shell"; }
            @Override public String getOpPackageName() { return "com.android.shell"; }
            @Override public android.content.AttributionSource getAttributionSource() {
                return new android.content.AttributionSource.Builder(android.os.Process.myUid()).setPackageName("com.android.shell").build();
            }
            @Override public Context getApplicationContext() { return this; }
        };
        android.app.Application app = new android.app.Application();   // AudioTrack takes its identity from here
        java.lang.reflect.Field base = android.content.ContextWrapper.class.getDeclaredField("mBase"), first = at.getDeclaredField("mInitialApplication");
        base.setAccessible(true);
        first.setAccessible(true);
        base.set(app, shell);
        first.set(thread, app);
        return shell;
    }

    /** When Claude's app logged these moments (0 = not yet): microphone linked, reply started, reply over. */
    private static volatile long linked, replied, over;
    private static Process log;

    private static void watchClaude() {
        try {
            log = new ProcessBuilder("logcat", "-v", "raw", "-T", "1", "-s", "voiceclient").start();
            Process p = log;
            Thread t = new Thread(() -> {
                try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()))) {
                    for (String l; (l = in.readLine()) != null; ) {
                        long now = System.nanoTime() / 1000000;
                        if (linked == 0 && l.contains("switch to connection") && l.endsWith("made")) linked = now;
                        else if (linked > 0 && replied == 0 && l.contains("reply announced")) replied = now;
                        else if (replied > 0 && over == 0 && l.contains("event taken kind=4 ")) over = now;
                    }
                } catch (java.io.IOException ignored) { }
            });
            t.setDaemon(true);
            t.start();
        } catch (java.io.IOException e) { System.err.println("no log: " + e); }   // then the fixed waits below apply
    }

    /** Silence for Claude until the moment is reached or the time is up. */
    private static void silence(AudioTrack t, int ms, java.util.function.BooleanSupplier until) {
        byte[] quiet = new byte[RATE * 2 / 20];   // 50 ms
        for (int i = 0; i < ms / 50 && !until.getAsBoolean(); i++) t.write(quiet, 0, quiet.length);
    }

    public static void main(String[] a) throws Exception {
        int uid = Integer.parseInt(a[0]);
        String result = "nothing asked";
        Thread limit = new Thread(() -> {
            try { Thread.sleep(45000); }   // it starts before the call opens, which can include unlocking
            catch (InterruptedException ignored) { }
            System.out.println("timeout");
            if (log != null) log.destroy();
            Runtime.getRuntime().halt(2);   // never keep the user's microphone away from Claude
        });
        limit.setDaemon(true);
        limit.start();

        watchClaude();
        Looper.prepareMainLooper();
        Context ctx = shellContext();

        Class<?> ruleB = Class.forName("android.media.audiopolicy.AudioMixingRule$Builder");
        Object rb = ruleB.getConstructor().newInstance();
        ruleB.getMethod("setTargetMixRole", int.class).invoke(rb, MIX_ROLE_INJECTOR);
        ruleB.getMethod("addMixRule", int.class, Object.class).invoke(rb, RULE_MATCH_UID, uid);
        Object rule = ruleB.getMethod("build").invoke(rb);

        Class<?> mixC = Class.forName("android.media.audiopolicy.AudioMix"), mixB = Class.forName("android.media.audiopolicy.AudioMix$Builder");
        Object mb = mixB.getConstructor(rule.getClass()).newInstance(rule);
        mixB.getMethod("setFormat", AudioFormat.class).invoke(mb, new AudioFormat.Builder().setSampleRate(RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build());
        mixB.getMethod("setRouteFlags", int.class).invoke(mb, LOOP_BACK);
        Object mix = mixB.getMethod("build").invoke(mb);

        Class<?> polC = Class.forName("android.media.audiopolicy.AudioPolicy"), polB = Class.forName("android.media.audiopolicy.AudioPolicy$Builder");
        Object pb = polB.getConstructor(Context.class).newInstance(ctx);
        polB.getMethod("addMix", mixC).invoke(pb, mix);
        Object policy = polB.getMethod("build").invoke(pb);

        AudioManager am = (AudioManager) AudioManager.class.getConstructor(Context.class).newInstance(ctx);
        int r = (int) AudioManager.class.getMethod("registerAudioPolicy", polC).invoke(am, policy);
        if (r != 0) { System.out.println("refused " + r); Runtime.getRuntime().halt(1); }
        try {
            AudioTrack t = (AudioTrack) polC.getMethod("createAudioTrackSource", mixC).invoke(policy, mix);
            byte[] pcm;
            try (InputStream in = Inject.class.getClassLoader().getResourceAsStream("assets/" + (a.length > 1 ? a[1] : "cue") + ".pcm")) { pcm = in.readAllBytes(); }
            t.play();
            System.out.println("ready");
            if (System.in.read() < 0) throw new IllegalStateException("not needed");   // the call never opened (the policy is removed below)
            long go = System.nanoTime() / 1000000;
            for (int i = 0; i < 300 && linked == 0; i++) Thread.sleep(10);   // at most 3 s
            // Asked once only: in some calls Claude's app does not log its reply, and asking again then made it greet twice.
            t.write(pcm, 0, pcm.length);
            silence(t, 4000, () -> replied > 0);
            if (replied > 0) silence(t, 5000, () -> over > 0);   // Claude greets now and must not hear itself and answer
            result = "done, microphone linked " + (linked - go) + " ms, greeting " + (replied > 0 ? (replied - go) + " ms after the call opened" : "not logged by Claude");
            t.stop();
            Thread.sleep(200);
            t.release();
        } catch (Throwable e) {
            System.out.println("failed " + e);
        } finally {
            AudioManager.class.getMethod("unregisterAudioPolicy", polC).invoke(am, policy);
        }
        if (log != null) log.destroy();
        System.out.println(result);
        Runtime.getRuntime().halt(0);
    }
}
