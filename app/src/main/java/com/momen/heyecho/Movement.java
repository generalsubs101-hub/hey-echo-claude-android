package com.momen.heyecho;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import android.util.Size;

import java.nio.ByteBuffer;
import java.util.Collections;
import java.util.function.Consumer;

/** Watches the front camera until something moves in front of it. Keeps only a 32 x 24 grid of brightness, no pictures. */
class Movement {
    private static final String TAG = "HeyEcho";
    static final int W = 32, H = 24;
    private static final long SETTLE = 2500, STEP = 400, AGAIN = 10_000;

    private final Context context;
    private final long limit;
    private final Consumer<Boolean> done;
    private final HandlerThread thread = new HandlerThread("HeyEchoMovement");
    private Handler handler;
    private CameraDevice camera;
    private ImageReader reader;
    private int[] before;
    private int moving;
    private long opened, last;
    private volatile boolean over, watched;

    /** done gets true for movement, false when the time is up or there is no camera to use. Called once, on its own thread. */
    Movement(Context c, long limit, Consumer<Boolean> done) { context = c; this.limit = limit; this.done = done; }

    void start() {
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.postDelayed(() -> finish(false), limit);
        handler.post(this::open);
    }

    /** Whether the camera gave pictures to compare. Without them, "nothing moved" means nothing. */
    boolean watched() { return watched; }

    /** Ends without an answer. */
    void close() {
        if (over) return;
        over = true;
        if (handler != null) handler.post(() -> { release(); thread.quitSafely(); });
    }

    private void finish(boolean seen) {
        if (over) return;
        over = true;
        release();
        new Thread(() -> done.accept(seen), "HeyEchoMoved").start();
        thread.quitSafely();
    }

    private void release() {
        if (camera != null) camera.close();
        if (reader != null) reader.close();
        camera = null;
        reader = null;
        before = null;
    }

    /** Another app has the camera, or it failed: try again later, until the time is up. */
    private void later(String why) {
        if (over) return;
        Log.w(TAG, "movement: " + why);
        release();
        handler.removeCallbacks(this::open);
        handler.postDelayed(this::open, AGAIN);
    }

    @SuppressLint("MissingPermission")
    private void open() {
        if (over || camera != null) return;
        if (context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            Log.w(TAG, "movement: no camera permission");
            finish(false);
            return;
        }
        try {
            CameraManager cm = context.getSystemService(CameraManager.class);
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics c = cm.getCameraCharacteristics(id);
                Integer side = c.get(CameraCharacteristics.LENS_FACING);
                if (side == null || side != CameraCharacteristics.LENS_FACING_FRONT) continue;
                Size best = null;
                for (Size s : c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP).getOutputSizes(ImageFormat.YUV_420_888))
                    if (s.getWidth() >= 160 && s.getHeight() >= 120 && (best == null || s.getWidth() * s.getHeight() < best.getWidth() * best.getHeight())) best = s;
                if (best == null) continue;
                reader = ImageReader.newInstance(best.getWidth(), best.getHeight(), ImageFormat.YUV_420_888, 2);
                reader.setOnImageAvailableListener(this::look, handler);
                cm.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice d) { if (over) d.close(); else { camera = d; watch(d); } }
                    @Override public void onDisconnected(CameraDevice d) { d.close(); later("another app took the camera"); }
                    @Override public void onError(CameraDevice d, int e) { d.close(); later("camera error " + e); }
                }, handler);
                return;
            }
            Log.w(TAG, "movement: no front camera");
            finish(false);
        } catch (Exception e) { later("camera did not open: " + e); }   // also when Android does not let the app use it now
    }

    @SuppressWarnings("deprecation")
    private void watch(CameraDevice d) {
        try {
            d.createCaptureSession(Collections.singletonList(reader.getSurface()), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    if (over || camera != d) return;
                    try {
                        CaptureRequest.Builder r = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        r.addTarget(reader.getSurface());
                        s.setRepeatingRequest(r.build(), null, handler);
                        opened = SystemClock.elapsedRealtime();
                        moving = 0;
                        Log.i(TAG, "movement: camera on");
                    } catch (Exception e) { later("camera did not start: " + e); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) { later("camera refused"); }
            }, handler);
        } catch (Exception e) { later("camera did not start: " + e); }
    }

    private void look(ImageReader r) {
        if (over || r != reader) return;
        try (Image i = r.acquireLatestImage()) {
            long now = SystemClock.elapsedRealtime();
            if (i == null || now - opened < SETTLE || now - last < STEP) return;   // first the camera finds the right brightness
            last = now;
            Image.Plane y = i.getPlanes()[0];
            int[] grid = grid(y.getBuffer(), i.getWidth(), i.getHeight(), y.getRowStride(), y.getPixelStride());
            watched |= before != null;
            int m = before == null ? 0 : moved(before, grid);
            moving = m == 0 ? 0 : moving + m;
            before = grid;
        } catch (IllegalStateException e) { return; }
        if (moving >= 2) finish(true);   // twice in a row, so one flicker is not enough
    }

    /** Average brightness of each field, so the noise of a dark picture disappears. */
    static int[] grid(ByteBuffer b, int w, int h, int row, int pixel) {
        long[] sum = new long[W * H];
        int[] n = new int[W * H];
        for (int y = 0; y < h; y += 2) for (int x = 0; x < w; x += 2) {
            int f = y * H / h * W + x * W / w;
            sum[f] += b.get(y * row + x * pixel) & 0xff;
            n[f]++;
        }
        int[] g = new int[W * H];
        for (int f = 0; f < g.length; f++) g[f] = (int) (sum[f] * 16 / Math.max(1, n[f]));   // in 1/16 steps
        return g;
    }

    /** 1 = at least 3% of the picture changed, leaving out what changed everywhere alike (the camera adjusting, a cloud). 2 = a light went on. */
    static int moved(int[] a, int[] b) {
        int[] d = new int[a.length];
        for (int i = 0; i < d.length; i++) d[i] = b[i] - a[i];
        int[] sorted = d.clone();
        java.util.Arrays.sort(sorted);
        int all = sorted[sorted.length / 2], changed = 0;
        if (all > 30 * 16) return 2;
        for (int v : d) if (Math.abs(v - all) > 10 * 16) changed++;
        return changed * 100 >= d.length * 3 ? 1 : 0;
    }
}
