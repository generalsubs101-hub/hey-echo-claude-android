package com.momen.heyecho;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.DisplayCutout;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.FrameLayout;

/**
 * The mascot on the full screen. The screen stays on, dim while it sleeps, and the camera eyes stay away while it shows.
 * A hidden button lies over the front camera: it leaves the mascot, and the eyes are back for a running call.
 */
public class MascotActivity extends Activity {
    /** On the screen now. */
    static volatile boolean visible;
    /** Claude used the phone during a call and something else came to the front: the mascot returns after the call. */
    static volatile boolean aside;
    /** The last of this app's own pages that was in front was this one, not the settings. */
    static volatile boolean last;

    private static MascotScreen shown;

    private MascotScreen screen;
    private View way;
    private boolean night;
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            int hour = java.time.LocalTime.now().getHour();
            if (night != (hour >= 23 || hour < 7)) bright(screen.mode());
            way.postDelayed(this, 60_000);
        }
    };

    static Intent open(Context c) {
        return new Intent(c, MascotActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        getWindow().setAttributes(p);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setDecorFitsSystemWindows(false);

        FrameLayout all = new FrameLayout(this);
        screen = new MascotScreen(this, true);
        shown = screen;
        all.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        way = new View(this);
        way.setContentDescription("Leave the mascot");
        way.setOnClickListener(v -> leave());
        all.addView(way, new FrameLayout.LayoutParams(px(72), px(72)));
        setContentView(all);
        all.setOnApplyWindowInsetsListener((v, in) -> { place(in.getDisplayCutout()); return in; });
        all.addOnLayoutChangeListener((v, l, t, r, bot, ol, ot, or, ob) -> {
            WindowInsets in = v.getRootWindowInsets();
            place(in == null ? null : in.getDisplayCutout());
        });

        screen.onChange(m -> bright(m));
        screen.onTalk(this::talk);
        screen.onMute(() -> { ClaudeUi ui = ClaudeUi.instance; if (ui != null) ui.toggleMute(); });
        screen.onPower(() -> MainActivity.turn(this, screen.mode() == MascotScreen.Mode.OFF));
    }

    private int px(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    /** Puts the hidden button over the camera hole, on whichever edge it is now; without a hole, at the top in the middle. */
    private void place(DisplayCutout cut) {
        View all = (View) way.getParent();
        int size = px(72), w = all.getWidth(), h = all.getHeight();
        if (w == 0) return;
        float x = w / 2f, y = 0;
        if (cut != null) for (Rect r : cut.getBoundingRects()) if (!r.isEmpty()) { x = r.exactCenterX(); y = r.exactCenterY(); break; }
        way.setTranslationX(Math.max(0, Math.min(w - size, x - size / 2f)));
        way.setTranslationY(Math.max(0, Math.min(h - size, y - size / 2f)));
    }

    /** The room is on the screen, so a picture of it can stand in for it while Claude's window opens. */
    static boolean living() { return visible && shown != null && shown.living(); }

    /** The room lives all day: gentle by day, faint in the hours it sleeps (the same hours as in docs/mascot/room). */
    private void bright(MascotScreen.Mode m) {
        int hour = java.time.LocalTime.now().getHour();
        night = hour >= 23 || hour < 7;
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = m == MascotScreen.Mode.ASLEEP ? (screen != null && screen.living() && !night ? 0.35f : 0.1f) : m == MascotScreen.Mode.OFF ? 0.04f
                : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(p);
    }

    private void talk() {
        EchoService s = EchoService.instance;
        ClaudeUi ui = ClaudeUi.instance;
        if (screen.mode() == MascotScreen.Mode.AWAKE) {
            if (ui != null) new Thread(ui::endCall, "HeyEchoEnd").start();
            else CallNotice.end();
        } else if (s != null && !s.busy()) {
            if (ui != null) ui.connecting();
            s.wake(false);
        }
    }

    private void leave() {
        aside = false;
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        aside = false;
        way.postDelayed(clock, 60_000);
        tell();
    }

    @Override
    protected void onResume() {
        super.onResume();
        last = true;
        hideBars();
    }

    /** Again once Claude's window is gone: hiding them in onResume is lost while another window still has the focus. */
    @Override
    public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has) hideBars();
    }

    private void hideBars() {
        WindowInsetsController bars = getWindow().getInsetsController();
        if (bars != null) {
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        visible = false;
        way.removeCallbacks(clock);
        tell();
    }

    @Override
    protected void onDestroy() {
        if (shown == screen) shown = null;
        screen.closeRoom();
        super.onDestroy();
    }

    private static void tell() {
        ClaudeUi ui = ClaudeUi.instance;
        if (ui != null) ui.mascotMoved();
    }
}
