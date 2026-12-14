package com.udfps.anim;

import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Build;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Orbital vortex particle system & zero-GC feathered triangle-ribbon renderer for Sparks.
 * Each ribbon segment builds two triangles per side (L=0 -> Center=bright -> R=0) so GPU
 * vertex-color interpolation produces a soft neon glow halo and hot filament core in one
 * batched Canvas.drawVertices(BlendMode.PLUS) call with zero fullscreen RenderEffect FBO cost.
 */
public final class SparksRenderer {

    public static final int MAX_SPARKS = 165;
    private static final int TRAIL_PTS = 14;
    private static final float TRAIL_SAMPLE_DT = 0.011f;
    // 2 sides * 2 triangles * 3 verts = 12 vertices per segment
    private static final int VERTS_PER_SPARK = (TRAIL_PTS - 1) * 12;

    private final List<SparkParticle> sparks = new ArrayList<>(MAX_SPARKS);
    private final float[] bloomVerts = new float[MAX_SPARKS * VERTS_PER_SPARK * 2];
    private final int[] bloomColors = new int[MAX_SPARKS * VERTS_PER_SPARK];
    private final float[] coreVerts = new float[MAX_SPARKS * VERTS_PER_SPARK * 2];
    private final int[] coreColors = new int[MAX_SPARKS * VERTS_PER_SPARK];

    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint headPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public SparksRenderer() {
        bloomPaint.setColor(Color.WHITE);
        corePaint.setColor(Color.WHITE);
        headPaint.setStyle(Paint.Style.FILL);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            bloomPaint.setBlendMode(BlendMode.PLUS);
            corePaint.setBlendMode(BlendMode.PLUS);
            headPaint.setBlendMode(BlendMode.PLUS);
        }
    }

    public boolean isEmpty() {
        return sparks.isEmpty();
    }

    public void clear() {
        sparks.clear();
    }

    public void spawnBurst(int count, float speedMul, float cx, float cy, float r0, float density,
                           AnimConfig cfg, int color1, int color2, Random random) {
        if (count <= 0) return;
        float step = (float) (Math.PI * 2.0 / count);
        float baseOffset = (float) (random.nextDouble() * Math.PI * 2.0);
        for (int i = 0; i < count; i++) {
            float angle = baseOffset + i * step + (random.nextFloat() - 0.5f) * step * 0.9f;
            float radialBoost = (i % 3 == 0) ? 1.55f : 0.85f;
            spawnSingle(angle, speedMul * (0.76f + random.nextFloat() * 0.54f), radialBoost,
                    cx, cy, r0, density, cfg, color1, color2, random);
        }
    }

    public void spawnSingle(float angleRad, float speedMul, float radialMul,
                            float cx, float cy, float r0, float density,
                            AnimConfig cfg, int color1, int color2, Random random) {
        if (sparks.size() >= MAX_SPARKS) {
            sparks.remove(0);
        }
        float dirX = (float) Math.cos(angleRad);
        float dirY = (float) Math.sin(angleRad);
        float tanX = -dirY;
        float tanY = dirX;

        float startDist = r0 * (0.98f + random.nextFloat() * 0.16f);
        float orbitDist = r0 * (1.03f + random.nextFloat() * 0.24f);
        float swirlFactor = 0.35f + cfg.sparkSwirl * 0.95f;
        float tanSpeed = (240f * density) * cfg.sparkSpeed * swirlFactor * speedMul * (0.72f + random.nextFloat() * 0.56f);
        float radSpeed = (26f + random.nextFloat() * 68f) * density * cfg.sparkSpeed * speedMul * radialMul;

        SparkParticle s = new SparkParticle();
        s.x = cx + dirX * startDist;
        s.y = cy + dirY * startDist;
        s.vx = dirX * radSpeed + tanX * tanSpeed;
        s.vy = dirY * radSpeed + tanY * tanSpeed;
        s.orbitRadius = orbitDist;
        s.orbitDuration = (0.12f + 0.20f * Math.min(2.2f, cfg.sparkSwirl)) * (0.75f + random.nextFloat() * 0.5f);
        s.swirlAccel = (260f * density) * cfg.sparkSwirl;
        s.sizePx = (cfg.sparkSizeDp * density) * (0.72f + random.nextFloat() * 0.72f);
        s.maxAge = 0.55f + random.nextFloat() * 0.68f;
        s.twinklePhase = random.nextFloat() * 6.283f;
        s.twinkleFreq = 14f + random.nextFloat() * 14f;
        s.color = pickColor(cfg, color1, color2, random);
        s.initHistory(s.x, s.y);
        sparks.add(s);
    }

    private int pickColor(AnimConfig cfg, int c1, int c2, Random random) {
        if (cfg.sparkPalette == AnimConfig.SPARK_PALETTE_GOLD) {
            int[] gold = {0xFFFFE082, 0xFFFFB74D, 0xFFFFF8E1, 0xFFFFCA28, 0xFFFF8A65};
            return gold[random.nextInt(gold.length)];
        } else if (cfg.sparkPalette == AnimConfig.SPARK_PALETTE_MATCH_WAVE
                || cfg.sparkPalette == AnimConfig.SPARK_PALETTE_DUO) {
            return blendRgb(c1, c2, random.nextFloat());
        } else {
            int[] cyan = {0xFF5CE1FF, 0xFF22D3EE, 0xFFE0FAFF, 0xFF38BDF8, 0xFFFFFFFF};
            return cyan[random.nextInt(cyan.length)];
        }
    }

    public void step(float dt, float effCx, float effCy, float density, AnimConfig cfg) {
        float gravityPx = (560f * density) * cfg.sparkGravity;
        float damp = (float) Math.exp(-1.05f * dt);

        Iterator<SparkParticle> it = sparks.iterator();
        while (it.hasNext()) {
            SparkParticle s = it.next();
            s.age += dt;
            if (s.age >= s.maxAge) {
                it.remove();
                continue;
            }

            float dx = s.x - effCx;
            float dy = s.y - effCy;
            float dist = (float) Math.hypot(dx, dy);

            if (s.age < s.orbitDuration && dist > 1f) {
                float rx = dx / dist;
                float ry = dy / dist;
                float tx = -ry;
                float ty = rx;
                float orbitK = 1f - (s.age / s.orbitDuration);

                float vr = s.vx * rx + s.vy * ry;
                float spring = (s.orbitRadius - dist) * 38f - vr * 7.5f;
                s.vx += (rx * spring + tx * s.swirlAccel * orbitK) * dt;
                s.vy += (ry * spring + ty * s.swirlAccel * orbitK) * dt;
            } else {
                float gravRamp = Math.min(1f, (s.age - s.orbitDuration) / 0.14f);
                s.vy += gravityPx * Math.max(0.25f, gravRamp) * dt;
            }

            s.vx *= damp;
            s.vy *= damp;
            s.x += s.vx * dt;
            s.y += s.vy * dt;

            s.sampleAccum += dt;
            if (s.sampleAccum >= TRAIL_SAMPLE_DT) {
                s.sampleAccum = 0f;
                s.pushHistory(s.x, s.y);
            } else {
                s.hx[0] = s.x;
                s.hy[0] = s.y;
            }
        }
    }

    public void draw(Canvas canvas, AnimConfig cfg, float masterAlpha) {
        if (sparks.isEmpty() || masterAlpha <= 0.01f) return;

        float trailScale = cfg.sparkTrailLength;
        float glowBoost = cfg.sparkTrailGlow;
        int bloomVertCount = 0;
        int coreVertCount = 0;

        for (int i = 0; i < sparks.size(); i++) {
            SparkParticle s = sparks.get(i);
            float t = s.age / s.maxAge;
            if (t >= 1f) continue;

            float env = t < 0.09f ? (t / 0.09f) : (float) Math.pow(1f - (t - 0.09f) / 0.91f, 1.30);
            float twinkle = 0.76f + 0.24f * (float) Math.sin(s.age * s.twinkleFreq + s.twinklePhase);
            float alpha = Math.max(0f, Math.min(1f, env * twinkle * masterAlpha));
            if (alpha <= 0.01f) continue;

            int segs = s.hCount;
            if (segs < 2) continue;

            int rgb = s.color & 0x00FFFFFF;
            float headR = s.sizePx * (0.65f + 0.35f * (1f - t * 0.45f));
            float bloomHalfW = headR * (3.2f + 1.4f * glowBoost);
            float coreHalfW = Math.max(1.0f, headR * 1.15f);

            for (int k = 0; k < segs - 1; k++) {
                float frac0 = (float) k / (segs - 1);
                float frac1 = (float) (k + 1) / (segs - 1);

                float x0 = s.x + (s.hx[k] - s.x) * trailScale;
                float y0 = s.y + (s.hy[k] - s.y) * trailScale;
                float x1 = s.x + (s.hx[k + 1] - s.x) * trailScale;
                float y1 = s.y + (s.hy[k + 1] - s.y) * trailScale;

                float dx = x1 - x0;
                float dy = y1 - y0;
                float len = (float) Math.hypot(dx, dy);
                if (len < 0.05f) continue;

                float nx = -dy / len;
                float ny = dx / len;

                float fade0 = 1f - frac0;
                float fade1 = 1f - frac1;
                float wFade0 = (float) Math.pow(fade0, 0.78);
                float wFade1 = (float) Math.pow(fade1, 0.78);

                int ba0 = Math.min(255, Math.round(135f * glowBoost * alpha * fade0 * fade0));
                int ba1 = Math.min(255, Math.round(135f * glowBoost * alpha * fade1 * fade1));
                if (ba0 > 1 || ba1 > 1) {
                    bloomVertCount = pushFeatheredSegment(bloomVerts, bloomColors, bloomVertCount,
                            x0, y0, nx * bloomHalfW * wFade0, ny * bloomHalfW * wFade0, (ba0 << 24) | rgb,
                            x1, y1, nx * bloomHalfW * wFade1, ny * bloomHalfW * wFade1, (ba1 << 24) | rgb);
                }

                int ca0 = Math.min(255, Math.round(240f * alpha * fade0 * fade0));
                int ca1 = Math.min(255, Math.round(240f * alpha * fade1 * fade1));
                if (ca0 > 2 || ca1 > 2) {
                    int hotRgb0 = blendRgb(0xFFFFFFFF, rgb, Math.min(1f, frac0 * 1.45f)) & 0x00FFFFFF;
                    int hotRgb1 = blendRgb(0xFFFFFFFF, rgb, Math.min(1f, frac1 * 1.45f)) & 0x00FFFFFF;
                    coreVertCount = pushFeatheredSegment(coreVerts, coreColors, coreVertCount,
                            x0, y0, nx * coreHalfW * wFade0, ny * coreHalfW * wFade0, (ca0 << 24) | hotRgb0,
                            x1, y1, nx * coreHalfW * wFade1, ny * coreHalfW * wFade1, (ca1 << 24) | hotRgb1);
                }
            }
        }

        if (bloomVertCount > 0) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, bloomVertCount * 2,
                    bloomVerts, 0, null, 0, bloomColors, 0, null, 0, 0, bloomPaint);
        }
        if (coreVertCount > 0) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, coreVertCount * 2,
                    coreVerts, 0, null, 0, coreColors, 0, null, 0, 0, corePaint);
        }

        for (int i = 0; i < sparks.size(); i++) {
            SparkParticle s = sparks.get(i);
            float t = s.age / s.maxAge;
            if (t >= 1f) continue;
            float env = t < 0.09f ? (t / 0.09f) : (float) Math.pow(1f - (t - 0.09f) / 0.91f, 1.30);
            float alpha = Math.max(0f, Math.min(1f, env * masterAlpha));
            if (alpha <= 0.02f) continue;
            float headR = s.sizePx * (0.65f + 0.35f * (1f - t * 0.45f));
            headPaint.setColor((Math.min(255, Math.round(245f * alpha)) << 24) | 0x00FFFFFF);
            canvas.drawCircle(s.x, s.y, headR * 0.88f, headPaint);
        }
    }

    /**
     * Emits 4 triangles connecting (0 -> 1) across Left_edge (0 alpha) -- Center (full alpha) -- Right_edge (0 alpha).
     */
    private static int pushFeatheredSegment(float[] verts, int[] colors, int vc,
                                            float x0, float y0, float ox0, float oy0, int cCenter0,
                                            float x1, float y1, float ox1, float oy1, int cCenter1) {
        if (vc + 12 > MAX_SPARKS * VERTS_PER_SPARK) return vc;
        int cEdge0 = cCenter0 & 0x00FFFFFF;
        int cEdge1 = cCenter1 & 0x00FFFFFF;
        int f = vc * 2;

        // Left strip: C0, L0, C1 & L0, L1, C1
        verts[f]     = x0;        verts[f + 1]  = y0;        colors[vc]     = cCenter0;
        verts[f + 2] = x0 + ox0;  verts[f + 3]  = y0 + oy0;  colors[vc + 1] = cEdge0;
        verts[f + 4] = x1;        verts[f + 5]  = y1;        colors[vc + 2] = cCenter1;

        verts[f + 6] = x0 + ox0;  verts[f + 7]  = y0 + oy0;  colors[vc + 3] = cEdge0;
        verts[f + 8] = x1 + ox1;  verts[f + 9]  = y1 + oy1;  colors[vc + 4] = cEdge1;
        verts[f + 10]= x1;        verts[f + 11] = y1;        colors[vc + 5] = cCenter1;

        // Right strip: C0, C1, R0 & R0, C1, R1
        verts[f + 12]= x0;        verts[f + 13] = y0;        colors[vc + 6] = cCenter0;
        verts[f + 14]= x1;        verts[f + 15] = y1;        colors[vc + 7] = cCenter1;
        verts[f + 16]= x0 - ox0;  verts[f + 17] = y0 - oy0;  colors[vc + 8] = cEdge0;

        verts[f + 18]= x0 - ox0;  verts[f + 19] = y0 - oy0;  colors[vc + 9] = cEdge0;
        verts[f + 20]= x1;        verts[f + 21] = y1;        colors[vc + 10]= cCenter1;
        verts[f + 22]= x1 - ox1;  verts[f + 23] = y1 - oy1;  colors[vc + 11]= cEdge1;

        return vc + 12;
    }

    private static int blendRgb(int c1, int c2, float t) {
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    private static final class SparkParticle {
        float x, y;
        float vx, vy;
        float orbitRadius;
        float orbitDuration;
        float swirlAccel;
        float sizePx;
        float age, maxAge;
        float sampleAccum;
        float twinklePhase, twinkleFreq;
        int color;
        final float[] hx = new float[TRAIL_PTS];
        final float[] hy = new float[TRAIL_PTS];
        int hCount = 0;

        void initHistory(float ix, float iy) {
            for (int i = 0; i < TRAIL_PTS; i++) {
                hx[i] = ix;
                hy[i] = iy;
            }
            hCount = 1;
        }

        void pushHistory(float px, float py) {
            for (int i = TRAIL_PTS - 1; i > 0; i--) {
                hx[i] = hx[i - 1];
                hy[i] = hy[i - 1];
            }
            hx[0] = px;
            hy[0] = py;
            if (hCount < TRAIL_PTS) hCount++;
        }
    }
}
