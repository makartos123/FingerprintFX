package com.udfps.anim;

import android.annotation.TargetApi;
import android.graphics.RuntimeShader;

/**
 * Single-pass GPU AGSL shader for Wave Circles + soft Gaussian glow + optional feather aura (API 33+).
 * Eliminates the expensive fullscreen RenderEffect offscreen blur FBO during wave animations.
 */
@TargetApi(33)
public final class WaveShader extends RuntimeShader {

    private static final String AGSL =
            "uniform float2 uCenter;\n" +
            "uniform float uBlurPx;\n" +
            "uniform float uMasterAlpha;\n" +
            "uniform float2 uFeather;\n" + // (radiusPx, alpha)
            // uWaveN = (radiusPx, alpha, strokeWidthPx, colorMix [0..1])
            "uniform float4 uWave0;\n" +
            "uniform float4 uWave1;\n" +
            "uniform float4 uWave2;\n" +
            "uniform float4 uWave3;\n" +
            "uniform float4 uWave4;\n" +
            "uniform float4 uWave5;\n" +
            "uniform float4 uWave6;\n" +
            "uniform float4 uWave7;\n" +
            "layout(color) uniform half4 uColor1;\n" +
            "layout(color) uniform half4 uColor2;\n" +
            "\n" +
            "half4 evalRing(float dist, float angMix, float4 w) {\n" +
            "    if (w.y <= 0.002 || w.x <= 1.0) return half4(0.0);\n" +
            "    float bw = max(w.z, 2.0);\n" +
            "    float haloW = bw * 1.15 + uBlurPx;\n" +
            "    float ad = abs(dist - w.x);\n" +
            "    if (ad > haloW * 2.8) return half4(0.0);\n" +
            "\n" +
            "    float core = exp(-pow(max(ad / max(bw * 0.48, 1.2), 0.0001), 2.0));\n" +
            "    float glow = exp(-pow(max(ad / max(haloW, 3.0), 0.0001), 2.0));\n" +
            "    half3 c = mix(uColor1.rgb, uColor2.rgb, half(clamp(mix(w.w, angMix, 0.5), 0.0, 1.0)));\n" +
            "    half3 coreC = mix(c, half3(1.0), 0.22);\n" +
            "    float a = clamp((glow * 0.72 + core * 0.62) * w.y, 0.0, 1.0);\n" +
            "    half3 rgb = (c * half(glow * 0.72) + coreC * half(core * 0.62)) * half(w.y);\n" +
            "    return half4(clamp(rgb, half3(0.0), half3(a)), half(a));\n" +
            "}\n" +
            "\n" +
            "half4 accum(half4 dst, half4 src) {\n" +
            "    // Screen-like luminous combination without exceeding 1.0 alpha\n" +
            "    half outA = clamp(dst.a + src.a * (1.0 - dst.a * 0.55), 0.0, 1.0);\n" +
            "    half3 outRgb = clamp(dst.rgb + src.rgb * (1.0 - dst.rgb * 0.45), half3(0.0), half3(outA));\n" +
            "    return half4(outRgb, outA);\n" +
            "}\n" +
            "\n" +
            "half4 main(float2 fragCoord) {\n" +
            "    float2 delta = fragCoord - uCenter;\n" +
            "    float dist = length(delta);\n" +
            "    float angMix = 0.5 + 0.5 * sin(atan(delta.y, delta.x) * 2.0);\n" +
            "\n" +
            "    half4 res = half4(0.0);\n" +
            "    if (uFeather.y > 0.005 && uFeather.x > 4.0 && dist < uFeather.x * 1.15) {\n" +
            "        float fk = dist / uFeather.x;\n" +
            "        float ringF = exp(-pow(max((fk - 0.78) * 3.4, 0.0001), 2.0));\n" +
            "        float fillF = (1.0 - smoothstep(0.65, 1.08, fk)) * 0.22;\n" +
            "        float fa = clamp((ringF * 0.14 + fillF) * uFeather.y, 0.0, 0.35);\n" +
            "        res = half4(half3(0.90, 0.96, 1.0) * half(fa), half(fa));\n" +
            "    }\n" +
            "\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave0));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave1));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave2));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave3));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave4));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave5));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave6));\n" +
            "    res = accum(res, evalRing(dist, angMix, uWave7));\n" +
            "\n" +
            "    float finalA = clamp(res.a * uMasterAlpha, 0.0, 1.0);\n" +
            "    half3 finalRgb = clamp(res.rgb * half(uMasterAlpha), half3(0.0), half3(finalA));\n" +
            "    return half4(finalRgb, half(finalA));\n" +
            "}\n";

    public WaveShader() {
        super(AGSL);
        setFloatUniform("uMasterAlpha", 1f);
        setFloatUniform("uFeather", 0f, 0f);
    }

    public void setParams(float cx, float cy, float blurPx, int color1, int color2,
                          float featherRadiusPx, float featherAlpha, float masterAlpha) {
        setFloatUniform("uCenter", cx, cy);
        setFloatUniform("uBlurPx", blurPx);
        setFloatUniform("uFeather", featherRadiusPx, featherAlpha);
        setFloatUniform("uMasterAlpha", masterAlpha);
        setColorUniform("uColor1", color1);
        setColorUniform("uColor2", color2);
    }

    public void setWaveSlot(int slot, float radiusPx, float alpha, float strokePx, float colorMix) {
        String name = switch (slot) {
            case 0 -> "uWave0";
            case 1 -> "uWave1";
            case 2 -> "uWave2";
            case 3 -> "uWave3";
            case 4 -> "uWave4";
            case 5 -> "uWave5";
            case 6 -> "uWave6";
            default -> "uWave7";
        };
        setFloatUniform(name, radiusPx, alpha, strokePx, colorMix);
    }
}
