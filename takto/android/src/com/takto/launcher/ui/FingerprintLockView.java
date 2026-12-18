package com.takto.launcher.ui;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.PathInterpolator;
import com.takto.launcher.util.AnimUtils;
import com.takto.launcher.util.UiUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * FingerprintLockView: Ratio-inspired 1.5s biometric unlock animation.
 * Draws a white padlock whose shackle pops open, followed by 8 concentric
 * accent-colored ridge arcs traced via PathMeasure.getSegment with grain stipple.
 */
public class FingerprintLockView extends View {

    private final Paint lockPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ridgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Path> ridgePaths = new ArrayList<>();
    private final List<PathMeasure> ridgeMeasures = new ArrayList<>();
    private final Path segmentPath = new Path();
    private final RectF lockBodyRect = new RectF();
    private final RectF shackleRect = new RectF();

    private float progress = 0f; // 0 = locked padlock, 1 = unlocked ridges drawn
    private ValueAnimator activeAnim;

    public FingerprintLockView(Context context) {
        super(context);
        setLayerType(LAYER_TYPE_HARDWARE, null);

        lockPaint.setColor(Theme.WHITE);
        lockPaint.setStyle(Paint.Style.STROKE);
        lockPaint.setStrokeWidth(UiUtils.dpToPx(context, 2.5f));
        lockPaint.setStrokeCap(Paint.Cap.ROUND);
        lockPaint.setStrokeJoin(Paint.Join.ROUND);

        ridgePaint.setColor(Theme.ACCENT);
        ridgePaint.setStyle(Paint.Style.STROKE);
        ridgePaint.setStrokeWidth(UiUtils.dpToPx(context, 2f));
        ridgePaint.setStrokeCap(Paint.Cap.ROUND);
        float dash = UiUtils.dpToPx(context, 4f);
        float gap = UiUtils.dpToPx(context, 2.2f);
        ridgePaint.setPathEffect(new DashPathEffect(new float[]{dash, gap}, 0f));
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        ridgePaths.clear();
        ridgeMeasures.clear();

        float cx = w / 2f;
        float cy = h / 2f;
        float maxR = Math.min(w, h) * 0.36f;
        int count = 8;
        for (int i = 0; i < count; i++) {
            float r = maxR * ((i + 1) / (float) count);
            Path p = new Path();
            RectF oval = new RectF(cx - r, cy - r * 1.15f, cx + r, cy + r * 1.15f);
            float startAngle = (i % 2 == 0) ? -145f : -125f;
            float sweepAngle = (i % 2 == 0) ? 260f : 230f;
            p.addArc(oval, startAngle, sweepAngle);
            ridgePaths.add(p);
            ridgeMeasures.add(new PathMeasure(p, false));
        }
    }

    public void playUnlock(final Runnable onComplete) {
        ridgePaint.setColor(Theme.ACCENT);
        if (AnimUtils.reduceMotion(getContext())) {
            progress = 1f;
            invalidate();
            if (onComplete != null) onComplete.run();
            return;
        }
        startAnim(0f, 1f, 1450L, onComplete);
    }

    public void playLock(final Runnable onComplete) {
        ridgePaint.setColor(Theme.ACCENT);
        if (AnimUtils.reduceMotion(getContext())) {
            progress = 0f;
            invalidate();
            if (onComplete != null) onComplete.run();
            return;
        }
        startAnim(1f, 0f, 900L, onComplete);
    }

    private void startAnim(float from, float to, long durationMs, final Runnable onComplete) {
        if (activeAnim != null) {
            activeAnim.cancel();
        }
        activeAnim = ValueAnimator.ofFloat(from, to);
        activeAnim.setDuration(durationMs);
        activeAnim.setInterpolator(new PathInterpolator(0.4f, 0f, 0.2f, 1f));
        activeAnim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                progress = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        activeAnim.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (onComplete != null) onComplete.run();
            }
        });
        activeAnim.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float cx = w / 2f;
        float cy = h / 2f;

        // Phase 1 (0.0 -> 0.25): Padlock with shackle popping open & fading
        if (progress < 0.30f) {
            float lockAlpha = progress < 0.15f ? 1f : Math.max(0f, 1f - ((progress - 0.15f) / 0.15f));
            lockPaint.setAlpha((int) (255 * lockAlpha));

            float bw = UiUtils.dpToPx(getContext(), 28);
            float bh = UiUtils.dpToPx(getContext(), 22);
            lockBodyRect.set(cx - bw / 2f, cy - bh / 4f, cx + bw / 2f, cy + bh * 0.75f);
            float rad = UiUtils.dpToPx(getContext(), 4);
            canvas.drawRoundRect(lockBodyRect, rad, rad, lockPaint);

            float sw = UiUtils.dpToPx(getContext(), 16);
            float sh = UiUtils.dpToPx(getContext(), 18);
            shackleRect.set(cx - sw / 2f, lockBodyRect.top - sh * 0.65f, cx + sw / 2f, lockBodyRect.top + sh * 0.35f);

            canvas.save();
            float shackleAngle = Math.min(1f, progress / 0.20f) * -32f;
            canvas.rotate(shackleAngle, shackleRect.right, lockBodyRect.top);
            canvas.drawArc(shackleRect, 180f, 180f, false, lockPaint);
            canvas.restore();
        }

        // Phase 2 (0.20 -> 1.0): Concentric fingerprint ridge segments
        if (progress > 0.18f) {
            float ridgeT = Math.min(1f, (progress - 0.18f) / 0.82f);
            int total = ridgeMeasures.size();
            for (int i = 0; i < total; i++) {
                float localStart = (i / (float) total) * 0.45f;
                float localSpan = 0.55f;
                float segT = Math.max(0f, Math.min(1f, (ridgeT - localStart) / localSpan));
                if (segT > 0f) {
                    PathMeasure pm = ridgeMeasures.get(i);
                    segmentPath.reset();
                    pm.getSegment(0f, pm.getLength() * segT, segmentPath, true);
                    canvas.drawPath(segmentPath, ridgePaint);
                }
            }
        }
    }
}
