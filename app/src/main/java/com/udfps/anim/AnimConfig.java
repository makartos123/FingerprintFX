package com.udfps.anim;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;

import org.json.JSONObject;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Configuration model for all UDFPS visual styles, optical parameters, presets, and AOD/error rules.
 */
public class AnimConfig {
    public static final String MODULE_PACKAGE = "com.udfps.anim";
    public static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    public static final String PREFS_NAME = "udfps_anim_prefs";
    public static final String ACTION_SETTINGS_CHANGED = "com.udfps.anim.ACTION_SETTINGS_CHANGED";
    public static final String EXTRA_JSON = "config_json";
    public static final String PROVIDER_URI = "content://com.udfps.anim.prefs/config";

    public static final int COLOR_SYSTEM_ACCENT = 0;
    public static final int COLOR_RAINBOW = 1;
    public static final int COLOR_CUSTOM = 2;
    public static final int COLOR_DUO = 3;

    public static final int SPARK_PALETTE_CYAN = 0;
    public static final int SPARK_PALETTE_GOLD = 1;
    public static final int SPARK_PALETTE_MATCH_WAVE = 2;
    public static final int SPARK_PALETTE_DUO = 3;

    public static final int WATER_COLOR_ICY = 0;
    public static final int WATER_COLOR_ACCENT = 1;
    public static final int WATER_COLOR_RAINBOW = 2;
    public static final int WATER_COLOR_CUSTOM = 3;

    public static final int GRAVITY_NONE = 0;
    public static final int GRAVITY_UP = 1;
    public static final int GRAVITY_DOWN = 2;

    public static final int PREVIEW_BG_GRID = 0;
    public static final int PREVIEW_BG_WALLPAPER = 1;
    public static final int PREVIEW_BG_LIGHT = 2;
    public static final int PREVIEW_BG_AOD = 3;

    public static final int PRESET_ICY_WATER = 0;
    public static final int PRESET_SPARK_VORTEX = 1;
    public static final int PRESET_ORGANIC_FLUX = 2;
    public static final int PRESET_LENS_FLARE = 3;
    public static final int PRESET_EMOJI_WAVE = 4;
    public static final int PRESET_MINIMAL = 5;

    public boolean enabled = true;
    public boolean enableWaves = true;
    public boolean enableWaterDrop = false;
    public boolean enableFlux = false;
    public boolean enableFlare = false;
    public boolean enableSparks = false;
    public boolean enableEmojis = false;
    public boolean hideStockRipple = true;
    public boolean enableErrorFeedback = true;

    public boolean showOnLockscreen = true;
    public boolean showOnAod = true;
    public boolean showOnBiometricPrompt = true;

    public float masterBrightness = 1.0f;
    public float masterSpeed = 1.0f;
    public float aodBrightness = 0.65f;
    public boolean aodDisableRefraction = true;
    public int previewBgMode = PREVIEW_BG_GRID;

    public String appLanguage = "";

    // 1) Wave Circles + Blur
    public int waveColorMode = COLOR_SYSTEM_ACCENT;
    public int waveCustomColor = 0xFF4FC3F7;
    public int waveCustomColor2 = 0xFF7C4DFF;
    public int waveCount = 4;
    public float waveMaxRadiusMultiplier = 3.2f;
    public int waveDurationMs = 950;
    public float waveStrokeDp = 4.5f;
    public boolean waveRingBlurEnabled = true;
    public float waveRingBlurRadiusDp = 9.0f;
    public boolean systemBgBlurEnabled = true;
    public int systemBgBlurRadiusPx = 42;
    public boolean systemBgBlurFeather = true;

    // 2) Water Drop + Optical Refraction + Style #5 Liquid Lens
    public int waterDropColorMode = WATER_COLOR_ICY;
    public int waterDropCustomColor = 0xFF7BE8FF;
    public int waterDropCustomColor2 = 0xFFA78BFA;
    public boolean waterDropRefraction = true;
    public float waterDropRefractionStrength = 1.35f;
    public float waterDropDispersion = 1.05f;
    public int waterDropBlurRadiusPx = 34;
    public float waterDropGlow = 1.0f;
    public int waterDropCount = 2;
    public float waterDropMaxRadiusMultiplier = 3.1f;
    public int waterDropDurationMs = 1050;
    public boolean waterDropDroplets = true;
    public int waterDropDropletCount = 14;
    public boolean waterDropLensMode = false;
    public float waterDropLensStrength = 1.15f;

    // 3) Organic Flux Ribbon (Style #1)
    public int fluxColorMode = COLOR_DUO;
    public int fluxCustomColor = 0xFF38BDF8;
    public int fluxCustomColor2 = 0xFFA855F7;
    public int fluxRibbonCount = 3;
    public float fluxTurbulence = 1.15f;
    public float fluxThickness = 1.0f;
    public float fluxMaxRadiusMultiplier = 2.6f;

    // 4) Starburst / Flare (Style #3)
    public int flareColorMode = COLOR_DUO;
    public int flareCustomColor = 0xFF38BDF8;
    public int flareCustomColor2 = 0xFFFFFFFF;
    public int flareRayCount = 16;
    public float flareLengthMultiplier = 3.2f;
    public float flareGlow = 1.1f;
    public int flareDurationMs = 760;

    // 5) Vortex Falling Sparks (Overhauled glowing ribbon trails)
    public int sparkPalette = SPARK_PALETTE_CYAN;
    public int sparkCustomColor = 0xFF38BDF8;
    public int sparkCustomColor2 = 0xFF818CF8;
    public float sparkSwirl = 1.35f;
    public float sparkGravity = 1.15f;
    public int sparkBurstCount = 85;
    public int sparkStreamRate = 110;
    public float sparkSpeed = 1.0f;
    public float sparkTrailLength = 1.35f;
    public float sparkTrailGlow = 1.25f;
    public float sparkSizeDp = 1.4f;

    // 6) Emojis (Cached sprites + physics)
    public String emojiList = "✨,🌟,💫,🔥,❤️";
    public float emojiSizeSp = 24.0f;
    public int emojiBurstCount = 12;
    public int emojiContinuousRate = 10;
    public float emojiSpeed = 1.0f;
    public float emojiDrag = 2.2f;
    public int emojiGravityMode = GRAVITY_NONE;
    public int emojiLifetimeMs = 1100;

    // Sensor geometry
    public float offsetXDp = 0f;
    public float offsetYDp = 0f;
    public float radiusScale = 1.0f;

    public AnimConfig copy() {
        AnimConfig c = new AnimConfig();
        c.enabled = enabled;
        c.enableWaves = enableWaves;
        c.enableWaterDrop = enableWaterDrop;
        c.enableFlux = enableFlux;
        c.enableFlare = enableFlare;
        c.enableSparks = enableSparks;
        c.enableEmojis = enableEmojis;
        c.hideStockRipple = hideStockRipple;
        c.enableErrorFeedback = enableErrorFeedback;
        c.showOnLockscreen = showOnLockscreen;
        c.showOnAod = showOnAod;
        c.showOnBiometricPrompt = showOnBiometricPrompt;
        c.masterBrightness = masterBrightness;
        c.masterSpeed = masterSpeed;
        c.aodBrightness = aodBrightness;
        c.aodDisableRefraction = aodDisableRefraction;
        c.previewBgMode = previewBgMode;
        c.appLanguage = appLanguage;

        c.waveColorMode = waveColorMode;
        c.waveCustomColor = waveCustomColor;
        c.waveCustomColor2 = waveCustomColor2;
        c.waveCount = waveCount;
        c.waveMaxRadiusMultiplier = waveMaxRadiusMultiplier;
        c.waveDurationMs = waveDurationMs;
        c.waveStrokeDp = waveStrokeDp;
        c.waveRingBlurEnabled = waveRingBlurEnabled;
        c.waveRingBlurRadiusDp = waveRingBlurRadiusDp;
        c.systemBgBlurEnabled = systemBgBlurEnabled;
        c.systemBgBlurRadiusPx = systemBgBlurRadiusPx;
        c.systemBgBlurFeather = systemBgBlurFeather;

        c.waterDropColorMode = waterDropColorMode;
        c.waterDropCustomColor = waterDropCustomColor;
        c.waterDropCustomColor2 = waterDropCustomColor2;
        c.waterDropRefraction = waterDropRefraction;
        c.waterDropRefractionStrength = waterDropRefractionStrength;
        c.waterDropDispersion = waterDropDispersion;
        c.waterDropBlurRadiusPx = waterDropBlurRadiusPx;
        c.waterDropGlow = waterDropGlow;
        c.waterDropCount = waterDropCount;
        c.waterDropMaxRadiusMultiplier = waterDropMaxRadiusMultiplier;
        c.waterDropDurationMs = waterDropDurationMs;
        c.waterDropDroplets = waterDropDroplets;
        c.waterDropDropletCount = waterDropDropletCount;
        c.waterDropLensMode = waterDropLensMode;
        c.waterDropLensStrength = waterDropLensStrength;

        c.fluxColorMode = fluxColorMode;
        c.fluxCustomColor = fluxCustomColor;
        c.fluxCustomColor2 = fluxCustomColor2;
        c.fluxRibbonCount = fluxRibbonCount;
        c.fluxTurbulence = fluxTurbulence;
        c.fluxThickness = fluxThickness;
        c.fluxMaxRadiusMultiplier = fluxMaxRadiusMultiplier;

        c.flareColorMode = flareColorMode;
        c.flareCustomColor = flareCustomColor;
        c.flareCustomColor2 = flareCustomColor2;
        c.flareRayCount = flareRayCount;
        c.flareLengthMultiplier = flareLengthMultiplier;
        c.flareGlow = flareGlow;
        c.flareDurationMs = flareDurationMs;

        c.sparkPalette = sparkPalette;
        c.sparkCustomColor = sparkCustomColor;
        c.sparkCustomColor2 = sparkCustomColor2;
        c.sparkSwirl = sparkSwirl;
        c.sparkGravity = sparkGravity;
        c.sparkBurstCount = sparkBurstCount;
        c.sparkStreamRate = sparkStreamRate;
        c.sparkSpeed = sparkSpeed;
        c.sparkTrailLength = sparkTrailLength;
        c.sparkTrailGlow = sparkTrailGlow;
        c.sparkSizeDp = sparkSizeDp;

        c.emojiList = emojiList;
        c.emojiSizeSp = emojiSizeSp;
        c.emojiBurstCount = emojiBurstCount;
        c.emojiContinuousRate = emojiContinuousRate;
        c.emojiSpeed = emojiSpeed;
        c.emojiDrag = emojiDrag;
        c.emojiGravityMode = emojiGravityMode;
        c.emojiLifetimeMs = emojiLifetimeMs;

        c.offsetXDp = offsetXDp;
        c.offsetYDp = offsetYDp;
        c.radiusScale = radiusScale;
        return c;
    }

    public void applyPreset(int presetId) {
        enableWaves = false;
        enableWaterDrop = false;
        enableFlux = false;
        enableFlare = false;
        enableSparks = false;
        enableEmojis = false;
        switch (presetId) {
            case PRESET_ICY_WATER:
                enableWaterDrop = true;
                waterDropColorMode = WATER_COLOR_ICY;
                waterDropRefraction = true;
                waterDropLensMode = false;
                waterDropRefractionStrength = 1.40f;
                waterDropDispersion = 1.15f;
                waterDropBlurRadiusPx = 32;
                waterDropGlow = 1.05f;
                waterDropDroplets = true;
                break;
            case PRESET_SPARK_VORTEX:
                enableSparks = true;
                sparkPalette = SPARK_PALETTE_CYAN;
                sparkSwirl = 1.45f;
                sparkTrailLength = 1.45f;
                sparkTrailGlow = 1.35f;
                sparkStreamRate = 115;
                sparkBurstCount = 90;
                break;
            case PRESET_ORGANIC_FLUX:
                enableFlux = true;
                fluxColorMode = COLOR_DUO;
                fluxCustomColor = 0xFF38BDF8;
                fluxCustomColor2 = 0xFFA855F7;
                fluxRibbonCount = 3;
                fluxTurbulence = 1.2f;
                break;
            case PRESET_LENS_FLARE:
                enableWaterDrop = true;
                enableFlare = true;
                waterDropLensMode = true;
                waterDropRefraction = true;
                waterDropLensStrength = 1.3f;
                flareColorMode = COLOR_DUO;
                flareCustomColor = 0xFF7BE8FF;
                flareCustomColor2 = 0xFFFFFFFF;
                flareRayCount = 18;
                break;
            case PRESET_EMOJI_WAVE:
                enableWaves = true;
                enableEmojis = true;
                waveColorMode = COLOR_RAINBOW;
                waveCount = 3;
                break;
            case PRESET_MINIMAL:
            default:
                enableWaves = true;
                waveColorMode = COLOR_SYSTEM_ACCENT;
                waveCount = 2;
                waveStrokeDp = 3.0f;
                waveMaxRadiusMultiplier = 2.5f;
                systemBgBlurEnabled = true;
                systemBgBlurRadiusPx = 28;
                break;
        }
    }

    public String toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("enabled", enabled);
            o.put("enableWaves", enableWaves);
            o.put("enableWaterDrop", enableWaterDrop);
            o.put("enableFlux", enableFlux);
            o.put("enableFlare", enableFlare);
            o.put("enableSparks", enableSparks);
            o.put("enableEmojis", enableEmojis);
            o.put("hideStockRipple", hideStockRipple);
            o.put("enableErrorFeedback", enableErrorFeedback);
            o.put("showOnLockscreen", showOnLockscreen);
            o.put("showOnAod", showOnAod);
            o.put("showOnBiometricPrompt", showOnBiometricPrompt);
            o.put("masterBrightness", masterBrightness);
            o.put("masterSpeed", masterSpeed);
            o.put("aodBrightness", aodBrightness);
            o.put("aodDisableRefraction", aodDisableRefraction);
            o.put("previewBgMode", previewBgMode);
            o.put("appLanguage", appLanguage);

            o.put("waveColorMode", waveColorMode);
            o.put("waveCustomColor", waveCustomColor);
            o.put("waveCustomColor2", waveCustomColor2);
            o.put("waveCount", waveCount);
            o.put("waveMaxRadiusMultiplier", waveMaxRadiusMultiplier);
            o.put("waveDurationMs", waveDurationMs);
            o.put("waveStrokeDp", waveStrokeDp);
            o.put("waveRingBlurEnabled", waveRingBlurEnabled);
            o.put("waveRingBlurRadiusDp", waveRingBlurRadiusDp);
            o.put("systemBgBlurEnabled", systemBgBlurEnabled);
            o.put("systemBgBlurRadiusPx", systemBgBlurRadiusPx);
            o.put("systemBgBlurFeather", systemBgBlurFeather);

            o.put("waterDropColorMode", waterDropColorMode);
            o.put("waterDropCustomColor", waterDropCustomColor);
            o.put("waterDropCustomColor2", waterDropCustomColor2);
            o.put("waterDropRefraction", waterDropRefraction);
            o.put("waterDropRefractionStrength", waterDropRefractionStrength);
            o.put("waterDropDispersion", waterDropDispersion);
            o.put("waterDropBlurRadiusPx", waterDropBlurRadiusPx);
            o.put("waterDropGlow", waterDropGlow);
            o.put("waterDropCount", waterDropCount);
            o.put("waterDropMaxRadiusMultiplier", waterDropMaxRadiusMultiplier);
            o.put("waterDropDurationMs", waterDropDurationMs);
            o.put("waterDropDroplets", waterDropDroplets);
            o.put("waterDropDropletCount", waterDropDropletCount);
            o.put("waterDropLensMode", waterDropLensMode);
            o.put("waterDropLensStrength", waterDropLensStrength);

            o.put("fluxColorMode", fluxColorMode);
            o.put("fluxCustomColor", fluxCustomColor);
            o.put("fluxCustomColor2", fluxCustomColor2);
            o.put("fluxRibbonCount", fluxRibbonCount);
            o.put("fluxTurbulence", fluxTurbulence);
            o.put("fluxThickness", fluxThickness);
            o.put("fluxMaxRadiusMultiplier", fluxMaxRadiusMultiplier);

            o.put("flareColorMode", flareColorMode);
            o.put("flareCustomColor", flareCustomColor);
            o.put("flareCustomColor2", flareCustomColor2);
            o.put("flareRayCount", flareRayCount);
            o.put("flareLengthMultiplier", flareLengthMultiplier);
            o.put("flareGlow", flareGlow);
            o.put("flareDurationMs", flareDurationMs);

            o.put("sparkPalette", sparkPalette);
            o.put("sparkCustomColor", sparkCustomColor);
            o.put("sparkCustomColor2", sparkCustomColor2);
            o.put("sparkSwirl", sparkSwirl);
            o.put("sparkGravity", sparkGravity);
            o.put("sparkBurstCount", sparkBurstCount);
            o.put("sparkStreamRate", sparkStreamRate);
            o.put("sparkSpeed", sparkSpeed);
            o.put("sparkTrailLength", sparkTrailLength);
            o.put("sparkTrailGlow", sparkTrailGlow);
            o.put("sparkSizeDp", sparkSizeDp);

            o.put("emojiList", emojiList);
            o.put("emojiSizeSp", emojiSizeSp);
            o.put("emojiBurstCount", emojiBurstCount);
            o.put("emojiContinuousRate", emojiContinuousRate);
            o.put("emojiSpeed", emojiSpeed);
            o.put("emojiDrag", emojiDrag);
            o.put("emojiGravityMode", emojiGravityMode);
            o.put("emojiLifetimeMs", emojiLifetimeMs);

            o.put("offsetXDp", offsetXDp);
            o.put("offsetYDp", offsetYDp);
            o.put("radiusScale", radiusScale);
        } catch (Throwable ignored) {
        }
        return o.toString();
    }

    public static AnimConfig fromJson(String json) {
        AnimConfig c = new AnimConfig();
        if (json == null || json.isEmpty()) return c;
        try {
            JSONObject o = new JSONObject(json);
            c.enabled = o.optBoolean("enabled", c.enabled);
            c.enableWaves = o.optBoolean("enableWaves", c.enableWaves);
            c.enableWaterDrop = o.optBoolean("enableWaterDrop", c.enableWaterDrop);
            c.enableFlux = o.optBoolean("enableFlux", c.enableFlux);
            c.enableFlare = o.optBoolean("enableFlare", c.enableFlare);
            c.enableSparks = o.optBoolean("enableSparks", c.enableSparks);
            c.enableEmojis = o.optBoolean("enableEmojis", c.enableEmojis);
            c.hideStockRipple = o.optBoolean("hideStockRipple", c.hideStockRipple);
            c.enableErrorFeedback = o.optBoolean("enableErrorFeedback", c.enableErrorFeedback);
            c.showOnLockscreen = o.optBoolean("showOnLockscreen", c.showOnLockscreen);
            c.showOnAod = o.optBoolean("showOnAod", c.showOnAod);
            c.showOnBiometricPrompt = o.optBoolean("showOnBiometricPrompt", c.showOnBiometricPrompt);
            c.masterBrightness = clampFloat((float) o.optDouble("masterBrightness", c.masterBrightness), 0.25f, 1.5f);
            c.masterSpeed = clampFloat((float) o.optDouble("masterSpeed", c.masterSpeed), 0.4f, 1.8f);
            c.aodBrightness = clampFloat((float) o.optDouble("aodBrightness", c.aodBrightness), 0.15f, 1.0f);
            c.aodDisableRefraction = o.optBoolean("aodDisableRefraction", c.aodDisableRefraction);
            c.previewBgMode = clampInt(o.optInt("previewBgMode", c.previewBgMode), 0, 3);
            c.appLanguage = o.optString("appLanguage", c.appLanguage);

            c.waveColorMode = clampInt(o.optInt("waveColorMode", c.waveColorMode), 0, 3);
            c.waveCustomColor = o.optInt("waveCustomColor", c.waveCustomColor);
            c.waveCustomColor2 = o.optInt("waveCustomColor2", c.waveCustomColor2);
            c.waveCount = clampInt(o.optInt("waveCount", c.waveCount), 1, 8);
            c.waveMaxRadiusMultiplier = clampFloat((float) o.optDouble("waveMaxRadiusMultiplier", c.waveMaxRadiusMultiplier), 1.4f, 6.0f);
            c.waveDurationMs = clampInt(o.optInt("waveDurationMs", c.waveDurationMs), 300, 3000);
            c.waveStrokeDp = clampFloat((float) o.optDouble("waveStrokeDp", c.waveStrokeDp), 1.5f, 14.0f);
            c.waveRingBlurEnabled = o.optBoolean("waveRingBlurEnabled", c.waveRingBlurEnabled);
            c.waveRingBlurRadiusDp = clampFloat((float) o.optDouble("waveRingBlurRadiusDp", c.waveRingBlurRadiusDp), 0f, 30f);
            c.systemBgBlurEnabled = o.optBoolean("systemBgBlurEnabled", c.systemBgBlurEnabled);
            c.systemBgBlurRadiusPx = clampInt(o.optInt("systemBgBlurRadiusPx", c.systemBgBlurRadiusPx), 0, 90);
            c.systemBgBlurFeather = o.optBoolean("systemBgBlurFeather", c.systemBgBlurFeather);

            c.waterDropColorMode = clampInt(o.optInt("waterDropColorMode", c.waterDropColorMode), 0, 3);
            c.waterDropCustomColor = o.optInt("waterDropCustomColor", c.waterDropCustomColor);
            c.waterDropCustomColor2 = o.optInt("waterDropCustomColor2", c.waterDropCustomColor2);
            c.waterDropRefraction = o.optBoolean("waterDropRefraction", c.waterDropRefraction);
            c.waterDropRefractionStrength = clampFloat((float) o.optDouble("waterDropRefractionStrength", c.waterDropRefractionStrength), 0.2f, 2.5f);
            c.waterDropDispersion = clampFloat((float) o.optDouble("waterDropDispersion", c.waterDropDispersion), 0f, 2.5f);
            c.waterDropBlurRadiusPx = clampInt(o.optInt("waterDropBlurRadiusPx", c.waterDropBlurRadiusPx), 0, 80);
            c.waterDropGlow = clampFloat((float) o.optDouble("waterDropGlow", c.waterDropGlow), 0.2f, 2.0f);
            c.waterDropCount = clampInt(o.optInt("waterDropCount", c.waterDropCount), 1, 5);
            c.waterDropMaxRadiusMultiplier = clampFloat((float) o.optDouble("waterDropMaxRadiusMultiplier", c.waterDropMaxRadiusMultiplier), 1.6f, 5.5f);
            c.waterDropDurationMs = clampInt(o.optInt("waterDropDurationMs", c.waterDropDurationMs), 450, 2600);
            c.waterDropDroplets = o.optBoolean("waterDropDroplets", c.waterDropDroplets);
            c.waterDropDropletCount = clampInt(o.optInt("waterDropDropletCount", c.waterDropDropletCount), 4, 30);
            c.waterDropLensMode = o.optBoolean("waterDropLensMode", c.waterDropLensMode);
            c.waterDropLensStrength = clampFloat((float) o.optDouble("waterDropLensStrength", c.waterDropLensStrength), 0.3f, 2.0f);

            c.fluxColorMode = clampInt(o.optInt("fluxColorMode", c.fluxColorMode), 0, 3);
            c.fluxCustomColor = o.optInt("fluxCustomColor", c.fluxCustomColor);
            c.fluxCustomColor2 = o.optInt("fluxCustomColor2", c.fluxCustomColor2);
            c.fluxRibbonCount = clampInt(o.optInt("fluxRibbonCount", c.fluxRibbonCount), 1, 5);
            c.fluxTurbulence = clampFloat((float) o.optDouble("fluxTurbulence", c.fluxTurbulence), 0.2f, 2.2f);
            c.fluxThickness = clampFloat((float) o.optDouble("fluxThickness", c.fluxThickness), 0.4f, 2.0f);
            c.fluxMaxRadiusMultiplier = clampFloat((float) o.optDouble("fluxMaxRadiusMultiplier", c.fluxMaxRadiusMultiplier), 1.6f, 4.5f);

            c.flareColorMode = clampInt(o.optInt("flareColorMode", c.flareColorMode), 0, 3);
            c.flareCustomColor = o.optInt("flareCustomColor", c.flareCustomColor);
            c.flareCustomColor2 = o.optInt("flareCustomColor2", c.flareCustomColor2);
            c.flareRayCount = clampInt(o.optInt("flareRayCount", c.flareRayCount), 6, 32);
            c.flareLengthMultiplier = clampFloat((float) o.optDouble("flareLengthMultiplier", c.flareLengthMultiplier), 1.6f, 5.5f);
            c.flareGlow = clampFloat((float) o.optDouble("flareGlow", c.flareGlow), 0.3f, 2.0f);
            c.flareDurationMs = clampInt(o.optInt("flareDurationMs", c.flareDurationMs), 350, 1800);

            c.sparkPalette = clampInt(o.optInt("sparkPalette", c.sparkPalette), 0, 3);
            c.sparkCustomColor = o.optInt("sparkCustomColor", c.sparkCustomColor);
            c.sparkCustomColor2 = o.optInt("sparkCustomColor2", c.sparkCustomColor2);
            c.sparkSwirl = clampFloat((float) o.optDouble("sparkSwirl", c.sparkSwirl), 0f, 2.5f);
            c.sparkGravity = clampFloat((float) o.optDouble("sparkGravity", c.sparkGravity), 0.1f, 2.5f);
            c.sparkBurstCount = clampInt(o.optInt("sparkBurstCount", c.sparkBurstCount), 15, 220);
            c.sparkStreamRate = clampInt(o.optInt("sparkStreamRate", c.sparkStreamRate), 0, 220);
            c.sparkSpeed = clampFloat((float) o.optDouble("sparkSpeed", c.sparkSpeed), 0.4f, 2.5f);
            c.sparkTrailLength = clampFloat((float) o.optDouble("sparkTrailLength", c.sparkTrailLength), 0.3f, 2.5f);
            c.sparkTrailGlow = clampFloat((float) o.optDouble("sparkTrailGlow", c.sparkTrailGlow), 0.2f, 2.2f);
            c.sparkSizeDp = clampFloat((float) o.optDouble("sparkSizeDp", c.sparkSizeDp), 0.6f, 3.8f);

            c.emojiList = o.optString("emojiList", c.emojiList);
            c.emojiSizeSp = clampFloat((float) o.optDouble("emojiSizeSp", c.emojiSizeSp), 12f, 56f);
            c.emojiBurstCount = clampInt(o.optInt("emojiBurstCount", c.emojiBurstCount), 2, 40);
            c.emojiContinuousRate = clampInt(o.optInt("emojiContinuousRate", c.emojiContinuousRate), 0, 30);
            c.emojiSpeed = clampFloat((float) o.optDouble("emojiSpeed", c.emojiSpeed), 0.3f, 3.0f);
            c.emojiDrag = clampFloat((float) o.optDouble("emojiDrag", c.emojiDrag), 0.2f, 6.0f);
            c.emojiGravityMode = clampInt(o.optInt("emojiGravityMode", c.emojiGravityMode), 0, 2);
            c.emojiLifetimeMs = clampInt(o.optInt("emojiLifetimeMs", c.emojiLifetimeMs), 400, 3000);

            c.offsetXDp = clampFloat((float) o.optDouble("offsetXDp", c.offsetXDp), -60f, 60f);
            c.offsetYDp = clampFloat((float) o.optDouble("offsetYDp", c.offsetYDp), -60f, 60f);
            c.radiusScale = clampFloat((float) o.optDouble("radiusScale", c.radiusScale), 0.5f, 1.8f);
        } catch (Throwable ignored) {
        }
        return c;
    }

    public static AnimConfig fromPrefs(SharedPreferences prefs) {
        if (prefs == null) return new AnimConfig();
        String json = prefs.getString("config_json", null);
        if (json != null && !json.isEmpty()) {
            return fromJson(json);
        }
        return new AnimConfig();
    }

    public void saveToPrefs(SharedPreferences prefs) {
        if (prefs == null) return;
        prefs.edit().putString("config_json", toJson()).apply();
    }

    @SuppressWarnings("deprecation")
    public static SharedPreferences openAppPrefs(Context context) {
        try {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE);
        } catch (SecurityException e) {
            return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        }
    }

    public List<String> parseEmojis() {
        List<String> result = new ArrayList<>();
        String raw = emojiList == null ? "" : emojiList.trim();
        if (!raw.isEmpty()) {
            String[] segments = raw.split("[,;\\s]+");
            for (String seg : segments) {
                if (seg.isEmpty()) continue;
                BreakIterator it = BreakIterator.getCharacterInstance();
                it.setText(seg);
                int start = it.first();
                for (int end = it.next(); end != BreakIterator.DONE; start = end, end = it.next()) {
                    String g = seg.substring(start, end).trim();
                    if (!g.isEmpty()) {
                        result.add(g);
                    }
                }
            }
        }
        if (result.isEmpty()) {
            result.add("✨");
            result.add("🌟");
            result.add("💫");
        }
        return result;
    }

    public static String formatHex(int argb) {
        return String.format(Locale.US, "#%06X", argb & 0x00FFFFFF);
    }

    public static int parseHexColor(String text, int fallback) {
        if (text == null) return fallback;
        String clean = text.trim().replace("#", "");
        if (clean.length() == 6) {
            clean = "FF" + clean;
        }
        if (clean.length() != 8) return fallback;
        try {
            return (int) Long.parseLong(clean, 16);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public Bundle toBundle() {
        Bundle b = new Bundle();
        b.putString(EXTRA_JSON, toJson());
        return b;
    }

    private static int clampInt(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    private static float clampFloat(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }
}
