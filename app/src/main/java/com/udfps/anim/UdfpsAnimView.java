package com.udfps.anim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Hardware-accelerated UDFPS animation engine supporting:
 * - Single-pass GPU Wave Circles (WaveShader) + throttled SurfaceFlinger BackgroundBlurDrawable
 * - Volumetric Water Drop + Liquid Lens (Style #5) with optimized optical refraction & dispersion
 * - Organic Flux plasma ribbons (Style #1, FluxShader)
 * - Starburst / Flare radial light spikes (Style #3, StarburstRenderer)
 * - Orbital Vortex Sparks with feathered additive ribbons (SparksRenderer)
 * - Pre-cached Bitmap Emoji Sprites (EmojiSpriteCache)
 * - Auth Error crimson double pulse + micro-shake, AOD brightness adaptation, and Master tempo/alpha
 */
public class UdfpsAnimView extends FrameLayout implements Choreographer.FrameCallback {

    private static final int MAX_WAVES = 8;
    private static final int MAX_WATER_DROPS = 5;
    private static final int MAX_DROPLETS = 72;
    private static final int MAX_PARTICLES = 64;
    private static final int MAX_ERROR_PULSES = 3;

    private final View bgBlurView;
    private final WaterDropView waterDropView;
    private final FluxView fluxView;
    private final WaveGlowView waveGlowView;
    private final ForegroundView foregroundView;

    private final Random random = new Random();
    private final List<Wave> waves = new ArrayList<>();
    private final List<WaterDropWave> waterDrops = new ArrayList<>();
    private final List<WaterDroplet> droplets = new ArrayList<>();
    private final List<EmojiParticle> particles = new ArrayList<>();
    private final List<ErrorPulse> errorPulses = new ArrayList<>();

    private final SparksRenderer sparksRenderer = new SparksRenderer();
    private final StarburstRenderer starburstRenderer = new StarburstRenderer();
    private final EmojiSpriteCache emojiCache = new EmojiSpriteCache();

    private final Path sensorHolePath = new Path();
    private final int[] screenLocTmp = new int[2];
    private final int[] tmpDuoColors = new int[2];

    private AnimConfig config = new AnimConfig();
    private boolean clipSensorHole = true;
    private boolean isAodSession = false;

    private float cx = 540f;
    private float cy = 2000f;
    private float sensorRadius = 92f;

    private boolean isPressed = false;
    private boolean running = false;
    private long lastFrameNs = 0L;
    private float simClockSec = 0f;
    private float waveSpawnAccumSec = 0f;
    private float waterSpawnAccumSec = 0f;
    private float sparkSpawnAccumSec = 0f;
    private float flareSpawnAccumSec = 0f;
    private float emojiSpawnAccumSec = 0f;
    private float hueShift = 0f;

    private float sparkRingAlpha = 0f;
    private float fluxActivity = 0f;
    private float fluxUnlockExpand = 0f;
    private boolean fluxUnlocking = false;
    private float lensActivity = 0f;
    private float shakeOffsetX = 0f;

    private float bgBlurActivity = 0f;
    private float activeBlurCircleRadius = 0f;
    private float activeBlurEdgeAlpha = 0f;

    // Cached BackgroundBlurDrawable state to avoid redundant per-frame JNI/reflection work
    private int lastBgBlurLeft = Integer.MIN_VALUE;
    private int lastBgBlurTop = Integer.MIN_VALUE;
    private int lastBgBlurSize = -1;
    private int lastBgBlurPx = -1;
    private int lastBgBlurAlpha = -1;

    // Live background texture / capture state for Water Drop refraction
    private BgCaptureHelper bgCaptureHelper;
    private boolean systemCaptureMode = false;
    private View excludeTouchView;
    private long lastSysCaptureCompleteMs = 0L;
    private Bitmap liveBgBitmap;
    private float liveBgOffsetX = 0f;
    private float liveBgOffsetY = 0f;
    private float liveBgScaleX = 1f;
    private float liveBgScaleY = 1f;
    private boolean liveBgDirty = false;
    private float refractWeight = 1f;
    private boolean unlockRefractFadingOut = false;
    private float unlockFadeElapsedSec = 0f;
    private int sysCaptureSessionToken = 0;
    private final Runnable deferredUnlockCapture1 = () -> maybeRequestSystemCapture(50L);
    private final Runnable deferredUnlockCapture2 = () -> maybeRequestSystemCapture(50L);

    // System BackgroundBlurDrawable reflection cache
    private Drawable bgBlurDrawable;
    private Method mCreateBgBlurDrawable;
    private Method mSetBlurRadius;
    private Method mSetCornerRadius;
    private Method mSetColor;
    private boolean blurReflectionChecked = false;
    private boolean blurSupported = true;

    private Runnable onAllAnimationsFinished;

    public UdfpsAnimView(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        setWillNotDraw(true);

        bgBlurView = new View(context);
        bgBlurView.setVisibility(GONE);
        addView(bgBlurView, new LayoutParams(1, 1));

        waterDropView = new WaterDropView(context);
        addView(waterDropView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        fluxView = new FluxView(context);
        addView(fluxView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        waveGlowView = new WaveGlowView(context);
        addView(waveGlowView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        foregroundView = new ForegroundView(context);
        addView(foregroundView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        checkBlurSupport(context);
    }

    private void checkBlurSupport(Context context) {
        try {
            WindowManager wm = context.getSystemService(WindowManager.class);
            if (wm != null) {
                blurSupported = wm.isCrossWindowBlurEnabled();
            }
        } catch (Throwable ignored) {
            blurSupported = true;
        }
    }

    public void setClipSensorHole(boolean clip) {
        this.clipSensorHole = clip;
    }

    public void setAodSession(boolean aod) {
        this.isAodSession = aod;
    }

    public void setOnAllAnimationsFinished(Runnable callback) {
        this.onAllAnimationsFinished = callback;
    }

    public void setSystemCaptureMode(boolean enabled) {
        this.systemCaptureMode = enabled;
        if (enabled && bgCaptureHelper == null) {
            bgCaptureHelper = new BgCaptureHelper();
        }
    }

    public void setExcludeTouchView(View v) {
        this.excludeTouchView = v;
    }

    public void setLiveBackground(Bitmap bmp, float offsetX, float offsetY, float scaleX, float scaleY) {
        this.liveBgBitmap = bmp;
        this.liveBgOffsetX = offsetX;
        this.liveBgOffsetY = offsetY;
        this.liveBgScaleX = scaleX;
        this.liveBgScaleY = scaleY;
        this.liveBgDirty = true;
        waterDropView.invalidate();
    }

    public void invalidateBackgroundCapture() {
        sysCaptureSessionToken++;
        lastSysCaptureCompleteMs = 0L;
        if (systemCaptureMode) {
            setLiveBackground(null, 0f, 0f, 1f, 1f);
        }
    }

    private boolean isRefractionAllowedNow() {
        return config.enableWaterDrop && config.waterDropRefraction
                && !(isAodSession && config.aodDisableRefraction);
    }

    public void warmUpBackgroundCapture() {
        if (!systemCaptureMode || !config.enabled || !isRefractionAllowedNow()) {
            return;
        }
        refractWeight = 1f;
        unlockRefractFadingOut = false;
        maybeRequestSystemCapture(160L);
    }

    private void maybeRequestSystemCapture(long minIntervalMs) {
        if (!systemCaptureMode || !isRefractionAllowedNow()) return;
        if (bgCaptureHelper == null || !isAttachedToWindow()) return;

        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            w = getResources().getDisplayMetrics().widthPixels;
            h = getResources().getDisplayMetrics().heightPixels;
        }
        getLocationOnScreen(screenLocTmp);
        float effCx = getEffectiveCx();
        float effCy = getEffectiveCy();
        float screenCx = effCx + screenLocTmp[0];
        float screenCy = effCy + screenLocTmp[1];
        float halfExtent = Math.max(dp(180f), getEffectiveRadius() * (config.waterDropMaxRadiusMultiplier + 1.15f));

        View[] excluded = excludeTouchView != null
                ? new View[]{this, excludeTouchView}
                : new View[]{this};

        final int captureToken = sysCaptureSessionToken;
        bgCaptureHelper.requestCapture(this, screenCx, screenCy, halfExtent, w, h, minIntervalMs, excluded,
                new BgCaptureHelper.Callback() {
                    @Override
                    public void onCaptured(Bitmap bitmap, Rect cropRectScreen, long timestampMs) {
                        if (!isAttachedToWindow() || bitmap == null || bitmap.isRecycled()) return;
                        if (captureToken != sysCaptureSessionToken) return;
                        lastSysCaptureCompleteMs = timestampMs;
                        unlockRefractFadingOut = false;
                        refractWeight = 1f;
                        getLocationOnScreen(screenLocTmp);
                        float ox = cropRectScreen.left - screenLocTmp[0];
                        float oy = cropRectScreen.top - screenLocTmp[1];
                        float sx = cropRectScreen.width() / (float) Math.max(1, bitmap.getWidth());
                        float sy = cropRectScreen.height() / (float) Math.max(1, bitmap.getHeight());
                        setLiveBackground(bitmap, ox, oy, sx, sy);
                    }

                    @Override
                    public void onUnavailable() {
                        if (captureToken != sysCaptureSessionToken) return;
                        setLiveBackground(null, 0f, 0f, 1f, 1f);
                    }
                });
    }

    public void updateConfig(AnimConfig newConfig) {
        this.config = newConfig == null ? new AnimConfig() : newConfig.copy();
        this.liveBgDirty = true;
        if (!this.config.enableWaves) waves.clear();
        if (!this.config.enableWaterDrop) {
            waterDrops.clear();
            droplets.clear();
            lensActivity = 0f;
        }
        if (!this.config.enableFlux) {
            fluxActivity = 0f;
            fluxUnlockExpand = 0f;
            fluxUnlocking = false;
        }
        if (!this.config.enableFlare) starburstRenderer.clear();
        if (!this.config.enableSparks) {
            sparksRenderer.clear();
            sparkRingAlpha = 0f;
        }
        if (!this.config.enableEmojis) particles.clear();
        updateHolePath();
        waterDropView.invalidate();
        fluxView.invalidate();
        waveGlowView.invalidate();
        foregroundView.invalidate();
    }

    public void setSensorGeometry(float centerX, float centerY, float radiusPx) {
        this.cx = centerX;
        this.cy = centerY;
        this.sensorRadius = Math.max(24f, radiusPx);
        updateHolePath();
    }

    private float getEffectiveCx() {
        return cx + dp(config.offsetXDp) + shakeOffsetX;
    }

    private float getEffectiveCy() {
        return cy + dp(config.offsetYDp);
    }

    private float getEffectiveRadius() {
        return Math.max(24f, sensorRadius * config.radiusScale);
    }

    private float getEffectiveMasterAlpha() {
        return config.masterBrightness * (isAodSession ? config.aodBrightness : 1.0f);
    }

    private void updateHolePath() {
        sensorHolePath.reset();
        sensorHolePath.addCircle(getEffectiveCx(), getEffectiveCy(), getEffectiveRadius() * 0.96f, Path.Direction.CW);
    }

    public void onFingerDown() {
        if (!config.enabled) return;
        isPressed = true;
        waveSpawnAccumSec = 0f;
        waterSpawnAccumSec = 0f;
        sparkSpawnAccumSec = 0f;
        flareSpawnAccumSec = 0f;
        emojiSpawnAccumSec = 0f;
        fluxUnlocking = false;
        fluxUnlockExpand = 0f;
        removeCallbacks(deferredUnlockCapture1);
        removeCallbacks(deferredUnlockCapture2);
        setVisibility(VISIBLE);
        updateHolePath();

        if (systemCaptureMode && isRefractionAllowedNow()) {
            refractWeight = 1f;
            unlockRefractFadingOut = false;
            long staleMs = SystemClock.uptimeMillis() - lastSysCaptureCompleteMs;
            if (liveBgBitmap == null || staleMs > 450L) {
                maybeRequestSystemCapture(120L);
            }
        } else if (!isRefractionAllowedNow() && systemCaptureMode) {
            setLiveBackground(null, 0f, 0f, 1f, 1f);
        }

        if (config.enableWaves) {
            spawnWave(false);
        }
        if (config.enableWaterDrop && !config.waterDropLensMode) {
            spawnWaterDrop(false);
        }
        if (config.enableSparks) {
            spawnSparkBurstSafe(Math.max(18, config.sparkBurstCount / 2), 0.95f);
        }
        if (config.enableFlare) {
            spawnFlareBurst(false);
        }
        if (config.enableEmojis) {
            spawnEmojiBurst(Math.max(3, config.emojiBurstCount / 2), 1.0f);
        }
        startLoop();
    }

    public void onFingerUp() {
        isPressed = false;
    }

    public void onUnlockSuccess() {
        if (!config.enabled) return;
        isPressed = false;
        setVisibility(VISIBLE);
        updateHolePath();

        if (systemCaptureMode && isRefractionAllowedNow()) {
            sysCaptureSessionToken++;
            unlockRefractFadingOut = true;
            unlockFadeElapsedSec = 0f;
            postDelayed(deferredUnlockCapture1, 220L);
            postDelayed(deferredUnlockCapture2, 380L);
        }

        if (config.enableWaves) {
            spawnWave(true);
        }
        if (config.enableWaterDrop) {
            spawnWaterDrop(true);
        }
        if (config.enableFlux) {
            fluxUnlocking = true;
            fluxActivity = Math.max(fluxActivity, 0.9f);
        }
        if (config.enableFlare) {
            spawnFlareBurst(true);
        }
        if (config.enableSparks) {
            spawnSparkBurstSafe(config.sparkBurstCount, 1.32f);
        }
        if (config.enableEmojis) {
            spawnEmojiBurst(config.emojiBurstCount, 1.25f);
        }
        startLoop();
    }

    public void onAuthError() {
        if (!config.enabled || !config.enableErrorFeedback) return;
        setVisibility(VISIBLE);
        updateHolePath();
        if (errorPulses.size() >= MAX_ERROR_PULSES) {
            errorPulses.remove(0);
        }
        ErrorPulse ep = new ErrorPulse();
        float r0 = getEffectiveRadius();
        ep.startRadius = r0 * 0.96f;
        ep.endRadius = r0 * 2.35f;
        ep.maxAge = 0.44f;
        errorPulses.add(ep);
        startLoop();
    }

    public void clearAnimations() {
        isPressed = false;
        waves.clear();
        waterDrops.clear();
        droplets.clear();
        sparksRenderer.clear();
        starburstRenderer.clear();
        particles.clear();
        errorPulses.clear();
        removeCallbacks(deferredUnlockCapture1);
        removeCallbacks(deferredUnlockCapture2);
        bgBlurActivity = 0f;
        activeBlurEdgeAlpha = 0f;
        sparkRingAlpha = 0f;
        fluxActivity = 0f;
        fluxUnlockExpand = 0f;
        fluxUnlocking = false;
        lensActivity = 0f;
        shakeOffsetX = 0f;
        unlockRefractFadingOut = false;
        refractWeight = 1f;
        invalidateBackgroundCapture();
        hideBgBlur();
        stopLoop();
        setVisibility(GONE);
    }

    private void startLoop() {
        if (!running) {
            running = true;
            lastFrameNs = System.nanoTime();
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void stopLoop() {
        if (running) {
            running = false;
            Choreographer.getInstance().removeFrameCallback(this);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(deferredUnlockCapture1);
        removeCallbacks(deferredUnlockCapture2);
        stopLoop();
        emojiCache.clear();
        bgBlurDrawable = null;
        blurReflectionChecked = false;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;

        float rawDt = (frameTimeNanos - lastFrameNs) / 1_000_000_000f;
        lastFrameNs = frameTimeNanos;
        if (rawDt <= 0f) rawDt = 1f / 60f;
        if (rawDt > 0.05f) rawDt = 0.05f;

        float dt = rawDt * config.masterSpeed;
        simClockSec += dt;
        hueShift = (hueShift + 60f * dt) % 360f;

        float effR = getEffectiveRadius();
        float effCxBase = cx + dp(config.offsetXDp);

        // Auth error shock pulses & subtle damped horizontal jitter
        float nextShake = 0f;
        Iterator<ErrorPulse> epit = errorPulses.iterator();
        while (epit.hasNext()) {
            ErrorPulse ep = epit.next();
            ep.age += rawDt;
            if (ep.age >= ep.maxAge) {
                epit.remove();
            } else {
                float et = ep.age / ep.maxAge;
                float shakeEnv = (1f - et);
                nextShake += (float) Math.sin(et * Math.PI * 6f) * dp(5.0f) * shakeEnv * shakeEnv;
            }
        }
        shakeOffsetX = nextShake;
        if (shakeOffsetX != 0f) {
            updateHolePath();
        }

        float effCx = getEffectiveCx();
        float effCy = getEffectiveCy();

        // 1. Spawn Waves
        if (isPressed && config.enableWaves) {
            float intervalSec = Math.max(0.12f, (config.waveDurationMs / 1000f) / Math.max(1, config.waveCount));
            waveSpawnAccumSec += dt;
            while (waveSpawnAccumSec >= intervalSec) {
                waveSpawnAccumSec -= intervalSec;
                spawnWave(false);
            }
        }

        // 2. Spawn Water Drops (in Lens mode during hold, only expand on unlock or slow breathing pulse)
        if (isPressed && config.enableWaterDrop && !config.waterDropLensMode) {
            float wdInterval = Math.max(0.18f, (config.waterDropDurationMs / 1000f) / Math.max(1, config.waterDropCount));
            waterSpawnAccumSec += dt;
            while (waterSpawnAccumSec >= wdInterval) {
                waterSpawnAccumSec -= wdInterval;
                spawnWaterDrop(false);
            }
        }

        // Style #5 Liquid Lens dome envelope
        float targetLens = (isPressed && config.enableWaterDrop && config.waterDropLensMode) ? 1f : 0f;
        lensActivity += (targetLens - lensActivity) * Math.min(1f, (targetLens > lensActivity ? 14f : 8f) * dt);
        if (lensActivity < 0.01f && targetLens == 0f) lensActivity = 0f;

        // Style #1 Organic Flux envelope
        float prevFluxActivity = fluxActivity;
        if (config.enableFlux) {
            if (fluxUnlocking) {
                fluxUnlockExpand = Math.min(1f, fluxUnlockExpand + dt * 2.1f);
                fluxActivity = Math.max(0f, 1f - fluxUnlockExpand * fluxUnlockExpand);
                if (fluxUnlockExpand >= 1f) {
                    fluxUnlocking = false;
                    fluxActivity = 0f;
                    fluxUnlockExpand = 0f;
                }
            } else {
                float targetFlux = isPressed ? 1f : 0f;
                fluxActivity += (targetFlux - fluxActivity) * Math.min(1f, (targetFlux > fluxActivity ? 12f : 5.5f) * dt);
                if (fluxActivity < 0.01f && !isPressed) fluxActivity = 0f;
            }
        } else {
            fluxActivity = 0f;
        }

        // Style #3 Starburst hold pulse
        if (isPressed && config.enableFlare) {
            flareSpawnAccumSec += dt;
            if (flareSpawnAccumSec >= 0.36f) {
                flareSpawnAccumSec = 0f;
                spawnFlareBurst(false);
            }
        }

        // Sparks stream
        if (isPressed && config.enableSparks && config.sparkStreamRate > 0) {
            float intervalSec = 1f / config.sparkStreamRate;
            sparkSpawnAccumSec += dt;
            int guard = 0;
            while (sparkSpawnAccumSec >= intervalSec && guard < 10) {
                sparkSpawnAccumSec -= intervalSec;
                resolveSparkDuo(tmpDuoColors);
                sparksRenderer.spawnSingle(
                        (float) (random.nextDouble() * Math.PI * 2.0),
                        0.92f, 1f, effCx, effCy, effR, getDensity(),
                        config, tmpDuoColors[0], tmpDuoColors[1], random);
                guard++;
            }
            if (sparkSpawnAccumSec > intervalSec) sparkSpawnAccumSec = 0f;
        }

        // Emojis stream
        if (isPressed && config.enableEmojis && config.emojiContinuousRate > 0) {
            float intervalSec = 1f / config.emojiContinuousRate;
            emojiSpawnAccumSec += dt;
            while (emojiSpawnAccumSec >= intervalSec) {
                emojiSpawnAccumSec -= intervalSec;
                spawnSingleEmoji((float) (random.nextDouble() * Math.PI * 2.0), 0.9f);
            }
        }

        // Step waves
        float maxWaveAlpha = 0f;
        float leadWaveRadius = effR * 1.05f;
        float leadWaveAlpha = 0f;
        Iterator<Wave> wit = waves.iterator();
        while (wit.hasNext()) {
            Wave w = wit.next();
            w.age += dt;
            if (w.age >= w.maxAge) {
                wit.remove();
                continue;
            }
            float t = w.age / w.maxAge;
            float a = computeWaveAlpha(t);
            if (a > maxWaveAlpha) maxWaveAlpha = a;
            float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
            if (r > leadWaveRadius) {
                leadWaveRadius = r;
                leadWaveAlpha = a;
            }
        }

        // Step water drops + droplets
        float maxWdAlpha = 0f;
        float leadWdRadius = effR * 1.05f;
        float leadWdAlpha = 0f;
        Iterator<WaterDropWave> wdit = waterDrops.iterator();
        while (wdit.hasNext()) {
            WaterDropWave wd = wdit.next();
            wd.age += dt;
            if (wd.age >= wd.maxAge) {
                wdit.remove();
                continue;
            }
            float t = wd.age / wd.maxAge;
            float a = computeWaterAlpha(t);
            if (a > maxWdAlpha) maxWdAlpha = a;
            float r = wd.startRadius + (wd.endRadius - wd.startRadius) * easeOutQuart(t);
            if (r > leadWdRadius) {
                leadWdRadius = r;
                leadWdAlpha = a;
            }
        }

        Iterator<WaterDroplet> dit = droplets.iterator();
        while (dit.hasNext()) {
            WaterDroplet d = dit.next();
            d.age += dt;
            if (d.age >= d.maxAge) {
                dit.remove();
            }
        }

        // Step sparks + flare rays
        float targetRingAlpha = (isPressed && config.enableSparks) ? 1f : 0f;
        sparkRingAlpha += (targetRingAlpha - sparkRingAlpha) * Math.min(1f, (targetRingAlpha > sparkRingAlpha ? 14f : 5f) * dt);
        if (sparkRingAlpha < 0.01f && !isPressed) sparkRingAlpha = 0f;

        if (!sparksRenderer.isEmpty()) {
            sparksRenderer.step(dt, effCx, effCy, getDensity(), config);
        }
        if (!starburstRenderer.isEmpty()) {
            starburstRenderer.step(dt);
        }

        // Step physics emojis
        if (!particles.isEmpty()) {
            float drag = Math.max(0.1f, config.emojiDrag);
            float damp = (float) Math.exp(-drag * dt);
            float gravityPx = 0f;
            if (config.emojiGravityMode == AnimConfig.GRAVITY_UP) {
                gravityPx = -dp(165f);
            } else if (config.emojiGravityMode == AnimConfig.GRAVITY_DOWN) {
                gravityPx = dp(260f);
            }

            Iterator<EmojiParticle> pit = particles.iterator();
            while (pit.hasNext()) {
                EmojiParticle p = pit.next();
                p.age += dt;
                if (p.age >= p.maxAge) {
                    pit.remove();
                    continue;
                }
                p.vx *= damp;
                p.vy *= damp;
                p.vy += gravityPx * dt;
                float wobble = (float) Math.sin(p.age * p.wobbleFreq + p.wobblePhase) * p.wobbleAmp * dt;
                p.x += p.vx * dt + p.perpX * wobble;
                p.y += p.vy * dt + p.perpY * wobble;
                p.angle += p.angularVel * dt;
            }
        }

        // Smart System Blur throttling: skip redundant SurfaceFlinger blur when WaterDrop already has liveBg
        boolean waveBlurActive = config.enableWaves && config.systemBgBlurEnabled && (isPressed || !waves.isEmpty());
        boolean hasWaterBg = config.enableWaterDrop && isRefractionAllowedNow() && liveBgBitmap != null && !liveBgBitmap.isRecycled();
        boolean wdFallbackBlurActive = config.enableWaterDrop && config.waterDropBlurRadiusPx > 0
                && !hasWaterBg && !(isAodSession && config.aodDisableRefraction)
                && (isPressed || !waterDrops.isEmpty() || lensActivity > 0.01f);
        boolean blurActive = waveBlurActive || wdFallbackBlurActive;

        float combinedMaxAlpha = Math.max(
                waveBlurActive ? maxWaveAlpha : 0f,
                wdFallbackBlurActive ? Math.max(maxWdAlpha, lensActivity * 0.85f) : 0f);
        float combinedLeadAlpha = Math.max(
                waveBlurActive ? leadWaveAlpha : 0f,
                wdFallbackBlurActive ? leadWdAlpha : 0f);
        float matchedRadius = waveBlurActive && wdFallbackBlurActive
                ? Math.max(leadWaveRadius, leadWdRadius)
                : (waveBlurActive ? leadWaveRadius : Math.max(leadWdRadius, effR * 1.9f));

        float targetBlur = blurActive
                ? Math.max(isPressed ? 0.85f : 0f, Math.max(combinedMaxAlpha, combinedLeadAlpha))
                : 0f;
        float lerpRate = targetBlur > bgBlurActivity ? 12f : 6.0f;
        bgBlurActivity += (targetBlur - bgBlurActivity) * Math.min(1f, lerpRate * dt);
        if (bgBlurActivity < 0.01f && !isPressed && waves.isEmpty() && waterDrops.isEmpty() && lensActivity <= 0.01f) {
            bgBlurActivity = 0f;
        }
        activeBlurCircleRadius = matchedRadius;
        activeBlurEdgeAlpha = waveBlurActive ? bgBlurActivity : 0f;

        int targetBlurPx = 0;
        if (waveBlurActive) targetBlurPx = Math.max(targetBlurPx, Math.min(45, config.systemBgBlurRadiusPx));
        if (wdFallbackBlurActive) targetBlurPx = Math.max(targetBlurPx, Math.min(45, config.waterDropBlurRadiusPx));
        updateSystemBackgroundBlur(matchedRadius, bgBlurActivity, targetBlurPx, waveBlurActive);

        // Unlock transition fade
        if (unlockRefractFadingOut) {
            unlockFadeElapsedSec += rawDt;
            float fadeK = Math.max(0f, 1f - unlockFadeElapsedSec / 0.14f);
            refractWeight = fadeK;
            if (fadeK <= 0.005f) {
                unlockRefractFadingOut = false;
                refractWeight = 0f;
                setLiveBackground(null, 0f, 0f, 1f, 1f);
            }
        }

        // Only invalidate child views that have active or just-cleared visuals
        if (!waterDrops.isEmpty() || lensActivity > 0.01f) {
            waterDropView.invalidate();
        }
        if (fluxActivity > 0.01f || prevFluxActivity > 0.01f) {
            fluxView.invalidate();
        }
        if (!waves.isEmpty() || activeBlurEdgeAlpha > 0.01f || sparkRingAlpha > 0.01f) {
            waveGlowView.invalidate();
        }
        if (!waves.isEmpty() || !droplets.isEmpty() || !sparksRenderer.isEmpty()
                || !starburstRenderer.isEmpty() || !particles.isEmpty() || !errorPulses.isEmpty()) {
            foregroundView.invalidate();
        }

        boolean allIdle = !isPressed
                && waves.isEmpty()
                && waterDrops.isEmpty()
                && droplets.isEmpty()
                && lensActivity <= 0.01f
                && fluxActivity <= 0.01f
                && sparksRenderer.isEmpty()
                && starburstRenderer.isEmpty()
                && particles.isEmpty()
                && errorPulses.isEmpty()
                && bgBlurActivity <= 0.01f
                && sparkRingAlpha <= 0.01f;

        if (allIdle) {
            shakeOffsetX = 0f;
            if (effCx != effCxBase) updateHolePath();
            invalidateBackgroundCapture();
            hideBgBlur();
            stopLoop();
            setVisibility(GONE);
            if (onAllAnimationsFinished != null) {
                onAllAnimationsFinished.run();
            }
            return;
        }

        Choreographer.getInstance().postFrameCallback(this);
    }

    private void spawnWave(boolean isUnlockPulse) {
        if (waves.size() >= MAX_WAVES) {
            waves.remove(0);
        }
        Wave w = new Wave();
        float r0 = getEffectiveRadius();
        w.startRadius = r0 * 0.96f;
        float mult = config.waveMaxRadiusMultiplier * (isUnlockPulse ? 1.22f : 1.0f);
        w.endRadius = r0 * mult;
        w.maxAge = (config.waveDurationMs / 1000f) * (isUnlockPulse ? 0.92f : 1.0f);
        w.isUnlockPulse = isUnlockPulse;
        resolveDuoColors(config.waveColorMode, config.waveCustomColor, config.waveCustomColor2, waves.size(), tmpDuoColors);
        w.color = tmpDuoColors[0];
        w.strokeWidth = dp(config.waveStrokeDp) * (isUnlockPulse ? 1.3f : 1.0f);
        waves.add(w);
    }

    private void spawnWaterDrop(boolean isUnlockPulse) {
        if (waterDrops.size() >= MAX_WATER_DROPS) {
            waterDrops.remove(0);
        }
        WaterDropWave wd = new WaterDropWave();
        float r0 = getEffectiveRadius();
        wd.startRadius = r0 * 0.94f;
        float mult = config.waterDropMaxRadiusMultiplier * (isUnlockPulse ? 1.20f : 1.0f);
        wd.endRadius = r0 * mult;
        wd.maxAge = (config.waterDropDurationMs / 1000f) * (isUnlockPulse ? 0.94f : 1.0f);
        wd.bandWidth = Math.max(dp(18f), r0 * 0.36f) * (isUnlockPulse ? 1.15f : 1.0f);
        resolveWaterDuoColors(waterDrops.size(), tmpDuoColors);
        wd.color = tmpDuoColors[0];
        wd.isUnlockPulse = isUnlockPulse;
        waterDrops.add(wd);

        if (config.waterDropDroplets) {
            int count = config.waterDropDropletCount + (isUnlockPulse ? 6 : 0);
            spawnWaterDroplets(count, r0, wd.endRadius, wd.maxAge, wd.color, isUnlockPulse);
        }
    }

    private void spawnWaterDroplets(int count, float r0, float endR, float baseDurationSec, int color, boolean isUnlockPulse) {
        if (count <= 0) return;
        float step = (float) (Math.PI * 2.0 / count);
        float baseOffset = random.nextFloat() * 6.283f;
        for (int i = 0; i < count; i++) {
            if (droplets.size() >= MAX_DROPLETS) {
                droplets.remove(0);
            }
            WaterDroplet d = new WaterDroplet();
            d.angle = baseOffset + i * step + (random.nextFloat() - 0.5f) * step * 0.85f;
            d.startRadius = r0 * (1.00f + random.nextFloat() * 0.16f);
            float travelScale = (0.58f + random.nextFloat() * 0.52f) * (isUnlockPulse ? 1.08f : 1.0f);
            d.endRadius = d.startRadius + (endR - r0) * travelScale;
            d.swirlAmp = (random.nextFloat() - 0.5f) * 0.34f;
            d.sizePx = dp(2.0f + random.nextFloat() * 2.2f);
            d.maxAge = baseDurationSec * (0.72f + random.nextFloat() * 0.36f);
            d.twinklePhase = random.nextFloat() * 6.283f;
            d.color = color;
            droplets.add(d);
        }
    }

    private void spawnSparkBurstSafe(int count, float speedMul) {
        resolveSparkDuo(tmpDuoColors);
        sparksRenderer.spawnBurst(count, speedMul,
                getEffectiveCx(), getEffectiveCy(), getEffectiveRadius(), getDensity(),
                config, tmpDuoColors[0], tmpDuoColors[1], random);
    }

    private void spawnFlareBurst(boolean isUnlockPulse) {
        resolveDuoColors(config.flareColorMode, config.flareCustomColor, config.flareCustomColor2, 0, tmpDuoColors);
        int rays = isUnlockPulse ? config.flareRayCount : Math.max(6, config.flareRayCount / 2);
        starburstRenderer.spawnBurst(rays, isUnlockPulse, getEffectiveRadius(), getDensity(),
                config, tmpDuoColors[0], tmpDuoColors[1], random);
    }

    private void spawnEmojiBurst(int count, float speedMultiplier) {
        if (count <= 0) return;
        float step = (float) (Math.PI * 2.0 / count);
        float baseOffset = (float) (random.nextDouble() * Math.PI * 2.0);
        for (int i = 0; i < count; i++) {
            float angle = baseOffset + i * step + (random.nextFloat() - 0.5f) * step * 0.65f;
            spawnSingleEmoji(angle, speedMultiplier);
        }
    }

    private void spawnSingleEmoji(float angleRad, float speedMultiplier) {
        if (particles.size() >= MAX_PARTICLES) {
            particles.remove(0);
        }
        List<String> list = config.parseEmojis();
        String emoji = list.get(random.nextInt(list.size()));

        float effCx = getEffectiveCx();
        float effCy = getEffectiveCy();
        float effR = getEffectiveRadius();

        float dirX = (float) Math.cos(angleRad);
        float dirY = (float) Math.sin(angleRad);
        float startDist = effR * (0.88f + random.nextFloat() * 0.22f);
        float baseSpeed = dp(245f) * config.emojiSpeed * speedMultiplier * (0.72f + random.nextFloat() * 0.55f);

        EmojiParticle p = new EmojiParticle();
        p.emoji = emoji;
        p.x = effCx + dirX * startDist;
        p.y = effCy + dirY * startDist;
        p.vx = dirX * baseSpeed;
        p.vy = dirY * baseSpeed;
        if (config.emojiGravityMode == AnimConfig.GRAVITY_UP) {
            p.vy -= dp(45f) * config.emojiSpeed;
        }
        p.perpX = -dirY;
        p.perpY = dirX;
        p.angle = (random.nextFloat() - 0.5f) * 24f;
        p.angularVel = (random.nextFloat() - 0.5f) * 75f;
        p.baseScale = 0.82f + random.nextFloat() * 0.36f;
        p.wobblePhase = random.nextFloat() * 6.283f;
        p.wobbleFreq = 4.5f + random.nextFloat() * 4.5f;
        p.wobbleAmp = dp(18f + random.nextFloat() * 18f);
        p.maxAge = (config.emojiLifetimeMs / 1000f) * (0.85f + random.nextFloat() * 0.35f);
        particles.add(p);
    }

    private void resolveDuoColors(int mode, int custom1, int custom2, int index, int[] out) {
        if (mode == AnimConfig.COLOR_RAINBOW) {
            float hue1 = (hueShift + index * 48f) % 360f;
            float hue2 = (hue1 + 75f) % 360f;
            out[0] = Color.HSVToColor(255, new float[]{hue1, 0.80f, 1.0f});
            out[1] = Color.HSVToColor(255, new float[]{hue2, 0.80f, 1.0f});
        } else if (mode == AnimConfig.COLOR_DUO) {
            out[0] = custom1 | 0xFF000000;
            out[1] = custom2 | 0xFF000000;
        } else if (mode == AnimConfig.COLOR_CUSTOM) {
            out[0] = custom1 | 0xFF000000;
            out[1] = shiftHue(out[0], 16f);
        } else {
            out[0] = getSystemAccent(android.R.color.system_accent1_200, 0xFF80D8FF);
            out[1] = getSystemAccent(android.R.color.system_accent1_400, 0xFF38BDF8);
        }
    }

    private void resolveWaterDuoColors(int index, int[] out) {
        if (config.waterDropColorMode == AnimConfig.WATER_COLOR_ACCENT) {
            out[0] = getSystemAccent(android.R.color.system_accent1_200, 0xFF8EEBFF);
            out[1] = getSystemAccent(android.R.color.system_accent1_400, 0xFF38BDF8);
        } else if (config.waterDropColorMode == AnimConfig.WATER_COLOR_RAINBOW) {
            float hue1 = (hueShift + index * 52f) % 360f;
            out[0] = Color.HSVToColor(255, new float[]{hue1, 0.72f, 1.0f});
            out[1] = Color.HSVToColor(255, new float[]{(hue1 + 65f) % 360f, 0.72f, 1.0f});
        } else if (config.waterDropColorMode == AnimConfig.WATER_COLOR_CUSTOM) {
            out[0] = config.waterDropCustomColor | 0xFF000000;
            out[1] = config.waterDropCustomColor2 | 0xFF000000;
        } else {
            out[0] = 0xFF8CF2FF;
            out[1] = 0xFFC4F8FF;
        }
    }

    private void resolveSparkDuo(int[] out) {
        if (config.sparkPalette == AnimConfig.SPARK_PALETTE_MATCH_WAVE) {
            resolveDuoColors(config.waveColorMode, config.waveCustomColor, config.waveCustomColor2, 0, out);
        } else if (config.sparkPalette == AnimConfig.SPARK_PALETTE_DUO) {
            out[0] = config.sparkCustomColor | 0xFF000000;
            out[1] = config.sparkCustomColor2 | 0xFF000000;
        } else if (config.sparkPalette == AnimConfig.SPARK_PALETTE_GOLD) {
            out[0] = 0xFFFFE082;
            out[1] = 0xFFFF8A65;
        } else {
            out[0] = 0xFF5CE1FF;
            out[1] = 0xFFE0FAFF;
        }
    }

    private int getSystemAccent(int resId, int fallback) {
        try {
            return getResources().getColor(resId, getContext().getTheme());
        } catch (Throwable t) {
            return fallback;
        }
    }

    private static int shiftHue(int argb, float deltaDeg) {
        float[] hsv = new float[3];
        Color.colorToHSV(argb, hsv);
        hsv[0] = (hsv[0] + deltaDeg) % 360f;
        hsv[2] = Math.min(1f, hsv[2] * 1.08f);
        return Color.HSVToColor(255, hsv);
    }

    private void ensureBgBlurDrawable() {
        if (bgBlurDrawable != null || blurReflectionChecked || !blurSupported) return;
        if (!isAttachedToWindow()) return;

        try {
            Object viewRoot = View.class.getMethod("getViewRootImpl").invoke(this);
            if (viewRoot == null) return;
            blurReflectionChecked = true;
            mCreateBgBlurDrawable = viewRoot.getClass().getMethod("createBackgroundBlurDrawable");
            Object drawable = mCreateBgBlurDrawable.invoke(viewRoot);
            if (drawable instanceof Drawable) {
                bgBlurDrawable = (Drawable) drawable;
                Class<?> cls = drawable.getClass();
                mSetBlurRadius = cls.getMethod("setBlurRadius", int.class);
                mSetCornerRadius = cls.getMethod("setCornerRadius", float.class);
                mSetColor = cls.getMethod("setColor", int.class);
                mSetColor.invoke(bgBlurDrawable, Color.TRANSPARENT);
                bgBlurView.setBackground(bgBlurDrawable);
            }
        } catch (Throwable ignored) {
            blurReflectionChecked = true;
            bgBlurDrawable = null;
        }
    }

    private void updateSystemBackgroundBlur(float matchedRadiusPx, float activity, int maxBlurPx, boolean allowFeather) {
        if (maxBlurPx <= 0 || activity <= 0.01f) {
            hideBgBlur();
            return;
        }
        ensureBgBlurDrawable();
        if (bgBlurDrawable == null) {
            hideBgBlur();
            return;
        }

        try {
            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();
            float minR = getEffectiveRadius() * 1.05f;
            float maxMult = Math.max(config.waveMaxRadiusMultiplier, config.waterDropMaxRadiusMultiplier);
            float maxR = getEffectiveRadius() * Math.max(1.4f, maxMult * 1.05f);
            float r = Math.max(minR, Math.min(maxR, matchedRadiusPx));

            int left = Math.round(effCx - r);
            int top = Math.round(effCy - r);
            int size = Math.max(2, Math.round(r * 2f));

            float normExp = Math.max(0f, Math.min(1f, (r - minR) / Math.max(1f, maxR - minR)));
            boolean useFeather = !allowFeather || config.systemBgBlurFeather;
            float featherAtten = useFeather ? (1f - 0.55f * normExp * normExp) : 1f;
            int blurPx = Math.max(1, Math.round(maxBlurPx * activity * featherAtten));
            int alphaInt = Math.min(255, Math.max(0, Math.round(255f * activity)));

            boolean boundsChanged = (left != lastBgBlurLeft || top != lastBgBlurTop || size != lastBgBlurSize);
            boolean blurChanged = (blurPx != lastBgBlurPx || alphaInt != lastBgBlurAlpha);
            if (!boundsChanged && !blurChanged && bgBlurView.getVisibility() == VISIBLE) {
                return;
            }

            if (bgBlurView.getVisibility() != VISIBLE) {
                bgBlurView.setVisibility(VISIBLE);
            }
            if (boundsChanged) {
                lastBgBlurLeft = left;
                lastBgBlurTop = top;
                lastBgBlurSize = size;
                bgBlurView.setLeftTopRightBottom(left, top, left + size, top + size);
                bgBlurDrawable.setBounds(0, 0, size, size);
                mSetCornerRadius.invoke(bgBlurDrawable, size * 0.5f);
            }
            if (blurChanged) {
                lastBgBlurPx = blurPx;
                lastBgBlurAlpha = alphaInt;
                mSetBlurRadius.invoke(bgBlurDrawable, blurPx);
                bgBlurDrawable.setAlpha(alphaInt);
            }
            bgBlurView.invalidate();
        } catch (Throwable ignored) {
            hideBgBlur();
        }
    }

    private void hideBgBlur() {
        lastBgBlurLeft = Integer.MIN_VALUE;
        lastBgBlurTop = Integer.MIN_VALUE;
        lastBgBlurSize = -1;
        lastBgBlurPx = -1;
        lastBgBlurAlpha = -1;
        if (bgBlurView.getVisibility() != GONE) {
            bgBlurView.setVisibility(GONE);
        }
        if (bgBlurDrawable != null && mSetBlurRadius != null) {
            try {
                mSetBlurRadius.invoke(bgBlurDrawable, 0);
                bgBlurDrawable.setAlpha(0);
            } catch (Throwable ignored) {
            }
        }
    }

    private static float computeWaveAlpha(float t) {
        if (t < 0.12f) {
            return t / 0.12f;
        }
        float f = (t - 0.12f) / 0.88f;
        return (float) Math.pow(1f - f, 1.75);
    }

    private static float computeWaterAlpha(float t) {
        if (t < 0.08f) {
            return t / 0.08f;
        }
        if (t < 0.34f) {
            return 1f;
        }
        float f = (t - 0.34f) / 0.66f;
        return (float) Math.pow(1f - f, 1.55);
    }

    private static float easeOutCubic(float t) {
        float inv = 1f - t;
        return 1f - inv * inv * inv;
    }

    private static float easeOutQuart(float t) {
        float inv = 1f - t;
        float inv2 = inv * inv;
        return 1f - inv2 * inv2;
    }

    private float getDensity() {
        return getResources().getDisplayMetrics().density;
    }

    private float dp(float v) {
        return v * getDensity();
    }

    private float sp(float v) {
        return v * getResources().getDisplayMetrics().scaledDensity;
    }

    private static final class Wave {
        float startRadius;
        float endRadius;
        float age;
        float maxAge;
        int color;
        float strokeWidth;
        boolean isUnlockPulse;
    }

    private static final class WaterDropWave {
        float startRadius;
        float endRadius;
        float age;
        float maxAge;
        float bandWidth;
        int color;
        boolean isUnlockPulse;
    }

    private static final class WaterDroplet {
        float angle;
        float startRadius;
        float endRadius;
        float swirlAmp;
        float sizePx;
        float age;
        float maxAge;
        float twinklePhase;
        int color;
    }

    private static final class EmojiParticle {
        String emoji;
        float x, y;
        float vx, vy;
        float perpX, perpY;
        float angle, angularVel;
        float baseScale;
        float wobblePhase, wobbleFreq, wobbleAmp;
        float age, maxAge;
    }

    private static final class ErrorPulse {
        float startRadius;
        float endRadius;
        float age;
        float maxAge;
    }

    /**
     * Volumetric Water Drop + Style #5 Liquid Lens dome (AGSL on Android 13+, clean fallback below).
     */
    private final class WaterDropView extends View {
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private WaterDropShader waterShader;
        private boolean shaderFailed = false;

        WaterDropView(Context context) {
            super(context);
            fallbackRingPaint.setStyle(Paint.Style.STROKE);
            fallbackHaloPaint.setStyle(Paint.Style.FILL);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (waterDrops.isEmpty() && lensActivity <= 0.01f) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();
            float r0 = getEffectiveRadius();
            float masterAlpha = getEffectiveMasterAlpha();

            boolean useShader = Build.VERSION.SDK_INT >= 33 && !shaderFailed && canvas.isHardwareAccelerated();
            if (useShader) {
                try {
                    if (waterShader == null) {
                        waterShader = new WaterDropShader();
                        liveBgDirty = true;
                        android.util.Log.i("FingerprintFX.Shader", "WaterDropShader compiled OK");
                    }
                    boolean refrAllowed = isRefractionAllowedNow();
                    if (liveBgDirty) {
                        liveBgDirty = false;
                        if (refrAllowed && liveBgBitmap != null && !liveBgBitmap.isRecycled()) {
                            waterShader.setBackgroundTexture(liveBgBitmap, liveBgOffsetX, liveBgOffsetY, liveBgScaleX, liveBgScaleY);
                        } else {
                            waterShader.setBackgroundTexture(null, 0f, 0f, 1f, 1f);
                        }
                    } else if (!refrAllowed && waterShader.hasBackgroundTexture()) {
                        waterShader.setBackgroundTexture(null, 0f, 0f, 1f, 1f);
                    }

                    resolveWaterDuoColors(Math.max(0, waterDrops.size() - 1), tmpDuoColors);
                    float refractPx = refrAllowed ? dp(20f) * config.waterDropRefractionStrength : 0f;
                    waterShader.setOptics(
                            effCx,
                            effCy,
                            refractPx,
                            config.waterDropDispersion,
                            config.waterDropBlurRadiusPx,
                            config.waterDropGlow,
                            tmpDuoColors[0],
                            tmpDuoColors[1],
                            systemCaptureMode ? refractWeight : 1f,
                            masterAlpha
                    );

                    float maxExtent = 0f;
                    if (lensActivity > 0.01f && config.waterDropLensMode) {
                        float breathe = 1f + 0.05f * (float) Math.sin(simClockSec * 3.8f);
                        float outerR = r0 * 2.25f * breathe;
                        waterShader.setLens(outerR, r0 * 0.94f, config.waterDropLensStrength, lensActivity);
                        maxExtent = Math.max(maxExtent, outerR * 1.15f);
                    } else {
                        waterShader.setLens(0f, 0f, 0f, 0f);
                    }

                    int activeCount = waterDrops.size();
                    for (int slot = 0; slot < MAX_WATER_DROPS; slot++) {
                        int idx = activeCount - 1 - slot;
                        if (idx >= 0) {
                            WaterDropWave wd = waterDrops.get(idx);
                            float t = wd.age / wd.maxAge;
                            float alpha = computeWaterAlpha(t) * (wd.isUnlockPulse ? 1.0f : 0.92f);
                            float r = wd.startRadius + (wd.endRadius - wd.startRadius) * easeOutQuart(t);
                            float bw = wd.bandWidth * (0.92f + 0.35f * t);
                            waterShader.setWaveSlot(slot, r, t, alpha, bw);
                            maxExtent = Math.max(maxExtent, r + bw * 2.4f);
                        } else {
                            waterShader.setWaveSlot(slot, 0f, 0f, 0f, 10f);
                        }
                    }

                    if (maxExtent > 2f) {
                        shaderPaint.setShader(waterShader);
                        canvas.drawCircle(effCx, effCy, maxExtent, shaderPaint);
                    }
                } catch (Throwable t) {
                    shaderFailed = true;
                    android.util.Log.e("FingerprintFX.Shader", "WaterDropShader error: " + t.getMessage(), t);
                    drawFallback(canvas, effCx, effCy, masterAlpha);
                }
            } else {
                drawFallback(canvas, effCx, effCy, masterAlpha);
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }

        private void drawFallback(Canvas canvas, float effCx, float effCy, float masterAlpha) {
            for (int i = 0; i < waterDrops.size(); i++) {
                WaterDropWave wd = waterDrops.get(i);
                float t = wd.age / wd.maxAge;
                float alpha = computeWaterAlpha(t) * masterAlpha;
                if (alpha <= 0.005f) continue;

                float r = wd.startRadius + (wd.endRadius - wd.startRadius) * easeOutQuart(t);
                float bw = wd.bandWidth;
                int rgb = wd.color & 0x00FFFFFF;

                int haloA = Math.min(255, Math.round(58 * alpha * config.waterDropGlow));
                int[] cols = new int[]{rgb, (haloA << 24) | rgb, rgb};
                float[] stops = new float[]{0.45f, 0.78f, 1.0f};
                fallbackHaloPaint.setShader(new RadialGradient(effCx, effCy, Math.max(2f, r + bw),
                        cols, stops, Shader.TileMode.CLAMP));
                canvas.drawCircle(effCx, effCy, r + bw, fallbackHaloPaint);

                int rimA = Math.min(255, Math.round(205 * alpha * config.waterDropGlow));
                fallbackRingPaint.setColor((rimA << 24) | 0x00FFFFFF);
                fallbackRingPaint.setStrokeWidth(Math.max(dp(2f), bw * 0.24f * (1f - 0.3f * t)));
                canvas.drawCircle(effCx, effCy, r, fallbackRingPaint);

                if (t > 0.08f) {
                    float echoR = Math.max(wd.startRadius * 0.85f, r - bw * 1.48f);
                    fallbackRingPaint.setColor((Math.min(255, Math.round(rimA * 0.55f)) << 24) | rgb);
                    fallbackRingPaint.setStrokeWidth(Math.max(dp(1.2f), bw * 0.16f));
                    canvas.drawCircle(effCx, effCy, echoR, fallbackRingPaint);
                }
            }
        }
    }

    /**
     * Style #1: Organic Flux Plasma Ribbon layer (single-pass AGSL shader on API 33+, fallback below).
     */
    private final class FluxView extends View {
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private FluxShader fluxShader;
        private boolean shaderFailed = false;

        FluxView(Context context) {
            super(context);
            fallbackPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!config.enableFlux || fluxActivity <= 0.01f) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();
            float r0 = getEffectiveRadius();
            float maxR = r0 * config.fluxMaxRadiusMultiplier;
            float masterAlpha = getEffectiveMasterAlpha();
            resolveDuoColors(config.fluxColorMode, config.fluxCustomColor, config.fluxCustomColor2, 0, tmpDuoColors);

            if (Build.VERSION.SDK_INT >= 33 && !shaderFailed && canvas.isHardwareAccelerated()) {
                try {
                    if (fluxShader == null) {
                        fluxShader = new FluxShader();
                    }
                    fluxShader.setParams(
                            effCx, effCy, r0, maxR,
                            simClockSec,
                            config.fluxTurbulence,
                            config.fluxThickness,
                            config.fluxRibbonCount,
                            fluxUnlockExpand,
                            fluxActivity,
                            masterAlpha,
                            tmpDuoColors[0], tmpDuoColors[1]
                    );
                    shaderPaint.setShader(fluxShader);
                    canvas.drawCircle(effCx, effCy, maxR * 1.15f, shaderPaint);
                } catch (Throwable t) {
                    shaderFailed = true;
                    drawFallback(canvas, effCx, effCy, r0, maxR, masterAlpha);
                }
            } else {
                drawFallback(canvas, effCx, effCy, r0, maxR, masterAlpha);
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }

        private void drawFallback(Canvas canvas, float cx, float cy, float r0, float maxR, float masterAlpha) {
            float rad = r0 * 1.12f + (maxR - r0 * 1.12f) * fluxUnlockExpand;
            int a = Math.min(255, Math.round(180f * fluxActivity * masterAlpha));
            fallbackPaint.setColor((a << 24) | (tmpDuoColors[0] & 0x00FFFFFF));
            fallbackPaint.setStrokeWidth(dp(4.5f) * config.fluxThickness);
            canvas.drawCircle(cx, cy, rad, fallbackPaint);
        }
    }

    /**
     * Single-pass GPU Wave Circles (WaveShader on API 33+, zero fullscreen RenderEffect FBO)
     * plus Spark perimeter glow ring.
     */
    private final class WaveGlowView extends View {
        private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private WaveShader waveShader;
        private boolean shaderFailed = false;

        WaveGlowView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean hasWaves = !waves.isEmpty();
            boolean hasFeather = config.enableWaves && config.systemBgBlurEnabled
                    && config.systemBgBlurFeather && activeBlurEdgeAlpha > 0.02f;
            boolean hasSparkRing = config.enableSparks && sparkRingAlpha > 0.02f;
            if (!hasWaves && !hasFeather && !hasSparkRing) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();
            float masterAlpha = getEffectiveMasterAlpha();

            if (hasWaves || hasFeather) {
                if (Build.VERSION.SDK_INT >= 33 && !shaderFailed && canvas.isHardwareAccelerated()) {
                    try {
                        if (waveShader == null) {
                            waveShader = new WaveShader();
                        }
                        float blurPx = config.waveRingBlurEnabled ? dp(config.waveRingBlurRadiusDp) : dp(1.5f);
                        resolveDuoColors(config.waveColorMode, config.waveCustomColor, config.waveCustomColor2, 0, tmpDuoColors);
                        float featherR = hasFeather ? activeBlurCircleRadius * 1.16f : 0f;
                        float featherA = hasFeather ? activeBlurEdgeAlpha : 0f;
                        waveShader.setParams(effCx, effCy, blurPx, tmpDuoColors[0], tmpDuoColors[1],
                                featherR, featherA, masterAlpha);

                        float maxExtent = featherR;
                        int count = waves.size();
                        for (int slot = 0; slot < MAX_WAVES; slot++) {
                            int idx = count - 1 - slot;
                            if (idx >= 0) {
                                Wave w = waves.get(idx);
                                float t = w.age / w.maxAge;
                                float alpha = computeWaveAlpha(t) * (w.isUnlockPulse ? 1.0f : 0.90f);
                                float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
                                float sw = w.strokeWidth * (1.45f - 0.35f * t);
                                float mixVal = (slot % 2 == 0) ? 0.15f : 0.85f;
                                waveShader.setWaveSlot(slot, r, alpha, sw, mixVal);
                                maxExtent = Math.max(maxExtent, r + (sw * 1.15f + blurPx) * 2.6f);
                            } else {
                                waveShader.setWaveSlot(slot, 0f, 0f, 4f, 0f);
                            }
                        }
                        if (maxExtent > 2f) {
                            shaderPaint.setShader(waveShader);
                            canvas.drawCircle(effCx, effCy, maxExtent, shaderPaint);
                        }
                    } catch (Throwable t) {
                        shaderFailed = true;
                        drawFallbackWaves(canvas, effCx, effCy, masterAlpha);
                    }
                } else {
                    drawFallbackWaves(canvas, effCx, effCy, masterAlpha);
                }
            }

            if (hasSparkRing) {
                resolveSparkDuo(tmpDuoColors);
                int a = Math.min(255, Math.round(130f * sparkRingAlpha * masterAlpha));
                ringPaint.setColor((a << 24) | (tmpDuoColors[0] & 0x00FFFFFF));
                ringPaint.setStrokeWidth(dp(4.0f));
                canvas.drawCircle(effCx, effCy, getEffectiveRadius() * 1.06f, ringPaint);
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }

        private void drawFallbackWaves(Canvas canvas, float effCx, float effCy, float masterAlpha) {
            for (int i = 0; i < waves.size(); i++) {
                Wave w = waves.get(i);
                float t = w.age / w.maxAge;
                float alpha = computeWaveAlpha(t) * masterAlpha;
                if (alpha <= 0.005f) continue;
                float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
                int rgb = w.color & 0x00FFFFFF;
                ringPaint.setColor((Math.min(255, Math.round(190f * alpha)) << 24) | rgb);
                ringPaint.setStrokeWidth(w.strokeWidth * (1.35f - 0.35f * t));
                canvas.drawCircle(effCx, effCy, r, ringPaint);
            }
        }
    }

    /**
     * Unblurred crisp layer rendering:
     * - Water Drop glowing micro-droplets
     * - Starburst / Flare radial spikes (Style #3)
     * - Overhauled Sparks orbital glowing ribbons (SparksRenderer)
     * - Cached GPU Bitmap Emoji Sprites (EmojiSpriteCache)
     * - Auth Error crimson pulse rings
     */
    private final class ForegroundView extends View {
        private final Paint coreRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropletGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dropletHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint errorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ForegroundView(Context context) {
            super(context);
            coreRingPaint.setStyle(Paint.Style.STROKE);
            errorPaint.setStyle(Paint.Style.STROKE);
            dropletGlowPaint.setStyle(Paint.Style.FILL);
            dropletHeadPaint.setStyle(Paint.Style.FILL);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                dropletGlowPaint.setBlendMode(BlendMode.PLUS);
                dropletHeadPaint.setBlendMode(BlendMode.PLUS);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean hasWaves = !waves.isEmpty();
            boolean hasDroplets = !droplets.isEmpty();
            boolean hasSparks = !sparksRenderer.isEmpty();
            boolean hasFlare = !starburstRenderer.isEmpty();
            boolean hasParticles = !particles.isEmpty();
            boolean hasErrors = !errorPulses.isEmpty();
            if (!hasWaves && !hasDroplets && !hasSparks && !hasFlare && !hasParticles && !hasErrors) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();
            float masterAlpha = getEffectiveMasterAlpha();

            // 1. Crisp core highlight of Wave Circles
            if (hasWaves) {
                for (int i = 0; i < waves.size(); i++) {
                    Wave w = waves.get(i);
                    float t = w.age / w.maxAge;
                    float alpha = computeWaveAlpha(t) * masterAlpha;
                    if (alpha <= 0.005f) continue;
                    float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
                    coreRingPaint.setColor((Math.min(255, Math.round(130f * alpha)) << 24) | (w.color & 0x00FFFFFF));
                    coreRingPaint.setStrokeWidth(Math.max(1.4f, w.strokeWidth * 0.40f * (1f - 0.3f * t)));
                    canvas.drawCircle(effCx, effCy, r, coreRingPaint);
                }
            }

            // 2. Water Drop luminous drifting micro-droplets
            if (hasDroplets) {
                for (int i = 0; i < droplets.size(); i++) {
                    WaterDroplet d = droplets.get(i);
                    float t = d.age / d.maxAge;
                    if (t >= 1f) continue;

                    float env = t < 0.14f ? (t / 0.14f) : (float) Math.pow(1f - (t - 0.14f) / 0.86f, 1.45);
                    float twinkle = 0.78f + 0.22f * (float) Math.sin(t * 7.5f + d.twinklePhase);
                    float alpha = Math.max(0f, Math.min(1f, env * twinkle * config.waterDropGlow * masterAlpha));
                    if (alpha <= 0.01f) continue;

                    float r = d.startRadius + (d.endRadius - d.startRadius) * easeOutQuart(t);
                    float ang = d.angle + d.swirlAmp * (float) Math.sin(t * Math.PI * 0.85);
                    float dx = effCx + (float) Math.cos(ang) * r;
                    float dy = effCy + (float) Math.sin(ang) * r;

                    int rgb = d.color & 0x00FFFFFF;
                    float rad = d.sizePx * (0.85f + 0.25f * (1f - t));

                    dropletGlowPaint.setColor((Math.min(255, Math.round(52 * alpha)) << 24) | rgb);
                    canvas.drawCircle(dx, dy, rad * 3.6f, dropletGlowPaint);

                    dropletGlowPaint.setColor((Math.min(255, Math.round(135 * alpha)) << 24) | rgb);
                    canvas.drawCircle(dx, dy, rad * 2.0f, dropletGlowPaint);

                    dropletHeadPaint.setColor((Math.min(255, Math.round(248 * alpha)) << 24) | 0x00FFFFFF);
                    canvas.drawCircle(dx, dy, rad * 0.85f, dropletHeadPaint);
                }
            }

            // 3. Starburst / Flare radial rays (Style #3)
            if (hasFlare) {
                starburstRenderer.draw(canvas, effCx, effCy, config, masterAlpha);
            }

            // 4. Orbital Vortex Sparks (batched additive feathered ribbons)
            if (hasSparks) {
                sparksRenderer.draw(canvas, config, masterAlpha);
            }

            // 5. Pre-cached Physics Emojis
            if (hasParticles) {
                float textSize = sp(config.emojiSizeSp);
                for (int i = 0; i < particles.size(); i++) {
                    EmojiParticle p = particles.get(i);
                    float t = p.age / p.maxAge;
                    if (t >= 1f) continue;

                    float alpha;
                    if (t < 0.10f) {
                        alpha = t / 0.10f;
                    } else if (t > 0.62f) {
                        float fade = (t - 0.62f) / 0.38f;
                        alpha = 1f - fade * fade;
                    } else {
                        alpha = 1f;
                    }

                    float popScale;
                    if (t < 0.16f) {
                        float k = t / 0.16f;
                        popScale = 0.25f + 0.85f * (float) Math.sin(k * Math.PI * 0.65);
                    } else if (t > 0.72f) {
                        float k = (t - 0.72f) / 0.28f;
                        popScale = 1.0f - 0.25f * k;
                    } else {
                        popScale = 1.0f;
                    }

                    int ia = Math.max(0, Math.min(255, Math.round(255f * alpha * masterAlpha)));
                    if (ia > 2) {
                        emojiCache.drawEmoji(canvas, p.emoji, p.x, p.y, textSize * p.baseScale * popScale, p.angle, ia);
                    }
                }
            }

            // 6. Auth Error Feedback crimson double shock ring
            if (hasErrors) {
                for (int i = 0; i < errorPulses.size(); i++) {
                    ErrorPulse ep = errorPulses.get(i);
                    float et = ep.age / ep.maxAge;
                    float a = (et < 0.12f ? et / 0.12f : (1f - (et - 0.12f) / 0.88f));
                    a = Math.max(0f, Math.min(1f, a * a * masterAlpha));
                    float r = ep.startRadius + (ep.endRadius - ep.startRadius) * easeOutCubic(et);
                    errorPaint.setColor((Math.min(255, Math.round(220f * a)) << 24) | 0x00FF5252);
                    errorPaint.setStrokeWidth(dp(5.5f) * (1.1f - 0.45f * et));
                    canvas.drawCircle(effCx, effCy, r, errorPaint);

                    if (et > 0.10f) {
                        float echoR = Math.max(ep.startRadius, r - dp(16f));
                        errorPaint.setColor((Math.min(255, Math.round(145f * a)) << 24) | 0x00FFAB40);
                        errorPaint.setStrokeWidth(dp(2.5f));
                        canvas.drawCircle(effCx, effCy, echoR, errorPaint);
                    }
                }
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }
    }
}
