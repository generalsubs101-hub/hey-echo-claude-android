package com.momen.heyecho;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * Hides Claude's window once a call runs, shows the camera eyes instead, and mutes or ends the call.
 * The names below are the ones in Claude's app; a Claude update may change them.
 */
public class ClaudeUi extends AccessibilityService {
    static final String TAG = "HeyEcho";
    static final String CLAUDE = "com.anthropic.claude";       // opens the call as the default assistant
    static final String CLAUDE_VOICE = "com.anthropic.aibo";   // Claude's separate voice app
    static final Pattern MIC = Pattern.compile("(?i)^microphone$");   // a switch: checked = Claude hears you
    static final Pattern EXPAND = Pattern.compile("(?i)^expand to full screen$");
    static final Pattern END = Pattern.compile("(?i)^(stop|end call|hang up|stop voice chat)$");
    static volatile ClaudeUi instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private FaceView face;
    private View muteSpot;
    private volatile boolean inCall, talking, switching;
    private volatile boolean hidden, mutedHidden;   // Claude's window is away, and what its switch last said
    private volatile long lastVoice, lastChange, lastShot;

    @Override
    protected void onServiceConnected() {
        instance = this;
        // After a restart this service comes back by itself; opening the app lets the listener use the microphone.
        if (EchoService.instance == null && new Prefs(this).wakeOn())
            startActivity(new Intent(this, MainActivity.class).putExtra("quiet", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    public boolean onUnbind(Intent i) {
        callEnded();
        instance = null;
        return super.onUnbind(i);
    }

    // ------------------------------------------------------------ the call

    /** The phrase was heard: show the eyes at once, while Claude is still opening. */
    void connecting() {
        new Thread(() -> { takeStill(); main.post(this::showFace); }, "HeyEchoStill").start();
    }

    void callStarted() {
        inCall = true;
        watchAllApps(new Prefs(this).control());
        main.post(this::showFace);
        update();
    }

    void callEnded() {
        boolean wave = inCall;
        inCall = false;
        coverOff();
        watchAllApps(false);
        hidden = false;
        mutedHidden = false;
        talking = false;
        main.post(() -> { if (wave) sayGoodbye(); else if (face != null && !face.leaving()) hideFace(); });
    }

    /** The eyes wink and slip into the camera. */
    void sayGoodbye() {
        if (face == null) return;
        FaceView leaving = face;
        leaving.goodbye();
        main.postDelayed(() -> { if (face == leaving) hideFace(); }, FaceView.GOODBYE_MS);
    }

    /** Only the goodbye, without a call, to look at it. */
    void tryGoodbye() { main.post(() -> { showFace(); main.postDelayed(this::sayGoodbye, 1000); }); }

    /** True while Claude's own end button is showing, so a pause in recording is not taken for a hang-up. */
    boolean callOnScreen() { return find(nodes(), END) != null; }

    /**
     * Claude's pop-up ends the call when it closes, but its full-screen call carries on in the background.
     * So: full screen first, then away, back to the app that was open. Returns false if the window was left showing.
     */
    boolean hideClaude(String backTo) {
        boolean pressed = false;
        for (int i = 0; i < 50; i++, EchoService.sleep(100)) {
            List<AccessibilityNodeInfo> all = nodes();
            AccessibilityNodeInfo expand = find(all, EXPAND);
            if (!pressed) { if (expand != null) pressed = press(expand); continue; }
            if (expand != null || find(all, END) == null) continue;
            EchoService.sleep(300);
            goBackTo(backTo);
            hidden = true;
            uncoverSoon(backTo);
            Log.i(TAG, "Claude hidden, call goes on");
            return true;
        }
        coverOff();
        Log.w(TAG, "could not hide Claude, pressed=" + pressed);
        return false;
    }

    void goBackTo(String app) {
        if (getPackageName().equals(app) && MascotActivity.last) {   // without the home screen in between, which would turn the phone upright
            startActivity(MascotActivity.open(this));
            return;
        }
        performGlobalAction(GLOBAL_ACTION_HOME);
        Intent back = app == null ? null : getPackageManager().getLaunchIntentForPackage(app);
        if (back != null) { EchoService.sleep(300); startActivity(back.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
    }

    /**
     * Presses the microphone in Claude's own window and goes straight back. Needed when music made Claude pause the call
     * ("Paused while another app is using audio"), because its notification button does not lift that, and when there
     * is no notification access.
     */
    private void setInWindow(boolean want) {
        String app = Shell.frontApp();
        Intent claude = getPackageManager().getLaunchIntentForPackage(CLAUDE);
        if (claude == null) return;
        boolean away = !CLAUDE.equals(app), done = false;
        int right = 0, sincePress = 20;   // turns of 50 ms
        if (away) {
            coverOn();
            startActivity(claude.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        }
        for (int i = 0; i < 60 && !done; i++) {
            AccessibilityNodeInfo mic = micSwitch();
            sincePress++;
            // Claude may also resume by itself when its window opens, so a press can undo that: look again, press again
            right = mic != null && mic.isChecked() != want ? right + 1 : 0;
            if (right >= 4) done = true;
            else if (mic != null && right == 0 && sincePress > 16 && i >= 4) { press(mic); sincePress = 0; }
            if (!done) EchoService.sleep(50);
        }
        if (done) mutedHidden = want;
        Log.i(TAG, "through Claude's window: muted=" + want + " done=" + done);
        if (away) { goBackTo(app); uncoverSoon(app); }
    }

    boolean muted() {
        if (CallNotice.inCall()) return CallNotice.muted();
        if (hidden) return mutedHidden;
        AccessibilityNodeInfo mic = micSwitch();
        return mic != null && !mic.isChecked();
    }

    /** The same without searching Claude's window, for a page that asks again and again. */
    /** A voice is heard in the call, the user's or Claude's. */
    boolean voiceNow() { return talking; }
    boolean mutedNow() { return CallNotice.inCall() ? CallNotice.muted() : hidden && mutedHidden; }

    void toggleMute() { setMuted(!muted()); }

    /** Mutes or unmutes, checks that Claude really did it, and tries the next way if not. */
    void setMuted(boolean want) {
        if (switching) return;
        switching = true;
        new Thread(() -> {
            try {
                if (hidden && !CallNotice.inCall()) { if (muted() != want) setInWindow(want); return; }
                if (!CallNotice.inCall()) {
                    AccessibilityNodeInfo mic = micSwitch();
                    if (mic != null && mic.isChecked() == want) press(mic);
                    became(want, 1000);
                } else if (want) {
                    CallNotice.pressMute();
                    became(true, 1500);
                } else {
                    CallNotice.pressUnmute();
                    if (!became(false, 600)) { setInWindow(false); became(false, 1000); }
                }
                Log.i(TAG, "asked for muted=" + want + ", Claude says muted=" + muted());
            } finally { switching = false; update(); }
        }, "HeyEchoMute").start();
    }

    private boolean became(boolean want, long waitMs) {
        long until = android.os.SystemClock.uptimeMillis() + waitMs;
        while (muted() != want && android.os.SystemClock.uptimeMillis() < until) EchoService.sleep(50);
        return muted() == want;
    }

    void endCall() {
        boolean ok = CallNotice.end();
        if (!ok) { AccessibilityNodeInfo b = find(nodes(), END); ok = b != null && press(b); }
        Log.i(TAG, "end call: " + ok);
    }

    /** Loudness of the voice heard now, 0..1; short pauses between words still count as talking. */
    void setVoice(float level) {
        long now = android.os.SystemClock.uptimeMillis();
        if (level > 0.05f) lastVoice = now;
        FaceView f = face;
        if (f != null) f.setLevel(level);
        boolean t = now - lastVoice < 700;
        if (t != talking) { talking = t; update(); }
    }

    void update() {
        main.post(() -> {
            if (face == null) return;
            FaceView.State s = !inCall ? FaceView.State.WORK : muted() ? FaceView.State.MUTED : talking ? FaceView.State.HEARING : FaceView.State.LISTEN;
            face.setState(s);
        });
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        lastChange = android.os.SystemClock.uptimeMillis();
        String app = String.valueOf(e.getPackageName());
        if (inCall && !CallNotice.inCall() && (app.equals(CLAUDE) || app.equals(CLAUDE_VOICE))) update();
    }

    @Override
    public void onInterrupt() { }

    // ------------------------------------------------------------ for Hands (phone control)

    boolean inCall() { return inCall; }
    long lastChange() { return lastChange; }

    /** Other apps are followed only while a call runs and phone control is on. */
    private void watchAllApps(boolean on) {
        AccessibilityServiceInfo i = getServiceInfo();
        if (i == null) return;
        i.packageNames = on ? null : new String[]{CLAUDE, CLAUDE_VOICE};
        setServiceInfo(i);
    }

    boolean gesture(GestureDescription g) {
        CountDownLatch done = new CountDownLatch(1);
        boolean[] ok = {false};
        main.post(() -> {
            if (!dispatchGesture(g, new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { ok[0] = true; done.countDown(); }
                @Override public void onCancelled(GestureDescription d) { done.countDown(); }
            }, null)) done.countDown();
        });
        try { done.await(5, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return ok[0];
    }

    /** The screen as a picture, or null if Android refuses (a protected screen). Android allows about three a second. */
    Bitmap grab() {
        long wait = lastShot + 400 - android.os.SystemClock.uptimeMillis();
        if (wait > 0) EchoService.sleep(wait);
        lastShot = android.os.SystemClock.uptimeMillis();
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Bitmap> got = new AtomicReference<>();
        takeScreenshot(Display.DEFAULT_DISPLAY, getMainExecutor(), new TakeScreenshotCallback() {
            @Override public void onSuccess(ScreenshotResult r) {
                try (HardwareBuffer hb = r.getHardwareBuffer()) {
                    Bitmap hw = Bitmap.wrapHardwareBuffer(hb, r.getColorSpace());
                    if (hw != null) got.set(hw.copy(Bitmap.Config.ARGB_8888, false));
                }
                done.countDown();
            }
            @Override public void onFailure(int code) { Log.w(TAG, "no screenshot, code " + code); done.countDown(); }
        });
        try { done.await(3, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        return got.get();
    }

    // ------------------------------------------------------------ a still picture of the screen, so Claude's window is never seen

    private volatile Bitmap still;
    private View cover;
    private volatile boolean mascot;   // the cover shows the mascot: a picture of its room, or the flat drawing awake

    /** Takes the picture and puts it up unseen, below the eyes. It stays in memory only and is dropped when the cover goes. */
    private synchronized void takeStill() {
        if (still != null || mascot) return;
        if (MascotActivity.visible) {
            boolean living = MascotActivity.living();   // the room stands still under Claude's window, so a picture of it fits without a jump
            mascot = true;
            if (living) still = grab();
            main.post(() -> addCover(View.INVISIBLE));
            return;
        }
        still = grab();
        if (still != null) main.post(() -> addCover(View.INVISIBLE));
    }

    private void addCover(int visibility) {
        Bitmap b = still;
        if (b == null && !mascot) return;
        if (cover == null) {
            WindowManager.LayoutParams lp;
            if (b == null) {
                cover = new MascotScreen(this, false);
                lp = overlay(-1, -1, 0, 0, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED;   // Claude's upright window must not turn it
            } else {
                ImageView picture = new ImageView(this);
                picture.setScaleType(ImageView.ScaleType.FIT_XY);
                picture.setImageBitmap(b);
                cover = picture;
                lp = overlay(b.getWidth(), b.getHeight(), 0, 0, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
                if (mascot) lp.screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LOCKED;
            }
            // touches pass through: Android hides windows from this service when something touchable lies over them
            getSystemService(WindowManager.class).addView(cover, lp);
            main.postDelayed(dropCover, 9000);   // never leave a frozen picture on the screen
        }
        cover.setVisibility(visibility);
    }

    private final Runnable dropCover = () -> {
        if (cover != null) getSystemService(WindowManager.class).removeView(cover);
        cover = null;
        still = null;
        mascot = false;
        eyesOrMascot();
    };

    /** Shows the picture; returns once it is on the screen. */
    void coverOn() {
        takeStill();
        main.post(() -> addCover(View.VISIBLE));
        EchoService.sleep(60);
    }

    void coverOff() { main.removeCallbacks(dropCover); main.post(dropCover); }

    /** Takes the picture away once the home screen, or the app that was open, has finished opening. */
    void uncoverSoon(String app) { main.removeCallbacks(dropCover); main.postDelayed(dropCover, app == null ? 550 : 800); }

    // ------------------------------------------------------------ the camera eyes

    /** The mascot page came or went. */
    void mascotMoved() { main.post(this::eyesOrMascot); }

    /** One of the two shows a call, never both. */
    private void eyesOrMascot() {
        if (MascotActivity.visible || mascot) hideFace();
        else if (inCall) showFace();
    }

    private void showFace() {
        if (MascotActivity.visible || mascot) return;
        if (face != null && face.leaving()) hideFace();   // a new call during the goodbye
        if (face != null) return;
        WindowManager wm = getSystemService(WindowManager.class);
        float dp = getResources().getDisplayMetrics().density;
        float[] cam = camera(wm, dp);
        int w = (int) (150 * dp), h = (int) (90 * dp), s = (int) (44 * dp);
        face = new FaceView(this);
        face.setCamera(w / 2f, h / 2f, cam[2]);
        wm.addView(face, overlay(w, h, cam[0] - w / 2f, cam[1] - h / 2f, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE));

        // finger-sized invisible spot over the camera: double tap = mute / unmute
        muteSpot = new View(this);
        muteSpot.setContentDescription("Hey Echo microphone. Double tap to mute or unmute");
        GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { toggleMute(); return true; }
        });
        muteSpot.setOnTouchListener((v, e) -> gd.onTouchEvent(e));
        wm.addView(muteSpot, overlay(s, s, cam[0] - s / 2f, Math.max(0, cam[1] - s / 2f), 0));
        update();
    }

    private void hideFace() {
        if (face == null) return;
        WindowManager wm = getSystemService(WindowManager.class);
        wm.removeView(face);
        wm.removeView(muteSpot);
        face = null;
        muteSpot = null;
    }

    private static WindowManager.LayoutParams overlay(int w, int h, float x, float y, int flags) {
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, (int) x, (int) y,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED | flags, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return lp;
    }

    /**
     * Camera centre + radius in screen pixels, or a top-centre guess. Phones report the camera hole as a box that starts at the
     * screen's top edge: its sides are exact, but the hole can be anywhere in its height. Phones line up their status bar
     * with the hole, so the clock tells how high it is.
     */
    private float[] camera(WindowManager wm, float dp) {
        WindowMetrics m = wm.getMaximumWindowMetrics();
        Rect b = m.getBounds();
        DisplayCutout dc = m.getWindowInsets().getDisplayCutout();
        if (dc != null) for (Rect r : dc.getBoundingRects())
            if (r.top <= 2 && r.width() > 0 && r.width() < b.width() / 3) {
                float radius = Math.min(r.width(), r.height()) / 2f, y = r.exactCenterY(), clock = clockY(r);
                Prefs prefs = new Prefs(this);
                String phone = r.toShortString();
                if (clock > 0) prefs.setClockY(phone, clock); else clock = prefs.clockY(phone);   // hidden in full-screen apps
                if (clock > 0 && Math.abs(clock - y) > 2 * dp) y = Math.max(r.top + radius, Math.min(r.bottom - radius, clock));
                Log.i(EchoService.TAG, "camera hole box " + phone + ", clock at " + clock + ", ring at " + y);
                return new float[]{r.exactCenterX(), y, radius};
            }
        return new float[]{b.width() / 2f, 14 * dp, 6 * dp};
    }

    /** Middle of the status bar clock if it is on screen beside the camera hole, else 0. */
    private float clockY(Rect hole) {
        try {
            for (AccessibilityWindowInfo w : getWindows()) {
                AccessibilityNodeInfo root = w.getType() == AccessibilityWindowInfo.TYPE_SYSTEM ? w.getRoot() : null;
                if (root == null) continue;
                for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/clock")) {
                    Rect c = new Rect();
                    n.getBoundsInScreen(c);
                    if (n.isVisibleToUser() && c.height() > 0 && c.exactCenterY() < hole.bottom) return c.exactCenterY();
                }
            }
        } catch (RuntimeException e) { Log.w(EchoService.TAG, "status bar clock not read", e); }
        return 0;
    }

    // ------------------------------------------------------------ Shizuku

    static final String SHIZUKU = "moe.shizuku.privileged.api";

    /** Opens Shizuku, presses Start on its wireless card, waits until it runs and returns to the open app. */
    boolean startShizuku() {
        AccessibilityNodeInfo front = getRootInActiveWindow();
        String app = front == null || front.getPackageName() == null ? null : front.getPackageName().toString();
        if (app != null && (app.contains("launcher") || app.equals(SHIZUKU) || app.equals("com.android.systemui"))) app = null;
        Intent open = getPackageManager().getLaunchIntentForPackage(SHIZUKU);
        if (open == null) return false;
        boolean pressed = false;
        // Shizuku tells an app that it runs only when that app next comes to the front, so show this one for an instant.
        // Done first as well: it may be running already.
        showMyself();
        if (!runsWithin(1500)) {
            startActivity(open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
            for (int i = 0; i < 50 && !pressed; i++, EchoService.sleep(100)) {
                AccessibilityNodeInfo start = shizukuStart();
                pressed = start != null && press(start);
            }
            if (!pressed) Log.w(TAG, "Shizuku's Start button was not found");
            // turning on wireless debugging can take a few seconds
            for (int i = 0; pressed && i < 5; i++) { if (runsWithin(1700)) break; showMyself(); if (runsWithin(1000)) break; }
        }
        boolean ok = Shell.running();
        goBackTo(app);
        return ok;
    }

    private void showMyself() {
        startActivity(new Intent(this, MainActivity.class).putExtra("quiet", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    private static boolean runsWithin(long ms) {
        for (long until = android.os.SystemClock.uptimeMillis() + ms; android.os.SystemClock.uptimeMillis() < until; EchoService.sleep(50))
            if (Shell.running()) return true;
        return Shell.running();
    }

    /** The first Start button below the "wireless" title: the other cards start it with root or a computer. */
    private AccessibilityNodeInfo shizukuStart() {
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !SHIZUKU.contentEquals(String.valueOf(root.getPackageName()))) continue;
            List<AccessibilityNodeInfo> all = new ArrayList<>();
            walk(root, all);
            boolean card = false;
            for (AccessibilityNodeInfo n : all) {
                String t = String.valueOf(n.getText()).trim();
                if (t.toLowerCase(java.util.Locale.ROOT).contains("wireless debugging")) card = true;
                else if (card && t.equalsIgnoreCase("start")) return n;
            }
        }
        return null;
    }

    // ------------------------------------------------------------ Claude's screen

    List<AccessibilityNodeInfo> nodes() {
        List<AccessibilityNodeInfo> out = new ArrayList<>();
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || root.getPackageName() == null) continue;
            String pkg = root.getPackageName().toString();
            if (pkg.equals(CLAUDE) || pkg.equals(CLAUDE_VOICE)) walk(root, out);
        }
        return out;
    }

    private static void walk(AccessibilityNodeInfo n, List<AccessibilityNodeInfo> out) {
        if (n == null || out.size() > 800) return;
        out.add(n);
        for (int i = 0; i < n.getChildCount(); i++) walk(n.getChild(i), out);
    }

    static AccessibilityNodeInfo find(List<AccessibilityNodeInfo> all, Pattern p) {
        for (AccessibilityNodeInfo n : all)
            if (n.getContentDescription() != null && p.matcher(n.getContentDescription()).matches()) return n;
        return null;
    }

    private AccessibilityNodeInfo micSwitch() {
        for (AccessibilityNodeInfo n : nodes())
            if (n.isCheckable() && n.getContentDescription() != null && MIC.matcher(n.getContentDescription()).matches()) return n;
        return null;
    }

    static boolean press(AccessibilityNodeInfo n) {
        for (; n != null; n = n.getParent())
            if (n.isClickable()) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
        return false;
    }

    /** True while the lock screen shows its PIN field. */
    boolean pinPad() {
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo root = w.getRoot();
            if (root == null || !"com.android.systemui".contentEquals(String.valueOf(root.getPackageName()))) continue;
            for (AccessibilityNodeInfo n : root.findAccessibilityNodeInfosByViewId("com.android.systemui:id/pinEntry"))
                if (n.isVisibleToUser()) return true;
        }
        return false;
    }

    /** Logs button names on Claude's screen (names of controls only, never conversation text). */
    void dump() {
        for (AccessibilityNodeInfo n : nodes())
            if (n.isClickable() && n.getContentDescription() != null && n.getContentDescription().length() < 40)
                Log.i(TAG, "ui " + n.getContentDescription() + " state=" + n.getStateDescription());
    }
}
