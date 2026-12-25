package com.momen.heyecho;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;

/**
 * The mascot filling the screen: asleep while it waits for the wake phrase, awake during a call, grey when Hey Echo is off.
 * Three keys: Talk or End, Mute, and On/Off. Below the picture when the phone is upright, beside it when it lies on its side.
 * Shown by MascotActivity, and by ClaudeUi over Claude's window while a call opens. Drawn by docs/mascot/make.py.
 */
class MascotScreen extends ViewGroup {
    enum Mode { OFF, ASLEEP, CALLING, AWAKE }

    interface Listener { void changed(Mode m); }

    private static final int W = 56, H = 48, FADE_MS = 400;
    private static final int[] ASLEEP = {R.drawable.mascot_asleep_0, R.drawable.mascot_asleep_1, R.drawable.mascot_asleep_2, R.drawable.mascot_asleep_3},
            AWAKE = {R.drawable.mascot_awake_0, R.drawable.mascot_awake_1, R.drawable.mascot_awake_2, R.drawable.mascot_awake_3,
                    R.drawable.mascot_awake_4, R.drawable.mascot_awake_5, R.drawable.mascot_awake_6, R.drawable.mascot_awake_7};
    private static final int DAY = 0xFFF6EDDD, NIGHT = 0xFF17151C, DARK = 0xFF0E0D10;

    private final Bitmap off;
    private final Bitmap[] asleep, awake;
    private final Paint pixels = new Paint();
    { pixels.setFilterBitmap(false); }   // Android smooths enlarged pictures unless told not to; the squares stay sharp
    private final RectF art = new RectF();
    private final Key talk, mute, power;
    private final Prefs prefs;
    private final float dp;
    private Mode mode = Mode.OFF, before = Mode.OFF;
    private boolean muted, over;   // over: the call has ended, only the tidying up still runs
    private long changedAt;
    private Listener listener;

    MascotScreen(Context c) {
        super(c);
        prefs = new Prefs(c);
        dp = getResources().getDisplayMetrics().density;
        off = picture(R.drawable.mascot_off);
        asleep = pictures(ASLEEP);
        awake = pictures(AWAKE);
        setWillNotDraw(false);
        talk = new Key(c);
        mute = new Key(c);
        power = new Key(c);
        for (Key k : new Key[]{talk, mute, power}) addView(k);
        look();
        before = mode;
    }

    void onChange(Listener l) { listener = l; l.changed(mode); }
    void onTalk(Runnable r) { talk.setOnClickListener(v -> r.run()); }
    void onMute(Runnable r) { mute.setOnClickListener(v -> r.run()); }
    void onPower(Runnable r) { power.setOnClickListener(v -> r.run()); }
    Mode mode() { return mode; }

    private Bitmap picture(int id) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        return BitmapFactory.decodeResource(getResources(), id, o);
    }

    private Bitmap[] pictures(int[] ids) {
        Bitmap[] all = new Bitmap[ids.length];
        for (int i = 0; i < ids.length; i++) all[i] = picture(ids[i]);
        return all;
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            look();
            invalidate();
            boolean fading = SystemClock.uptimeMillis() - changedAt < FADE_MS;
            postDelayed(this, fading ? 16 : mode == Mode.AWAKE ? 80 : 200);
        }
    };
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    /** What Hey Echo is doing now. */
    private void look() {
        EchoService s = EchoService.instance;
        ClaudeUi ui = ClaudeUi.instance;
        boolean live = s != null && s.callSince() > 0, busy = s != null && s.busy();
        over = !live && busy && (over || mode == Mode.AWAKE);
        Mode now = s == null || !prefs.wakeOn() ? Mode.OFF : live ? Mode.AWAKE : busy && !over ? Mode.CALLING : Mode.ASLEEP;
        boolean quiet = now == Mode.AWAKE && ui != null && ui.mutedNow();
        if (now == mode && quiet == muted && talk.length() > 0) return;
        if (now != mode) {
            before = mode;
            mode = now;
            changedAt = SystemClock.uptimeMillis();
            if (listener != null) listener.changed(now);
        }
        muted = quiet;
        boolean lit = day(now), call = now == Mode.AWAKE;
        talk.show(call ? "End" : now == Mode.CALLING ? "Calling" : "Talk", lit, call, 0);
        talk.setEnabled(call || now == Mode.ASLEEP);
        mute.show(muted ? "Unmute" : "Mute", lit, muted, 0);
        mute.setEnabled(call);
        power.show(now == Mode.OFF ? "Off" : "On", lit, false, now == Mode.OFF ? 0xFF77706A : lit ? 0xFFD9532F : 0xFFF0A078);
        power.setContentDescription(now == Mode.OFF ? "Turn Hey Echo on" : "Turn Hey Echo off");
    }

    private static boolean day(Mode m) { return m == Mode.AWAKE || m == Mode.CALLING; }
    private static int back(Mode m) { return day(m) ? DAY : m == Mode.OFF ? DARK : NIGHT; }

    private Bitmap frame(Mode m, long now) {
        if (m == Mode.OFF) return off;
        if (!day(m)) return asleep[(int) (now / 700 % asleep.length)];
        return awake[muted ? 3 : (int) (now / 160 % awake.length)];   // muted: it stands still
    }

    @Override
    protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        int mw = getMeasuredWidth(), mh = getMeasuredHeight();
        boolean side = mw > mh;
        int kw = (int) (side ? mw * 0.24f : mw * 0.27f), kh = (int) Math.min(64 * dp, side ? mh * 0.22f : mh * 0.1f);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(kw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(kh, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t, kw = talk.getMeasuredWidth(), kh = talk.getMeasuredHeight();
        boolean side = w > h;
        float room = side ? w * 0.62f : w * 0.92f;
        int scale = Math.max(1, (int) Math.min(room / W, (side ? h * 0.92f : h * 0.6f) / H));   // whole numbers keep the squares even
        float x = side ? w * 0.06f + (room - W * scale) / 2 : (w - W * scale) / 2f, y = side ? (h - H * scale) / 2f : h * 0.42f - H * scale / 2f;
        art.set(x, y, x + W * scale, y + H * scale);
        for (int i = 0; i < 3; i++) {
            int kx = side ? (int) (w * 0.71f) : (int) (w / 2f + (i - 1) * w * 0.3f - kw / 2f);
            int ky = side ? (int) (h / 2f + (i - 1) * h * 0.28f - kh / 2f) : (int) (h * 0.85f);
            getChildAt(i).layout(kx, ky, kx + kw, ky + kh);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        float in = Math.min(1f, (now - changedAt) / (float) FADE_MS);
        c.drawColor(mix(back(before), back(mode), in));
        // the picture wanders a few pixels over the minutes, so nothing burns into the screen
        long minute = now / 60_000;
        c.save();
        c.translate((minute % 9 - 4) * 2 * dp, (minute / 9 % 5 - 2) * 2 * dp);
        if (in < 1) {
            pixels.setAlpha((int) (255 * (1 - in)));
            c.drawBitmap(frame(before, now), null, art, pixels);
        }
        pixels.setAlpha((int) (255 * in));
        c.drawBitmap(frame(mode, now), null, art, pixels);
        c.restore();
    }

    private static int mix(int a, int b, float x) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * x), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * x),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * x));
    }

    /** A key like on a wall panel: it stands up a little and goes down when pressed. */
    private static final class Key extends Button {
        private final Paint top = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float dp;
        private boolean lamp;

        Key(Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            setBackground(null);
            setPadding(0, 0, 0, 0);
            setMinWidth(0);
            setMinHeight(0);
            setAllCaps(false);
            setMaxLines(1);
            setTextSize(17);
            setGravity(Gravity.CENTER);
            setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            setStateListAnimator(null);
        }

        void show(String text, boolean lit, boolean hot, int light) {
            setText(text);
            setTextColor(hot ? 0xFF231815 : lit ? 0xFF4A3D2C : 0xFFB8AEA3);
            top.setColor(hot ? 0xFFF0714A : lit ? 0xFFE3D5BB : 0xFF2B2832);
            edge.setColor(lit ? 0xFFB9A888 : 0xFF08070A);
            lamp = light != 0;
            dot.setColor(light);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float deep = 4 * dp, down = isPressed() ? 3 * dp : 0, round = 14 * dp, w = getWidth(), h = getHeight();
            r.set(0, deep, w, h);
            c.drawRoundRect(r, round, round, edge);
            r.set(0, down, w, h - deep + down);
            c.drawRoundRect(r, round, round, top);
            if (lamp) c.drawCircle(w * 0.2f, (h - deep) / 2 + down, 3.5f * dp, dot);
            c.save();
            c.translate(0, down - deep / 2);
            super.onDraw(c);
            c.restore();
        }

        @Override protected void drawableStateChanged() { super.drawableStateChanged(); invalidate(); }
    }
}
