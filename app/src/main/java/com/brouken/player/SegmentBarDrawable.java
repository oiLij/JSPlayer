package com.brouken.player;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.List;

public class SegmentBarDrawable extends Drawable {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<IntroSkipHelper.SkipSegment> segments = new ArrayList<>();
    private final RectF barRect = new RectF();
    private final float barHeightPx;
    private long durationMs = 0L;

    public SegmentBarDrawable(float density) {
        paint.setColor(Color.parseColor("#00E5FF"));
        paint.setStyle(Paint.Style.FILL);
        this.barHeightPx = 4f * density;
    }

    public void update(List<IntroSkipHelper.SkipSegment> list, long totalDurationMs) {
        segments.clear();
        if (list != null) segments.addAll(list);
        this.durationMs = totalDurationMs;
        invalidateSelf();
    }

    @Override
    public void draw(Canvas canvas) {
        if (durationMs <= 0 || segments.isEmpty()) return;
        Rect b = getBounds();
        int w = b.width();
        if (w <= 0) return;

        float cy = b.exactCenterY();
        float top = cy - barHeightPx / 2f;
        float bottom = cy + barHeightPx / 2f;
        float radius = barHeightPx / 2f;

        for (IntroSkipHelper.SkipSegment seg : segments) {
            float x1 = b.left + w * Math.max(0f, Math.min(1f, (float) seg.startMs / durationMs));
            float x2 = b.left + w * Math.max(0f, Math.min(1f, (float) seg.endMs / durationMs));
            if (x2 - x1 < 4f) x2 = x1 + 4f;
            barRect.set(x1, top, x2, bottom);
            canvas.drawRoundRect(barRect, radius, radius, paint);
        }
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
