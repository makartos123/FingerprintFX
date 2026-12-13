package com.udfps.anim;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RenderEffect;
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
 * Hardware-accelerated animation view rendering:
 * 1) Expanding blurred wave circles + matched SurfaceFlinger BackgroundBlurDrawable
 * 2) Dense dynamic falling physics sparks (spinning ring + gravity parabolic arcs + curved trails)
 * 3) Physics-based smoothly scattering emoji particles
 */
public class UdfpsAnimView extends FrameLayout implements Choreographer.FrameCallback {

    private static final int MAX_WAVES = 16;
    private static final int MAX_WATER_DROPS = 5;
    private static final int MAX_DROPLETS = 72;
    private static final int MAX_SPARKS = 420;
    private static final int MAX_PARTICLES = 90;
    private static final int SPARK_TRAIL_PTS = 6;

    private final View bgBlurView;
    private final WaterDropView waterDropView;
    private final WaveGlowView waveGlowView;
    private final ForegroundView foregroundView;

    private final Random random = new Random();
    private final List<Wave> waves = new ArrayList<>();
    private final List<WaterDropWave> waterDrops = new ArrayList<>();
    private final List<WaterDroplet> droplets = new ArrayList<>();
    private final List<SparkParticle> sparks = new ArrayList<>();
    private final List<EmojiParticle> particles = new ArrayList<>();
    private final Path sensorHolePath = new Path();
    private final int[] screenLocTmp = new int[2];

    private AnimConfig config = new AnimConfig();
    private boolean clipSensorHole = true;

    private float cx = 540f;
    private float cy = 2000f;
    private float sensorRadius = 92f;

    private boolean isPressed = false;
    private boolean running = false;
    private long lastFrameNs = 0L;
    private float waveSpawnAccumSec = 0f;
    private float waterSpawnAccumSec = 0f;
    private float sparkSpawnAccumSec = 0f;
    private float emojiSpawnAccumSec = 0f;
    private float hueShift = 0f;
    private float sparkRingAlpha = 0f;

    private float bgBlurActivity = 0f;
    private float activeBlurCircleRadius = 0f;
    private float activeBlurEdgeAlpha = 0f;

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

    public void warmUpBackgroundCapture() {
        if (!systemCaptureMode || !config.enabled || !config.enableWaterDrop || !config.waterDropRefraction) {
            return;
        }
        refractWeight = 1f;
        unlockRefractFadingOut = false;
        maybeRequestSystemCapture(150L);
    }

    private void maybeRequestSystemCapture(long minIntervalMs) {
        if (!systemCaptureMode || !config.enableWaterDrop || !config.waterDropRefraction) return;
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
                        // Never keep a stale lockscreen/app capture when a secure/unavailable layer is below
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
        }
        if (!this.config.enableSparks) sparks.clear();
        if (!this.config.enableEmojis) particles.clear();
        applyWaveBlurEffect();
        updateHolePath();
        waterDropView.invalidate();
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
        return cx + dp(config.offsetXDp);
    }

    private float getEffectiveCy() {
        return cy + dp(config.offsetYDp);
    }

    private float getEffectiveRadius() {
        return Math.max(24f, sensorRadius * config.radiusScale);
    }

    private void updateHolePath() {
        sensorHolePath.reset();
        sensorHolePath.addCircle(getEffectiveCx(), getEffectiveCy(), getEffectiveRadius() * 0.96f, Path.Direction.CW);
    }

    private void applyWaveBlurEffect() {
        if (config.waveRingBlurEnabled && config.waveRingBlurRadiusDp > 0.3f) {
            float blurPx = dp(config.waveRingBlurRadiusDp);
            waveGlowView.setLayerType(LAYER_TYPE_HARDWARE, null);
            waveGlowView.setRenderEffect(RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP));
        } else {
            waveGlowView.setRenderEffect(null);
            waveGlowView.setLayerType(LAYER_TYPE_NONE, null);
        }
    }

    public void onFingerDown() {
        if (!config.enabled) return;
        isPressed = true;
        waveSpawnAccumSec = 0f;
        waterSpawnAccumSec = 0f;
        sparkSpawnAccumSec = 0f;
        emojiSpawnAccumSec = 0f;
        removeCallbacks(deferredUnlockCapture1);
        removeCallbacks(deferredUnlockCapture2);
        setVisibility(VISIBLE);
        applyWaveBlurEffect();
        updateHolePath();

        if (systemCaptureMode && config.enableWaterDrop && config.waterDropRefraction) {
            refractWeight = 1f;
            unlockRefractFadingOut = false;
            long staleMs = SystemClock.uptimeMillis() - lastSysCaptureCompleteMs;
            if (liveBgBitmap == null || staleMs > 120L) {
                maybeRequestSystemCapture(85L);
            }
        }

        if (config.enableWaves) {
            spawnWave(false);
        }
        if (config.enableWaterDrop) {
            spawnWaterDrop(false);
        }
        if (config.enableSparks) {
            spawnSparkBurst(Math.max(18, config.sparkBurstCount / 2), 0.95f);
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
        applyWaveBlurEffect();
        updateHolePath();

        if (systemCaptureMode && config.enableWaterDrop && config.waterDropRefraction) {
            // Smoothly fade off any pre-unlock lockscreen snapshot during Keyguard exit,
            // then sample the newly revealed screen once the transition clears
            sysCaptureSessionToken++;
            unlockRefractFadingOut = true;
            unlockFadeElapsedSec = 0f;
            postDelayed(deferredUnlockCapture1, 220L);
            postDelayed(deferredUnlockCapture2, 360L);
        }

        if (config.enableWaves) {
            spawnWave(true);
        }
        if (config.enableWaterDrop) {
            spawnWaterDrop(true);
        }
        if (config.enableSparks) {
            spawnSparkBurst(config.sparkBurstCount, 1.35f);
        }
        if (config.enableEmojis) {
            spawnEmojiBurst(config.emojiBurstCount, 1.25f);
        }
        startLoop();
    }

    public void clearAnimations() {
        isPressed = false;
        waves.clear();
        waterDrops.clear();
        droplets.clear();
        sparks.clear();
        particles.clear();
        removeCallbacks(deferredUnlockCapture1);
        removeCallbacks(deferredUnlockCapture2);
        bgBlurActivity = 0f;
        activeBlurEdgeAlpha = 0f;
        sparkRingAlpha = 0f;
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
        bgBlurDrawable = null;
        blurReflectionChecked = false;
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        if (!running) return;

        float dt = (frameTimeNanos - lastFrameNs) / 1_000_000_000f;
        lastFrameNs = frameTimeNanos;
        if (dt <= 0f) dt = 1f / 60f;
        if (dt > 0.05f) dt = 0.05f;

        hueShift = (hueShift + 60f * dt) % 360f;

        // 1. Spawn waves while pressed
        if (isPressed && config.enableWaves) {
            float intervalSec = Math.max(0.12f, (config.waveDurationMs / 1000f) / Math.max(1, config.waveCount));
            waveSpawnAccumSec += dt;
            while (waveSpawnAccumSec >= intervalSec) {
                waveSpawnAccumSec -= intervalSec;
                spawnWave(false);
            }
        }

        // 1b. Spawn water drops while pressed + periodically refresh live bg capture
        if (isPressed && config.enableWaterDrop) {
            float wdInterval = Math.max(0.18f, (config.waterDropDurationMs / 1000f) / Math.max(1, config.waterDropCount));
            waterSpawnAccumSec += dt;
            while (waterSpawnAccumSec >= wdInterval) {
                waterSpawnAccumSec -= wdInterval;
                spawnWaterDrop(false);
            }
            if (systemCaptureMode && config.waterDropRefraction) {
                long staleMs = SystemClock.uptimeMillis() - lastSysCaptureCompleteMs;
                if (staleMs > 260L) {
                    maybeRequestSystemCapture(240L);
                }
            }
        }

        // 2. Spawn dense falling sparks while pressed
        if (isPressed && config.enableSparks && config.sparkStreamRate > 0) {
            float intervalSec = 1f / config.sparkStreamRate;
            sparkSpawnAccumSec += dt;
            int guard = 0;
            while (sparkSpawnAccumSec >= intervalSec && guard < 12) {
                sparkSpawnAccumSec -= intervalSec;
                spawnSingleSpark((float) (random.nextDouble() * Math.PI * 2.0), 0.92f);
                guard++;
            }
            if (sparkSpawnAccumSec > intervalSec) sparkSpawnAccumSec = 0f;
        }

        // 3. Spawn physics emojis while pressed
        if (isPressed && config.enableEmojis && config.emojiContinuousRate > 0) {
            float intervalSec = 1f / config.emojiContinuousRate;
            emojiSpawnAccumSec += dt;
            while (emojiSpawnAccumSec >= intervalSec) {
                emojiSpawnAccumSec -= intervalSec;
                spawnSingleEmoji((float) (random.nextDouble() * Math.PI * 2.0), 0.9f);
            }
        }

        // Update waves
        float maxWaveAlpha = 0f;
        float leadWaveRadius = getEffectiveRadius() * 1.05f;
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

        // Update water drops + drifting droplets
        float maxWdAlpha = 0f;
        float leadWdRadius = getEffectiveRadius() * 1.05f;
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

        // Update dynamic falling sparks
        float effCx = getEffectiveCx();
        float effCy = getEffectiveCy();
        float sparkGravityPx = dp(620f) * config.sparkGravity;
        float sparkDamp = (float) Math.exp(-1.15f * dt);

        float targetRingAlpha = (isPressed && config.enableSparks) ? 1f : 0f;
        sparkRingAlpha += (targetRingAlpha - sparkRingAlpha) * Math.min(1f, (targetRingAlpha > sparkRingAlpha ? 14f : 5f) * dt);
        if (sparkRingAlpha < 0.01f && !isPressed) sparkRingAlpha = 0f;

        Iterator<SparkParticle> sit = sparks.iterator();
        while (sit.hasNext()) {
            SparkParticle s = sit.next();
            s.age += dt;
            if (s.age >= s.maxAge) {
                sit.remove();
                continue;
            }
            if (s.age < 0.11f && s.swirlAccel != 0f) {
                float dx = s.x - effCx;
                float dy = s.y - effCy;
                float dist = (float) Math.hypot(dx, dy);
                if (dist > 1f) {
                    float tx = -dy / dist;
                    float ty = dx / dist;
                    float k = 1f - (s.age / 0.11f);
                    s.vx += tx * s.swirlAccel * k * dt;
                    s.vy += ty * s.swirlAccel * k * dt;
                }
            }
            s.vy += sparkGravityPx * dt;
            s.vx *= sparkDamp;
            s.vy *= sparkDamp;

            s.pushHistory(s.x, s.y);
            s.x += s.vx * dt;
            s.y += s.vy * dt;
        }

        // Update physics emoji particles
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

        // Update matched system BackgroundBlurDrawable across Waves and/or Water Drop
        boolean waveBlurActive = config.enableWaves && config.systemBgBlurEnabled && (isPressed || !waves.isEmpty());
        boolean wdBlurActive = config.enableWaterDrop && config.waterDropBlurRadiusPx > 0 && (isPressed || !waterDrops.isEmpty());
        boolean blurActive = waveBlurActive || wdBlurActive;

        float combinedMaxAlpha = Math.max(
                waveBlurActive ? maxWaveAlpha : 0f,
                wdBlurActive ? maxWdAlpha : 0f);
        float combinedLeadAlpha = Math.max(
                waveBlurActive ? leadWaveAlpha : 0f,
                wdBlurActive ? leadWdAlpha : 0f);
        float matchedRadius = waveBlurActive && wdBlurActive
                ? Math.max(leadWaveRadius, leadWdRadius)
                : (waveBlurActive ? leadWaveRadius : leadWdRadius);

        float targetBlur = blurActive
                ? Math.max(isPressed ? 0.85f : 0f, Math.max(combinedMaxAlpha, combinedLeadAlpha))
                : 0f;
        float lerpRate = targetBlur > bgBlurActivity ? 12f : 6.0f;
        bgBlurActivity += (targetBlur - bgBlurActivity) * Math.min(1f, lerpRate * dt);
        if (bgBlurActivity < 0.01f && !isPressed && waves.isEmpty() && waterDrops.isEmpty()) {
            bgBlurActivity = 0f;
        }
        activeBlurCircleRadius = matchedRadius;
        activeBlurEdgeAlpha = waveBlurActive ? bgBlurActivity : 0f;

        int targetBlurPx = 0;
        if (waveBlurActive) targetBlurPx = Math.max(targetBlurPx, config.systemBgBlurRadiusPx);
        if (wdBlurActive) {
            // When refraction background texture is active, keep AOSP system blur gentler behind clear glass
            float scale = (config.waterDropRefraction && liveBgBitmap != null) ? 0.55f : 1.0f;
            targetBlurPx = Math.max(targetBlurPx, Math.round(config.waterDropBlurRadiusPx * scale));
        }
        updateSystemBackgroundBlur(matchedRadius, bgBlurActivity, targetBlurPx, waveBlurActive);

        waterDropView.invalidate();
        waveGlowView.invalidate();
        foregroundView.invalidate();

        if (unlockRefractFadingOut) {
            unlockFadeElapsedSec += dt;
            float fadeK = Math.max(0f, 1f - unlockFadeElapsedSec / 0.14f);
            refractWeight = fadeK;
            if (fadeK <= 0.005f) {
                unlockRefractFadingOut = false;
                refractWeight = 0f;
                setLiveBackground(null, 0f, 0f, 1f, 1f);
            }
        }

        if (!isPressed && waves.isEmpty() && waterDrops.isEmpty() && droplets.isEmpty()
                && sparks.isEmpty() && particles.isEmpty()
                && bgBlurActivity <= 0.01f && sparkRingAlpha <= 0.01f) {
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
        w.color = resolveWaveColor(waves.size());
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
        wd.color = resolveWaterColor(waterDrops.size());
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

    private void spawnSparkBurst(int count, float speedMultiplier) {
        if (count <= 0) return;
        float step = (float) (Math.PI * 2.0 / count);
        float baseOffset = (float) (random.nextDouble() * Math.PI * 2.0);
        for (int i = 0; i < count; i++) {
            float angle = baseOffset + i * step + (random.nextFloat() - 0.5f) * step * 0.9f;
            spawnSingleSpark(angle, speedMultiplier * (0.72f + random.nextFloat() * 0.58f));
        }
    }

    private void spawnSingleSpark(float angleRad, float speedMultiplier) {
        if (sparks.size() >= MAX_SPARKS) {
            sparks.remove(0);
        }
        float effCx = getEffectiveCx();
        float effCy = getEffectiveCy();
        float effR = getEffectiveRadius();

        float dirX = (float) Math.cos(angleRad);
        float dirY = (float) Math.sin(angleRad);
        float tanX = -dirY;
        float tanY = dirX;

        float startDist = effR * (0.98f + random.nextFloat() * 0.20f);
        float tanSpeed = dp(220f) * config.sparkSpeed * (0.45f + config.sparkSwirl * 0.85f)
                * speedMultiplier * (0.70f + random.nextFloat() * 0.65f);
        float radSpeed = dp(35f + random.nextFloat() * 85f) * config.sparkSpeed * speedMultiplier;

        SparkParticle s = new SparkParticle();
        s.x = effCx + dirX * startDist;
        s.y = effCy + dirY * startDist;
        s.vx = dirX * radSpeed + tanX * tanSpeed;
        s.vy = dirY * radSpeed + tanY * tanSpeed;
        s.swirlAccel = dp(210f) * config.sparkSwirl;
        s.sizePx = dp(config.sparkSizeDp) * (0.65f + random.nextFloat() * 0.75f);
        s.maxAge = 0.45f + random.nextFloat() * 0.65f;
        s.twinklePhase = random.nextFloat() * 6.283f;
        s.twinkleFreq = 16f + random.nextFloat() * 16f;
        s.color = resolveSparkColor();
        s.initHistory(s.x, s.y);
        sparks.add(s);
    }

    private int resolveSparkColor() {
        if (config.sparkPalette == AnimConfig.SPARK_PALETTE_MATCH_WAVE) {
            return resolveWaveColor(random.nextInt(4));
        } else if (config.sparkPalette == AnimConfig.SPARK_PALETTE_GOLD) {
            int[] gold = {0xFFFFE082, 0xFFFFB74D, 0xFFFFF8E1, 0xFFFFCA28, 0xFFFF8A65};
            return gold[random.nextInt(gold.length)];
        } else {
            int[] cyan = {0xFF7CEEFF, 0xFF38BDF8, 0xFFE0F7FF, 0xFF00E5FF, 0xFFFFFFFF};
            return cyan[random.nextInt(cyan.length)];
        }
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

    private int resolveWaveColor(int index) {
        if (config.waveColorMode == AnimConfig.COLOR_RAINBOW) {
            float hue = (hueShift + index * 48f) % 360f;
            return Color.HSVToColor(255, new float[]{hue, 0.78f, 1.0f});
        } else if (config.waveColorMode == AnimConfig.COLOR_CUSTOM) {
            if (index % 2 == 1) {
                float[] hsv = new float[3];
                Color.colorToHSV(config.waveCustomColor, hsv);
                hsv[0] = (hsv[0] + 18f) % 360f;
                hsv[2] = Math.min(1f, hsv[2] * 1.1f);
                return Color.HSVToColor(255, hsv);
            }
            return config.waveCustomColor | 0xFF000000;
        } else {
            try {
                int resId = (index % 2 == 0)
                        ? android.R.color.system_accent1_200
                        : android.R.color.system_accent1_400;
                return getResources().getColor(resId, getContext().getTheme());
            } catch (Throwable t) {
                return 0xFF80D8FF;
            }
        }
    }

    private int resolveWaterColor(int index) {
        if (config.waterDropColorMode == AnimConfig.WATER_COLOR_ACCENT) {
            try {
                int resId = (index % 2 == 0)
                        ? android.R.color.system_accent1_200
                        : android.R.color.system_accent1_400;
                return getResources().getColor(resId, getContext().getTheme());
            } catch (Throwable t) {
                return 0xFF8EEBFF;
            }
        } else if (config.waterDropColorMode == AnimConfig.WATER_COLOR_RAINBOW) {
            float hue = (hueShift + index * 52f) % 360f;
            return Color.HSVToColor(255, new float[]{hue, 0.72f, 1.0f});
        } else if (config.waterDropColorMode == AnimConfig.WATER_COLOR_CUSTOM) {
            return config.waterDropCustomColor | 0xFF000000;
        } else {
            return 0xFF8CF2FF;
        }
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

            if (bgBlurView.getVisibility() != VISIBLE) {
                bgBlurView.setVisibility(VISIBLE);
            }
            bgBlurView.setLeftTopRightBottom(left, top, left + size, top + size);
            bgBlurDrawable.setBounds(0, 0, size, size);
            mSetCornerRadius.invoke(bgBlurDrawable, size * 0.5f);

            if (mSetColor != null) {
                mSetColor.invoke(bgBlurDrawable, Color.TRANSPARENT);
            }

            float normExp = Math.max(0f, Math.min(1f, (r - minR) / Math.max(1f, maxR - minR)));
            boolean useFeather = allowFeather ? config.systemBgBlurFeather : true;
            float featherAtten = useFeather ? (1f - 0.55f * normExp * normExp) : 1f;
            int blurPx = Math.max(1, Math.round(maxBlurPx * activity * featherAtten));
            mSetBlurRadius.invoke(bgBlurDrawable, blurPx);
            bgBlurDrawable.setAlpha(Math.min(255, Math.max(0, Math.round(255f * activity))));
            bgBlurView.invalidate();
        } catch (Throwable ignored) {
            hideBgBlur();
        }
    }

    private void hideBgBlur() {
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

    private float dp(float v) {
        return v * getResources().getDisplayMetrics().density;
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

    private static final class SparkParticle {
        float x, y;
        float vx, vy;
        float swirlAccel;
        float sizePx;
        float age, maxAge;
        float twinklePhase, twinkleFreq;
        int color;
        final float[] hx = new float[SPARK_TRAIL_PTS];
        final float[] hy = new float[SPARK_TRAIL_PTS];
        int hCount = 0;

        void initHistory(float ix, float iy) {
            for (int i = 0; i < SPARK_TRAIL_PTS; i++) {
                hx[i] = ix;
                hy[i] = iy;
            }
            hCount = 1;
        }

        void pushHistory(float px, float py) {
            for (int i = SPARK_TRAIL_PTS - 1; i > 0; i--) {
                hx[i] = hx[i - 1];
                hy[i] = hy[i - 1];
            }
            hx[0] = px;
            hy[0] = py;
            if (hCount < SPARK_TRAIL_PTS) hCount++;
        }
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

    /**
     * Volumetric Water Drop + real optical background refraction/dispersion layer (AGSL on Android 13+,
     * with clean dual-ring glow fallback on older APIs).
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
            if (waterDrops.isEmpty()) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();

            boolean useShader = Build.VERSION.SDK_INT >= 33 && !shaderFailed && canvas.isHardwareAccelerated();
            if (useShader) {
                try {
                    if (waterShader == null) {
                        waterShader = new WaterDropShader();
                        liveBgDirty = true;
                        android.util.Log.i("FingerprintFX.Shader", "WaterDropShader compiled OK");
                    }
                    if (liveBgDirty) {
                        liveBgDirty = false;
                        if (config.waterDropRefraction && liveBgBitmap != null && !liveBgBitmap.isRecycled()) {
                            waterShader.setBackgroundTexture(liveBgBitmap, liveBgOffsetX, liveBgOffsetY, liveBgScaleX, liveBgScaleY);
                        } else {
                            waterShader.setBackgroundTexture(null, 0f, 0f, 1f, 1f);
                        }
                    } else if (!config.waterDropRefraction && waterShader.hasBackgroundTexture()) {
                        waterShader.setBackgroundTexture(null, 0f, 0f, 1f, 1f);
                    }

                    int tintColor = resolveWaterColor(waterDrops.size() - 1);
                    float refractPx = config.waterDropRefraction
                            ? dp(20f) * config.waterDropRefractionStrength
                            : 0f;
                    waterShader.setOptics(
                            effCx,
                            effCy,
                            refractPx,
                            config.waterDropDispersion,
                            config.waterDropBlurRadiusPx,
                            config.waterDropGlow,
                            tintColor,
                            systemCaptureMode ? refractWeight : 1f
                    );

                    float maxExtent = 0f;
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
                    drawFallback(canvas, effCx, effCy);
                }
            } else {
                drawFallback(canvas, effCx, effCy);
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }

        private void drawFallback(Canvas canvas, float effCx, float effCy) {
            for (int i = 0; i < waterDrops.size(); i++) {
                WaterDropWave wd = waterDrops.get(i);
                float t = wd.age / wd.maxAge;
                float alpha = computeWaterAlpha(t);
                if (alpha <= 0.005f) continue;

                float r = wd.startRadius + (wd.endRadius - wd.startRadius) * easeOutQuart(t);
                float bw = wd.bandWidth;
                int rgb = wd.color & 0x00FFFFFF;

                int haloA = Math.round(58 * alpha * config.waterDropGlow);
                int[] cols = new int[]{rgb, (haloA << 24) | rgb, rgb};
                float[] stops = new float[]{0.45f, 0.78f, 1.0f};
                fallbackHaloPaint.setShader(new RadialGradient(effCx, effCy, Math.max(2f, r + bw),
                        cols, stops, Shader.TileMode.CLAMP));
                canvas.drawCircle(effCx, effCy, r + bw, fallbackHaloPaint);

                int rimA = Math.round(205 * alpha * config.waterDropGlow);
                fallbackRingPaint.setColor((Math.min(255, rimA) << 24) | 0x00FFFFFF);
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
     * Blurred outer wave glow layer (GPU RenderEffect Gaussian blur applied to this View)
     * plus soft edge transition over the BackgroundBlurDrawable perimeter.
     */
    private final class WaveGlowView extends View {
        private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] gradColors = new int[3];
        private final float[] gradStops = new float[]{0.58f, 0.85f, 1.0f};
        private final int[] featherColors = new int[4];
        private final float[] featherStops = new float[]{0.0f, 0.68f, 0.90f, 1.0f};

        WaveGlowView(Context context) {
            super(context);
            ringPaint.setStyle(Paint.Style.STROKE);
            fillPaint.setStyle(Paint.Style.FILL);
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

            if (hasFeather && activeBlurCircleRadius > 4f) {
                float outerR = activeBlurCircleRadius * 1.18f;
                int edgeTint = Math.round(32 * activeBlurEdgeAlpha);
                int innerTint = Math.round(10 * activeBlurEdgeAlpha);
                featherColors[0] = (innerTint << 24) | 0x00FFFFFF;
                featherColors[1] = (edgeTint << 24) | 0x00E0F2FE;
                featherColors[2] = ((edgeTint / 2) << 24) | 0x00FFFFFF;
                featherColors[3] = 0x00FFFFFF;
                fillPaint.setShader(new RadialGradient(effCx, effCy, outerR,
                        featherColors, featherStops, Shader.TileMode.CLAMP));
                canvas.drawCircle(effCx, effCy, outerR, fillPaint);
            }

            if (hasSparkRing) {
                int ringCol = resolveSparkColor() & 0x00FFFFFF;
                int a = Math.round(135 * sparkRingAlpha);
                ringPaint.setColor((a << 24) | ringCol);
                ringPaint.setStrokeWidth(dp(5.5f));
                canvas.drawCircle(effCx, effCy, getEffectiveRadius() * 1.06f, ringPaint);
            }

            for (int i = 0; i < waves.size(); i++) {
                Wave w = waves.get(i);
                float t = w.age / w.maxAge;
                float alpha = computeWaveAlpha(t);
                if (alpha <= 0.005f) continue;

                float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
                int rgb = w.color & 0x00FFFFFF;

                int ringAlpha = Math.round(210 * alpha * (w.isUnlockPulse ? 1.0f : 0.88f));
                int bandAlpha = Math.round(72 * alpha);
                gradColors[0] = rgb;
                gradColors[1] = (bandAlpha << 24) | rgb;
                gradColors[2] = rgb;
                fillPaint.setShader(new RadialGradient(effCx, effCy, Math.max(2f, r + w.strokeWidth),
                        gradColors, gradStops, Shader.TileMode.CLAMP));
                canvas.drawCircle(effCx, effCy, r + w.strokeWidth, fillPaint);

                ringPaint.setColor((ringAlpha << 24) | rgb);
                ringPaint.setStrokeWidth(w.strokeWidth * (1.7f - 0.45f * t));
                canvas.drawCircle(effCx, effCy, r, ringPaint);
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }
    }

    /**
     * Unblurred crisp layer:
     * - Crisp inner core of wave circles
     * - Dense spinning-ring falling sparks with multi-segment curved parabolic trails
     * - Physics-driven emoji particles
     */
    private final class ForegroundView extends View {
        private final Paint coreRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkTrailPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint sparkGlowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        ForegroundView(Context context) {
            super(context);
            coreRingPaint.setStyle(Paint.Style.STROKE);
            sparkRingPaint.setStyle(Paint.Style.STROKE);
            sparkTrailPaint.setStyle(Paint.Style.STROKE);
            sparkTrailPaint.setStrokeCap(Paint.Cap.ROUND);
            sparkHeadPaint.setStyle(Paint.Style.FILL);
            sparkGlowPaint.setStyle(Paint.Style.FILL);
            emojiPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean hasWaves = !waves.isEmpty();
            boolean hasDroplets = !droplets.isEmpty();
            boolean hasSparks = !sparks.isEmpty() || (config.enableSparks && sparkRingAlpha > 0.02f);
            boolean hasParticles = !particles.isEmpty();
            if (!hasWaves && !hasDroplets && !hasSparks && !hasParticles) return;

            int saveCount = -1;
            if (clipSensorHole && isPressed) {
                saveCount = canvas.save();
                canvas.clipOutPath(sensorHolePath);
            }

            float effCx = getEffectiveCx();
            float effCy = getEffectiveCy();

            // 1. Crisp core highlight of wave circles
            if (hasWaves) {
                for (int i = 0; i < waves.size(); i++) {
                    Wave w = waves.get(i);
                    float t = w.age / w.maxAge;
                    float alpha = computeWaveAlpha(t);
                    if (alpha <= 0.005f) continue;

                    float r = w.startRadius + (w.endRadius - w.startRadius) * easeOutCubic(t);
                    int a = Math.round(160 * alpha);
                    coreRingPaint.setColor((a << 24) | (w.color & 0x00FFFFFF));
                    coreRingPaint.setStrokeWidth(Math.max(1.5f, w.strokeWidth * 0.44f * (1f - 0.3f * t)));
                    canvas.drawCircle(effCx, effCy, r, coreRingPaint);
                }
            }

            // 1b. Glowing drifting micro-droplets for Water Drop
            if (hasDroplets) {
                for (int i = 0; i < droplets.size(); i++) {
                    WaterDroplet d = droplets.get(i);
                    float t = d.age / d.maxAge;
                    if (t >= 1f) continue;

                    float env = t < 0.14f ? (t / 0.14f) : (float) Math.pow(1f - (t - 0.14f) / 0.86f, 1.45);
                    float twinkle = 0.78f + 0.22f * (float) Math.sin(t * 7.5f + d.twinklePhase);
                    float alpha = Math.max(0f, Math.min(1f, env * twinkle * config.waterDropGlow));
                    if (alpha <= 0.01f) continue;

                    float r = d.startRadius + (d.endRadius - d.startRadius) * easeOutQuart(t);
                    float ang = d.angle + d.swirlAmp * (float) Math.sin(t * Math.PI * 0.85);
                    float dx = effCx + (float) Math.cos(ang) * r;
                    float dy = effCy + (float) Math.sin(ang) * r;

                    int rgb = d.color & 0x00FFFFFF;
                    float rad = d.sizePx * (0.85f + 0.25f * (1f - t));

                    sparkGlowPaint.setColor((Math.min(255, Math.round(48 * alpha)) << 24) | rgb);
                    canvas.drawCircle(dx, dy, rad * 3.8f, sparkGlowPaint);

                    sparkGlowPaint.setColor((Math.min(255, Math.round(135 * alpha)) << 24) | rgb);
                    canvas.drawCircle(dx, dy, rad * 2.1f, sparkGlowPaint);

                    sparkHeadPaint.setColor((Math.min(255, Math.round(252 * alpha)) << 24) | 0x00FFFFFF);
                    canvas.drawCircle(dx, dy, rad * 0.88f, sparkHeadPaint);
                }
            }

            // 2. Dynamic Falling Sparks
            if (hasSparks) {
                if (sparkRingAlpha > 0.02f) {
                    int ringRgb = (config.sparkPalette == AnimConfig.SPARK_PALETTE_GOLD) ? 0xFFE082
                            : (config.sparkPalette == AnimConfig.SPARK_PALETTE_MATCH_WAVE ? (resolveWaveColor(0) & 0x00FFFFFF) : 0x7CEEFF);
                    int ra = Math.round(145 * sparkRingAlpha);
                    sparkRingPaint.setColor((ra << 24) | ringRgb);
                    sparkRingPaint.setStrokeWidth(dp(1.8f));
                    canvas.drawCircle(effCx, effCy, getEffectiveRadius() * 1.05f, sparkRingPaint);
                }

                float trailScale = config.sparkTrailLength;
                for (int i = 0; i < sparks.size(); i++) {
                    SparkParticle s = sparks.get(i);
                    float t = s.age / s.maxAge;
                    if (t >= 1f) continue;

                    float env = t < 0.08f ? (t / 0.08f) : (float) Math.pow(1f - (t - 0.08f) / 0.92f, 1.35);
                    float twinkle = 0.72f + 0.28f * (float) Math.sin(s.age * s.twinkleFreq + s.twinklePhase);
                    float alpha = Math.max(0f, Math.min(1f, env * twinkle));
                    if (alpha <= 0.01f) continue;

                    int rgb = s.color & 0x00FFFFFF;
                    float headR = s.sizePx * (0.6f + 0.4f * (1f - t * 0.5f));

                    sparkGlowPaint.setColor((Math.round(75 * alpha) << 24) | rgb);
                    canvas.drawCircle(s.x, s.y, headR * 2.2f, sparkGlowPaint);

                    float prevX = s.x;
                    float prevY = s.y;
                    int segs = s.hCount;
                    for (int k = 0; k < segs; k++) {
                        float hx = s.x + (s.hx[k] - s.x) * trailScale;
                        float hy = s.y + (s.hy[k] - s.y) * trailScale;
                        float segFade = 1f - ((float) (k + 1) / (segs + 1));
                        int segA = Math.round(215 * alpha * segFade * segFade);
                        if (segA > 2) {
                            sparkTrailPaint.setColor((segA << 24) | rgb);
                            sparkTrailPaint.setStrokeWidth(Math.max(0.7f, headR * 1.35f * segFade));
                            canvas.drawLine(prevX, prevY, hx, hy, sparkTrailPaint);
                        }
                        prevX = hx;
                        prevY = hy;
                    }

                    sparkHeadPaint.setColor((Math.round(255 * alpha) << 24) | 0x00FFFFFF);
                    canvas.drawCircle(s.x, s.y, headR, sparkHeadPaint);
                }
            }

            // 3. Physics Emojis
            if (hasParticles) {
                float textSize = sp(config.emojiSizeSp);
                emojiPaint.setTextSize(textSize);
                float verticalCenterOffset = -(emojiPaint.descent() + emojiPaint.ascent()) * 0.5f;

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

                    float scale = p.baseScale * popScale;
                    emojiPaint.setAlpha(Math.max(0, Math.min(255, Math.round(255f * alpha))));

                    canvas.save();
                    canvas.translate(p.x, p.y);
                    canvas.rotate(p.angle);
                    canvas.scale(scale, scale);
                    canvas.drawText(p.emoji, 0f, verticalCenterOffset, emojiPaint);
                    canvas.restore();
                }
            }

            if (saveCount >= 0) {
                canvas.restoreToCount(saveCount);
            }
        }
    }
}
