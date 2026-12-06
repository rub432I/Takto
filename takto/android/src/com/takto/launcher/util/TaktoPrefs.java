package com.takto.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

/**
 * TaktoPrefs: Persistent user preferences for clock format and launcher behavior.
 */
public class TaktoPrefs {

    public static final String CLOCK_SYSTEM = "system";
    public static final String CLOCK_12H = "12h";
    public static final String CLOCK_24H = "24h";

    private static final String PREFS_NAME = "takto_prefs";
    private static final String KEY_CLOCK_MODE = "clock_mode";

    public static String getClockMode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_CLOCK_MODE, CLOCK_SYSTEM);
    }

    public static void setClockMode(Context context, String mode) {
        String valid = CLOCK_12H.equals(mode) || CLOCK_24H.equals(mode) ? mode : CLOCK_SYSTEM;
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_CLOCK_MODE, valid).apply();
    }

    public static boolean is24HourClock(Context context) {
        String mode = getClockMode(context);
        if (CLOCK_24H.equals(mode)) {
            return true;
        }
        if (CLOCK_12H.equals(mode)) {
            return false;
        }
        return DateFormat.is24HourFormat(context);
    }

    public static String getClockModeLabel(Context context) {
        String mode = getClockMode(context);
        if (CLOCK_24H.equals(mode)) return "24-hour";
        if (CLOCK_12H.equals(mode)) return "12-hour";
        return "System default";
    }
}
