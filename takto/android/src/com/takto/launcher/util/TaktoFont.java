package com.takto.launcher.util;

import android.content.Context;
import android.graphics.Typeface;

/**
 * TaktoFont: Caches Greycliff CF geometric sans-serif fonts from assets/fonts/.
 */
public class TaktoFont {

    private static Typeface regular;
    private static Typeface medium;
    private static Typeface bold;

    public static synchronized Typeface regular(Context ctx) {
        if (regular == null) {
            regular = load(ctx, "fonts/greycliff-cf-regular.ttf", Typeface.NORMAL);
        }
        return regular;
    }

    public static synchronized Typeface medium(Context ctx) {
        if (medium == null) {
            medium = load(ctx, "fonts/greycliff-cf-medium.ttf", Typeface.NORMAL);
        }
        return medium;
    }

    public static synchronized Typeface bold(Context ctx) {
        if (bold == null) {
            bold = load(ctx, "fonts/greycliff-cf-bold.ttf", Typeface.BOLD);
        }
        return bold;
    }

    private static Typeface load(Context ctx, String assetPath, int fallbackStyle) {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), assetPath);
        } catch (Exception e) {
            return Typeface.create(Typeface.SANS_SERIF, fallbackStyle);
        }
    }
}
