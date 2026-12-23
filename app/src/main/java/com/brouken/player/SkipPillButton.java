package com.brouken.player;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.LinearLayout;
import android.widget.TextView;

public class SkipPillButton extends LinearLayout {

    private final RingIconView ringView;
    private final TextView labelView;
    private final GradientDrawable bgNormal;
    private final GradientDrawable bgFocused;
    private ValueAnimator ringAnimator;
    private int accentColor = 0xFF00E5FF;

    public void setAccentColor(int color) {
        this.accentColor = color;
        if (ringView != null) {
            ringView.arcPaint.setColor(color);
            ringView.invalidate();
        }
        invalidate();
    }

    public SkipPillButton(Context ctx) {
        super(ctx);
        float d = ctx.getResources().getDisplayMetrics().density;
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPadding((int) (12 * d), (int) (8 * d), (int) (18 * d), (int) (8 * d));
        setFocusable(true);
        setClickable(true);
        setElevation(125f);

        bgNormal = makePillBg(d, Color.parseColor("#B8101820"), Color.parseColor("#66FFFFFF"), 1.5f);
        bgFocused = makePillBg(d, Color.parseColor("#E6142230"), Color.parseColor("#00E5FF"), 2.2f);
        setBackground(bgNormal);

        setOnFocusChangeListener((v, hasFocus) -> {
            setBackground(hasFocus ? bgFocused : bgNormal);
            animate().scaleX(hasFocus ? 1.06f : 1f).scaleY(hasFocus ? 1.06f : 1f).setDuration(120).start();
        });

        ringView = new RingIconView(ctx);
        LayoutParams rLp = new LayoutParams((int) (28 * d), (int) (28 * d));
        rLp.setMarginEnd((int) (10 * d));
        addView(ringView, rLp);

        labelView = new TextView(ctx);
        labelView.setText("Skip");
        labelView.setTextColor(Color.WHITE);
        labelView.setTextSize(15);
        labelView.setTypeface(Typeface.DEFAULT_BOLD);
        addView(labelView);
    }

    private GradientDrawable makePillBg(float d, int fill, int stroke, float strokeDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setCornerRadius(32 * d);
        gd.setColor(fill);
        gd.setStroke((int) (strokeDp * d), stroke);
        return gd;
    }

    public void showWithCountdown(String label, long durationMs, Runnable onTimeout) {
        cancelCountdown();
        labelView.setText(label);
        ringView.setSweepAngle(0f);
        setVisibility(View.VISIBLE);
        requestFocus();

        ringAnimator = ValueAnimator.ofFloat(0f, 360f);
        ringAnimator.setDuration(durationMs);
        ringAnimator.setInterpolator(new LinearInterpolator());
        ringAnimator.addUpdateListener(a -> ringView.setSweepAngle((float) a.getAnimatedValue()));
        ringAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean cancelled = false;
            @Override public void onAnimationCancel(Animator animation) { cancelled = true; }
            @Override public void onAnimationEnd(Animator animation) {
                if (!cancelled && onTimeout != null) onTimeout.run();
            }
        });
        ringAnimator.start();
    }

    public void hideAndReset() {
        cancelCountdown();
        setVisibility(View.GONE);
    }

    public void cancelCountdown() {
        if (ringAnimator != null) {
            ringAnimator.cancel();
            ringAnimator = null;
        }
    }

    private class RingIconView extends View {
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint arcPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private float sweepAngle = 0f;

        RingIconView(Context ctx) {
            super(ctx);
            float d = ctx.getResources().getDisplayMetrics().density;
            trackPaint.setStyle(Paint.Style.STROKE);
            trackPaint.setStrokeWidth(2.4f * d);
            trackPaint.setColor(Color.parseColor("#44FFFFFF"));

            arcPaint.setStyle(Paint.Style.STROKE);
            arcPaint.setStrokeWidth(2.6f * d);
            arcPaint.setStrokeCap(Paint.Cap.ROUND);
            arcPaint.setColor(accentColor);

            textPaint.setColor(Color.WHITE);
            textPaint.setTextSize(13f * d);
            textPaint.setTypeface(Typeface.DEFAULT_BOLD);
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        void setSweepAngle(float angle) {
            this.sweepAngle = angle;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float pad = arcPaint.getStrokeWidth();
            oval.set(pad, pad, getWidth() - pad, getHeight() - pad);
            c.drawOval(oval, trackPaint);
            arcPaint.setColor(accentColor);
            c.drawArc(oval, -90f, sweepAngle, false, arcPaint);
            float cy = getHeight() / 2f - (textPaint.descent() + textPaint.ascent()) / 2f;
            c.drawText("»", getWidth() / 2f, cy, textPaint);
        }
    }
}
