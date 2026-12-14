package com.udfps.anim;

import android.annotation.TargetApi;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RuntimeShader;
import android.graphics.Shader;

/**
 * Optimized AGSL volumetric Water Drop + Liquid Lens (Style #5) + optical refraction shader (API 33+).
 * Uses bounding-box early-outs per wave and <= 7 texture taps per pixel for steady 120Hz frame pacing.
 */
@TargetApi(33)
public final class WaterDropShader extends RuntimeShader {

    private static final String AGSL =
            "uniform float2 uCenter;\n" +
            "uniform float uRefractPx;\n" +
            "uniform float uDispersion;\n" +
            "uniform float uBlurPx;\n" +
            "uniform float uGlow;\n" +
            "uniform float uHasBg;\n" +
            "uniform float uRefractWeight;\n" +
            "uniform float uMasterAlpha;\n" +
            "layout(color) uniform half4 uColor;\n" +
            "layout(color) uniform half4 uColor2;\n" +
            // uWaveN = (radiusPx, progress [0..1], alpha [0..1], bandWidthPx)
            "uniform float4 uWave0;\n" +
            "uniform float4 uWave1;\n" +
            "uniform float4 uWave2;\n" +
            "uniform float4 uWave3;\n" +
            "uniform float4 uWave4;\n" +
            // uLens = (outerRadiusPx, innerRadiusPx, strength, alpha)
            "uniform float4 uLens;\n" +
            "uniform shader uBg;\n" +
            "\n" +
            "float4 evalWave(float dist, float4 w) {\n" +
            "    if (w.z <= 0.002 || w.x <= 1.0) return float4(0.0);\n" +
            "    float bw = max(w.w, 6.0);\n" +
            "    if (dist < w.x - bw * 4.2 || dist > w.x + bw * 2.6) return float4(0.0);\n" +
            "    float r = w.x;\n" +
            "    float prog = clamp(w.y, 0.0, 1.0);\n" +
            "    float fade = w.z;\n" +
            "\n" +
            "    float u1 = (dist - r) / bw;\n" +
            "    float g1 = exp(-u1 * u1 * 1.32);\n" +
            "    float s1 = -2.64 * u1 * g1;\n" +
            "\n" +
            "    float echoReveal = smoothstep(0.04, 0.24, prog);\n" +
            "    float u2 = (dist - (r - bw * 1.56)) / (bw * 0.80);\n" +
            "    float g2 = exp(-u2 * u2 * 1.55) * 0.62 * echoReveal;\n" +
            "    float s2 = (-3.10 * u2 / 0.80) * g2;\n" +
            "\n" +
            "    float capReveal = smoothstep(0.12, 0.40, prog);\n" +
            "    float u3 = (dist - (r - bw * 2.75)) / (bw * 0.58);\n" +
            "    float g3 = exp(-u3 * u3 * 1.85) * 0.28 * capReveal;\n" +
            "    float s3 = (-3.70 * u3 / 0.58) * g3;\n" +
            "\n" +
            "    float rim1 = exp(-u1 * u1 * 6.5);\n" +
            "    float rim2 = exp(-u2 * u2 * 7.6) * 0.72 * echoReveal;\n" +
            "    float halo = exp(-u1 * u1 * 0.30) * 0.38 + exp(-u2 * u2 * 0.45) * 0.20 * echoReveal;\n" +
            "\n" +
            "    float body = clamp(g1 + g2 + g3, 0.0, 1.45);\n" +
            "    float slope = s1 + s2 + s3;\n" +
            "    float rim = rim1 + rim2;\n" +
            "    return float4(body, slope, rim, halo) * fade;\n" +
            "}\n" +
            "\n" +
            "float4 evalLens(float dist, float4 lens) {\n" +
            "    if (lens.w <= 0.002 || lens.x <= lens.y + 4.0) return float4(0.0);\n" +
            "    if (dist < lens.y * 0.90 || dist > lens.x * 1.15) return float4(0.0);\n" +
            "    float span = max(lens.x - lens.y, 4.0);\n" +
            "    float k = (dist - lens.y) / span;\n" +
            "    if (k <= 0.0 || k >= 1.15) return float4(0.0);\n" +
            "    float kc = clamp(k, 0.0, 1.0);\n" +
            "    // Smooth annular convex water dome around sensor\n" +
            "    float dome = sin(kc * 3.14159265);\n" +
            "    float domeSq = dome * dome;\n" +
            "    float dDome = cos(kc * 3.14159265) * 2.2 * dome;\n" +
            "    float outerEdge = exp(-pow(max(abs(k - 0.90) * 6.0, 0.0001), 2.0));\n" +
            "    float rim = outerEdge * 0.90 + exp(-pow(max(abs(k - 0.14) * 5.0, 0.0001), 2.0)) * 0.42;\n" +
            "    return float4(domeSq * 1.15, dDome * 1.25 * lens.z, rim, dome * 0.45) * lens.w;\n" +
            "}\n" +
            "\n" +
            "half4 sampleBgBlurred5(float2 pos, float2 dir, float blurRadius) {\n" +
            "    half4 c = uBg.eval(pos);\n" +
            "    if (blurRadius < 0.45) return c;\n" +
            "    float2 perp = float2(-dir.y, dir.x);\n" +
            "    half4 b = c * 0.30;\n" +
            "    b += uBg.eval(pos + perp * blurRadius) * 0.175;\n" +
            "    b += uBg.eval(pos - perp * blurRadius) * 0.175;\n" +
            "    b += uBg.eval(pos + dir * (blurRadius * 0.65)) * 0.175;\n" +
            "    b += uBg.eval(pos - dir * (blurRadius * 0.65)) * 0.175;\n" +
            "    return b;\n" +
            "}\n" +
            "\n" +
            "half4 main(float2 fragCoord) {\n" +
            "    float2 delta = fragCoord - uCenter;\n" +
            "    float dist = length(delta);\n" +
            "    float2 dir = (dist > 0.001) ? (delta / dist) : float2(0.0, 0.0);\n" +
            "\n" +
            "    float4 acc = evalWave(dist, uWave0)\n" +
            "               + evalWave(dist, uWave1)\n" +
            "               + evalWave(dist, uWave2)\n" +
            "               + evalWave(dist, uWave3)\n" +
            "               + evalWave(dist, uWave4)\n" +
            "               + evalLens(dist, uLens);\n" +
            "\n" +
            "    float totalH = acc.x;\n" +
            "    float totalSlope = acc.y;\n" +
            "    float totalRim = acc.z;\n" +
            "    float totalHalo = acc.w;\n" +
            "\n" +
            "    if (totalH <= 0.002 && totalHalo <= 0.002 && abs(totalSlope) <= 0.002) {\n" +
            "        return half4(0.0);\n" +
            "    }\n" +
            "\n" +
            "    float3 N = normalize(float3(dir * (-totalSlope * 0.78), 1.0));\n" +
            "    float3 L = normalize(float3(-0.36, -0.64, 0.68));\n" +
            "    float ndotl = max(dot(N, L), 0.0);\n" +
            "    float spec = pow(max(ndotl, 0.0001), 8.0) * min(abs(totalSlope), 1.6);\n" +
            "    float fresnel = pow(max(1.0 - abs(N.z), 0.0001), 1.15);\n" +
            "\n" +
            "    float angMix = 0.5 + 0.5 * sin(atan(delta.y, delta.x) * 2.0);\n" +
            "    half3 tint = mix(uColor.rgb, uColor2.rgb, half(angMix));\n" +
            "    half3 icyWhite = mix(tint, half3(1.0), 0.65);\n" +
            "\n" +
            "    float rimGlow = clamp(totalRim * 0.66 + fresnel * 0.48 * clamp(totalH, 0.0, 1.0), 0.0, 1.25) * uGlow;\n" +
            "    float haloGlow = clamp(totalHalo * 0.78, 0.0, 0.90) * uGlow;\n" +
            "    float specGlow = clamp(spec * 0.98, 0.0, 1.15) * uGlow;\n" +
            "\n" +
            "    half3 waterLight = (tint * half(haloGlow * 0.74 + rimGlow * 0.58)\n" +
            "                     + icyWhite * half(rimGlow * 0.68 + specGlow)) * half(uMasterAlpha);\n" +
            "    float lightAlpha = clamp((haloGlow * 0.46 + rimGlow * 0.60 + specGlow * 0.50) * uMasterAlpha, 0.0, 0.96);\n" +
            "\n" +
            "    if (uHasBg > 0.5 && uRefractPx > 0.1 && uRefractWeight > 0.005) {\n" +
            "        float cover = smoothstep(0.014, 0.30, totalH + abs(totalSlope) * 0.46);\n" +
            "        float disp = (totalSlope * 1.48 - totalH * 0.36) * uRefractPx * cover;\n" +
            "        float split = clamp(uDispersion, 0.0, 2.5) * (0.26 + 0.16 * min(abs(totalSlope), 2.0));\n" +
            "        float blurR = min(uBlurPx * 0.24, 9.0) * clamp(totalH, 0.0, 1.0);\n" +
            "\n" +
            "        float2 posR = fragCoord + dir * (disp * (1.0 - split));\n" +
            "        float2 posG = fragCoord + dir * disp;\n" +
            "        float2 posB = fragCoord + dir * (disp * (1.0 + split));\n" +
            "\n" +
            "        // Max 7 texture taps instead of 15 for high frame rate\n" +
            "        half4 sG = sampleBgBlurred5(posG, dir, blurR);\n" +
            "        half rChan = (split > 0.005) ? uBg.eval(posR).r : sG.r;\n" +
            "        half bChan = (split > 0.005) ? uBg.eval(posB).b : sG.b;\n" +
            "\n" +
            "        float crestFrost = clamp((blurR / 15.0) * (1.0 - min(abs(totalSlope) * 0.55, 0.78)), 0.0, 0.32);\n" +
            "        half3 refracted = mix(half3(rChan, sG.g, bChan), sG.rgb, half(crestFrost));\n" +
            "        refracted *= half(0.92 + 0.26 * clamp(ndotl, 0.0, 1.0));\n" +
            "        refracted += tint * half(totalH * 0.08 * uGlow);\n" +
            "\n" +
            "        float refrAlpha = cover * clamp(uRefractWeight, 0.0, 1.0) * min(uMasterAlpha, 1.0);\n" +
            "        float outAlpha = clamp(max(refrAlpha, lightAlpha), 0.0, 1.0);\n" +
            "        half3 combined = refracted * half(refrAlpha) + waterLight;\n" +
            "        combined = clamp(combined, half3(0.0), half3(outAlpha));\n" +
            "        return half4(combined, half(outAlpha));\n" +
            "    } else {\n" +
            "        half3 fallbackRgb = clamp(waterLight, half3(0.0), half3(lightAlpha));\n" +
            "        return half4(fallbackRgb, half(lightAlpha));\n" +
            "    }\n" +
            "}\n";

    private final BitmapShader emptyBgShader;
    private Bitmap boundBitmap;

    public WaterDropShader() {
        super(AGSL);
        Bitmap empty = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        empty.eraseColor(Color.TRANSPARENT);
        emptyBgShader = new BitmapShader(empty, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        setInputShader("uBg", emptyBgShader);
        setFloatUniform("uHasBg", 0f);
        setFloatUniform("uRefractWeight", 1f);
        setFloatUniform("uMasterAlpha", 1f);
        setFloatUniform("uLens", 0f, 0f, 0f, 0f);
    }

    public void setBackgroundTexture(Bitmap bmp, float offsetX, float offsetY, float scaleX, float scaleY) {
        if (bmp == null || bmp.isRecycled()) {
            boundBitmap = null;
            setInputShader("uBg", emptyBgShader);
            setFloatUniform("uHasBg", 0f);
            return;
        }
        boundBitmap = bmp;
        BitmapShader bs = new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        Matrix m = new Matrix();
        m.setScale(scaleX, scaleY);
        m.postTranslate(offsetX, offsetY);
        bs.setLocalMatrix(m);
        setInputShader("uBg", bs);
        setFloatUniform("uHasBg", 1f);
    }

    public boolean hasBackgroundTexture() {
        return boundBitmap != null && !boundBitmap.isRecycled();
    }

    public void setOptics(float cx, float cy, float refractPx, float dispersion, float blurPx,
                          float glow, int argbColor, int argbColor2, float refractWeight, float masterAlpha) {
        setFloatUniform("uCenter", cx, cy);
        setFloatUniform("uRefractPx", refractPx);
        setFloatUniform("uDispersion", dispersion);
        setFloatUniform("uBlurPx", blurPx);
        setFloatUniform("uGlow", glow);
        setFloatUniform("uRefractWeight", refractWeight);
        setFloatUniform("uMasterAlpha", masterAlpha);
        setColorUniform("uColor", argbColor);
        setColorUniform("uColor2", argbColor2);
    }

    public void setLens(float outerRadiusPx, float innerRadiusPx, float strength, float activeAlpha) {
        setFloatUniform("uLens", outerRadiusPx, innerRadiusPx, strength, activeAlpha);
    }

    public void setWaveSlot(int slot, float radiusPx, float progress, float alpha, float bandWidthPx) {
        String name = switch (slot) {
            case 0 -> "uWave0";
            case 1 -> "uWave1";
            case 2 -> "uWave2";
            case 3 -> "uWave3";
            default -> "uWave4";
        };
        setFloatUniform(name, radiusPx, progress, alpha, bandWidthPx);
    }
}
