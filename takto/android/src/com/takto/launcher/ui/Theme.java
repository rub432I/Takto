package com.takto.launcher.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;

/**
 * Theme: Centralized Ratio-inspired OLED palette, dynamic accent/surface/wallpaper support, and drawable factories.
 */
public final class Theme {

    private Theme() {}

    // Core OLED Monochrome + Dynamic Accent & Surface
    public static final int BLACK = Color.BLACK;
    public static final int SCRIM = Color.argb(230, 0, 0, 0);
    public static int SOLID_BG = Color.BLACK;
    public static int BG = Color.BLACK;
    public static int CARD = Color.parseColor("#1C1C1E");
    public static int PILL = Color.parseColor("#242426");
    public static final int BORDER = Color.parseColor("#2C2C2E");
    public static int ACCENT = Color.parseColor("#E8EE00");
    public static final int WHITE = Color.WHITE;
    public static final int MUTED = Color.parseColor("#8E8E93");
    public static final int SUBTLE = Color.parseColor("#636366");

    public static void applyFromPrefs(Context ctx) {
        if (ctx == null) return;
        ACCENT = TaktoPrefs.getAccentColor(ctx);
        int surfaceIdx = TaktoPrefs.getSurfaceThemeIndex(ctx);
        boolean wp = TaktoPrefs.isWallpaperBgEnabled(ctx);
        SOLID_BG = TaktoPrefs.SURFACE_BGS[surfaceIdx];
        BG = wp ? Color.parseColor("#99000000") : SOLID_BG;
        int baseCard = TaktoPrefs.SURFACE_CARDS[surfaceIdx];
        CARD = wp ? Color.argb(215, Color.red(baseCard), Color.green(baseCard), Color.blue(baseCard)) : baseCard;
        PILL = wp ? Color.parseColor("#CC242426") : Color.parseColor("#242426");
    }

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
