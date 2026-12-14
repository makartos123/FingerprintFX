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
 * Style #3: Starburst / Flare radial light streaks & core burst streaks.
 * Uses zero-GC batched triangle geometry in additive BlendMode.PLUS for sharp luminous spikes.
 */
public final class StarburstRenderer {

    private static final int MAX_RAYS = 40;
    private static final int VERTS_PER_RAY = 18; // base->mid quads (12) + tapered tip triangles (6)

    private final List<FlareRay> rays = new ArrayList<>(MAX_RAYS);
    private final float[] verts = new float[MAX_RAYS * VERTS_PER_RAY * 2];
    private final int[] colors = new int[MAX_RAYS * VERTS_PER_RAY];
    private final Paint rayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public StarburstRenderer() {
        rayPaint.setColor(Color.WHITE);
        dotPaint.setStyle(Paint.Style.FILL);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            rayPaint.setBlendMode(BlendMode.PLUS);
            dotPaint.setBlendMode(BlendMode.PLUS);
        }
    }

    public boolean isEmpty() {
        return rays.isEmpty();
    }

    public void clear() {
        rays.clear();
    }

    public void spawnBurst(int count, boolean isUnlockPulse, float r0, float density,
                           AnimConfig cfg, int color1, int color2, Random random) {
        float step = (float) (Math.PI * 2.0 / Math.max(4, count));
        float baseRot = random.nextFloat() * 6.283f;
        float duration = (cfg.flareDurationMs / 1000f) * (isUnlockPulse ? 1.05f : 0.72f);

        for (int i = 0; i < count; i++) {
            if (rays.size() >= MAX_RAYS) {
                rays.remove(0);
            }
            FlareRay r = new FlareRay();
            r.angle = baseRot + i * step + (random.nextFloat() - 0.5f) * step * 0.55f;
            r.angularVel = (random.nextFloat() - 0.5f) * (isUnlockPulse ? 0.35f : 1.15f);
            float asym = 0.58f + random.nextFloat() * 0.75f;
            r.startRadius = r0 * 0.94f;
            float maxScale = isUnlockPulse ? cfg.flareLengthMultiplier : (1.35f + cfg.flareLengthMultiplier * 0.32f);
            r.targetLength = r0 * Math.max(0.5f, (maxScale - 0.94f) * asym);
            r.baseHalfWidth = Math.max(dp(density, 1.8f), r0 * (0.045f + random.nextFloat() * 0.04f));
            r.maxAge = duration * (0.78f + random.nextFloat() * 0.38f);
            r.isUnlockPulse = isUnlockPulse;
            r.color = blendRgb(color1, color2, (float) i / Math.max(1, count - 1));
            rays.add(r);
        }
    }

    public void step(float dt) {
        Iterator<FlareRay> it = rays.iterator();
        while (it.hasNext()) {
            FlareRay r = it.next();
            r.age += dt;
            if (r.age >= r.maxAge) {
                it.remove();
                continue;
            }
            r.angle += r.angularVel * dt;
        }
    }

    public void draw(Canvas canvas, float effCx, float effCy, AnimConfig cfg, float masterAlpha) {
        if (rays.isEmpty() || masterAlpha <= 0.01f) return;

        int vc = 0;
        float glow = cfg.flareGlow;

        for (int i = 0; i < rays.size(); i++) {
            FlareRay r = rays.get(i);
            float t = r.age / r.maxAge;
            if (t >= 1f) continue;

            float alpha = t < 0.10f ? (t / 0.10f) : (float) Math.pow(1f - (t - 0.10f) / 0.90f, 1.45);
            alpha = Math.max(0f, Math.min(1f, alpha * glow * masterAlpha));
            if (alpha <= 0.01f) continue;

            float inv = 1f - t;
            float easeOut = 1f - inv * inv * inv;
            float innerR = r.startRadius + r.targetLength * (r.isUnlockPulse ? easeOut * 0.42f : easeOut * 0.12f);
            float tipR = r.startRadius + r.targetLength * easeOut;

            float cos = (float) Math.cos(r.angle);
            float sin = (float) Math.sin(r.angle);
            float nx = -sin;
            float ny = cos;

            float midR = innerR + (tipR - innerR) * 0.28f;
            float baseW = r.baseHalfWidth * (1f - 0.55f * t);
            float midW = baseW * 1.45f;

            float bx = effCx + cos * innerR;
            float by = effCy + sin * innerR;
            float mx = effCx + cos * midR;
            float my = effCy + sin * midR;
            float tx = effCx + cos * tipR;
            float ty = effCy + sin * tipR;

            int rgb = r.color & 0x00FFFFFF;
            int coreA = Math.min(255, Math.round(235f * alpha));
            int midA = Math.min(255, Math.round(170f * alpha));
            int colBase = (coreA << 24) | 0x00FFFFFF;
            int colMid = (midA << 24) | rgb;
            int colEdge = rgb; // 0 alpha

            vc = pushSpike(vc, bx, by, baseW, colBase, mx, my, midW, colMid, tx, ty, colEdge, nx, ny);

            // Subtle luminous pinpoint at ~80% ray head on unlock pulse
            if (r.isUnlockPulse && alpha > 0.15f) {
                dotPaint.setColor((Math.min(255, Math.round(190f * alpha)) << 24) | 0x00FFFFFF);
                canvas.drawCircle(mx + cos * (tipR - midR) * 0.55f,
                        my + sin * (tipR - midR) * 0.55f,
                        Math.max(1.2f, baseW * 0.35f), dotPaint);
            }
        }

        if (vc > 0) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, vc * 2,
                    verts, 0, null, 0, colors, 0, null, 0, 0, rayPaint);
        }
    }

    private int pushSpike(int vc, float bx, float by, float bw, int colBase,
                          float mx, float my, float mw, int colMid,
                          float tx, float ty, int colTip, float nx, float ny) {
        if (vc + VERTS_PER_RAY > MAX_RAYS * VERTS_PER_RAY) return vc;
        int colBaseEdge = colMid & 0x00FFFFFF;
        int f = vc * 2;

        // 4 triangles forming diamond-feathered comet spike from base -> mid -> tip
        // Base->Mid Left
        verts[f]     = bx;           verts[f + 1]  = by;           colors[vc]     = colBase;
        verts[f + 2] = bx + nx * bw; verts[f + 3]  = by + ny * bw; colors[vc + 1] = colBaseEdge;
        verts[f + 4] = mx;           verts[f + 5]  = my;           colors[vc + 2] = colMid;

        verts[f + 6] = bx + nx * bw; verts[f + 7]  = by + ny * bw; colors[vc + 3] = colBaseEdge;
        verts[f + 8] = mx + nx * mw; verts[f + 9]  = my + ny * mw; colors[vc + 4] = colBaseEdge;
        verts[f + 10]= mx;           verts[f + 11] = my;           colors[vc + 5] = colMid;

        // Base->Mid Right
        verts[f + 12]= bx;           verts[f + 13] = by;           colors[vc + 6] = colBase;
        verts[f + 14]= mx;           verts[f + 15] = my;           colors[vc + 7] = colMid;
        verts[f + 16]= bx - nx * bw; verts[f + 17] = by - ny * bw; colors[vc + 8] = colBaseEdge;

        verts[f + 18]= bx - nx * bw; verts[f + 19] = by - ny * bw; colors[vc + 9] = colBaseEdge;
        verts[f + 20]= mx;           verts[f + 21] = my;           colors[vc + 10]= colMid;
        verts[f + 22]= mx - nx * mw; verts[f + 23] = my - ny * mw; colors[vc + 11]= colBaseEdge;

        // Mid -> Tip (Left + Right tapered needle tip)
        verts[f + 24]= mx;           verts[f + 25] = my;           colors[vc + 12]= colMid;
        verts[f + 26]= mx + nx * mw; verts[f + 27] = my + ny * mw; colors[vc + 13]= colBaseEdge;
        verts[f + 28]= tx;           verts[f + 29] = ty;           colors[vc + 14]= colTip;

        verts[f + 30]= mx;           verts[f + 31] = my;           colors[vc + 15]= colMid;
        verts[f + 32]= tx;           verts[f + 33] = ty;           colors[vc + 16]= colTip;
        verts[f + 34]= mx - nx * mw; verts[f + 35] = my - ny * mw; colors[vc + 17]= colBaseEdge;

        return vc + 18;
    }

    private static float dp(float density, float v) {
        return v * density;
    }

    private static int blendRgb(int c1, int c2, float t) {
        int r1 = (c1 >> 16) & 0xFF, g1 = (c1 >> 8) & 0xFF, b1 = c1 & 0xFF;
        int r2 = (c2 >> 16) & 0xFF, g2 = (c2 >> 8) & 0xFF, b2 = c2 & 0xFF;
        int r = Math.round(r1 + (r2 - r1) * t);
        int g = Math.round(g1 + (g2 - g1) * t);
        int b = Math.round(b1 + (b2 - b1) * t);
        return (0xFF << 24) | (r << 16) | (g << 8) | b;
    }

    private static final class FlareRay {
        float angle;
        float angularVel;
        float startRadius;
        float targetLength;
        float baseHalfWidth;
        float age, maxAge;
        boolean isUnlockPulse;
        int color;
    }
}
