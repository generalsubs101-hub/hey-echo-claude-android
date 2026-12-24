package com.momen.heyecho;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * "Eyes up": shows what the back camera sees, takes one photo, or one picture a second as a short silent video,
 * hands the pictures to the running call and closes. Opened only by Hands, after the user chose photo or video.
 */
public class EyesActivity extends Activity {
    private static final int AIM_MS = 1800, VIDEO_FRAMES = 6;
    private static volatile CompletableFuture<List<byte[]>> waiting;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<byte[]> shots = new ArrayList<>();
    private TextureView view;
    private TextView label;
    private CameraDevice camera;
    private boolean video, closed;

    /** Opens the camera and waits for the pictures (JPEG). Throws if there are none. */
    static List<byte[]> take(Context c, boolean video) throws Exception {
        CompletableFuture<List<byte[]>> f = new CompletableFuture<>();
        waiting = f;
        c.startActivity(new Intent(c, EyesActivity.class).putExtra("video", video)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        return f.get(20, TimeUnit.SECONDS);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (waiting == null) { finish(); return; }   // only ever opened by take()
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        video = getIntent().getBooleanExtra("video", false);
        FrameLayout all = new FrameLayout(this);
        all.setBackgroundColor(Color.BLACK);
        view = new TextureView(this);
        int w = getResources().getDisplayMetrics().widthPixels;
        all.addView(view, new FrameLayout.LayoutParams(w, w * 4 / 3, Gravity.CENTER));
        label = new TextView(this);
        label.setTextColor(Color.WHITE);
        label.setTextSize(20);
        label.setGravity(Gravity.CENTER);
        label.setPadding(0, 0, 0, 160);
        label.setText(video ? "Video in a moment" : "Photo in a moment");
        all.addView(label, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        setContentView(all);
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            fail("The Hey Echo app has no camera permission. The user can allow it in the Hey Echo app.");
            return;
        }
        view.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { open(t); }
            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) { return true; }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { }
        });
    }

    @SuppressWarnings("MissingPermission")
    private void open(SurfaceTexture t) {
        t.setDefaultBufferSize(1440, 1080);   // 4:3, like the view (the sensor lies on its side)
        Surface out = new Surface(t);
        try {
            CameraManager cm = getSystemService(CameraManager.class);
            String id = null;
            for (String i : cm.getCameraIdList()) {
                Integer side = cm.getCameraCharacteristics(i).get(CameraCharacteristics.LENS_FACING);
                if (id == null && side != null && side == CameraCharacteristics.LENS_FACING_BACK) id = i;
            }
            if (id == null) { fail("No back camera was found."); return; }
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice d) { camera = d; if (closed) d.close(); else preview(d, out); }
                @Override public void onDisconnected(CameraDevice d) { d.close(); fail("Another app took the camera."); }
                @Override public void onError(CameraDevice d, int e) { d.close(); fail("The camera did not start (" + e + ")."); }
            }, main);
        } catch (Exception e) { Log.e("HeyEcho", "camera", e); fail("The camera did not start."); }
    }

    @SuppressWarnings("deprecation")
    private void preview(CameraDevice d, Surface out) {
        try {
            d.createCaptureSession(Collections.singletonList(out), new CameraCaptureSession.StateCallback() {
                @Override public void onConfigured(CameraCaptureSession s) {
                    try {
                        CaptureRequest.Builder r = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                        r.addTarget(out);
                        r.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
                        s.setRepeatingRequest(r.build(), null, main);
                        main.postDelayed(EyesActivity.this::shoot, AIM_MS);
                    } catch (Exception e) { Log.e("HeyEcho", "camera", e); fail("The camera did not start."); }
                }
                @Override public void onConfigureFailed(CameraCaptureSession s) { fail("The camera did not start."); }
            }, main);
        } catch (Exception e) { Log.e("HeyEcho", "camera", e); fail("The camera did not start."); }
    }

    private void shoot() {
        if (closed) return;
        Bitmap b = video ? view.getBitmap(600, 800) : view.getBitmap(1080, 1440);
        if (b == null) { fail("The camera gave no picture."); return; }
        ByteArrayOutputStream os = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, video ? 60 : 75, os);
        b.recycle();
        shots.add(os.toByteArray());
        if (video && shots.size() < VIDEO_FRAMES) {
            label.setText("Recording " + shots.size() + " of " + VIDEO_FRAMES);
            main.postDelayed(this::shoot, 1000);
            return;
        }
        CompletableFuture<List<byte[]>> f = waiting;
        if (f != null) f.complete(shots);
        finish();
    }

    private void fail(String why) {
        CompletableFuture<List<byte[]>> f = waiting;
        if (f != null) f.completeExceptionally(new IllegalStateException(why));
        finish();
    }

    /** Leaving the screen stops the camera at once, also half way. */
    @Override
    protected void onStop() {
        super.onStop();
        close();
        finish();
    }

    @Override
    protected void onDestroy() { close(); super.onDestroy(); }

    private void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (camera != null) camera.close();
        CompletableFuture<List<byte[]>> f = waiting;
        waiting = null;
        if (f != null) f.completeExceptionally(new IllegalStateException("The camera was closed before it was done."));
    }
}
