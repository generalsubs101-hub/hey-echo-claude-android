package com.momen.heyecho;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * The camera eyes: a thin orange eye on each side of the front camera, the camera ring that glows and
 * sends out waves, and a tiny red dot while the back camera is on. Nothing else is ever drawn over apps
 * (apart from the pointer when Echo explains something).
 *
 * Colours (approved design): listening #D97757 faint, hearing/talking #F0A078, working #CCA06E,
 * muted #6A665E, eyes dim #4A3A2E, eyes off #3A3835, camera on #E06050.
 */
public class FaceView extends View {
    public enum State { LISTEN, HEARING, WORK, TALK, MUTED }

    static final int ORANGE = 0xFFD97757, LIGHT = 0xFFF0A078, TAN = 0xFFCCA06E, GREY = 0xFF6A665E,
            EYE_DIM = 0xFF4A3A2E, EYE_OFF = 0xFF3A3835, RED = 0xFFE06050;

    private final float dp;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.ANTI_ALIAS_FLAG),
            eye = new Paint(Paint.ANTI_ALIAS_FLAG), eyeGlow = new Paint(Paint.ANTI_ALIAS_FLAG),
            wave = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    private float cx, cy, camR;                   // camera centre + radius in this view
    private volatile State state = State.LISTEN;
    private volatile float level;                 // voice loudness 0..1
    private volatile boolean active;              // finger on screen / pointing: eyes light up
    private volatile boolean cameraOn;
    private volatile float gazeX, gazeY;          // where to look, -1..1
    private float lookX, lookY, shownLevel;
    static final int HELLO_MS = 800, SETTLE_MS = 300;
    private long born, nextBlink;                 // counted from the first picture shown, so the start is not cut off

    public FaceView(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        ring.setStyle(Paint.Style.STROKE);
        glow.setStyle(Paint.Style.STROKE);
        glow.setMaskFilter(new BlurMaskFilter(5 * dp, BlurMaskFilter.Blur.NORMAL));
        eyeGlow.setMaskFilter(new BlurMaskFilter(4 * dp, BlurMaskFilter.Blur.NORMAL));
        wave.setStyle(Paint.Style.STROKE);
        dot.setColor(RED);
        setLayerType(LAYER_TYPE_SOFTWARE, null);  // blur mask filters need a software layer
    }

    /** Redraws 30 times a second while shown. (Asking for the next frame from inside onDraw froze on Android 17.) */
    private final Runnable tick = new Runnable() {
        @Override public void run() { invalidate(); postDelayed(this, leaving() || born == 0 || SystemClock.uptimeMillis() - born < HELLO_MS + SETTLE_MS ? 16 : 33); }
    };
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    /** Camera centre and radius in view pixels. */
    public void setCamera(float x, float y, float radius) { cx = x; cy = y; camR = radius; invalidate(); }
    public void setState(State s) { state = s; invalidate(); }
    public State state() { return state; }
    public void setLevel(float l) { level = Math.max(0f, Math.min(1f, l)); }
    public void setActive(boolean a) { active = a; }
    public void setCameraOn(boolean on) { cameraOn = on; invalidate(); }
    /** Look toward a point on the screen (screen pixels), or null to rest in the middle. Left/right follow the
     *  finger across the whole width; anything below the camera pulls the eyes clearly down. */
    public void lookAt(float[] screenPoint, int[] viewOnScreen, float screenH) {
        if (screenPoint == null) { gazeX = 0; gazeY = 0; return; }
        float screenW = getResources().getDisplayMetrics().widthPixels;
        float dx = screenPoint[0] - (viewOnScreen[0] + cx), dy = screenPoint[1] - (viewOnScreen[1] + cy);
        gazeX = curve(dx / (screenW * 0.5f));
        gazeY = Math.max(-0.35f, curve(dy / (screenH * 0.55f)));
    }

    static final int GOODBYE_MS = 1050;
    private volatile long bye;
    private final Paint wink = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void goodbye() { bye = SystemClock.uptimeMillis(); removeCallbacks(tick); post(tick); }
    public boolean leaving() { return bye != 0; }

    private static float ease(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    /** "Wake up" (the user's choice): the ring draws itself from the top, the eyes slide out of the camera, open and blink. */
    private void drawHello(Canvas c, float t) {
        float ringR = camR + 3.5f * dp, w = 1.4f * dp, drawn = 360 * ease(t / 0.35f);
        r.set(cx - ringR, cy - ringR, cx + ringR, cy + ringR);
        glow.setColor(ORANGE);
        glow.setAlpha(170);
        glow.setStrokeWidth(4 * dp);
        c.drawArc(r, -90, drawn, false, glow);
        ring.setColor(LIGHT);
        ring.setAlpha(255);
        ring.setStrokeWidth(2.2f * dp);
        ring.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(r, -90, drawn, false, ring);
        float out = ease((t - 0.25f) / 0.25f);
        if (out <= 0) return;
        float h = 5.5f * dp * ease((t - 0.4f) / 0.15f), off = (ringR + 6 * dp) * out;
        if (t > 0.62f) h *= Math.min(1, Math.max(0.15f, Math.abs(t - 0.71f) / 0.09f));
        h = Math.max(w, h);
        eye.setColor(LIGHT);
        for (int side = -1; side <= 1; side += 2) {
            r.set(cx + side * off - w, cy - h, cx + side * off + w, cy + h);
            c.drawRoundRect(r, w, w, eye);
        }
    }

    /** From colour a to colour b, x = 0..1. */
    private static int mix(int a, int b, float x) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * x), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * x),
                (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * x));
    }

    /** The eyes light up, the right one winks, then everything slips into the camera. */
    private void drawGoodbye(Canvas c, float t) {
        float out = ease((t - 0.8f) / 0.2f), left = 1 - out;
        float shut = ease((t - 0.15f) / 0.1f) * (1 - ease((t - 0.62f) / 0.1f));   // 1 = eye closed
        float ringR = camR + 3.5f * dp * left, off = (ringR + 6 * dp) * left, h = 5.5f * dp * left, w = 1.4f * dp;
        glow.setColor(ORANGE);
        glow.setAlpha((int) (170 * left));
        glow.setStrokeWidth(4 * dp);
        c.drawCircle(cx, cy, ringR, glow);
        ring.setColor(LIGHT);
        ring.setAlpha((int) (255 * left));
        ring.setStrokeWidth(2.2f * dp);
        c.drawCircle(cx, cy, ringR, ring);
        if (left < 0.1f) return;
        eye.setColor(LIGHT);
        r.set(cx - off - w, cy - h * (1 + 0.15f * shut), cx - off + w, cy + h * (1 + 0.15f * shut));
        c.drawRoundRect(r, w, w, eye);
        if (shut < 0.6f) {
            float hh = Math.max(w, h * (1 - shut));
            r.set(cx + off - w, cy - hh, cx + off + w, cy + hh);
            c.drawRoundRect(r, w, w, eye);
        } else {                              // closed: a small smiling curve
            float a = 5f * dp * shut, x = cx + off + 3f * dp;
            wink.setColor(LIGHT);
            wink.setStyle(Paint.Style.STROKE);
            wink.setStrokeCap(Paint.Cap.ROUND);
            wink.setStrokeWidth(2.6f * dp);
            r.set(x - a, cy - a * 0.55f, x + a, cy + a * 1.25f);
            c.drawArc(r, 200, 140, false, wink);
        }
    }

    /** -1..1, eased so even a nearby touch moves the eyes visibly. */
    private static float curve(float v) {
        v = Math.max(-1f, Math.min(1f, v));
        return Math.signum(v) * (float) Math.sqrt(Math.abs(v));
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (leaving()) { drawGoodbye(c, (now - bye) / 1000f); return; }
        if (born == 0) { born = now; nextBlink = now + 3500; }
        float t = (now - born) / 1000f;
        if (now - born < HELLO_MS) { drawHello(c, t); return; }
        float calm = ease((now - born - HELLO_MS) / (float) SETTLE_MS);   // from the bright start to the normal colours
        State s = state;
        shownLevel += (level - shownLevel) * 0.35f;
        lookX += (gazeX - lookX) * 0.3f;
        lookY += (gazeY - lookY) * 0.3f;
        float ringR = camR + 3.5f * dp;
        boolean lit = s == State.HEARING;                // glow only while the user is heard, never for a touch

        // ring + waves
        int ringCol;
        float ringW;
        int ringAlpha;
        switch (s) {
            case HEARING: case TALK: ringCol = LIGHT; ringW = 2.2f; ringAlpha = 255; break;
            case WORK: ringCol = TAN; ringW = 2.2f; ringAlpha = 255; break;
            case MUTED: ringCol = GREY; ringW = 1.6f; ringAlpha = 220; break;
            default: ringCol = active ? LIGHT : ORANGE; ringW = active ? 2.2f : 1.6f; ringAlpha = active ? 255 : 110;
        }
        boolean waves = s == State.HEARING || s == State.TALK;
        if (waves || s == State.WORK || active) {
            glow.setColor(s == State.WORK ? TAN : ORANGE);
            glow.setAlpha(s == State.WORK ? (int) (110 + 60 * Math.sin(t * 3)) : (int) (140 + 110 * shownLevel));
            glow.setStrokeWidth(4 * dp);
            c.drawCircle(cx, cy, ringR, glow);
        }
        if (waves) {
            for (int i = 0; i < 3; i++) {
                float ph = (t * 0.9f + i / 3f) % 1f;
                wave.setColor(ORANGE);
                wave.setStrokeWidth(1.8f * dp);
                wave.setAlpha((int) (255 * (1 - ph) * (0.35f + 0.65f * shownLevel)));
                c.drawCircle(cx, cy, ringR * (1 + 1.6f * ph), wave);
            }
        } else if (s == State.WORK) {
            float ph = (t / 2.4f) % 1f;
            wave.setColor(TAN);
            wave.setStrokeWidth(1.6f * dp);
            wave.setAlpha((int) (200 * (1 - ph)));
            c.drawCircle(cx, cy, ringR * (1 + 1.5f * ph), wave);
        }
        ring.setColor(mix(LIGHT, ringCol, calm));
        ring.setAlpha((int) (255 + (ringAlpha - 255) * calm));
        ring.setStrokeWidth((2.2f + (ringW - 2.2f) * calm) * dp);
        c.drawCircle(cx, cy, ringR, ring);

        // eyes: thin capsules either side of the camera, they follow the gaze
        float h = 5.5f * dp, w = 1.4f * dp;
        if (s == State.MUTED) h = 0.8f * dp;
        else if (now >= nextBlink) {
            long into = now - nextBlink;
            if (into < 160) h *= Math.max(0.15f, Math.abs(into - 80) / 80f);
            else nextBlink = now + 3000 + (long) (Math.random() * 2500);
        }
        int eyeCol = s == State.MUTED ? GREY : lit ? LIGHT : (s == State.LISTEN ? EYE_DIM : EYE_OFF);
        float off = ringR + 6 * dp, ox = lookX * 9f * dp, oy = lookY * 10f * dp;
        for (int side = -1; side <= 1; side += 2) {
            float ex = cx + side * off + ox, ey = cy + oy;
            r.set(ex - w, ey - h, ex + w, ey + h);
            if (lit) {
                eyeGlow.setColor(ORANGE);
                eyeGlow.setAlpha((int) (150 + 100 * shownLevel));
                c.drawRoundRect(r.left - 2 * dp, r.top - 2 * dp, r.right + 2 * dp, r.bottom + 2 * dp, 3 * dp, 3 * dp, eyeGlow);
            }
            eye.setColor(mix(LIGHT, eyeCol, calm));
            c.drawRoundRect(r, w, w, eye);
        }
        if (cameraOn) c.drawCircle(cx + off + 6 * dp, cy, 2.5f * dp, dot);
    }

    static int alpha(int col, int a) { return Color.argb(a, Color.red(col), Color.green(col), Color.blue(col)); }
}
