package com.udfps.anim;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.OvershootInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Material 3 / Material 3 Expressive configurator UI showing only options for enabled effects.
 */
public class MainActivity extends Activity {

    private SharedPreferences prefs;
    private AnimConfig config;
    private UdfpsAnimView previewAnimView;
    private View previewWallpaperView;
    private Bitmap previewWallpaperBitmap;
    private LinearLayout topAppBar;
    private ScrollView scrollView;
    private LinearLayout rootContent;
    private LinearLayout controlsContainer;
    private final Runnable rebuildRunnable = this::rebuildControlsPreservingScroll;
    private int statusBarTopPx = 0;
    private int navBarBottomPx = 0;
    private boolean suppressingUpdates = false;

    private static final int[] COLOR_PRESETS = {
            0xFF4FC3F7, 0xFF7C4DFF, 0xFFFF4081, 0xFF00E676, 0xFFFFD740, 0xFFFF6E40, 0xFFFFFFFF
    };

    private static final String[] EMOJI_PRESETS = {
            "✨,🌟,💫,🔥,❤️",
            "🌸,🦋,✨,💜,🫧",
            "❄️,💎,🩵,⚡",
            "🎉,🥳,🚀,🔥",
            "🖤,💀,⚡,🩸"
    };

    private static final String[] LANG_CODES = {"", "en", "ru", "uk", "zh-CN", "de", "es"};
    private static final String[] LANG_LABELS = {null, "EN", "RU", "UK", "中文", "DE", "ES"};

    @Override
    protected void attachBaseContext(Context newBase) {
        try {
            AnimConfig cfg = AnimConfig.fromPrefs(AnimConfig.openAppPrefs(newBase));
            if (cfg.appLanguage != null && !cfg.appLanguage.isEmpty()) {
                Locale locale = Locale.forLanguageTag(cfg.appLanguage);
                Configuration conf = new Configuration(newBase.getResources().getConfiguration());
                conf.setLocale(locale);
                super.attachBaseContext(newBase.createConfigurationContext(conf));
                return;
            }
        } catch (Throwable ignored) {
        }
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setDecorFitsSystemWindows(false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);

        prefs = AnimConfig.openAppPrefs(this);
        config = AnimConfig.fromPrefs(prefs);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(cSurface());

        topAppBar = buildTopAppBar();
        outer.addView(topAppBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setClipToPadding(false);
        rootContent = new LinearLayout(this);
        rootContent.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        rootContent.setPadding(pad, dp(4), pad, dp(28));

        FrameLayout preview = buildPreviewCard();
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(196));
        plp.bottomMargin = dp(8);
        rootContent.addView(preview, plp);

        LinearLayout bgBar = buildPreviewBgBar();
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(16);
        rootContent.addView(bgBar, blp);

        controlsContainer = new LinearLayout(this);
        controlsContainer.setOrientation(LinearLayout.VERTICAL);
        rootContent.addView(controlsContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scrollView.addView(rootContent);

        outer.addView(scrollView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        outer.setOnApplyWindowInsetsListener((v, insets) -> {
            int top = insets.getInsets(WindowInsets.Type.statusBars()).top;
            int bottom = insets.getInsets(WindowInsets.Type.navigationBars() | WindowInsets.Type.ime()).bottom;
            if (top != statusBarTopPx) {
                statusBarTopPx = top;
                topAppBar.setPadding(dp(20), statusBarTopPx + dp(10), dp(16), dp(10));
            }
            if (bottom != navBarBottomPx) {
                navBarBottomPx = bottom;
                rootContent.setPadding(pad, dp(4), pad, dp(28) + navBarBottomPx);
            }
            return insets;
        });

        setContentView(outer);
        WindowInsetsController wic = getWindow().getInsetsController();
        if (wic != null) {
            int flags = isDarkTheme() ? 0
                    : (WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                       | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            wic.setSystemBarsAppearance(flags,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        }

        rebuildControls();
        syncPreviewConfig();
    }

    private LinearLayout buildTopAppBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(20), dp(14), dp(16), dp(10));
        bar.setBackgroundColor(cSurface());

        TextView title = new TextView(this);
        title.setText(getString(R.string.app_name));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setTextColor(cOnSurface());
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        boolean active = ModuleStatus.isModuleActive();
        TextView statusPill = new TextView(this);
        statusPill.setText(getString(active ? R.string.status_active : R.string.status_inactive));
        statusPill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        statusPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        statusPill.setTextColor(active ? cOnSecondaryContainer() : cOnPrimaryContainer());
        statusPill.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setCornerRadius(dp(20));
        badgeBg.setColor(active ? cSecondaryContainer() : cPrimaryContainer());
        statusPill.setBackground(badgeBg);
        bar.addView(statusPill);

        return bar;
    }

    private FrameLayout buildPreviewCard() {
        FrameLayout card = new FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(0xFF0D1322);
        bg.setStroke(dp(1), cOutlineVariant());
        card.setBackground(bg);
        card.setClipToOutline(true);

        previewWallpaperView = new View(this) {
            @Override
            protected void onSizeChanged(int w, int h, int oldw, int oldh) {
                super.onSizeChanged(w, h, oldw, oldh);
                if (w > 1 && h > 1) {
                    rebuildPreviewWallpaperBitmap(w, h);
                }
                if (previewAnimView != null) {
                    previewAnimView.setSensorGeometry(w * 0.5f, h * 0.50f, dp(30));
                    syncPreviewConfig();
                }
            }

            @Override
            protected void onDraw(Canvas canvas) {
                if (previewWallpaperBitmap != null && !previewWallpaperBitmap.isRecycled()) {
                    canvas.drawBitmap(previewWallpaperBitmap, 0f, 0f, null);
                } else {
                    renderPreviewScene(canvas, getWidth(), getHeight());
                }
            }
        };
        card.addView(previewWallpaperView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        previewAnimView = new UdfpsAnimView(this);
        previewAnimView.setClipSensorHole(false);
        previewAnimView.setVisibility(View.GONE);
        card.addView(previewAnimView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout topRightBtns = new LinearLayout(this);
        topRightBtns.setOrientation(LinearLayout.HORIZONTAL);

        TextView errorBtn = buildPreviewPill(getString(R.string.btn_test_error), cSurfaceContainerHighest(), cOnSurface());
        errorBtn.setOnClickListener(v -> {
            animateSpringTap(v);
            previewAnimView.onAuthError();
        });
        LinearLayout.LayoutParams eblp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        eblp.rightMargin = dp(6);
        topRightBtns.addView(errorBtn, eblp);

        TextView unlockBtn = buildPreviewPill(getString(R.string.btn_test_unlock), cSecondaryContainer(), cOnSecondaryContainer());
        unlockBtn.setOnClickListener(v -> {
            animateSpringTap(v);
            previewAnimView.onUnlockSuccess();
        });
        topRightBtns.addView(unlockBtn);

        FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        btnLp.setMargins(dp(12), dp(12), dp(12), 0);
        card.addView(topRightBtns, btnLp);

        TextView fpPad = new TextView(this);
        fpPad.setText("👆");
        fpPad.setGravity(Gravity.CENTER);
        fpPad.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        GradientDrawable padBg = new GradientDrawable();
        padBg.setShape(GradientDrawable.OVAL);
        padBg.setColor(0x30FFFFFF);
        padBg.setStroke(dp(2), 0xAAFFFFFF);
        fpPad.setBackground(padBg);
        fpPad.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.animate().scaleX(0.90f).scaleY(0.90f).setDuration(90).start();
                    previewAnimView.onFingerDown();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.animate().scaleX(1f).scaleY(1f)
                            .setInterpolator(new OvershootInterpolator(2.2f))
                            .setDuration(200).start();
                    previewAnimView.onFingerUp();
                    return true;
            }
            return false;
        });
        FrameLayout.LayoutParams padLp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.CENTER);
        card.addView(fpPad, padLp);

        TextView hint = new TextView(this);
        hint.setText(getString(R.string.preview_hint));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        hint.setTextColor(0xD9FFFFFF);
        FrameLayout.LayoutParams hintLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        hintLp.bottomMargin = dp(10);
        card.addView(hint, hintLp);

        return card;
    }

    private TextView buildPreviewPill(String label, int bgColor, int fgColor) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setTextColor(fgColor);
        btn.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setCornerRadius(dp(20));
        btnBg.setColor(bgColor);
        btn.setBackground(btnBg);
        return btn;
    }

    private LinearLayout buildPreviewBgBar() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        String[] labels = {
                getString(R.string.preview_bg_grid),
                getString(R.string.preview_bg_wallpaper),
                getString(R.string.preview_bg_light),
                getString(R.string.preview_bg_aod)
        };
        final List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(labels[i]);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            chip.setPadding(dp(6), dp(7), dp(6), dp(7));
            styleConnectedChip(chip, idx == config.previewBgMode, idx, labels.length);
            chip.setOnClickListener(v -> {
                animateSpringTap(v);
                config.previewBgMode = idx;
                for (int j = 0; j < chips.size(); j++) {
                    styleConnectedChip(chips.get(j), j == idx, j, labels.length);
                }
                if (previewWallpaperView != null) {
                    int w = previewWallpaperView.getWidth();
                    int h = previewWallpaperView.getHeight();
                    if (w > 1 && h > 1) {
                        rebuildPreviewWallpaperBitmap(w, h);
                        previewWallpaperView.invalidate();
                    }
                }
                onConfigChanged();
            });
            chips.add(chip);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(3);
            row.addView(chip, lp);
        }
        return row;
    }

    private void rebuildPreviewWallpaperBitmap(int w, int h) {
        if (w <= 1 || h <= 1) return;
        if (previewWallpaperBitmap == null
                || previewWallpaperBitmap.getWidth() != w
                || previewWallpaperBitmap.getHeight() != h) {
            previewWallpaperBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        }
        Canvas c = new Canvas(previewWallpaperBitmap);
        renderPreviewScene(c, w, h);
    }

    private void renderPreviewScene(Canvas canvas, float w, float h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (config.previewBgMode == AnimConfig.PREVIEW_BG_AOD) {
            canvas.drawColor(Color.BLACK);
            p.setColor(0x33FFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dp(18));
            canvas.drawText("12:45", w * 0.5f, dp(34), p);
            return;
        }

        if (config.previewBgMode == AnimConfig.PREVIEW_BG_LIGHT) {
            p.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[]{0xFFF1F5F9, 0xFFE0F2FE, 0xFFFCE7F3},
                    new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, p);
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(1.1f));
            p.setColor(0x28334155);
            float step = dp(24f);
            for (float x = step * 0.5f; x < w; x += step) canvas.drawLine(x, 0f, x, h, p);
            for (float y = step * 0.5f; y < h; y += step) canvas.drawLine(0f, y, w, y, p);
            p.setStyle(Paint.Style.FILL);
            int[] cols = {0x992563EB, 0x99DB2777, 0x990D9488, 0x99D97706};
            float[][] dots = {{-0.23f, -0.20f, 7f}, {0.23f, -0.20f, 6f}, {-0.25f, 0.16f, 5.5f}, {0.24f, 0.19f, 7.5f}};
            for (int i = 0; i < dots.length; i++) {
                p.setColor(cols[i]);
                canvas.drawCircle(w * 0.5f + w * dots[i][0], h * 0.5f + h * dots[i][1], dp(dots[i][2]), p);
            }
            return;
        }

        if (config.previewBgMode == AnimConfig.PREVIEW_BG_WALLPAPER) {
            p.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[]{0xFF090D16, 0xFF1E1B4B, 0xFF0F172A},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0f, 0f, w, h, p);
            drawSceneOrb(canvas, p, w * 0.22f, h * 0.25f, w * 0.52f, 0x99F97316);
            drawSceneOrb(canvas, p, w * 0.78f, h * 0.70f, w * 0.50f, 0xAA06B6D4);
            drawSceneOrb(canvas, p, w * 0.50f, h * 0.50f, w * 0.42f, 0x66EC4899);
            p.setShader(null);
            p.setColor(0x55FFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(dp(22));
            canvas.drawText("12:45", w * 0.5f, dp(36), p);
            return;
        }

        // Default PREVIEW_BG_GRID: rich bokeh orbs + crisp refraction test lattice
        canvas.drawColor(0xFF0D1322);
        drawSceneOrb(canvas, p, w * 0.24f, h * 0.34f, w * 0.44f, 0x7A3B82F6);
        drawSceneOrb(canvas, p, w * 0.78f, h * 0.28f, w * 0.40f, 0x70EC4899);
        drawSceneOrb(canvas, p, w * 0.66f, h * 0.78f, w * 0.44f, 0x7506B6D4);
        drawSceneOrb(canvas, p, w * 0.28f, h * 0.76f, w * 0.38f, 0x6A8B5CF6);
        p.setShader(new LinearGradient(0f, h * 0.15f, w, h * 0.85f,
                new int[]{0x0000E5FF, 0x3838BDF8, 0x3CF472B6, 0x00A855F7},
                new float[]{0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0f, 0f, w, h, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(dp(1.1f));
        p.setColor(0x28E2E8F0);
        float step = dp(24f);
        for (float x = step * 0.5f; x < w; x += step) canvas.drawLine(x, 0f, x, h, p);
        for (float y = step * 0.5f; y < h; y += step) canvas.drawLine(0f, y, w, y, p);
        p.setStyle(Paint.Style.FILL);
        int[] pearlCols = {0x9938BDF8, 0x99F472B6, 0x99FACC15, 0x9934D399, 0x88FFFFFF};
        float[][] pearls = {
                {-0.22f, -0.20f, 6.5f}, {0.21f, -0.22f, 5.5f},
                {-0.26f, 0.14f, 5.0f}, {0.25f, 0.18f, 7.0f},
                {0.02f, -0.32f, 4.5f}, {-0.08f, 0.31f, 5.5f}
        };
        for (int i = 0; i < pearls.length; i++) {
            p.setColor(pearlCols[i % pearlCols.length]);
            canvas.drawCircle(w * 0.5f + w * pearls[i][0], h * 0.5f + h * pearls[i][1], dp(pearls[i][2]), p);
        }
    }

    private void drawSceneOrb(Canvas c, Paint p, float ox, float oy, float r, int color) {
        if (r <= 1f) return;
        p.setShader(new RadialGradient(ox, oy, r, color, color & 0x00FFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(ox, oy, r, p);
    }

    private void rebuildControlsPreservingScroll() {
        final int y = scrollView != null ? scrollView.getScrollY() : 0;
        rebuildControls();
        if (scrollView != null) {
            scrollView.post(() -> scrollView.setScrollY(y));
        }
    }

    private void scheduleRebuild() {
        if (scrollView != null) {
            scrollView.removeCallbacks(rebuildRunnable);
            scrollView.postDelayed(rebuildRunnable, 185);
        }
    }

    private void rebuildControls() {
        suppressingUpdates = true;
        controlsContainer.removeAllViews();

        // 1. General
        SectionBuilder gen = startSection(getString(R.string.section_general));
        gen.addSwitch(getString(R.string.enable_module), config.enabled, v -> {
            config.enabled = v;
            onConfigChanged();
            scheduleRebuild();
        });
        if (config.enabled) {
            gen.addCustomRow(this::addPresetRow);
            gen.addCustomRow(this::addEffectToggleChips);
            gen.addSwitch(getString(R.string.hide_stock_ripple), config.hideStockRipple, v -> {
                config.hideStockRipple = v;
                onConfigChanged();
            });
            gen.addSwitch(getString(R.string.enable_error_feedback), config.enableErrorFeedback, v -> {
                config.enableErrorFeedback = v;
                onConfigChanged();
            });
            gen.addSwitch(getString(R.string.show_lockscreen), config.showOnLockscreen, v -> {
                config.showOnLockscreen = v;
                onConfigChanged();
            });
            gen.addSwitch(getString(R.string.show_aod), config.showOnAod, v -> {
                config.showOnAod = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.showOnAod) {
                gen.addSlider(getString(R.string.aod_brightness),
                        config.aodBrightness * 100f, 15, 100, 1f, "%", v -> {
                            config.aodBrightness = v / 100f;
                            onConfigChanged();
                        });
                gen.addSwitch(getString(R.string.aod_disable_refraction), config.aodDisableRefraction, v -> {
                    config.aodDisableRefraction = v;
                    onConfigChanged();
                });
            }
            gen.addSwitch(getString(R.string.show_biometric_prompt), config.showOnBiometricPrompt, v -> {
                config.showOnBiometricPrompt = v;
                onConfigChanged();
            });
            gen.addSlider(getString(R.string.master_brightness),
                    config.masterBrightness * 100f, 25, 150, 1f, "%", v -> {
                        config.masterBrightness = v / 100f;
                        onConfigChanged();
                    });
            gen.addSlider(getString(R.string.master_speed),
                    config.masterSpeed * 10f, 4, 18, 0.1f, "x", v -> {
                        config.masterSpeed = v;
                        onConfigChanged();
                    });
        }
        gen.addCustomRow(this::addLanguageRow);
        gen.finish();

        if (!config.enabled) {
            suppressingUpdates = false;
            return;
        }

        // 2. Wave Circles
        if (config.enableWaves) {
            SectionBuilder wave = startSection(getString(R.string.section_waves));
            wave.addCustomRow(v -> addEffectColorControl(v, config.waveColorMode,
                    config.waveCustomColor, config.waveCustomColor2, false,
                    m -> config.waveColorMode = m,
                    c1 -> config.waveCustomColor = c1,
                    c2 -> config.waveCustomColor2 = c2));

            wave.addSwitch(getString(R.string.system_bg_blur), config.systemBgBlurEnabled, v -> {
                config.systemBgBlurEnabled = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.systemBgBlurEnabled) {
                wave.addSlider(getString(R.string.system_bg_blur_radius),
                        config.systemBgBlurRadiusPx, 4, 80, 1f, "px", v -> {
                            config.systemBgBlurRadiusPx = Math.round(v);
                            onConfigChanged();
                        });
                wave.addSwitch(getString(R.string.system_bg_blur_feather), config.systemBgBlurFeather, v -> {
                    config.systemBgBlurFeather = v;
                    onConfigChanged();
                });
            }

            wave.addSwitch(getString(R.string.wave_ring_blur), config.waveRingBlurEnabled, v -> {
                config.waveRingBlurEnabled = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.waveRingBlurEnabled) {
                wave.addSlider(getString(R.string.wave_ring_blur_radius),
                        config.waveRingBlurRadiusDp, 1, 24, 1f, "dp", v -> {
                            config.waveRingBlurRadiusDp = v;
                            onConfigChanged();
                        });
            }

            wave.addSlider(getString(R.string.wave_count),
                    config.waveCount, 1, 7, 1f, "", v -> {
                        config.waveCount = Math.round(v);
                        onConfigChanged();
                    });
            wave.addSlider(getString(R.string.wave_max_radius),
                    config.waveMaxRadiusMultiplier * 10f, 15, 50, 0.1f, "x", v -> {
                        config.waveMaxRadiusMultiplier = v;
                        onConfigChanged();
                    });
            wave.addSlider(getString(R.string.wave_duration),
                    config.waveDurationMs / 50f, 8, 40, 50f, getString(R.string.unit_ms), v -> {
                        config.waveDurationMs = Math.round(v);
                        onConfigChanged();
                    });
            wave.addSlider(getString(R.string.wave_stroke),
                    config.waveStrokeDp * 2f, 3, 28, 0.5f, "dp", v -> {
                        config.waveStrokeDp = v;
                        onConfigChanged();
                    });
            wave.finish();
        }

        // 2b. Water Drop + Optical Refraction + Style #5 Liquid Lens
        if (config.enableWaterDrop) {
            SectionBuilder water = startSection(getString(R.string.section_water_drop));
            water.addCustomRow(v -> addEffectColorControl(v, config.waterDropColorMode,
                    config.waterDropCustomColor, config.waterDropCustomColor2, true,
                    m -> config.waterDropColorMode = m,
                    c1 -> config.waterDropCustomColor = c1,
                    c2 -> config.waterDropCustomColor2 = c2));

            water.addSwitch(getString(R.string.water_lens_mode), config.waterDropLensMode, v -> {
                config.waterDropLensMode = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.waterDropLensMode) {
                water.addSlider(getString(R.string.water_lens_strength),
                        config.waterDropLensStrength * 10f, 3, 20, 0.1f, "x", v -> {
                            config.waterDropLensStrength = v;
                            onConfigChanged();
                        });
            }

            water.addSwitch(getString(R.string.water_refraction), config.waterDropRefraction, v -> {
                config.waterDropRefraction = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.waterDropRefraction) {
                water.addSlider(getString(R.string.water_refraction_strength),
                        config.waterDropRefractionStrength * 10f, 2, 25, 0.1f, "x", v -> {
                            config.waterDropRefractionStrength = v;
                            onConfigChanged();
                        });
                water.addSlider(getString(R.string.water_dispersion),
                        config.waterDropDispersion * 10f, 0, 22, 0.1f, "x", v -> {
                            config.waterDropDispersion = v;
                            onConfigChanged();
                        });
            }

            water.addSlider(getString(R.string.water_blur),
                    config.waterDropBlurRadiusPx, 0, 80, 1f, "px", v -> {
                        config.waterDropBlurRadiusPx = Math.round(v);
                        onConfigChanged();
                    });
            water.addSlider(getString(R.string.water_glow),
                    config.waterDropGlow * 10f, 2, 20, 0.1f, "x", v -> {
                        config.waterDropGlow = v;
                        onConfigChanged();
                    });
            water.addSlider(getString(R.string.wave_count),
                    config.waterDropCount, 1, 5, 1f, "", v -> {
                        config.waterDropCount = Math.round(v);
                        onConfigChanged();
                    });
            water.addSlider(getString(R.string.wave_max_radius),
                    config.waterDropMaxRadiusMultiplier * 10f, 16, 50, 0.1f, "x", v -> {
                        config.waterDropMaxRadiusMultiplier = v;
                        onConfigChanged();
                    });
            water.addSlider(getString(R.string.wave_duration),
                    config.waterDropDurationMs / 50f, 9, 44, 50f, getString(R.string.unit_ms), v -> {
                        config.waterDropDurationMs = Math.round(v);
                        onConfigChanged();
                    });

            water.addSwitch(getString(R.string.water_droplets), config.waterDropDroplets, v -> {
                config.waterDropDroplets = v;
                onConfigChanged();
                scheduleRebuild();
            });
            if (config.waterDropDroplets) {
                water.addSlider(getString(R.string.water_droplet_count),
                        config.waterDropDropletCount, 4, 28, 1f, "", v -> {
                            config.waterDropDropletCount = Math.round(v);
                            onConfigChanged();
                        });
            }
            water.finish();
        }

        // 2c. Organic Flux Plasma Ribbons (Style #1)
        if (config.enableFlux) {
            SectionBuilder flux = startSection(getString(R.string.section_flux));
            flux.addCustomRow(v -> addEffectColorControl(v, config.fluxColorMode,
                    config.fluxCustomColor, config.fluxCustomColor2, false,
                    m -> config.fluxColorMode = m,
                    c1 -> config.fluxCustomColor = c1,
                    c2 -> config.fluxCustomColor2 = c2));
            flux.addSlider(getString(R.string.flux_ribbons),
                    config.fluxRibbonCount, 1, 5, 1f, "", v -> {
                        config.fluxRibbonCount = Math.round(v);
                        onConfigChanged();
                    });
            flux.addSlider(getString(R.string.flux_turbulence),
                    config.fluxTurbulence * 10f, 2, 22, 0.1f, "x", v -> {
                        config.fluxTurbulence = v;
                        onConfigChanged();
                    });
            flux.addSlider(getString(R.string.flux_thickness),
                    config.fluxThickness * 10f, 4, 20, 0.1f, "x", v -> {
                        config.fluxThickness = v;
                        onConfigChanged();
                    });
            flux.addSlider(getString(R.string.wave_max_radius),
                    config.fluxMaxRadiusMultiplier * 10f, 16, 45, 0.1f, "x", v -> {
                        config.fluxMaxRadiusMultiplier = v;
                        onConfigChanged();
                    });
            flux.finish();
        }

        // 2d. Starburst / Flare (Style #3)
        if (config.enableFlare) {
            SectionBuilder flare = startSection(getString(R.string.section_flare));
            flare.addCustomRow(v -> addEffectColorControl(v, config.flareColorMode,
                    config.flareCustomColor, config.flareCustomColor2, false,
                    m -> config.flareColorMode = m,
                    c1 -> config.flareCustomColor = c1,
                    c2 -> config.flareCustomColor2 = c2));
            flare.addSlider(getString(R.string.flare_rays),
                    config.flareRayCount, 6, 32, 1f, "", v -> {
                        config.flareRayCount = Math.round(v);
                        onConfigChanged();
                    });
            flare.addSlider(getString(R.string.flare_length),
                    config.flareLengthMultiplier * 10f, 16, 55, 0.1f, "x", v -> {
                        config.flareLengthMultiplier = v;
                        onConfigChanged();
                    });
            flare.addSlider(getString(R.string.flare_glow),
                    config.flareGlow * 10f, 3, 20, 0.1f, "x", v -> {
                        config.flareGlow = v;
                        onConfigChanged();
                    });
            flare.addSlider(getString(R.string.wave_duration),
                    config.flareDurationMs / 50f, 7, 36, 50f, getString(R.string.unit_ms), v -> {
                        config.flareDurationMs = Math.round(v);
                        onConfigChanged();
                    });
            flare.finish();
        }

        // 3. Vortex Sparks (Overhauled glowing tapered trails)
        if (config.enableSparks) {
            SectionBuilder sparks = startSection(getString(R.string.section_sparks));
            sparks.addCustomRow(v -> {
                addSegmentedRow(v, getString(R.string.spark_palette),
                        new String[]{
                                getString(R.string.spark_palette_cyan),
                                getString(R.string.spark_palette_gold),
                                getString(R.string.spark_palette_match),
                                getString(R.string.color_duo)
                        }, config.sparkPalette, idx -> {
                            boolean wasDuo = config.sparkPalette == AnimConfig.SPARK_PALETTE_DUO;
                            boolean nowDuo = idx == AnimConfig.SPARK_PALETTE_DUO;
                            config.sparkPalette = idx;
                            onConfigChanged();
                            if (wasDuo != nowDuo) scheduleRebuild();
                        });
                if (config.sparkPalette == AnimConfig.SPARK_PALETTE_DUO) {
                    addFieldLabel(v, getString(R.string.color_primary));
                    addColorSwatchRow(v, config.sparkCustomColor, c -> config.sparkCustomColor = c);
                    addFieldLabel(v, getString(R.string.color_secondary));
                    addColorSwatchRow(v, config.sparkCustomColor2, c -> config.sparkCustomColor2 = c);
                }
            });
            sparks.addSlider(getString(R.string.spark_swirl),
                    config.sparkSwirl * 10f, 0, 25, 0.1f, "x", v -> {
                        config.sparkSwirl = v;
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_gravity),
                    config.sparkGravity * 10f, 1, 25, 0.1f, "x", v -> {
                        config.sparkGravity = v;
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_burst_count),
                    config.sparkBurstCount, 15, 220, 1f, "", v -> {
                        config.sparkBurstCount = Math.round(v);
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_stream_rate),
                    config.sparkStreamRate, 0, 220, 1f, getString(R.string.unit_per_sec), v -> {
                        config.sparkStreamRate = Math.round(v);
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_speed),
                    config.sparkSpeed * 10f, 4, 25, 0.1f, "x", v -> {
                        config.sparkSpeed = v;
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_trail),
                    config.sparkTrailLength * 10f, 3, 25, 0.1f, "x", v -> {
                        config.sparkTrailLength = v;
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_trail_glow),
                    config.sparkTrailGlow * 10f, 2, 22, 0.1f, "x", v -> {
                        config.sparkTrailGlow = v;
                        onConfigChanged();
                    });
            sparks.addSlider(getString(R.string.spark_size),
                    config.sparkSizeDp * 10f, 6, 38, 0.1f, "dp", v -> {
                        config.sparkSizeDp = v;
                        onConfigChanged();
                    });
            sparks.finish();
        }

        // 4. Emojis (only shown when enabled)
        if (config.enableEmojis) {
            SectionBuilder emojis = startSection(getString(R.string.section_emojis));
            emojis.addCustomRow(this::addEmojiEditor);
            emojis.addCustomRow(v -> addSegmentedRow(v, getString(R.string.emoji_gravity),
                    new String[]{
                            getString(R.string.gravity_none),
                            getString(R.string.gravity_up),
                            getString(R.string.gravity_down)
                    }, config.emojiGravityMode, idx -> {
                        config.emojiGravityMode = idx;
                        onConfigChanged();
                    }));
            emojis.addSlider(getString(R.string.emoji_size),
                    config.emojiSizeSp, 12, 44, 1f, "sp", v -> {
                        config.emojiSizeSp = v;
                        onConfigChanged();
                    });
            emojis.addSlider(getString(R.string.emoji_burst),
                    config.emojiBurstCount, 2, 32, 1f, "", v -> {
                        config.emojiBurstCount = Math.round(v);
                        onConfigChanged();
                    });
            emojis.addSlider(getString(R.string.emoji_stream),
                    config.emojiContinuousRate, 0, 24, 1f, getString(R.string.unit_per_sec), v -> {
                        config.emojiContinuousRate = Math.round(v);
                        onConfigChanged();
                    });
            emojis.addSlider(getString(R.string.emoji_speed),
                    config.emojiSpeed * 10f, 4, 25, 0.1f, "x", v -> {
                        config.emojiSpeed = v;
                        onConfigChanged();
                    });
            emojis.addSlider(getString(R.string.emoji_drag),
                    config.emojiDrag * 10f, 3, 50, 0.1f, "", v -> {
                        config.emojiDrag = v;
                        onConfigChanged();
                    });
            emojis.addSlider(getString(R.string.emoji_lifetime),
                    config.emojiLifetimeMs / 50f, 10, 44, 50f, getString(R.string.unit_ms), v -> {
                        config.emojiLifetimeMs = Math.round(v);
                        onConfigChanged();
                    });
            emojis.finish();
        }

        // Calibration (shown when at least one effect is enabled)
        if (config.enableWaves || config.enableWaterDrop || config.enableFlux
                || config.enableFlare || config.enableSparks || config.enableEmojis) {
            SectionBuilder cal = startSection(getString(R.string.section_calibration));
            cal.addSlider(getString(R.string.offset_x),
                    config.offsetXDp + 40f, 0, 80, 1f, "dp", -40f, v -> {
                        config.offsetXDp = v;
                        onConfigChanged();
                    });
            cal.addSlider(getString(R.string.offset_y),
                    config.offsetYDp + 40f, 0, 80, 1f, "dp", -40f, v -> {
                        config.offsetYDp = v;
                        onConfigChanged();
                    });
            cal.addSlider(getString(R.string.radius_scale),
                    config.radiusScale * 20f, 12, 32, 0.05f, "x", v -> {
                        config.radiusScale = v;
                        onConfigChanged();
                    });
            cal.finish();
        }

        TextView resetBtn = new TextView(this);
        resetBtn.setText(getString(R.string.btn_reset));
        resetBtn.setGravity(Gravity.CENTER);
        resetBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        resetBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        resetBtn.setTextColor(cOnSecondaryContainer());
        resetBtn.setPadding(dp(20), dp(14), dp(20), dp(14));
        GradientDrawable rBg = new GradientDrawable();
        rBg.setCornerRadius(dp(28));
        rBg.setColor(cSecondaryContainer());
        resetBtn.setBackground(new RippleDrawable(
                ColorStateList.valueOf(cRippleColor()), rBg, null));
        resetBtn.setOnClickListener(v -> {
            animateSpringTap(v);
            String lang = config.appLanguage;
            config = new AnimConfig();
            config.appLanguage = lang;
            onConfigChanged();
            rebuildControlsPreservingScroll();
            Toast.makeText(this, getString(R.string.toast_reset), Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(4);
        controlsContainer.addView(resetBtn, rlp);

        suppressingUpdates = false;
        syncPreviewConfig();
    }

    private SectionBuilder startSection(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(cPrimary());
        tv.setPadding(dp(12), dp(2), dp(12), dp(8));
        controlsContainer.addView(tv);
        return new SectionBuilder();
    }

    private final class SectionBuilder {
        private final List<LinearLayout> rows = new ArrayList<>();

        private LinearLayout createRow() {
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16), dp(13), dp(16), dp(13));
            rows.add(row);
            return row;
        }

        void addSwitch(String label, boolean checked, BoolCallback cb) {
            LinearLayout container = createRow();
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            TextView tv = new TextView(MainActivity.this);
            tv.setText(label);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            tv.setTextColor(cOnSurface());
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            M3SwitchView sw = new M3SwitchView(MainActivity.this, checked);
            sw.setOnCheckedChangeListener(cb);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(dp(52), dp(32));
            slp.leftMargin = dp(12);
            row.addView(sw, slp);

            container.setOnClickListener(v -> sw.toggle());
            container.addView(row);
        }

        void addSlider(String label, float rawCurrent, int minRaw, int maxRaw, float scale, String unit, FloatCallback cb) {
            addSlider(label, rawCurrent, minRaw, maxRaw, scale, unit, 0f, cb);
        }

        void addSlider(String label, float rawCurrent, int minRaw, int maxRaw, float scale, String unit,
                       float offsetAfterScale, FloatCallback cb) {
            LinearLayout container = createRow();
            LinearLayout header = new LinearLayout(MainActivity.this);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            TextView titleTv = new TextView(MainActivity.this);
            titleTv.setText(label);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            titleTv.setTextColor(cOnSurface());
            header.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView valTv = new TextView(MainActivity.this);
            valTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            valTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            valTv.setTextColor(cOnSecondaryContainer());
            valTv.setPadding(dp(10), dp(3), dp(10), dp(3));
            GradientDrawable badge = new GradientDrawable();
            badge.setCornerRadius(dp(12));
            badge.setColor(cSecondaryContainer());
            valTv.setBackground(badge);
            header.addView(valTv);
            container.addView(header);

            int clamped = Math.max(minRaw, Math.min(maxRaw, Math.round(rawCurrent)));
            valTv.setText(formatValue(clamped * scale + offsetAfterScale, scale, unit));

            M3SliderView slider = new M3SliderView(MainActivity.this, minRaw, maxRaw, clamped, progress -> {
                float val = progress * scale + offsetAfterScale;
                valTv.setText(formatValue(val, scale, unit));
                cb.onChanged(val);
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(38));
            slp.topMargin = dp(6);
            container.addView(slider, slp);
        }

        void addCustomRow(RowPopulator populator) {
            LinearLayout container = createRow();
            populator.populate(container);
        }

        void finish() {
            int n = rows.size();
            for (int i = 0; i < n; i++) {
                LinearLayout row = rows.get(i);
                float topR = (i == 0) ? dp(20) : dp(4);
                float botR = (i == n - 1) ? dp(20) : dp(4);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(cSurfaceContainer());
                bg.setCornerRadii(new float[]{topR, topR, topR, topR, botR, botR, botR, botR});
                row.setBackground(new RippleDrawable(
                        ColorStateList.valueOf(cRippleColor()), bg, null));

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = (i == n - 1) ? dp(18) : dp(2);
                controlsContainer.addView(row, lp);
            }
        }
    }

    private interface RowPopulator { void populate(LinearLayout container); }
    private interface BoolCallback { void onChanged(boolean v); }
    private interface IntCallback { void onChanged(int v); }
    private interface FloatCallback { void onChanged(float v); }

    private void addPresetRow(LinearLayout parent) {
        addFieldLabel(parent, getString(R.string.presets_label));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        String[] names = {
                getString(R.string.preset_water),
                getString(R.string.preset_sparks),
                getString(R.string.preset_flux),
                getString(R.string.preset_lens),
                getString(R.string.preset_emojis),
                getString(R.string.preset_minimal)
        };
        for (int i = 0; i < names.length; i++) {
            final int pid = i;
            TextView chip = new TextView(this);
            chip.setText(names[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setPadding(dp(12), dp(8), dp(12), dp(8));
            styleConnectedChip(chip, false, i, names.length);
            chip.setOnClickListener(v -> {
                animateSpringTap(v);
                config.applyPreset(pid);
                onConfigChanged();
                rebuildControlsPreservingScroll();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(4);
            row.addView(chip, lp);
        }
        hsv.addView(row);
        parent.addView(hsv);
    }

    private void addEffectToggleChips(LinearLayout parent) {
        addFieldLabel(parent, getString(R.string.active_effects));
        String[] names = {
                getString(R.string.effect_waves),
                getString(R.string.effect_water_drop),
                getString(R.string.effect_flux),
                getString(R.string.effect_flare),
                getString(R.string.effect_sparks),
                getString(R.string.effect_emojis)
        };
        boolean[] states = {
                config.enableWaves,
                config.enableWaterDrop,
                config.enableFlux,
                config.enableFlare,
                config.enableSparks,
                config.enableEmojis
        };

        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);

        final int rowCount = 3;
        for (int rowIdx = 0; rowIdx < rowCount; rowIdx++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int colIdx = 0; colIdx < 2; colIdx++) {
                final int idx = rowIdx * 2 + colIdx;
                TextView chip = new TextView(this);
                chip.setText(states[idx] ? ("✓ " + names[idx]) : names[idx]);
                chip.setGravity(Gravity.CENTER);
                chip.setSingleLine(true);
                chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                chip.setPadding(dp(8), dp(10), dp(8), dp(10));
                styleGridChip(chip, states[idx], rowIdx, colIdx, rowCount);
                chip.setOnClickListener(v -> {
                    animateSpringTap(v);
                    boolean next;
                    if (idx == 0) { config.enableWaves = !config.enableWaves; next = config.enableWaves; }
                    else if (idx == 1) { config.enableWaterDrop = !config.enableWaterDrop; next = config.enableWaterDrop; }
                    else if (idx == 2) { config.enableFlux = !config.enableFlux; next = config.enableFlux; }
                    else if (idx == 3) { config.enableFlare = !config.enableFlare; next = config.enableFlare; }
                    else if (idx == 4) { config.enableSparks = !config.enableSparks; next = config.enableSparks; }
                    else { config.enableEmojis = !config.enableEmojis; next = config.enableEmojis; }
                    chip.setText(next ? ("✓ " + names[idx]) : names[idx]);
                    styleGridChip(chip, next, idx / 2, idx % 2, rowCount);
                    onConfigChanged();
                    scheduleRebuild();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (colIdx > 0) lp.leftMargin = dp(4);
                row.addView(chip, lp);
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (rowIdx < rowCount - 1) rlp.bottomMargin = dp(4);
            grid.addView(row, rlp);
        }
        parent.addView(grid);
    }

    private void styleGridChip(TextView chip, boolean active, int rowIdx, int colIdx, int totalRows) {
        GradientDrawable d = new GradientDrawable();
        if (active) {
            d.setCornerRadius(dp(20));
            d.setColor(cSecondaryContainer());
            chip.setTextColor(cOnSecondaryContainer());
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        } else {
            float big = dp(18);
            float small = dp(6);
            float tl = (rowIdx == 0 && colIdx == 0) ? big : small;
            float tr = (rowIdx == 0 && colIdx == 1) ? big : small;
            float br = (rowIdx == totalRows - 1 && colIdx == 1) ? big : small;
            float bl = (rowIdx == totalRows - 1 && colIdx == 0) ? big : small;
            d.setCornerRadii(new float[]{tl, tl, tr, tr, br, br, bl, bl});
            d.setColor(cSurfaceContainerHigh());
            chip.setTextColor(cOnSurfaceVariant());
            chip.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }
        chip.setBackground(d);
    }

    private void addLanguageRow(LinearLayout parent) {
        addFieldLabel(parent, getString(R.string.language_label));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        for (int i = 0; i < LANG_CODES.length; i++) {
            final String code = LANG_CODES[i];
            String label = LANG_LABELS[i] != null ? LANG_LABELS[i] : getString(R.string.lang_system);
            boolean selected = code.equals(config.appLanguage);

            TextView chip = new TextView(this);
            chip.setText(label);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            chip.setPadding(dp(12), dp(8), dp(12), dp(8));
            styleConnectedChip(chip, selected, i, LANG_CODES.length);
            chip.setOnClickListener(v -> {
                if (!code.equals(config.appLanguage)) {
                    config.appLanguage = code;
                    onConfigChanged();
                    recreate();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.leftMargin = dp(3);
            row.addView(chip, lp);
        }
        hsv.addView(row);
        parent.addView(hsv);
    }

    private void addSegmentedRow(LinearLayout parent, String label, String[] options, int selected, IntCallback cb) {
        addFieldLabel(parent, label);
        final boolean grid2x2 = options.length == 4;
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(grid2x2 ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        final List<TextView> chips = new ArrayList<>();
        if (grid2x2) {
            for (int r = 0; r < 2; r++) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < 2; c++) {
                    final int idx = r * 2 + c;
                    TextView chip = buildSegmentedChip(options, idx, selected, true, chips, cb);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    if (c > 0) lp.leftMargin = dp(4);
                    row.addView(chip, lp);
                }
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (r == 0) rlp.bottomMargin = dp(4);
                container.addView(row, rlp);
            }
        } else {
            for (int i = 0; i < options.length; i++) {
                TextView chip = buildSegmentedChip(options, i, selected, false, chips, cb);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (i > 0) lp.leftMargin = dp(3);
                container.addView(chip, lp);
            }
        }
        parent.addView(container);
    }

    private TextView buildSegmentedChip(String[] options, int idx, int selected, boolean grid2x2,
                                        List<TextView> chips, IntCallback cb) {
        TextView chip = new TextView(this);
        chip.setText(idx == selected ? ("✓ " + options[idx]) : options[idx]);
        chip.setGravity(Gravity.CENTER);
        if (grid2x2) chip.setSingleLine(true);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        chip.setPadding(dp(6), dp(10), dp(6), dp(10));
        if (grid2x2) {
            styleGridChip(chip, idx == selected, idx / 2, idx % 2, 2);
        } else {
            styleConnectedChip(chip, idx == selected, idx, options.length);
        }
        chip.setOnClickListener(v -> {
            animateSpringTap(v);
            for (int j = 0; j < chips.size(); j++) {
                TextView c = chips.get(j);
                boolean sel = (j == idx);
                c.setText(sel ? ("✓ " + options[j]) : options[j]);
                if (grid2x2) {
                    styleGridChip(c, sel, j / 2, j % 2, 2);
                } else {
                    styleConnectedChip(c, sel, j, options.length);
                }
            }
            cb.onChanged(idx);
        });
        chips.add(chip);
        return chip;
    }

    private void styleConnectedChip(TextView chip, boolean active, int idx, int total) {
        GradientDrawable d = new GradientDrawable();
        if (active) {
            d.setCornerRadius(dp(20));
            d.setColor(cSecondaryContainer());
            chip.setTextColor(cOnSecondaryContainer());
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        } else {
            float lR = (idx == 0) ? dp(20) : dp(6);
            float rR = (idx == total - 1) ? dp(20) : dp(6);
            d.setCornerRadii(new float[]{lR, lR, rR, rR, rR, rR, lR, lR});
            d.setColor(cSurfaceContainerHigh());
            chip.setTextColor(cOnSurfaceVariant());
            chip.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        }
        chip.setBackground(d);
    }

    private void addEffectColorControl(LinearLayout parent, int currentMode, int c1, int c2, boolean isWaterDrop,
                                       IntCallback onMode, IntCallback onC1, IntCallback onC2) {
        String[] labels = isWaterDrop
                ? new String[]{
                        getString(R.string.water_color_icy),
                        getString(R.string.color_accent),
                        getString(R.string.color_rainbow),
                        getString(R.string.color_custom)}
                : new String[]{
                        getString(R.string.color_accent),
                        getString(R.string.color_rainbow),
                        getString(R.string.color_custom),
                        getString(R.string.color_duo)};

        addSegmentedRow(parent, getString(R.string.wave_color_mode), labels, currentMode, idx -> {
            boolean wasCustom = isWaterDrop
                    ? (currentMode == AnimConfig.WATER_COLOR_CUSTOM)
                    : (currentMode == AnimConfig.COLOR_CUSTOM || currentMode == AnimConfig.COLOR_DUO);
            boolean nowCustom = isWaterDrop
                    ? (idx == AnimConfig.WATER_COLOR_CUSTOM)
                    : (idx == AnimConfig.COLOR_CUSTOM || idx == AnimConfig.COLOR_DUO);
            onMode.onChanged(idx);
            onConfigChanged();
            if (wasCustom != nowCustom || (currentMode != idx && nowCustom)) {
                scheduleRebuild();
            }
        });

        boolean showPrimary = isWaterDrop
                ? (currentMode == AnimConfig.WATER_COLOR_CUSTOM)
                : (currentMode == AnimConfig.COLOR_CUSTOM || currentMode == AnimConfig.COLOR_DUO);
        boolean showSecondary = isWaterDrop
                ? (currentMode == AnimConfig.WATER_COLOR_CUSTOM)
                : (currentMode == AnimConfig.COLOR_DUO);

        if (showPrimary) {
            if (showSecondary) {
                addFieldLabel(parent, getString(R.string.color_primary));
            }
            addColorSwatchRow(parent, c1, col -> {
                onC1.onChanged(col);
                if (isWaterDrop) onMode.onChanged(AnimConfig.WATER_COLOR_CUSTOM);
            });
        }
        if (showSecondary) {
            addFieldLabel(parent, getString(R.string.color_secondary));
            addColorSwatchRow(parent, c2, col -> {
                onC2.onChanged(col);
                if (isWaterDrop) onMode.onChanged(AnimConfig.WATER_COLOR_CUSTOM);
                else onMode.onChanged(AnimConfig.COLOR_DUO);
            });
        }
    }

    private void addColorSwatchRow(LinearLayout parent, int selectedColor, IntCallback onPickColor) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(4));

        for (int c : COLOR_PRESETS) {
            View dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(c);
            boolean isSel = (c == (selectedColor | 0xFF000000));
            d.setStroke(dp(isSel ? 3 : 1), isSel ? cPrimary() : cOutlineVariant());
            dot.setBackground(d);
            dot.setOnClickListener(v -> {
                animateSpringTap(v);
                onPickColor.onChanged(c);
                onConfigChanged();
                rebuildControlsPreservingScroll();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
            lp.rightMargin = dp(8);
            row.addView(dot, lp);
        }

        TextView hexBtn = new TextView(this);
        hexBtn.setText(AnimConfig.formatHex(selectedColor));
        hexBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        hexBtn.setTypeface(Typeface.MONOSPACE);
        hexBtn.setTextColor(cOnSecondaryContainer());
        hexBtn.setPadding(dp(10), dp(6), dp(10), dp(6));
        GradientDrawable hBg = new GradientDrawable();
        hBg.setCornerRadius(dp(16));
        hBg.setColor(cSecondaryContainer());
        hexBtn.setBackground(hBg);
        hexBtn.setOnClickListener(v -> showHexColorDialog(selectedColor, col -> {
            onPickColor.onChanged(col);
            onConfigChanged();
            rebuildControlsPreservingScroll();
        }));
        row.addView(hexBtn);

        parent.addView(row);
    }

    private void showHexColorDialog(int currentColor, IntCallback onApply) {
        final EditText et = new EditText(this);
        et.setText(AnimConfig.formatHex(currentColor));
        et.setSingleLine(true);
        et.setTypeface(Typeface.MONOSPACE);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        et.setPadding(dp(18), dp(14), dp(18), dp(14));
        et.setSelection(et.getText().length());

        new AlertDialog.Builder(this)
                .setTitle(R.string.hex_dialog_title)
                .setView(et)
                .setPositiveButton(R.string.hex_dialog_ok, (d, w) -> {
                    int parsed = AnimConfig.parseHexColor(et.getText().toString(), currentColor);
                    onApply.onChanged(parsed | 0xFF000000);
                })
                .setNegativeButton(R.string.hex_dialog_cancel, null)
                .show();
    }

    private void addEmojiEditor(LinearLayout parent) {
        addFieldLabel(parent, getString(R.string.emoji_input_label));

        EditText et = new EditText(this);
        et.setText(config.emojiList);
        et.setSingleLine(true);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        et.setTextColor(cOnSurface());
        et.setPadding(dp(14), dp(10), dp(14), dp(10));
        GradientDrawable etBg = new GradientDrawable();
        etBg.setCornerRadius(dp(14));
        etBg.setColor(cSurfaceContainerHigh());
        etBg.setStroke(dp(1), cOutlineVariant());
        et.setBackground(etBg);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (suppressingUpdates) return;
                config.emojiList = s.toString();
                onConfigChanged();
            }
        });
        parent.addView(et);

        LinearLayout presetsRow = new LinearLayout(this);
        presetsRow.setOrientation(LinearLayout.HORIZONTAL);
        presetsRow.setPadding(0, dp(8), 0, dp(2));
        for (int i = 0; i < EMOJI_PRESETS.length; i++) {
            String preset = EMOJI_PRESETS[i];
            TextView p = new TextView(this);
            String[] toks = preset.split(",");
            StringBuilder previewLabel = new StringBuilder();
            for (int k = 0; k < Math.min(3, toks.length); k++) {
                previewLabel.append(toks[k]);
            }
            p.setText(previewLabel.toString());
            p.setGravity(Gravity.CENTER);
            p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            p.setPadding(dp(6), dp(8), dp(6), dp(8));
            GradientDrawable d = new GradientDrawable();
            d.setCornerRadius(dp(12));
            d.setColor(cSurfaceContainerHigh());
            p.setBackground(d);
            p.setOnClickListener(v -> {
                animateSpringTap(v);
                config.emojiList = preset;
                suppressingUpdates = true;
                et.setText(preset);
                suppressingUpdates = false;
                onConfigChanged();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i < EMOJI_PRESETS.length - 1) lp.rightMargin = dp(4);
            presetsRow.addView(p, lp);
        }
        parent.addView(presetsRow);
    }

    private void addFieldLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextColor(cOnSurfaceVariant());
        tv.setPadding(0, 0, 0, dp(8));
        parent.addView(tv);
    }

    private void onConfigChanged() {
        if (suppressingUpdates) return;
        config.saveToPrefs(prefs);
        syncPreviewConfig();
        Intent i = new Intent(AnimConfig.ACTION_SETTINGS_CHANGED);
        i.setPackage(AnimConfig.SYSTEMUI_PACKAGE);
        i.putExtra(AnimConfig.EXTRA_JSON, config.toJson());
        sendBroadcast(i);
    }

    private void syncPreviewConfig() {
        if (previewAnimView != null) {
            previewAnimView.setAodSession(config.previewBgMode == AnimConfig.PREVIEW_BG_AOD);
            previewAnimView.updateConfig(config);
            if (previewWallpaperBitmap != null && !previewWallpaperBitmap.isRecycled()) {
                previewAnimView.setLiveBackground(previewWallpaperBitmap, 0f, 0f, 1f, 1f);
            }
        }
    }

    private String formatValue(float val, float scale, String unit) {
        String num = (scale >= 1f)
                ? String.valueOf(Math.round(val))
                : String.format(Locale.US, "%.2f", val).replaceAll("0+$", "").replaceAll("\\.$", "");
        return unit.isEmpty() ? num : (num + " " + unit);
    }

    private void animateSpringTap(View v) {
        v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75).withEndAction(() ->
                v.animate().scaleX(1f).scaleY(1f)
                        .setInterpolator(new OvershootInterpolator(2.0f))
                        .setDuration(170).start()).start();
    }

    private boolean isDarkTheme() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    private int sysColor(int resId, int fallback) {
        try {
            return getResources().getColor(resId, getTheme());
        } catch (Throwable t) {
            return fallback;
        }
    }

    private int cSurface() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_surface_dark
                    : android.R.color.system_surface_light, isDarkTheme() ? 0xFF111318 : 0xFFF8F9FF);
        }
        return isDarkTheme() ? 0xFF111318 : 0xFFF8F9FF;
    }

    private int cSurfaceContainer() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_surface_container_dark
                    : android.R.color.system_surface_container_light, isDarkTheme() ? 0xFF1D2026 : 0xFFEDF0F7);
        }
        return isDarkTheme() ? 0xFF1D2026 : 0xFFEDF0F7;
    }

    private int cSurfaceContainerHigh() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_surface_container_high_dark
                    : android.R.color.system_surface_container_high_light, isDarkTheme() ? 0xFF282A31 : 0xFFE7EAF1);
        }
        return isDarkTheme() ? 0xFF282A31 : 0xFFE7EAF1;
    }

    private int cSurfaceContainerHighest() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_surface_container_highest_dark
                    : android.R.color.system_surface_container_highest_light, isDarkTheme() ? 0xFF33353C : 0xFFE1E4EB);
        }
        return isDarkTheme() ? 0xFF33353C : 0xFFE1E4EB;
    }

    private int cOnSurface() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_on_surface_dark
                    : android.R.color.system_on_surface_light, isDarkTheme() ? 0xFFE3E2E9 : 0xFF1A1B20);
        }
        return isDarkTheme() ? 0xFFE3E2E9 : 0xFF1A1B20;
    }

    private int cOnSurfaceVariant() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_on_surface_variant_dark
                    : android.R.color.system_on_surface_variant_light, isDarkTheme() ? 0xFFC4C6D0 : 0xFF44474F);
        }
        return isDarkTheme() ? 0xFFC4C6D0 : 0xFF44474F;
    }

    private int cPrimary() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_primary_dark
                    : android.R.color.system_primary_light, isDarkTheme() ? 0xFFADC6FF : 0xFF415F91);
        }
        return isDarkTheme() ? 0xFFADC6FF : 0xFF415F91;
    }

    private int cOnPrimary() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_on_primary_dark
                    : android.R.color.system_on_primary_light, isDarkTheme() ? 0xFF102F60 : 0xFFFFFFFF);
        }
        return isDarkTheme() ? 0xFF102F60 : 0xFFFFFFFF;
    }

    private int cPrimaryContainer() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_primary_container_dark
                    : android.R.color.system_primary_container_light, isDarkTheme() ? 0xFF284777 : 0xFFD6E3FF);
        }
        return isDarkTheme() ? 0xFF284777 : 0xFFD6E3FF;
    }

    private int cOnPrimaryContainer() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_on_primary_container_dark
                    : android.R.color.system_on_primary_container_light, isDarkTheme() ? 0xFFD6E3FF : 0xFF001B3E);
        }
        return isDarkTheme() ? 0xFFD6E3FF : 0xFF001B3E;
    }

    private int cSecondaryContainer() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_secondary_container_dark
                    : android.R.color.system_secondary_container_light, isDarkTheme() ? 0xFF3E4759 : 0xFFDAE2F9);
        }
        return isDarkTheme() ? 0xFF3E4759 : 0xFFDAE2F9;
    }

    private int cOnSecondaryContainer() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_on_secondary_container_dark
                    : android.R.color.system_on_secondary_container_light, isDarkTheme() ? 0xFFDAE2F9 : 0xFF131C2B);
        }
        return isDarkTheme() ? 0xFFDAE2F9 : 0xFF131C2B;
    }

    private int cOutline() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_outline_dark
                    : android.R.color.system_outline_light, isDarkTheme() ? 0xFF8E9099 : 0xFF74777F);
        }
        return isDarkTheme() ? 0xFF8E9099 : 0xFF74777F;
    }

    private int cOutlineVariant() {
        if (Build.VERSION.SDK_INT >= 34) {
            return sysColor(isDarkTheme() ? android.R.color.system_outline_variant_dark
                    : android.R.color.system_outline_variant_light, isDarkTheme() ? 0xFF44474F : 0xFFC4C6D0);
        }
        return isDarkTheme() ? 0xFF44474F : 0xFFC4C6D0;
    }

    private int cRippleColor() {
        return (cOnSurface() & 0x00FFFFFF) | 0x20000000;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private final class M3SwitchView extends View {
        private boolean checked;
        private float animFrac;
        private BoolCallback listener;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        M3SwitchView(Context context, boolean initial) {
            super(context);
            this.checked = initial;
            this.animFrac = initial ? 1f : 0f;
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(dp(2));
            checkPaint.setStyle(Paint.Style.STROKE);
            checkPaint.setStrokeWidth(dp(2));
            checkPaint.setStrokeCap(Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setOnCheckedChangeListener(BoolCallback l) {
            this.listener = l;
        }

        void toggle() {
            checked = !checked;
            if (listener != null) listener.onChanged(checked);
            animateThumb();
        }

        private void animateThumb() {
            android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(animFrac, checked ? 1f : 0f);
            va.setDuration(170);
            va.setInterpolator(new OvershootInterpolator(1.2f));
            va.addUpdateListener(a -> {
                animFrac = (Float) a.getAnimatedValue();
                invalidate();
            });
            va.start();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float rad = h * 0.5f;
            float frac = Math.max(0f, Math.min(1f, animFrac));

            trackPaint.setColor(blendColor(cSurfaceContainerHighest(), cPrimary(), frac));
            canvas.drawRoundRect(0, 0, w, h, rad, rad, trackPaint);

            if (frac < 0.99f) {
                int oa = Math.round(255f * (1f - frac));
                strokePaint.setColor((oa << 24) | (cOutline() & 0x00FFFFFF));
                float inset = dp(1);
                canvas.drawRoundRect(inset, inset, w - inset, h - inset, rad - inset, rad - inset, strokePaint);
            }

            float thumbR = dp(8f + 4f * frac);
            float startX = dp(16);
            float endX = w - dp(16);
            float cx = startX + (endX - startX) * frac;
            float cy = h * 0.5f;

            thumbPaint.setColor(blendColor(cOutline(), cOnPrimary(), frac));
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);

            if (frac > 0.35f) {
                int ca = Math.round(255f * ((frac - 0.35f) / 0.65f));
                checkPaint.setColor((ca << 24) | (cPrimary() & 0x00FFFFFF));
                float s = dp(4.5f);
                canvas.drawLine(cx - s * 0.85f, cy + s * 0.05f, cx - s * 0.15f, cy + s * 0.75f, checkPaint);
                canvas.drawLine(cx - s * 0.15f, cy + s * 0.75f, cx + s * 0.9f, cy - s * 0.55f, checkPaint);
            }
        }
    }

    private static int blendColor(int c1, int c2, float frac) {
        float inv = 1f - frac;
        int a = Math.round(Color.alpha(c1) * inv + Color.alpha(c2) * frac);
        int r = Math.round(Color.red(c1) * inv + Color.red(c2) * frac);
        int g = Math.round(Color.green(c1) * inv + Color.green(c2) * frac);
        int b = Math.round(Color.blue(c1) * inv + Color.blue(c2) * frac);
        return Color.argb(a, r, g, b);
    }

    private final class M3SliderView extends View {
        private final int minVal;
        private final int maxVal;
        private int currentVal;
        private final IntCallback onChanged;
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint inactivePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stopDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean dragging = false;

        M3SliderView(Context context, int minVal, int maxVal, int initialVal, IntCallback onChanged) {
            super(context);
            this.minVal = minVal;
            this.maxVal = maxVal;
            this.currentVal = initialVal;
            this.onChanged = onChanged;
            activePaint.setColor(cPrimary());
            inactivePaint.setColor(cSurfaceContainerHighest());
            thumbPaint.setColor(cPrimary());
            stopDotPaint.setColor(cOnSurfaceVariant());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float w = getWidth();
            float h = getHeight();
            float padX = dp(6);
            float trackW = Math.max(1f, w - padX * 2f);
            float cy = h * 0.5f;
            float frac = (float) (currentVal - minVal) / Math.max(1, maxVal - minVal);
            float thumbX = padX + trackW * frac;
            float trackHalfH = dp(8);
            float gap = dp(6);

            float rightStart = Math.min(w - padX, thumbX + gap);
            if (rightStart < w - padX) {
                canvas.drawRoundRect(rightStart, cy - trackHalfH, w - padX, cy + trackHalfH,
                        trackHalfH, trackHalfH, inactivePaint);
                if (w - padX - dp(8) > rightStart + dp(4)) {
                    canvas.drawCircle(w - padX - dp(6), cy, dp(2), stopDotPaint);
                }
            }

            float leftEnd = Math.max(padX, thumbX - gap);
            if (leftEnd > padX) {
                canvas.drawRoundRect(padX, cy - trackHalfH, leftEnd, cy + trackHalfH,
                        trackHalfH, trackHalfH, activePaint);
            }

            float thumbHalfW = dp(dragging ? 3.2f : 2.2f);
            float thumbHalfH = dp(dragging ? 16f : 14f);
            canvas.drawRoundRect(thumbX - thumbHalfW, cy - thumbHalfH,
                    thumbX + thumbHalfW, cy + thumbHalfH, thumbHalfW, thumbHalfW, thumbPaint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            float padX = dp(6);
            float trackW = Math.max(1f, getWidth() - padX * 2f);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    dragging = true;
                    updateFromX(event.getX(), padX, trackW);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    updateFromX(event.getX(), padX, trackW);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    dragging = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                    invalidate();
                    return true;
            }
            return super.onTouchEvent(event);
        }

        private void updateFromX(float x, float padX, float trackW) {
            float frac = Math.max(0f, Math.min(1f, (x - padX) / trackW));
            int next = minVal + Math.round(frac * (maxVal - minVal));
            if (next != currentVal) {
                currentVal = next;
                onChanged.onChanged(currentVal);
            }
            invalidate();
        }
    }
}
