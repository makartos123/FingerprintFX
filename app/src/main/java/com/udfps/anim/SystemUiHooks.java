package com.udfps.anim;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/**
 * Hooks SystemUI's UdfpsController, KeyguardUpdateMonitor, AuthRippleController, and AuthRippleView
 * to display customizable blurred wave circles and physics-based emoji animations around UDFPS.
 */
public final class SystemUiHooks {
    private static final String TAG = "UdfpsAnimXposed";
    private static final int TYPE_NAVIGATION_BAR_PANEL = 2024;
    private static final int PRIVATE_FLAG_TRUSTED_OVERLAY = 0x20000000;
    private static final int SYSTEM_FLAG_SHOW_FOR_ALL_USERS = 0x00000010;

    private static volatile AnimConfig currentConfig = new AnimConfig();
    private static Context sysUiContext;
    private static WindowManager windowManager;
    private static UdfpsAnimView animView;
    private static boolean windowAdded = false;
    private static boolean receiverRegistered = false;
    private static Handler mainHandler;

    private static float lastCx = 0f;
    private static float lastCy = 0f;
    private static float lastRadius = 0f;
    private static boolean hasValidGeometry = false;
    private static boolean loggedGeometry = false;
    private static boolean lastIsOptical = true;
    private static boolean lastIsAod = false;
    private static long lastUnlockAnimMs = 0L;
    private static long lastErrorAnimMs = 0L;
    private static boolean lastSessionAllowed = true;
    private static boolean authCbHooked = false;

    private SystemUiHooks() {}

    public static void init(ClassLoader cl) {
        mainHandler = new Handler(Looper.getMainLooper());
        loadInitialConfigFromXPrefs();

        hookUdfpsController(cl);
        hookUdfpsControllerOverlay(cl);
        hookKeyguardUpdateMonitor(cl);
        hookAuthRipple(cl);
        XposedBridge.log(TAG + ": hooks installed in com.android.systemui");
    }

    private static void loadInitialConfigFromXPrefs() {
        try {
            XSharedPreferences xPrefs = new XSharedPreferences(AnimConfig.MODULE_PACKAGE, AnimConfig.PREFS_NAME);
            xPrefs.makeWorldReadable();
            xPrefs.reload();
            String json = xPrefs.getString("config_json", null);
            if (json != null && !json.isEmpty()) {
                currentConfig = AnimConfig.fromJson(json);
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": XSharedPreferences load warning: " + t.getMessage());
        }
    }

    private static void queryConfigFromProvider(Context ctx) {
        if (ctx == null) return;
        new Thread(() -> {
            try (Cursor c = ctx.getContentResolver().query(
                    Uri.parse(AnimConfig.PROVIDER_URI), null, null, null, null)) {
                if (c != null && c.moveToFirst()) {
                    String json = c.getString(0);
                    if (json != null && !json.isEmpty()) {
                        AnimConfig loaded = AnimConfig.fromJson(json);
                        mainHandler.post(() -> applyConfig(loaded));
                    }
                }
            } catch (Throwable ignored) {
            }
        }, "UdfpsAnimConfigSync").start();
    }

    private static void applyConfig(AnimConfig cfg) {
        currentConfig = cfg == null ? new AnimConfig() : cfg;
        if (animView != null) {
            animView.updateConfig(currentConfig);
            if (!currentConfig.enabled) {
                animView.clearAnimations();
            }
        }
    }

    private static void hookUdfpsController(ClassLoader cl) {
        Class<?> udfpsCls = XposedHelpers.findClassIfExists(
                "com.android.systemui.biometrics.UdfpsController", cl);
        if (udfpsCls == null) {
            XposedBridge.log(TAG + ": UdfpsController not found");
            return;
        }

        XposedBridge.hookAllConstructors(udfpsCls, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    Object controller = param.thisObject;
                    Context ctx = (Context) XposedHelpers.getObjectField(controller, "mContext");
                    WindowManager wm = (WindowManager) XposedHelpers.getObjectField(controller, "mWindowManager");
                    if (ctx != null) sysUiContext = ctx;
                    if (wm != null) windowManager = wm;
                    registerReceiverIfNeeded();
                    queryConfigFromProvider(sysUiContext);
                    updateGeometryFromController(controller);
                    runOnMain(SystemUiHooks::ensureOverlayAttachedOnMain);
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": constructor hook error: " + t);
                }
            }
        });

        XposedBridge.hookAllMethods(udfpsCls, "showUdfpsOverlay", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object controller = param.thisObject;
                    Object overlay = param.args.length > 0 ? param.args[0] : null;
                    updateGeometryFromOverlay(controller, overlay);
                    lastIsAod = checkControllerDozing(controller);
                    // Ensure our overlay window is added before UdfpsTouchOverlay so ghbmView sits above us
                    ensureOverlayAttachedOnMain();
                    final View touchView = extractTouchOverlayView(overlay);
                    if (animView != null) {
                        runOnMain(() -> {
                            animView.setAodSession(lastIsAod);
                            animView.invalidateBackgroundCapture();
                        });
                    }
                    if (mainHandler != null) {
                        mainHandler.postDelayed(() -> {
                            if (animView != null && currentConfig.enabled && currentConfig.enableWaterDrop) {
                                if (touchView != null) {
                                    animView.setExcludeTouchView(touchView);
                                }
                                animView.setAodSession(lastIsAod);
                                animView.updateConfig(currentConfig);
                                if (hasValidGeometry) {
                                    animView.setSensorGeometry(lastCx, lastCy, lastRadius);
                                }
                                animView.warmUpBackgroundCapture();
                            }
                        }, 80L);
                    }
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": showUdfpsOverlay hook error: " + t);
                }
            }
        });

        XposedBridge.hookAllMethods(udfpsCls, "onFingerDown", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object controller = param.thisObject;
                    Object overlay = XposedHelpers.getObjectField(controller, "mOverlay");
                    updateGeometryFromOverlay(controller, overlay);

                    boolean isAod = checkControllerDozing(controller);
                    if (param.args.length > 0 && param.args[param.args.length - 1] instanceof Boolean) {
                        isAod = isAod || (Boolean) param.args[param.args.length - 1];
                    }
                    lastIsAod = isAod;
                    int requestReason = overlay != null ? XposedHelpers.getIntField(overlay, "requestReason") : 4;
                    lastSessionAllowed = isAllowedForSession(requestReason, isAod);

                    if (!currentConfig.enabled || !lastSessionAllowed) return;

                    final View touchView = extractTouchOverlayView(overlay);
                    final boolean sessionAod = isAod;
                    runOnMain(() -> {
                        ensureOverlayAttachedOnMain();
                        if (animView != null) {
                            if (touchView != null) {
                                animView.setExcludeTouchView(touchView);
                            }
                            animView.setAodSession(sessionAod);
                            animView.setClipSensorHole(lastIsOptical);
                            animView.setSensorGeometry(lastCx, lastCy, lastRadius);
                            animView.updateConfig(currentConfig);
                            animView.onFingerDown();
                        }
                    });
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": onFingerDown hook error: " + t);
                }
            }
        });

        XposedBridge.hookAllMethods(udfpsCls, "onFingerUp", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    runOnMain(() -> {
                        if (animView != null) {
                            animView.onFingerUp();
                        }
                    });
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": onFingerUp hook error: " + t);
                }
            }
        });

        XposedBridge.hookAllMethods(udfpsCls, "hideUdfpsOverlay", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    Object controller = param.thisObject;
                    boolean wasOnFingerDown = XposedHelpers.getBooleanField(controller, "mOnFingerDown");
                    if (wasOnFingerDown && currentConfig.enabled && lastSessionAllowed) {
                        // In BiometricPrompt / fast unlocks, hideUdfpsOverlay may fire immediately on success
                        triggerUnlockBurstDebounced();
                    }
                } catch (Throwable t) {
                    XposedBridge.log(TAG + ": hideUdfpsOverlay hook error: " + t);
                }
            }
        });
    }

    private static void hookUdfpsControllerOverlay(ClassLoader cl) {
        Class<?> overlayCls = XposedHelpers.findClassIfExists(
                "com.android.systemui.biometrics.UdfpsControllerOverlay", cl);
        if (overlayCls == null) return;

        XposedBridge.hookAllMethods(overlayCls, "updateDimensions", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                try {
                    updateGeometryFromOverlay(null, param.thisObject);
                    if (hasValidGeometry && animView != null) {
                        runOnMain(() -> animView.setSensorGeometry(lastCx, lastCy, lastRadius));
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void hookKeyguardUpdateMonitor(ClassLoader cl) {
        Class<?> kumCls = XposedHelpers.findClassIfExists("com.android.keyguard.KeyguardUpdateMonitor", cl);
        if (kumCls == null) return;

        XposedBridge.hookAllMethods(kumCls, "onFingerprintAuthenticated", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!currentConfig.enabled || !lastSessionAllowed) return;
                triggerUnlockBurstDebounced();
            }
        });

        // BIOMETRIC_HELP_FINGERPRINT_NOT_RECOGNIZED == -1 on failed match
        XposedBridge.hookAllMethods(kumCls, "handleFingerprintHelp", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!currentConfig.enabled || !lastSessionAllowed || !currentConfig.enableErrorFeedback) return;
                if (param.args.length > 0 && param.args[0] instanceof Integer msgId && msgId == -1) {
                    triggerErrorDebounced();
                }
            }
        });

        XposedBridge.hookAllConstructors(kumCls, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (authCbHooked) return;
                try {
                    Object cb = XposedHelpers.getObjectField(param.thisObject, "mFingerprintAuthenticationCallback");
                    if (cb != null) {
                        authCbHooked = true;
                        XposedBridge.hookAllMethods(cb.getClass(), "onAuthenticationFailed", new XC_MethodHook() {
                            @Override
                            protected void afterHookedMethod(MethodHookParam p) {
                                if (!currentConfig.enabled || !lastSessionAllowed || !currentConfig.enableErrorFeedback) return;
                                triggerErrorDebounced();
                            }
                        });
                    }
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static void hookAuthRipple(ClassLoader cl) {
        Class<?> rippleCtrlCls = XposedHelpers.findClassIfExists(
                "com.android.systemui.biometrics.AuthRippleController", cl);
        if (rippleCtrlCls != null) {
            XposedBridge.hookAllMethods(rippleCtrlCls, "showUnlockedRipple", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!currentConfig.enabled || !lastSessionAllowed) return;
                    triggerUnlockBurstDebounced();
                }
            });
        }

        Class<?> rippleViewCls = XposedHelpers.findClassIfExists(
                "com.android.systemui.biometrics.AuthRippleView", cl);
        if (rippleViewCls != null) {
            XposedHelpers.findAndHookMethod(rippleViewCls, "onDraw", Canvas.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (currentConfig.enabled && currentConfig.hideStockRipple) {
                        param.setResult(null);
                    }
                }
            });
        }
    }

    private static void triggerUnlockBurstDebounced() {
        long now = SystemClock.uptimeMillis();
        if (now - lastUnlockAnimMs < 350L || now - lastErrorAnimMs < 200L) return;
        lastUnlockAnimMs = now;
        final boolean aodSnapshot = lastIsAod;
        runOnMain(() -> {
            ensureOverlayAttachedOnMain();
            if (animView != null && hasValidGeometry) {
                animView.setAodSession(aodSnapshot);
                animView.setClipSensorHole(false);
                animView.setSensorGeometry(lastCx, lastCy, lastRadius);
                animView.updateConfig(currentConfig);
                animView.onUnlockSuccess();
            }
        });
    }

    private static void triggerErrorDebounced() {
        long now = SystemClock.uptimeMillis();
        if (now - lastErrorAnimMs < 350L) return;
        lastErrorAnimMs = now;
        final boolean aodSnapshot = lastIsAod;
        runOnMain(() -> {
            ensureOverlayAttachedOnMain();
            if (animView != null && hasValidGeometry) {
                animView.setAodSession(aodSnapshot);
                animView.setClipSensorHole(lastIsOptical);
                animView.setSensorGeometry(lastCx, lastCy, lastRadius);
                animView.updateConfig(currentConfig);
                animView.onAuthError();
            }
        });
    }

    private static boolean checkControllerDozing(Object controller) {
        if (controller == null) return false;
        try {
            Object sb = XposedHelpers.getObjectField(controller, "mStatusBarStateController");
            if (sb != null) {
                Object dozing = XposedHelpers.callMethod(sb, "isDozing");
                if (Boolean.TRUE.equals(dozing)) return true;
                Object amt = XposedHelpers.callMethod(sb, "getDozeAmount");
                if (amt instanceof Number && ((Number) amt).floatValue() > 0.55f) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean isAllowedForSession(int requestReason, boolean isAod) {
        if (isAod && !currentConfig.showOnAod) return false;
        if (requestReason == 4) {
            return currentConfig.showOnLockscreen;
        }
        if (requestReason == 3 || requestReason == 5 || requestReason == 6) {
            return currentConfig.showOnBiometricPrompt;
        }
        return currentConfig.showOnLockscreen;
    }

    private static void setGeometry(float cx, float cy, float r, String source) {
        lastCx = cx;
        lastCy = cy;
        lastRadius = r;
        hasValidGeometry = true;
        if (!loggedGeometry) {
            loggedGeometry = true;
            XposedBridge.log(TAG + ": UDFPS sensor from " + source + " -> cx=" + cx + ", cy=" + cy + ", r=" + r);
        }
    }

    private static void updateGeometryFromController(Object controller) {
        if (controller == null) return;
        try {
            lastIsOptical = (Boolean) XposedHelpers.callMethod(controller, "isOptical");
        } catch (Throwable ignored) {
        }
        try {
            Object overlayParams = XposedHelpers.getObjectField(controller, "mOverlayParams");
            if (overlayParams != null) {
                Rect r = (Rect) XposedHelpers.getObjectField(overlayParams, "sensorBounds");
                if (r != null && !r.isEmpty()) {
                    setGeometry(r.exactCenterX(), r.exactCenterY(), Math.min(r.width(), r.height()) * 0.5f, "mOverlayParams");
                }
            }
        } catch (Throwable ignored) {
        }
        if (!hasValidGeometry) {
            readFallbackSensorLocationProp();
        }
    }

    private static void updateGeometryFromOverlay(Object controller, Object overlay) {
        updateGeometryFromController(controller);
        if (overlay != null) {
            try {
                Rect bounds = (Rect) XposedHelpers.getObjectField(overlay, "sensorBounds");
                if (bounds != null && !bounds.isEmpty()) {
                    setGeometry(bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()) * 0.5f, "overlay.sensorBounds");
                    return;
                }
            } catch (Throwable ignored) {
            }
            try {
                Object params = XposedHelpers.getObjectField(overlay, "overlayParams");
                if (params != null) {
                    Rect bounds = (Rect) XposedHelpers.getObjectField(params, "sensorBounds");
                    if (bounds != null && !bounds.isEmpty()) {
                        setGeometry(bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()) * 0.5f, "overlay.overlayParams");
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (!hasValidGeometry && sysUiContext != null) {
            android.util.DisplayMetrics dm = sysUiContext.getResources().getDisplayMetrics();
            setGeometry(dm.widthPixels * 0.5f, dm.heightPixels * 0.85f, dm.density * 32f, "displayMetricsFallback");
        }
    }

    private static void readFallbackSensorLocationProp() {
        try {
            Class<?> sp = Class.forName("android.os.SystemProperties");
            Method get = sp.getMethod("get", String.class, String.class);
            String val = (String) get.invoke(null, "persist.vendor.fingerprint.sensor_location", "");
            if (val != null && !val.isEmpty()) {
                String[] parts = val.split("\\|");
                if (parts.length >= 3) {
                    setGeometry(Float.parseFloat(parts[0].trim()),
                            Float.parseFloat(parts[1].trim()),
                            Float.parseFloat(parts[2].trim()),
                            "SystemProperties");
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static View extractTouchOverlayView(Object overlay) {
        if (overlay == null) return null;
        try {
            Object tv = XposedHelpers.getObjectField(overlay, "overlayTouchView");
            if (tv instanceof View) {
                return (View) tv;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void registerReceiverIfNeeded() {
        if (receiverRegistered || sysUiContext == null) return;
        receiverRegistered = true;
        IntentFilter filter = new IntentFilter(AnimConfig.ACTION_SETTINGS_CHANGED);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (intent == null) return;
                String json = intent.getStringExtra(AnimConfig.EXTRA_JSON);
                if (json != null && !json.isEmpty()) {
                    AnimConfig cfg = AnimConfig.fromJson(json);
                    runOnMain(() -> applyConfig(cfg));
                } else {
                    queryConfigFromProvider(sysUiContext);
                }
            }
        };
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sysUiContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
        } else {
            sysUiContext.registerReceiver(receiver, filter);
        }
    }

    private static void runOnMain(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            mainHandler.post(r);
        }
    }

    private static void ensureOverlayAttachedOnMain() {
        if (animView != null && animView.getParent() != null) return;
        if (sysUiContext == null || windowManager == null) return;

        try {
            if (animView == null) {
                animView = new UdfpsAnimView(sysUiContext);
                animView.setSystemCaptureMode(true);
                animView.setVisibility(View.GONE);
                animView.setClipSensorHole(lastIsOptical);
                animView.updateConfig(currentConfig);
                if (hasValidGeometry) {
                    animView.setSensorGeometry(lastCx, lastCy, lastRadius);
                }
            }

            if (!windowAdded) {
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.MATCH_PARENT,
                        WindowManager.LayoutParams.MATCH_PARENT,
                        TYPE_NAVIGATION_BAR_PANEL,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                        PixelFormat.TRANSLUCENT
                );
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
                lp.setFitInsetsTypes(0);
                lp.setTitle("UdfpsAnimOverlay");
                try {
                    Field pf = WindowManager.LayoutParams.class.getField("privateFlags");
                    int val = pf.getInt(lp);
                    pf.setInt(lp, val | PRIVATE_FLAG_TRUSTED_OVERLAY | SYSTEM_FLAG_SHOW_FOR_ALL_USERS);
                } catch (Throwable ignored) {
                }

                windowManager.addView(animView, lp);
                windowAdded = true;
            }
        } catch (Throwable t) {
            XposedBridge.log(TAG + ": failed to add overlay window: " + t);
        }
    }
}
