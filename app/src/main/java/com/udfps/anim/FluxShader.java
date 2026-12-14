package com.udfps.anim;

import android.annotation.TargetApi;
import android.graphics.RuntimeShader;

/**
 * Style #1: Organic Flux / Plasma Ribbon AGSL shader (API 33+).
 * Renders fluid undulating multi-layered glowing ribbons around the UDFPS perimeter
 * in a single fast GPU pass with smooth angular gradients.
 */
@TargetApi(33)
public final class FluxShader extends RuntimeShader {

    private static final String AGSL =
            "uniform float2 uCenter;\n" +
            "uniform float uSensorRadius;\n" +
            "uniform float uMaxRadius;\n" +
            "uniform float uTime;\n" +
            "uniform float uTurbulence;\n" +
            "uniform float uThickness;\n" +
            "uniform float uRibbonCount;\n" +
            "uniform float uExpand;\n" +       // 0 = idle/hold orbit, 0..1 = unlock surge
            "uniform float uActivity;\n" +     // 0..1 overall alpha envelope
            "uniform float uMasterAlpha;\n" +
            "layout(color) uniform half4 uColor1;\n" +
            "layout(color) uniform half4 uColor2;\n" +
            "\n" +
            "half4 main(float2 fragCoord) {\n" +
            "    if (uActivity <= 0.002) return half4(0.0);\n" +
            "    float2 delta = fragCoord - uCenter;\n" +
            "    float dist = length(delta);\n" +
            "    if (dist > uMaxRadius * 1.15) return half4(0.0);\n" +
            "\n" +
            "    float angle = atan(delta.y, delta.x);\n" +
            "    float baseOrbit = mix(uSensorRadius * 1.12, uMaxRadius, uExpand);\n" +
            "    float ribbonW = max(6.0, uSensorRadius * 0.16) * uThickness;\n" +
            "\n" +
            "    half3 rgbAcc = half3(0.0);\n" +
            "    float alphaAcc = 0.0;\n" +
            "\n" +
            "    for (int i = 0; i < 5; i++) {\n" +
            "        float fi = float(i);\n" +
            "        if (fi >= uRibbonCount) break;\n" +
            "        float phase = fi * 1.45;\n" +
            "        float speedSign = (mod(fi, 2.0) < 0.5) ? 1.0 : -0.82;\n" +
            "        float t = uTime * (1.8 + 0.35 * fi) * speedSign + phase;\n" +
            "        float wave1 = sin(angle * 3.0 + t);\n" +
            "        float wave2 = cos(angle * 5.0 - t * 1.35 + fi);\n" +
            "        float wave3 = sin(angle * 2.0 + t * 0.72 + 2.1);\n" +
            "        float amp = uSensorRadius * 0.14 * uTurbulence * (1.0 + 0.45 * uExpand);\n" +
            "        float rTarget = baseOrbit + fi * ribbonW * 0.42 + (wave1 * 0.52 + wave2 * 0.30 + wave3 * 0.25) * amp;\n" +
            "\n" +
            "        float d = abs(dist - rTarget);\n" +
            "        float core = exp(-pow(max(d / max(ribbonW * 0.26, 1.5), 0.0001), 2.0));\n" +
            "        float halo = exp(-pow(max(d / max(ribbonW * 0.95, 4.0), 0.0001), 2.0));\n" +
            "\n" +
            "        float colT = 0.5 + 0.5 * sin(angle * 2.0 + uTime * 1.4 + phase);\n" +
            "        half3 c = mix(uColor1.rgb, uColor2.rgb, half(colT));\n" +
            "        half3 hot = mix(c, half3(1.0), 0.48);\n" +
            "\n" +
            "        float wAlpha = clamp((halo * 0.46 + core * 0.85) * (1.0 - fi * 0.10), 0.0, 1.0);\n" +
            "        rgbAcc += c * half(halo * 0.46) + hot * half(core * 0.85);\n" +
            "        alphaAcc = clamp(alphaAcc + wAlpha * (1.0 - alphaAcc * 0.52), 0.0, 1.0);\n" +
            "    }\n" +
            "\n" +
            "    float outerFade = 1.0 - smoothstep(uMaxRadius * 0.80, uMaxRadius * 1.12, dist);\n" +
            "    float finalA = clamp(alphaAcc * outerFade * uActivity * uMasterAlpha, 0.0, 1.0);\n" +
            "    half3 finalRgb = clamp(rgbAcc * half(outerFade * uActivity * uMasterAlpha), half3(0.0), half3(finalA));\n" +
            "    return half4(finalRgb, half(finalA));\n" +
            "}\n";

    public FluxShader() {
        super(AGSL);
        setFloatUniform("uMasterAlpha", 1f);
    }

    public void setParams(float cx, float cy, float sensorRadiusPx, float maxRadiusPx,
                          float timeSec, float turbulence, float thickness, int ribbonCount,
                          float expand, float activity, float masterAlpha,
                          int color1, int color2) {
        setFloatUniform("uCenter", cx, cy);
        setFloatUniform("uSensorRadius", sensorRadiusPx);
        setFloatUniform("uMaxRadius", maxRadiusPx);
        setFloatUniform("uTime", timeSec);
        setFloatUniform("uTurbulence", turbulence);
        setFloatUniform("uThickness", thickness);
        setFloatUniform("uRibbonCount", (float) ribbonCount);
        setFloatUniform("uExpand", expand);
        setFloatUniform("uActivity", activity);
        setFloatUniform("uMasterAlpha", masterAlpha);
        setColorUniform("uColor1", color1);
        setColorUniform("uColor2", color2);
    }
}
