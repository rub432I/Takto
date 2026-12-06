package com.takto.launcher.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import com.takto.launcher.util.UiUtils;

/**
 * Theme: Centralized Ratio-inspired OLED palette, typography scale (>= 12sp), and drawable factories.
 */
public final class Theme {

    private Theme() {}

    // Core OLED Monochrome + Single Neon Accent
    public static final int BLACK = Color.BLACK;
    public static final int CARD = Color.parseColor("#1C1C1E");
    public static final int PILL = Color.parseColor("#242426");
    public static final int BORDER = Color.parseColor("#2C2C2E");
    public static final int ACCENT = Color.parseColor("#E8EE00");
    public static final int WHITE = Color.WHITE;
    public static final int MUTED = Color.parseColor("#8E8E93");
    public static final int SUBTLE = Color.parseColor("#636366");

    // Readable typography scale (12sp minimum)
    public static final float TEXT_XS = 12f;
    public static final float TEXT_SM = 13f;
    public static final float TEXT_MD = 15f;
    public static final float TEXT_LG = 22f;
    public static final float TEXT_XL = 26f;
    public static final float TEXT_HERO = 46f;

    // Radii
    public static final float RADIUS_TILE = 12f;
    public static final float RADIUS_CARD = 14f;
    public static final float RADIUS_PILL = 24f;

    public static GradientDrawable card(Context ctx) {
        return UiUtils.flatCard(ctx, CARD, RADIUS_CARD);
    }

    public static GradientDrawable tile(Context ctx) {
        return UiUtils.flatCard(ctx, CARD, RADIUS_TILE);
    }

    public static GradientDrawable accentCard(Context ctx, float radiusDp) {
        return UiUtils.flatCard(ctx, ACCENT, radiusDp);
    }

    public static GradientDrawable pill(Context ctx, boolean active) {
        return UiUtils.flatCard(ctx, active ? ACCENT : PILL, RADIUS_PILL);
    }

    public static GradientDrawable circle(int color) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(color);
        return gd;
    }
}
