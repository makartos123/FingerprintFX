package com.udfps.anim;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.util.HashMap;
import java.util.Map;

/**
 * Caches pre-rasterized ARGB_8888 Bitmap sprites for emoji strings so animation frames use fast
 * GPU textured quad draws instead of per-frame NotoColorEmoji text rasterization.
 */
public final class EmojiSpriteCache {

    private static final int SPRITE_SIZE_PX = 96;
    private static final int MAX_CACHED = 32;

    private final Map<String, Bitmap> cache = new HashMap<>();
    private final Paint rasterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint drawPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix drawMatrix = new Matrix();

    public EmojiSpriteCache() {
        rasterPaint.setTextAlign(Paint.Align.CENTER);
        rasterPaint.setColor(Color.WHITE);
        rasterPaint.setTextSize(SPRITE_SIZE_PX * 0.68f);
    }

    public Bitmap getSprite(String emoji) {
        if (emoji == null || emoji.isEmpty()) return null;
        Bitmap bmp = cache.get(emoji);
        if (bmp != null && !bmp.isRecycled()) {
            return bmp;
        }
        if (cache.size() >= MAX_CACHED) {
            clear();
        }
        bmp = Bitmap.createBitmap(SPRITE_SIZE_PX, SPRITE_SIZE_PX, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float cy = SPRITE_SIZE_PX * 0.5f - (rasterPaint.descent() + rasterPaint.ascent()) * 0.5f;
        c.drawText(emoji, SPRITE_SIZE_PX * 0.5f, cy, rasterPaint);
        cache.put(emoji, bmp);
        return bmp;
    }

    public void drawEmoji(Canvas canvas, String emoji, float x, float y,
                          float targetSizePx, float angleDeg, int alpha) {
        Bitmap bmp = getSprite(emoji);
        if (bmp == null) return;
        float half = SPRITE_SIZE_PX * 0.5f;
        float scale = targetSizePx / (SPRITE_SIZE_PX * 0.68f);

        drawMatrix.reset();
        drawMatrix.postTranslate(-half, -half);
        drawMatrix.postScale(scale, scale);
        drawMatrix.postRotate(angleDeg);
        drawMatrix.postTranslate(x, y);

        drawPaint.setAlpha(alpha);
        canvas.drawBitmap(bmp, drawMatrix, drawPaint);
    }

    public void clear() {
        for (Bitmap b : cache.values()) {
            if (b != null && !b.isRecycled()) {
                b.recycle();
            }
        }
        cache.clear();
    }
}
