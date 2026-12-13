package com.udfps.anim;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.SurfaceControl;
import android.view.View;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Captures a cropped, downscaled region of the live screen behind excluded overlay windows
 * via privileged SystemUI WindowManager ScreenCapture APIs so optical shaders can refract real pixels.
 */
public final class BgCaptureHelper {

    public interface Callback {
        void onCaptured(Bitmap bitmap, Rect cropRectScreen, long timestampMs);
        void onUnavailable();
    }

    private static final String TAG = "FingerprintFX.Capture";
    private static final float FRAME_SCALE = 0.5f;

    private static volatile boolean reflectionInitAttempted = false;
    private static volatile boolean captureApiReady = false;
    private static volatile boolean loggedSuccessOnce = false;
    private static volatile boolean loggedFailureOnce = false;

    private static Object sWindowManagerService;
    private static Method sCaptureDisplayMethod;
    private static Constructor<?> sCaptureArgsBuilderCtor;
    private static Method sSetSourceCropMethod;
    private static Method sSetFrameScaleMethod;
    private static Method sSetExcludeLayersMethod;
    private static Method sBuildArgsMethod;
    private static Method sCreateSyncListenerMethod;
    private static Method sGetBufferMethod;
    private static Method sContainsSecureLayersMethod;
    private static Method sAsBitmapMethod;
    private static Method sGetViewRootImplMethod;
    private static Method sGetSurfaceControlMethod;

    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "FingerprintFX-BgCapture");
        t.setDaemon(true);
        return t;
    });
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean inFlight = new AtomicBoolean(false);
    private volatile long lastRequestMs = 0L;

    private static synchronized void ensureReflectionInit() {
        if (reflectionInitAttempted) return;
        reflectionInitAttempted = true;
        try {
            Class<?> wmGlobalCls = Class.forName("android.view.WindowManagerGlobal");
            Method getWms = wmGlobalCls.getMethod("getWindowManagerService");
            sWindowManagerService = getWms.invoke(null);
            if (sWindowManagerService == null) {
                logFailureOnce("WindowManagerService is null");
                return;
            }

            // Android 17 uses android.window.ScreenCaptureInternal; Android 14-16 used ScreenCapture
            Class<?> scCls;
            String prefix;
            try {
                scCls = Class.forName("android.window.ScreenCaptureInternal");
                prefix = "android.window.ScreenCaptureInternal";
            } catch (ClassNotFoundException e) {
                scCls = Class.forName("android.window.ScreenCapture");
                prefix = "android.window.ScreenCapture";
            }

            Class<?> argsCls = Class.forName(prefix + "$CaptureArgs");
            Class<?> builderCls = Class.forName(prefix + "$CaptureArgs$Builder");
            Class<?> listenerCls = Class.forName(prefix + "$ScreenCaptureListener");
            Class<?> syncListenerCls = Class.forName(prefix + "$SynchronousScreenCaptureListener");
            Class<?> shbCls = Class.forName(prefix + "$ScreenshotHardwareBuffer");

            sCaptureArgsBuilderCtor = builderCls.getConstructor();
            sSetSourceCropMethod = builderCls.getMethod("setSourceCrop", Rect.class);
            sSetFrameScaleMethod = builderCls.getMethod("setFrameScale", float.class);
            sSetExcludeLayersMethod = builderCls.getMethod("setExcludeLayers", SurfaceControl[].class);
            sBuildArgsMethod = builderCls.getMethod("build");

            sCreateSyncListenerMethod = scCls.getMethod("createSyncCaptureListener");
            sGetBufferMethod = syncListenerCls.getMethod("getBuffer");
            sAsBitmapMethod = shbCls.getMethod("asBitmap");
            try {
                sContainsSecureLayersMethod = shbCls.getMethod("containsSecureLayers");
            } catch (NoSuchMethodException ignored) {
                sContainsSecureLayersMethod = null;
            }

            Class<?> iwmCls = Class.forName("android.view.IWindowManager");
            sCaptureDisplayMethod = iwmCls.getMethod("captureDisplay", int.class, argsCls, listenerCls);

            sGetViewRootImplMethod = View.class.getMethod("getViewRootImpl");
            Class<?> viewRootCls = Class.forName("android.view.ViewRootImpl");
            sGetSurfaceControlMethod = viewRootCls.getMethod("getSurfaceControl");

            captureApiReady = true;
            Log.d(TAG, "Initialized capture API via " + prefix);
        } catch (Throwable t) {
            captureApiReady = false;
            logFailureOnce("Reflection init failed: " + t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    public boolean isSupported() {
        ensureReflectionInit();
        return captureApiReady;
    }

    public void requestCapture(
            View hostView,
            float screenCx,
            float screenCy,
            float halfExtentPx,
            int screenW,
            int screenH,
            long minIntervalMs,
            View[] viewsToExclude,
            Callback callback
    ) {
        if (hostView == null || callback == null) return;
        ensureReflectionInit();
        if (!captureApiReady) return;

        Display display = hostView.getDisplay();
        if (display != null) {
            int state = display.getState();
            if (state == Display.STATE_OFF || state == Display.STATE_DOZE || state == Display.STATE_DOZE_SUSPEND) {
                return;
            }
        }
        final int displayId = display != null ? display.getDisplayId() : Display.DEFAULT_DISPLAY;

        long now = SystemClock.uptimeMillis();
        if (now - lastRequestMs < minIntervalMs) return;
        if (!inFlight.compareAndSet(false, true)) return;
        lastRequestMs = now;

        int maxW = Math.max(2, screenW);
        int maxH = Math.max(2, screenH);
        int half = Math.max(64, Math.round(halfExtentPx));
        int left = Math.max(0, Math.round(screenCx - half));
        int top = Math.max(0, Math.round(screenCy - half));
        int right = Math.min(maxW, Math.round(screenCx + half));
        int bottom = Math.min(maxH, Math.round(screenCy + half));
        if (right - left < 32 || bottom - top < 32) {
            inFlight.set(false);
            return;
        }
        final Rect crop = new Rect(left, top, right, bottom);
        final SurfaceControl[] excluded = collectSurfaceControls(viewsToExclude);

        executor.execute(() -> {
            Bitmap resultBmp = null;
            try {
                Object builder = sCaptureArgsBuilderCtor.newInstance();
                sSetSourceCropMethod.invoke(builder, crop);
                sSetFrameScaleMethod.invoke(builder, FRAME_SCALE);
                if (excluded != null && excluded.length > 0) {
                    sSetExcludeLayersMethod.invoke(builder, (Object) excluded);
                }
                Object args = sBuildArgsMethod.invoke(builder);
                Object syncListener = sCreateSyncListenerMethod.invoke(null);

                sCaptureDisplayMethod.invoke(sWindowManagerService, displayId, args, syncListener);
                Object shb = sGetBufferMethod.invoke(syncListener);
                if (shb != null) {
                    boolean secure = false;
                    if (sContainsSecureLayersMethod != null) {
                        Object secObj = sContainsSecureLayersMethod.invoke(shb);
                        secure = Boolean.TRUE.equals(secObj);
                    }
                    if (!secure) {
                        Object bmpObj = sAsBitmapMethod.invoke(shb);
                        if (bmpObj instanceof Bitmap) {
                            resultBmp = (Bitmap) bmpObj;
                        }
                    } else if (!loggedFailureOnce) {
                        loggedFailureOnce = true;
                        Log.d(TAG, "Protected/secure layer in crop, falling back cleanly");
                    }
                }
            } catch (Throwable t) {
                Throwable cause = t.getCause() != null ? t.getCause() : t;
                logFailureOnce("captureDisplay error: " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
            } finally {
                final Bitmap finalBmp = resultBmp;
                inFlight.set(false);
                mainHandler.post(() -> {
                    if (finalBmp != null && !finalBmp.isRecycled()) {
                        if (!loggedSuccessOnce) {
                            loggedSuccessOnce = true;
                            Log.i(TAG, "Captured live background crop " + crop + " -> "
                                    + finalBmp.getWidth() + "x" + finalBmp.getHeight()
                                    + " cfg=" + finalBmp.getConfig());
                        }
                        callback.onCaptured(finalBmp, crop, SystemClock.uptimeMillis());
                    } else {
                        callback.onUnavailable();
                    }
                });
            }
        });
    }

    private SurfaceControl[] collectSurfaceControls(View[] views) {
        if (views == null || views.length == 0) return null;
        List<SurfaceControl> list = new ArrayList<>(views.length);
        for (View v : views) {
            if (v == null || !v.isAttachedToWindow()) continue;
            try {
                Object viewRoot = sGetViewRootImplMethod.invoke(v);
                if (viewRoot != null) {
                    Object scObj = sGetSurfaceControlMethod.invoke(viewRoot);
                    if (scObj instanceof SurfaceControl sc && sc.isValid()) {
                        list.add(sc);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (list.isEmpty()) return null;
        SurfaceControl[] arr = (SurfaceControl[]) Array.newInstance(SurfaceControl.class, list.size());
        return list.toArray(arr);
    }

    private static void logFailureOnce(String msg) {
        if (!loggedFailureOnce) {
            loggedFailureOnce = true;
            Log.w(TAG, msg);
        }
    }
}
