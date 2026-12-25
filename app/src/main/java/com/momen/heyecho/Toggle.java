package com.momen.heyecho;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.widget.CompoundButton;

/** A switch drawn by the app itself, so it looks the same on every phone (Samsung draws its own nearly black on dark cards). */
final class Toggle extends CompoundButton {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;

    Toggle(Context c, String label) {
        super(c);
        dp = getResources().getDisplayMetrics().density;
        setContentDescription(label);
        setClickable(true);
        setFocusable(true);
    }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Switch"; }

    @Override
    protected void onMeasure(int w, int h) { setMeasuredDimension(Math.round(52 * dp), Math.round(48 * dp)); }

    /** CompoundButton redraws only for a button drawable, and this one has none: without this a tap is saved but not shown. */
    @Override
    protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float top = 8 * dp, r = 16 * dp, x = (isChecked() ? 36 : 16) * dp;
        paint.setColor(isChecked() ? MainActivity.ACCENT : 0xFF4A433E);
        c.drawRoundRect(0, top, 52 * dp, top + 2 * r, r, r, paint);
        paint.setColor(isChecked() ? MainActivity.INK : 0xFFCFC6BC);
        c.drawCircle(x, top + r, 13 * dp, paint);
        if (isFocused() && !isInTouchMode()) {
            paint.setColor(MainActivity.TEXT);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2 * dp);
            c.drawRoundRect(dp, top + dp, 51 * dp, top + 2 * r - dp, r, r, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
}
