package com.momen.heyecho;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.AssetManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.MediaRecorder;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Consumer;

/** Hears the wake phrase offline, opens a new Claude voice call, and greets once the call is live. */
public class EchoService extends Service {
    static final String TAG = "HeyEcho";
    static final int RATE = 16000;
    static final double MIN_CONF = 0.80;
    static final int HOTWORD = 1999;   // Google's own "Hey Google" listening, not a call
    static volatile EchoService instance;

    interface Vocabulary extends Library { int vosk_model_find_word(Pointer model, String word); }

    private volatile boolean running;
    private volatile boolean busy;        // a call or a photo owns the microphone
    private volatile boolean inCall;
    private volatile long callSince;      // when the call went live, 0 outside a call
    private volatile int eyesSession = -1;
    private volatile boolean reload;      // settings changed
    private volatile String tryPhrase;    // "Try it" in settings
    private volatile Consumer<Boolean> tryDone;
    private volatile Model model;
    private Thread worker;
    private PowerManager.WakeLock wakeLock;
    private Prefs prefs;
    private PhoneLink link;
    private Internet internet;
    private Keeper keeper;
    private HomeWatch home;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
        NotificationChannel quiet = new NotificationChannel("listening", "Listening", NotificationManager.IMPORTANCE_LOW);
        quiet.setShowBadge(false);   // always there, so it must not count as something unread on the app icon
        getSystemService(NotificationManager.class).createNotificationChannel(quiet);
        try {   // up to 1.5.3: counted on the icon, and Android does not let an existing channel stop doing that
            getSystemService(NotificationManager.class).deleteNotificationChannel("listen");
        } catch (SecurityException e) {
            Log.w(TAG, "old notification still showing, its channel goes next time");
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            front();
        } catch (RuntimeException e) {   // Android only lets a visible app start using the microphone
            Log.e(TAG, "cannot listen from the background, open the app", e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (worker == null) {
            running = true;
            worker = new Thread(this::loop, "HeyEchoListen");
            worker.start();
            controlChanged();
            keeper = new Keeper(this);
            welcomeChanged();
            StripWidget.paint(this);
        }
        return START_STICKY;
    }

    /** With the camera too if welcome home is on, which Android grants only while the app is visible. Without it, movement can be seen only while the mascot shows. */
    private void front() {
        if (prefs.welcome() && checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) try {
            startForeground(1, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE | ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
            return;
        } catch (RuntimeException e) { Log.w(TAG, "no camera from the background: " + e); }
        startForeground(1, notice(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
    }

    /** Starts or stops the watch for the user's other phone, after the switch or the address changed. */
    synchronized void welcomeChanged() {
        if (home != null) home.close();
        home = prefs.welcome() ? new HomeWatch(this, prefs) : null;
    }

    /** As if the other phone had just come back: the next movement opens the brief. */
    synchronized boolean tryWelcome() {
        if (home == null) return false;
        home.awaitMovement();
        return true;
    }

    private Notification notice() {
        return new Notification.Builder(this, "listening")
                .setSmallIcon(R.drawable.ic_echo)
                .setContentTitle("Hey Echo")
                .setContentText(prefs.wakeOn() ? "Listening for \"" + prefs.phrase() + "\"" : "Wake word is off")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE))
                .setOngoing(true)
                .build();
    }

    /** Opens or closes the door to phone control, after the switch or the key changed. */
    synchronized void controlChanged() {
        if (internet != null) { internet.close(); internet = null; }
        if (link != null) { link.close(); link = null; }
        if (!prefs.control()) return;
        link = new PhoneLink(prefs.key());
        if (!prefs.address().isEmpty() && !prefs.token().isEmpty()) internet = new Internet(prefs.token(), prefs.address());
    }

    void settingsChanged() {
        reload = true;
        getSystemService(NotificationManager.class).notify(1, notice());
        StripWidget.paint(this);
    }

    boolean busy() { return busy; }
    long callSince() { return callSince; }

    /** Listens 7 s for this phrase and reports whether it was heard clearly. */
    void tryPhrase(String phrase, Consumer<Boolean> done) {
        tryDone = done;
        tryPhrase = phrase;
        reload = true;
    }

    /** First word the offline model does not know, or null. Null too while the model is still loading. */
    String unknownWord(String phrase) {
        Model m = model;
        if (m == null) return null;
        Vocabulary v = Native.load("vosk", Vocabulary.class);
        for (String w : phrase.split(" ")) if (v.vosk_model_find_word(m.getPointer(), w) < 0) return w;
        return null;
    }

    // ------------------------------------------------------------ listening

    private void loop() {
        try {
            model = new Model(prepareModel());
        } catch (IOException e) {
            Log.e(TAG, "model load failed", e);
            stopSelf();
            return;
        }
        while (running) {
            if (busy || (!prefs.wakeOn() && tryPhrase == null)) { holdAwake(false); sleep(300); continue; }
            holdAwake(true);
            listen();
        }
        holdAwake(false);
        model.close();
    }

    private void listen() {
        reload = false;
        String trying = tryPhrase;
        String phrase = trying != null ? trying : prefs.phrase();
        long tryUntil = SystemClock.elapsedRealtime() + 7000;
        boolean heard = false;
        AudioRecord rec = null;
        try (WakeWord wake = new WakeWord(model, phrase, prefs.taught(phrase))) {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(RATE, AudioRecord.getMinBufferSize(RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)));
            rec.startRecording();
            Log.i(TAG, "listening for '" + phrase + "'");
            byte[] buf = new byte[RATE / 10 * 2];   // 100 ms
            while (running && !busy && !reload) {
                if (trying != null && SystemClock.elapsedRealtime() > tryUntil) break;
                int n = rec.read(buf, 0, buf.length);
                if (n <= 0) { Log.w(TAG, "mic read " + n); sleep(1000); break; }
                int kind = wake.hear(buf, n);
                if (kind == 0) continue;
                if (trying != null) {   // the user says it on purpose here: learn how it sounds in their voice
                    if (!wake.agreed && !wake.heardAs.isEmpty()) prefs.teach(phrase, wake.heardAs);
                    heard = wake.agreed || !wake.heardAs.isEmpty();
                    break;
                }
                if (!wake.agreed) continue;
                Log.i(TAG, "heard the wake phrase" + (kind == 2 ? " + eyes up" : ""));
                ClaudeUi ui = ClaudeUi.instance;
                if (ui != null) ui.connecting();
                wake(kind == 2);
            }
        } catch (SecurityException e) {
            Log.e(TAG, "no microphone permission", e);
            stopSelf();
            running = false;
        } catch (IOException | JSONException | RuntimeException e) {
            Log.e(TAG, "listen error", e);
            sleep(1000);
        } finally {
            if (rec != null) rec.release();
            if (trying != null) {
                tryPhrase = null;
                Consumer<Boolean> done = tryDone;
                if (done != null) done.accept(heard);
            }
        }
    }

    /** The phrase, near misses of it as decoys, and common words, so ordinary talk is not forced into it. */
    static String grammar(String phrase) {
        String[] words = phrase.split(" ");
        String rest = phrase.substring(words[0].length()).trim();
        Set<String> g = new LinkedHashSet<>();
        g.add(phrase);
        g.add(phrase + " eyes up");
        g.add("eyes up");
        g.add("hi " + rest);
        g.add("a " + rest);
        g.add(rest);
        for (String w : words) g.add(w);
        for (String w : ("eyes up look wise ice rise hey hi hello okay the a and i you it is what this that go yes no check call phone let get "
                + "can do there how are to").split(" ")) g.add(w);
        g.add("[unk]");
        return new JSONArray(g).toString();
    }

    /** 0 = not the phrase, 1 = the phrase alone, 2 = the phrase and "eyes up". Nothing else may be in the utterance:
     *  "eyes up" by itself does nothing outside a call (the user's choice). In a call Claude hears it. */
    static int match(JSONArray words, String phrase) {
        if (words == null) return 0;
        StringBuilder said = new StringBuilder();
        double conf = 1;
        for (int i = 0; i < words.length(); i++) {
            JSONObject w = words.optJSONObject(i);
            if (w.optString("word").equals("[unk]")) return 0;   // some other word was said with it
            said.append(said.length() > 0 ? " " : "").append(w.optString("word"));
            conf = Math.min(conf, w.optDouble("conf", 0));
        }
        if (conf < MIN_CONF) return 0;
        return said.toString().equals(phrase) ? 1 : said.toString().equals(phrase + " eyes up") ? 2 : 0;
    }

    /** Words the listener should know during a call. It has no "unmute": that is heard as "un mute" or "on mute". */
    static String callGrammar(String phrase) {
        JSONArray g;
        try { g = new JSONArray(grammar(phrase)); } catch (JSONException e) { throw new IllegalStateException(e); }
        for (String w : (phrase + " mute|" + phrase + " mute yourself|" + phrase + " go mute|" + phrase + " un mute|" + phrase + " un mute yourself|"
                + "mute|mute yourself|mute the mic|mute the microphone|mute your mic|un mute|un mute yourself|un mute the mic|"
                + "un|on|in|your|yourself|mic|microphone|music|move|minute|mode|cute|stop|please").split("\\|")) g.put(w);
        return g.toString();
    }

    static final int NOTHING = 0, PHRASE = 1, MUTE = 2, UNMUTE = 3;

    /**
     * What was asked during a call. With the wake phrase in front, "mute" and "unmute" are enough. Without it, mute needs
     * "yourself" or "the mic" after it. Unmute without it must be all that was said (so "I was on mute" does not
     * open the microphone), which is only known once the user pauses: finished = true.
     */
    static int callCommand(JSONArray words, String phrase, boolean finished) {
        if (words == null) return NOTHING;
        String[] want = phrase.split(" ");
        int got = 0, n = words.length();
        for (int i = 0; i < n; i++) {
            String t = word(words, i);
            boolean sure = words.optJSONObject(i).optDouble("conf", 0) >= MIN_CONF, called = got == want.length;
            if (sure && t.equals("mute")) {
                String before = word(words, i - 1), next = word(words, i + 1), then = word(words, i + 2);
                boolean un = before.equals("un") || before.equals("on");
                boolean self = next.equals("yourself") || ((next.equals("the") || next.equals("your")) && then.startsWith("mic"));
                if (called) return un ? UNMUTE : MUTE;
                if (!un && self) return MUTE;
                if (un && i == 1 && finished && (n == 2 || (self && n <= 5))) return UNMUTE;
            }
            if (called) continue;
            if (sure && t.equals(want[got])) got++;
            else got = sure && t.equals(want[0]) ? 1 : 0;
        }
        return got == want.length ? PHRASE : NOTHING;
    }

    /** Whether what was said changes the microphone. */
    private static boolean switches(int said, boolean muted, long sinceUnmute) {
        if (muted) return said == PHRASE || said == UNMUTE;
        // not muted: Claude hears the wake phrase itself. "Hey Echo, unmute yourself" opens at the phrase; its end is not "mute yourself"
        return said == MUTE && sinceUnmute > 1800;
    }

    private static String word(JSONArray words, int i) { return i < 0 || i >= words.length() ? "" : words.optJSONObject(i).optString("word"); }

    /** For trying recordings from adb: what each 16 kHz mono wav in the app's files folder would do in a call. */
    void tryRecordings() {
        java.io.File[] files = getExternalFilesDir(null).listFiles((d, f) -> f.endsWith(".wav"));
        if (files == null || model == null) return;
        java.util.Arrays.sort(files);
        for (boolean start : new boolean[]{false, true}) for (java.io.File f : files) try (Recognizer r = new Recognizer(model, RATE, callGrammar(prefs.phrase()))) {
            r.setWords(true);
            r.setPartialWords(true);
            byte[] all = java.nio.file.Files.readAllBytes(f.toPath()), pcm = java.util.Arrays.copyOf(all, all.length + RATE * 4);
            boolean muted = start;
            long unmutedAt = -10000;
            StringBuilder b = new StringBuilder();
            byte[] part = new byte[RATE / 15 * 2];
            for (int at = 44; at + part.length <= pcm.length; at += part.length) {
                System.arraycopy(pcm, at, part, 0, part.length);
                boolean fin = r.acceptWaveForm(part, part.length);
                JSONObject res = new JSONObject(fin ? r.getResult() : r.getPartialResult());
                int said = callCommand(res.optJSONArray(fin ? "result" : "partial_result"), prefs.phrase(), fin);
                long now = at / 2 * 1000L / RATE;
                if (!switches(said, muted, now - unmutedAt)) continue;
                muted = !muted;
                if (!muted) unmutedAt = now;
                b.append(muted ? " mic off" : " mic on");
                r.reset();
            }
            Log.i(TAG, "recording " + (start ? "off_" : "on_") + f.getName() + ":" + (b.length() == 0 ? " nothing" : b));
        } catch (IOException | JSONException e) { Log.w(TAG, "recording " + f.getName(), e); }
        for (java.io.File f : files) try (WakeWord wake = new WakeWord(model, prefs.phrase(), prefs.taught(prefs.phrase()))) {   // and as heard outside a call
            byte[] all = java.nio.file.Files.readAllBytes(f.toPath()), pcm = java.util.Arrays.copyOfRange(all, 44, all.length + RATE * 4);
            int kind = 0;
            for (int at = 0; at + 3200 <= pcm.length; at += 3200) {
                int k = wake.hear(java.util.Arrays.copyOfRange(pcm, at, at + 3200), 3200);
                if (wake.agreed) kind = Math.max(kind, k);
            }
            Log.i(TAG, "recording idle_" + f.getName() + ": " + (kind == 0 ? "nothing" : kind == 1 ? "starts a call" : "starts a call + eyes up"));
        } catch (IOException | JSONException e) { Log.w(TAG, "recording " + f.getName(), e); }
        Log.i(TAG, "recordings done");
    }

    static double loudness(byte[] pcm, int n) {
        double sum = 0;
        for (int i = 0; i + 1 < n; i += 2) { int v = (short) ((pcm[i] & 0xff) | pcm[i + 1] << 8); sum += v * v; }
        return Math.sqrt(sum / Math.max(1, n / 2));
    }

    /** Logs only the wake words themselves and how sure the listener was, to tune MIN_CONF. Other speech is never logged. */
    static void nearMiss(JSONObject res, String phrase) {
        JSONArray words = res.optJSONArray("result");
        if (words == null || !res.optString("text").contains(phrase.substring(phrase.lastIndexOf(' ') + 1))) return;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < words.length(); i++) {
            String w = words.optJSONObject(i).optString("word");
            b.append((" " + phrase + " ").contains(" " + w + " ") ? w : "*").append(' ')
                    .append(Math.round(100 * words.optJSONObject(i).optDouble("conf", 0))).append("%  ");
        }
        Log.i(TAG, "almost the wake phrase: " + b);
    }

    // ------------------------------------------------------------ the call

    void wake(boolean look) { wake(look ? "eyes" : null); }

    /** ask = the recording Claude starts with: eyes ("Photo or video?"), home (the welcome-home brief), back (the brief after a quiet hour), or null for the usual greeting. */
    synchronized void wake(String ask) {
        if (busy) return;
        busy = true;   // the listener lets go of the microphone
        new Thread(() -> {
            try {
                HomeWatch h = home;
                if (h != null) h.stopQuiet();   // Claude may need the camera in the call
                StripWidget.paint(this);
                call(ask);
            } finally {
                ClaudeUi ui = ClaudeUi.instance;
                callSince = 0;
                if (ui != null) {
                    ui.callEnded();   // also when no call came: the eyes go away
                    try { Hands.startWaiting(this, ui); } catch (RuntimeException e) { Log.e(TAG, "code session after the call", e); }
                    if (MascotActivity.aside && !MascotActivity.visible) ui.startActivity(MascotActivity.open(this));
                    MascotActivity.aside = false;
                }
                busy = false;
                StripWidget.paint(this);
            }
        }, "HeyEchoCall").start();
    }

    /** Presses the assistant key and waits for Claude to start listening. */
    private boolean openClaude(long waitMs) {
        if (!Shell.run("input", "keyevent", "219")) {
            Log.e(TAG, "Shizuku is off, cannot open Claude");
            if (Shell.running() || keeper == null || !keeper.check("wake phrase")) {
                alert("Shizuku is off", "Tap to open it and press Start.");
                return false;
            }
            for (int i = 0; i < 20 && !Shell.ready(); i++) sleep(100);
            if (!Shell.run("input", "keyevent", "219")) return false;
        }
        long until = SystemClock.elapsedRealtime() + waitMs;
        while (!someoneRecording() && SystemClock.elapsedRealtime() < until) sleep(50);
        return someoneRecording();
    }

    /** Opens the lock screen if the user allowed that. It locks again by the phone's own screen timeout (the user's choice). */
    boolean openPhone() { return new Unlocker(this).unlock(this, ClaudeUi.instance); }

    private boolean locked() { return getSystemService(KeyguardManager.class).isKeyguardLocked(); }

    @SuppressWarnings("deprecation")
    void screenOn() {
        getSystemService(PowerManager.class).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK
                | PowerManager.ACQUIRE_CAUSES_WAKEUP, "HeyEcho:screen").acquire(12000);
    }

    private void call(String ask) {
        for (int i = 0; i < 20 && someoneRecording(); i++) sleep(100);   // our own recorder closing
        ClaudeUi ui = ClaudeUi.instance;
        if (CallNotice.inCall()) {   // a call this app is not following, for example after an update: join it, don't open another
            Log.i(TAG, "a call is already running, joining it");
            if (ui != null) { ui.callStarted(); ui.setMuted(false); }
            follow();
            return;
        }
        boolean locked = locked() && !openPhone();
        Process request = ask != null || prefs.greet() ? startRequest(ask != null ? ask : "cue") : null;   // gets ready while Claude opens
        String openApp = Shell.frontApp();
        if (locked) screenOn();
        else if (ui != null) ui.coverOn();   // Claude opens behind a picture of the screen
        if (!openClaude(locked ? 5000 : 12000)) {
            if (!locked || !unlocked() || !openClaude(12000)) { Log.w(TAG, "the call never started, locked=" + locked); if (request != null) request.destroy(); return; }
            locked = false;
        }
        Log.i(TAG, "call is live, locked=" + locked);
        if (request != null) new Thread(() -> askSilently(request), "HeyEchoGreet").start();
        if (ui != null) {
            ui.callStarted();
            if (!locked) ui.hideClaude(openApp);   // on the lock screen there is no app to go back to
        }
        follow();
    }

    /** Stays with the call until it is over. */
    private void follow() {
        ClaudeUi ui = ClaudeUi.instance;
        inCall = true;
        callSince = SystemClock.elapsedRealtime();
        StripWidget.paint(this);
        Thread eyes = new Thread(this::followVoices, "HeyEchoEyes");
        eyes.start();
        int quiet = 0;
        boolean noticed = false;
        // Over = no recording, no call notification, no end button. Once the notification was there its going away is
        // a clear sign, so 0.2 s is enough; without it a pause in recording could fool us, so wait 3 s.
        while (running && quiet < (noticed && CallNotice.ready() ? 2 : 30)) {
            ui = ClaudeUi.instance;
            boolean notice = CallNotice.inCall();
            noticed |= notice;
            quiet = someoneRecording() || notice || (ui != null && ui.callOnScreen()) ? 0 : quiet + 1;
            sleep(100);
        }
        inCall = false;
        if (ui != null) ui.callEnded();   // first the goodbye, then the tidying up
        try { eyes.join(2000); } catch (InterruptedException ignored) { }
        Log.i(TAG, "call ended, listening again");
    }

    /**
     * The call has no text box and Claude waits for the user, so the request to greet is fed straight into the
     * microphone stream Claude hears (see Inject). Nothing is played out loud; Claude hears the user again once it has greeted.
     */
    Process startRequest(String recording) {
        try {
            int uid = getPackageManager().getPackageUid("com.anthropic.claude", 0);
            return Shell.start("sh", "-c", "CLASSPATH=" + getPackageCodePath() + " exec app_process / com.momen.heyecho.Inject " + uid + " " + recording);
        } catch (Exception e) {
            Log.e(TAG, "greeting not prepared", e);
            return null;
        }
    }

    /** Plays the prepared request as soon as Claude is listening. */
    void askSilently(Process p) {
        if (p == null) return;
        try {
            java.io.BufferedReader out = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream()));
            String line = out.readLine();
            if ("ready".equals(line)) {
                p.getOutputStream().write('\n');
                p.getOutputStream().flush();
                Log.i(TAG, "asking silently");
                line = out.readLine();
            }
            Log.i(TAG, "asked silently: " + line);
        } catch (Exception e) {
            Log.e(TAG, "greeting not asked", e);
        }
    }

    /**
     * During a call: lights the eyes while a voice is heard, and listens offline for the wake phrase, which unmutes,
     * and for the wake phrase with "mute", which mutes. Nothing is kept.
     * Android may give the microphone to one app only, so this stops at once if Claude goes deaf because of it.
     */
    private void followVoices() {
        AudioRecord rec = null;
        String phrase = prefs.phrase();
        try (Recognizer r = new Recognizer(model, RATE, callGrammar(phrase))) {
            r.setWords(true);
            r.setPartialWords(true);
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, RATE * 2);
            eyesSession = rec.getAudioSessionId();
            rec.startRecording();
            short[] buf = new short[RATE / 15];
            long unmutedAt = -10000;
            double floor = 200;   // how loud the room is when nobody talks
            while (running && inCall) {
                int n = rec.read(buf, 0, buf.length);
                if (n <= 0) break;
                for (AudioRecordingConfiguration c : getSystemService(AudioManager.class).getActiveRecordingConfigurations())
                    if (c.getClientAudioSessionId() != eyesSession && c.getClientAudioSource() != HOTWORD && c.isClientSilenced()) {
                        Log.w(TAG, "eyes would block Claude's microphone, stopped listening for them");
                        return;
                    }
                double sum = 0;
                for (int i = 0; i < n; i++) sum += buf[i] * buf[i];
                double loud = Math.sqrt(sum / n);
                floor = Math.max(30, Math.min(loud, floor * 1.01));
                ClaudeUi ui = ClaudeUi.instance;
                if (ui == null) continue;
                ui.setVoice(loud < floor * 3 ? 0 : (float) Math.min(1, 0.2 + loud / 4000));
                boolean fin = r.acceptWaveForm(buf, n);
                JSONObject res = new JSONObject(fin ? r.getResult() : r.getPartialResult());
                int said = callCommand(res.optJSONArray(fin ? "result" : "partial_result"), phrase, fin);
                boolean muted = ui.muted();
                if (!switches(said, muted, SystemClock.elapsedRealtime() - unmutedAt)) continue;
                boolean want = !muted;
                if (!want) unmutedAt = SystemClock.elapsedRealtime();
                Log.i(TAG, "heard " + (want ? "mute" : said == UNMUTE ? "unmute" : "the wake phrase") + " in a call, muted=" + muted);
                ui.setMuted(want);
                r.reset();
            }
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w(TAG, "eyes cannot hear", e);
        } finally {
            if (rec != null) rec.release();
            eyesSession = -1;
        }
    }

    /** True while another app records (our own recorder is closed whenever this is asked). */
    private boolean someoneRecording() {
        for (AudioRecordingConfiguration c : getSystemService(AudioManager.class).getActiveRecordingConfigurations())
            if (c.getClientAudioSource() != HOTWORD && c.getClientAudioSessionId() != eyesSession) return true;
        return false;
    }

    /** Turns the screen on and gives the user 10 s to unlock. */
    private boolean unlocked() {
        if (!locked() && getSystemService(PowerManager.class).isInteractive()) return true;
        screenOn();
        long until = SystemClock.elapsedRealtime() + 10000;
        while (locked() && SystemClock.elapsedRealtime() < until) sleep(200);
        if (locked()) return false;
        sleep(1000);   // let the unlock animation finish
        return true;
    }

    void clearAlert() { getSystemService(NotificationManager.class).cancel(2); }

    /** The task is not lost: tapping opens it filled in, for the user to check and send. */
    void codeSessionLeft(Intent open, String why) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("alert", "Problems", NotificationManager.IMPORTANCE_HIGH));
        int id = (int) (SystemClock.elapsedRealtime() / 100);
        nm.notify(id, new Notification.Builder(this, "alert").setSmallIcon(R.drawable.ic_echo)
                .setContentTitle("Code session not started").setContentText(why + " Tap to open it.").setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, id, open, PendingIntent.FLAG_IMMUTABLE)).build());
    }

    void alert(String title, String text) { alert(title, text, "moe.shizuku.privileged.api"); }

    void alert(String title, String text, String app) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("alert", "Problems", NotificationManager.IMPORTANCE_HIGH));
        Intent open = getPackageManager().getLaunchIntentForPackage(app);
        Notification.Builder b = new Notification.Builder(this, "alert").setSmallIcon(R.drawable.ic_echo)
                .setContentTitle(title).setContentText(text).setAutoCancel(true);
        if (open != null) b.setContentIntent(PendingIntent.getActivity(this, 1, open, PendingIntent.FLAG_IMMUTABLE));
        nm.notify(2, b.build());
    }

    // ------------------------------------------------------------ helpers

    private void holdAwake(boolean on) {
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HeyEcho:listen");
            wakeLock.setReferenceCounted(false);
        }
        if (on && !wakeLock.isHeld()) wakeLock.acquire();
        else if (!on && wakeLock.isHeld()) wakeLock.release();
    }

    /** Copies assets/model to files/model once (Vosk needs a real folder). */
    private String prepareModel() throws IOException {
        File dir = new File(getFilesDir(), "model");
        File marker = new File(dir, ".ready");
        if (!marker.exists()) {
            copyAssetDir(getAssets(), "model", dir);
            marker.createNewFile();
        }
        return dir.getAbsolutePath();
    }

    private static void copyAssetDir(AssetManager am, String path, File out) throws IOException {
        String[] list = am.list(path);
        if (list == null || list.length == 0) {
            out.getParentFile().mkdirs();
            try (InputStream in = am.open(path); OutputStream os = new FileOutputStream(out)) { in.transferTo(os); }
            return;
        }
        out.mkdirs();
        for (String name : list) copyAssetDir(am, path + "/" + name, new File(out, name));
    }

    static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) { }
    }

    @Override
    public void onDestroy() {
        running = false;
        instance = null;
        if (keeper != null) keeper.close();
        if (home != null) home.close();
        if (internet != null) internet.close();
        if (link != null) link.close();
        StripWidget.paint(this);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
