package com.takto.launcher.util;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/**
 * AnimUtils: Zero-dependency motion helpers respecting TaktoPrefs.isReduceMotion().
 */
public final class AnimUtils {

    private AnimUtils() {}

    public static boolean reduceMotion(Context ctx) {
        return ctx != null && TaktoPrefs.isReduceMotion(ctx);
    }

    public static void popIn(View v, long delayMs) {
        if (v == null) return;
        if (reduceMotion(v.getContext())) {
            v.setAlpha(1f);
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationY(0f);
            v.setVisibility(View.VISIBLE);
            return;
        }
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setScaleX(0.86f);
        v.setScaleY(0.86f);
        v.setTranslationY(UiUtils.dpToPx(v.getContext(), 10));
        v.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .translationY(0f)
                .setStartDelay(delayMs)
                .setDuration(240)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .start();
    }

    public static void crossFade(final View out, final View in) {
        if (out == null || in == null) return;
        if (reduceMotion(in.getContext())) {
            out.setVisibility(View.GONE);
            in.setVisibility(View.VISIBLE);
            in.setAlpha(1f);
            return;
        }
        out.animate().alpha(0f).setDuration(140).withEndAction(new Runnable() {
            @Override
            public void run() {
                out.setVisibility(View.GONE);
                out.setAlpha(1f);
            }
        }).start();
        in.setAlpha(0f);
        in.setVisibility(View.VISIBLE);
        in.animate().alpha(1f).setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
    }

    public static void animateHeight(final View v, int fromH, int toH, long durationMs) {
        if (v == null) return;
        if (reduceMotion(v.getContext())) {
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            lp.height = toH;
            v.setLayoutParams(lp);
            return;
        }
        ValueAnimator va = ValueAnimator.ofInt(fromH, toH);
        va.setDuration(durationMs);
        va.setInterpolator(new DecelerateInterpolator(1.8f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                lp.height = (Integer) animation.getAnimatedValue();
                v.setLayoutParams(lp);
            }
        });
        va.start();
    }

    public static ObjectAnimator startPulse(View v) {
        if (v == null || reduceMotion(v.getContext())) return null;
        ObjectAnimator anim = ObjectAnimator.ofFloat(v, "alpha", 1f, 0.35f, 1f);
        anim.setDuration(1400);
        anim.setRepeatCount(ValueAnimator.INFINITE);
        anim.start();
        return anim;
    }
}
