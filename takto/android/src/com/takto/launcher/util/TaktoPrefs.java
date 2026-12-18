package com.takto.launcher.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * TaktoPrefs: Persistent user preferences for clock format, pinned apps, and launcher behavior.
 */
public class TaktoPrefs {

    public static class PinnedApp {
        public final String label;
        public final String packageName;

        public PinnedApp(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    public static final String CLOCK_SYSTEM = "system";
    public static final String CLOCK_12H = "12h";
    public static final String CLOCK_24H = "24h";
    public static final String CLOCK_DTG = "dtg";

    private static final String PREFS_NAME = "takto_prefs";
    private static final String KEY_CLOCK_MODE = "clock_mode";
    private static final String KEY_PINNED_APPS = "pinned_apps";
    public static final String TILE_DEVICE = "device";
    public static final String TILE_WELLBEING = "wellbeing";
    public static final String TILE_NOTIFICATIONS = "notifications";
    public static final String TILE_QUICK_LAUNCH = "quick_launch";
    public static final String TILE_TERMINAL = "terminal";
    public static final String TILE_TASKS = "tasks";
    public static final String TILE_TIMER = "timer";
    public static final String TILE_CONVERTER = "converter";

    private static final String KEY_MONOCHROME_ICONS = "monochrome_icons";
    private static final String KEY_COLLAPSED_CATS = "collapsed_categories";
    private static final String KEY_HIDDEN_APPS = "hidden_apps";
    private static final String KEY_MONTHLY_BUDGET = "monthly_budget";
    private static final String KEY_TILE_PREFIX = "tile_visible_";
    private static final String KEY_AUTO_LAUNCH_SINGLE = "auto_launch_single";
    private static final String KEY_CAT_OVERRIDE_PREFIX = "app_cat_";
    private static final String KEY_FIRST_RUN_DONE = "first_run_done";
    private static final String KEY_WORLD_CLOCK_ZONES = "world_clock_zones";
    private static final String KEY_WEATHER_NAME = "weather_loc_name";
    private static final String KEY_WEATHER_LAT = "weather_lat";
    private static final String KEY_WEATHER_LON = "weather_lon";
    private static final String KEY_WEATHER_CACHE = "weather_cache";
    private static final String KEY_WEATHER_ENABLED = "weather_enabled";
    private static final String KEY_ACCENT_COLOR = "theme_accent_color";
    private static final String KEY_SURFACE_THEME = "theme_surface";
    private static final String KEY_WALLPAPER_BG = "theme_wallpaper_bg";
    private static final String KEY_WIDGET_IDS = "metro_widget_ids";
    private static final String KEY_RECENT_SEARCHES = "recent_search_queries";
    private static final String KEY_AZ_DRAWER = "az_drawer_mode";
    private static final String KEY_REDUCE_MOTION = "reduce_motion";
    private static final String KEY_LOCKED_PKGS = "locked_packages";
    private static final String KEY_LOCKED_CATS = "locked_categories";
    private static final String KEY_MUTED_PKGS = "muted_packages";
    private static final String KEY_USAGE_GOAL_PREFIX = "usage_goal_";
    private static final String KEY_SEARCH_ENGINE = "search_engine_url";
    private static final String KEY_ICON_PACK = "icon_pack_pkg";
    private static final String KEY_CUSTOM_DRAWERS = "custom_drawers_json";

    public static final String[] ACCENT_NAMES = new String[]{
            "Ratio Yellow", "Cyber Cyan", "Emerald", "Crimson", "Pure White"
    };
    public static final int[] ACCENT_COLORS = new int[]{
            0xFFE8EE00, 0xFF00E5FF, 0xFF00E676, 0xFFFF5252, 0xFFFFFFFF
    };
    public static final String[] SURFACE_NAMES = new String[]{
            "Pure OLED Black", "Tokyo Night", "Catppuccin Mocha", "Gruvbox Dark",
            "Nord", "Dracula", "Rosé Pine", "Kanagawa", "Everforest", "One Dark"
    };
    public static final int[] SURFACE_BGS = new int[]{
            0xFF000000, 0xFF1A1B26, 0xFF1E1E2E, 0xFF282828,
            0xFF2E3440, 0xFF282A36, 0xFF191724, 0xFF1F1F28, 0xFF2D353B, 0xFF282C34
    };
    public static final int[] SURFACE_CARDS = new int[]{
            0xFF1C1C1E, 0xFF24283B, 0xFF313244, 0xFF3C3836,
            0xFF3B4252, 0xFF44475A, 0xFF26233A, 0xFF2A2A37, 0xFF3D484D, 0xFF353B45
    };
    public static final int[] SURFACE_ACCENTS = new int[]{
            0xFFE8EE00, 0xFF7AA2F7, 0xFFCBA6F7, 0xFFFABD2F,
            0xFF88C0D0, 0xFFFF79C6, 0xFFEBBCBA, 0xFF7E9CD8, 0xFFA7C080, 0xFF61AFEF
    };
    private static final int MAX_PINNED_APPS = 6;

    public static final String[] AVAILABLE_WORLD_ZONES = new String[]{
            "UTC", "America/New_York", "America/Los_Angeles",
            "Europe/London", "Europe/Berlin", "Asia/Dubai",
            "Asia/Kolkata", "Asia/Singapore", "Asia/Tokyo", "Australia/Sydney"
    };
    public static final String[] AVAILABLE_WORLD_LABELS = new String[]{
            "UTC", "NYC (New York)", "LAX (Los Angeles)",
            "LON (London)", "BER (Berlin)", "DXB (Dubai)",
            "DEL (India)", "SIN (Singapore)", "TYO (Tokyo)", "SYD (Sydney)"
    };

    public static String getClockMode(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getString(KEY_CLOCK_MODE, CLOCK_SYSTEM);
    }

    public static void setClockMode(Context context, String mode) {
        String valid = (CLOCK_12H.equals(mode) || CLOCK_24H.equals(mode) || CLOCK_DTG.equals(mode))
                ? mode : CLOCK_SYSTEM;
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
        if (CLOCK_DTG.equals(mode)) return "Military DTG (seconds)";
        if (CLOCK_24H.equals(mode)) return "24-hour";
        if (CLOCK_12H.equals(mode)) return "12-hour";
        return "System default";
    }

    public static List<PinnedApp> getPinnedApps(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY_PINNED_APPS, null);
        if (raw == null) {
            List<PinnedApp> defaults = new ArrayList<>();
            defaults.add(new PinnedApp("TERMUX", "com.termux"));
            defaults.add(new PinnedApp("LOGSEQ", "org.logseq"));
            return defaults;
        }

        List<PinnedApp> list = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                String pkg = obj.optString("pkg", "");
                String label = obj.optString("label", pkg);
                if (!pkg.isEmpty()) {
                    list.add(new PinnedApp(label, pkg));
                }
            }
        } catch (Exception ignored) {
        }
        return list;
    }

    public static boolean isPinned(Context context, String packageName) {
        if (packageName == null) return false;
        for (PinnedApp app : getPinnedApps(context)) {
            if (packageName.equals(app.packageName)) {
                return true;
            }
        }
        return false;
    }

    public static boolean togglePinnedApp(Context context, String label, String packageName) {
        if (packageName == null || packageName.trim().isEmpty()) return false;
        List<PinnedApp> current = getPinnedApps(context);
        for (int i = 0; i < current.size(); i++) {
            if (packageName.equals(current.get(i).packageName)) {
                current.remove(i);
                savePinnedApps(context, current);
                return false;
            }
        }
        if (current.size() >= MAX_PINNED_APPS) {
            current.remove(0);
        }
        String cleanLabel = (label != null && !label.trim().isEmpty()) ? label.trim() : packageName;
        current.add(new PinnedApp(cleanLabel, packageName));
        savePinnedApps(context, current);
        return true;
    }

    public static void unpinApp(Context context, String packageName) {
        if (packageName == null) return;
        List<PinnedApp> current = getPinnedApps(context);
        boolean changed = false;
        for (int i = current.size() - 1; i >= 0; i--) {
            if (packageName.equals(current.get(i).packageName)) {
                current.remove(i);
                changed = true;
            }
        }
        if (changed) {
            savePinnedApps(context, current);
        }
    }

    private static void savePinnedApps(Context context, List<PinnedApp> apps) {
        JSONArray arr = new JSONArray();
        for (PinnedApp app : apps) {
            try {
                JSONObject obj = new JSONObject();
                obj.put("label", app.label);
                obj.put("pkg", app.packageName);
                arr.put(obj);
            } catch (Exception ignored) {
            }
        }
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putString(KEY_PINNED_APPS, arr.toString()).apply();
    }

    public static boolean isMonochromeIcons(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_MONOCHROME_ICONS, true);
    }

    public static void setMonochromeIcons(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_MONOCHROME_ICONS, enabled).apply();
    }

    public static boolean isCategoryCollapsed(Context context, String category) {
        if (category == null) return false;
        java.util.Set<String> set = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(KEY_COLLAPSED_CATS, new java.util.HashSet<String>());
        return set.contains(category);
    }

    public static boolean toggleCategoryCollapsed(Context context, String category) {
        if (category == null) return false;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        java.util.Set<String> set = new java.util.HashSet<>(
                sp.getStringSet(KEY_COLLAPSED_CATS, new java.util.HashSet<String>()));
        boolean collapsed;
        if (set.contains(category)) {
            set.remove(category);
            collapsed = false;
        } else {
            set.add(category);
            collapsed = true;
        }
        sp.edit().putStringSet(KEY_COLLAPSED_CATS, set).apply();
        return collapsed;
    }

    public static java.util.Set<String> getHiddenApps(Context context) {
        java.util.Set<String> raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(KEY_HIDDEN_APPS, new java.util.HashSet<String>());
        return new java.util.HashSet<>(raw);
    }

    public static boolean isAppHidden(Context context, String packageName) {
        if (packageName == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(KEY_HIDDEN_APPS, new java.util.HashSet<String>())
                .contains(packageName);
    }

    public static void setAppHidden(Context context, String packageName, boolean hidden) {
        if (packageName == null || packageName.isEmpty()) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        java.util.Set<String> set = new java.util.HashSet<>(
                sp.getStringSet(KEY_HIDDEN_APPS, new java.util.HashSet<String>()));
        if (hidden) {
            set.add(packageName);
        } else {
            set.remove(packageName);
        }
        sp.edit().putStringSet(KEY_HIDDEN_APPS, set).apply();
    }

    public static void clearHiddenApps(Context context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(KEY_HIDDEN_APPS).apply();
    }

    public static double getMonthlyBudget(Context context) {
        float val = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getFloat(KEY_MONTHLY_BUDGET, 0f);
        return val > 0f ? val : 0.0;
    }

    public static void setMonthlyBudget(Context context, double budget) {
        float safe = budget > 0.0 ? (float) budget : 0f;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putFloat(KEY_MONTHLY_BUDGET, safe).apply();
    }

    public static boolean isTileVisible(Context context, String tileKey) {
        if (tileKey == null) return true;
        boolean def = !TILE_QUICK_LAUNCH.equals(tileKey);
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_TILE_PREFIX + tileKey, def);
    }

    public static void setTileVisible(Context context, String tileKey, boolean visible) {
        if (tileKey == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_TILE_PREFIX + tileKey, visible).apply();
    }

    public static boolean isAutoLaunchSingleMatch(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_LAUNCH_SINGLE, false);
    }

    public static void setAutoLaunchSingleMatch(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AUTO_LAUNCH_SINGLE, enabled).apply();
    }

    public static String getAppCategoryOverride(Context context, String packageName) {
        if (packageName == null) return null;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CAT_OVERRIDE_PREFIX + packageName, null);
    }

    public static void setAppCategoryOverride(Context context, String packageName, String category) {
        if (packageName == null || packageName.isEmpty()) return;
        SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (category == null || category.isEmpty()) {
            editor.remove(KEY_CAT_OVERRIDE_PREFIX + packageName);
        } else {
            editor.putString(KEY_CAT_OVERRIDE_PREFIX + packageName, category);
        }
        editor.apply();
    }

    public static String getNatoTimeZoneLetter(java.time.ZoneId zone, java.time.Instant instant) {
        int offsetSec = zone.getRules().getOffset(instant).getTotalSeconds();
        int hours = Math.round(offsetSec / 3600.0f);
        if (hours == 0) return "Z";
        if (hours >= 1 && hours <= 9) {
            return String.valueOf((char) ('A' + (hours - 1)));
        }
        if (hours >= 10 && hours <= 12) {
            return String.valueOf((char) ('K' + (hours - 10)));
        }
        if (hours <= -1 && hours >= -12) {
            return String.valueOf((char) ('N' + (-hours - 1)));
        }
        return "Z";
    }

    public static String formatMilitaryDtg(long epochMillis, java.time.ZoneId zone) {
        java.time.Instant inst = java.time.Instant.ofEpochMilli(epochMillis);
        java.time.ZonedDateTime zdt = inst.atZone(zone);
        String dtgTime = zdt.format(java.time.format.DateTimeFormatter.ofPattern("ddHHmmss", java.util.Locale.US));
        String dtgDate = zdt.format(java.time.format.DateTimeFormatter.ofPattern(" MMM yy", java.util.Locale.US));
        return (dtgTime + getNatoTimeZoneLetter(zone, inst) + dtgDate).toUpperCase(java.util.Locale.US);
    }

    public static List<String> getWorldClockZones(Context context) {
        String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_WORLD_CLOCK_ZONES, "UTC,America/New_York,Europe/London,Asia/Tokyo");
        List<String> list = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String part : raw.split(",")) {
                String z = part.trim();
                if (!z.isEmpty()) list.add(z);
            }
        }
        return list;
    }

    public static void setWorldClockZones(Context context, List<String> zones) {
        StringBuilder sb = new StringBuilder();
        if (zones != null) {
            for (String z : zones) {
                if (z != null && !z.trim().isEmpty()) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(z.trim());
                }
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_WORLD_CLOCK_ZONES, sb.toString()).apply();
    }

    public static String getZoneShortCode(String zoneId) {
        if ("UTC".equals(zoneId)) return "UTC";
        if ("America/New_York".equals(zoneId)) return "NYC";
        if ("America/Los_Angeles".equals(zoneId)) return "LAX";
        if ("Europe/London".equals(zoneId)) return "LON";
        if ("Europe/Berlin".equals(zoneId)) return "BER";
        if ("Asia/Dubai".equals(zoneId)) return "DXB";
        if ("Asia/Kolkata".equals(zoneId)) return "DEL";
        if ("Asia/Singapore".equals(zoneId)) return "SIN";
        if ("Asia/Tokyo".equals(zoneId)) return "TYO";
        if ("Australia/Sydney".equals(zoneId)) return "SYD";
        int slash = zoneId != null ? zoneId.lastIndexOf('/') : -1;
        String tail = slash >= 0 ? zoneId.substring(slash + 1) : (zoneId != null ? zoneId : "?");
        return tail.length() > 3 ? tail.substring(0, 3).toUpperCase(java.util.Locale.US) : tail.toUpperCase(java.util.Locale.US);
    }

    public static String formatWorldClocks(long epochMillis, List<String> zoneIds) {
        if (zoneIds == null || zoneIds.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        java.time.Instant inst = java.time.Instant.ofEpochMilli(epochMillis);
        java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("HH:mm", java.util.Locale.US);
        for (String z : zoneIds) {
            try {
                java.time.ZonedDateTime zdt = inst.atZone(java.time.ZoneId.of(z));
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(getZoneShortCode(z)).append(' ').append(zdt.format(fmt));
            } catch (Exception ignored) {
            }
        }
        return sb.toString();
    }

    public static boolean isFirstRunDone(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_FIRST_RUN_DONE, false);
    }

    public static void setFirstRunDone(Context context, boolean done) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_FIRST_RUN_DONE, done).apply();
    }

    public static String getWeatherLocationName(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_WEATHER_NAME, "Dhaka");
    }

    public static double getWeatherLat(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getFloat(KEY_WEATHER_LAT, 23.8103f);
    }

    public static double getWeatherLon(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getFloat(KEY_WEATHER_LON, 90.4125f);
    }

    public static void setWeatherLocation(Context context, String name, double lat, double lon) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString(KEY_WEATHER_NAME, name)
                .putFloat(KEY_WEATHER_LAT, (float) lat)
                .putFloat(KEY_WEATHER_LON, (float) lon)
                .apply();
    }

    public static boolean isWeatherEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_WEATHER_ENABLED, false);
    }

    public static void setWeatherEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_WEATHER_ENABLED, enabled).apply();
    }

    public static void saveWeatherCache(Context context, WeatherService.WeatherData d) {
        if (d == null) return;
        try {
            JSONObject obj = new JSONObject();
            obj.put("loc", d.locationName);
            obj.put("tempC", d.tempC);
            obj.put("feelsC", d.feelsLikeC);
            obj.put("hum", d.humidityPct);
            obj.put("wind", d.windKmh);
            obj.put("code", d.weatherCode);
            obj.put("aqi", d.aqiUs);
            obj.put("pm25", d.pm25);
            obj.put("uv", d.uvMax);
            obj.put("sr", d.sunrise);
            obj.put("ss", d.sunset);
            obj.put("ts", d.updatedAtMs);
            if (d.hourlyTemps != null && d.hourlyTemps.length > 0) {
                JSONArray hArr = new JSONArray();
                for (double t : d.hourlyTemps) hArr.put(t);
                obj.put("hourly", hArr);
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().putString(KEY_WEATHER_CACHE, obj.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    public static WeatherService.WeatherData loadWeatherCache(Context context) {
        String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_WEATHER_CACHE, null);
        if (raw == null || raw.isEmpty()) return null;
        try {
            JSONObject obj = new JSONObject(raw);
            double[] hourly = new double[0];
            JSONArray hArr = obj.optJSONArray("hourly");
            if (hArr != null && hArr.length() > 0) {
                hourly = new double[hArr.length()];
                for (int i = 0; i < hArr.length(); i++) {
                    hourly[i] = hArr.optDouble(i, 0.0);
                }
            }
            return new WeatherService.WeatherData(
                    obj.optString("loc", "Dhaka"),
                    obj.optDouble("tempC", 0.0),
                    obj.optDouble("feelsC", 0.0),
                    obj.optInt("hum", 0),
                    obj.optDouble("wind", 0.0),
                    obj.optInt("code", 0),
                    obj.optInt("aqi", -1),
                    obj.optDouble("pm25", 0.0),
                    obj.optDouble("uv", 0.0),
                    obj.optString("sr", ""),
                    obj.optString("ss", ""),
                    obj.optLong("ts", 0L),
                    hourly);
        } catch (Exception e) {
            return null;
        }
    }

    public static String formatExpenseBreakdown(double weekTotal, double monthTotal, double monthlyBudget) {
        if (monthlyBudget <= 0.0) {
            return String.format(java.util.Locale.US, "WEEK: $%.2f  //  MONTH: $%.2f", weekTotal, monthTotal);
        }
        long pct = Math.round((monthTotal / monthlyBudget) * 100.0);
        return String.format(java.util.Locale.US,
                "WEEK: $%.2f  //  MONTH: $%.2f / $%.0f (%d%%)",
                weekTotal, monthTotal, monthlyBudget, pct);
    }

    public static String exportAllToJson(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return serializePrefsMap(sp.getAll());
    }

    public static String serializePrefsMap(java.util.Map<String, ?> map) {
        try {
            JSONObject root = new JSONObject();
            if (map != null) {
                for (java.util.Map.Entry<String, ?> e : map.entrySet()) {
                    Object val = e.getValue();
                    if (val instanceof java.util.Set<?>) {
                        JSONArray arr = new JSONArray();
                        for (Object item : (java.util.Set<?>) val) {
                            arr.put(String.valueOf(item));
                        }
                        JSONObject wrap = new JSONObject();
                        wrap.put("__type", "set");
                        wrap.put("values", arr);
                        root.put(e.getKey(), wrap);
                    } else if (val instanceof Float) {
                        JSONObject wrap = new JSONObject();
                        wrap.put("__type", "float");
                        wrap.put("value", ((Float) val).doubleValue());
                        root.put(e.getKey(), wrap);
                    } else if (val instanceof Boolean || val instanceof Integer || val instanceof Long || val instanceof String) {
                        root.put(e.getKey(), val);
                    }
                }
            }
            return root.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    public static int importAllFromJson(Context context, String jsonStr) {
        if (jsonStr == null || jsonStr.trim().isEmpty()) return 0;
        try {
            JSONObject root = new JSONObject(jsonStr);
            SharedPreferences.Editor editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
            int count = 0;
            java.util.Iterator<String> keys = root.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                Object val = root.get(key);
                if (val instanceof JSONObject && ((JSONObject) val).has("__type")) {
                    JSONObject wrap = (JSONObject) val;
                    String type = wrap.optString("__type");
                    if ("set".equals(type)) {
                        JSONArray arr = wrap.optJSONArray("values");
                        java.util.Set<String> set = new java.util.HashSet<>();
                        if (arr != null) {
                            for (int i = 0; i < arr.length(); i++) {
                                set.add(arr.optString(i));
                            }
                        }
                        editor.putStringSet(key, set);
                        count++;
                    } else if ("float".equals(type)) {
                        editor.putFloat(key, (float) wrap.optDouble("value", 0.0));
                        count++;
                    }
                } else if (val instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) val);
                    count++;
                } else if (val instanceof Integer) {
                    editor.putInt(key, (Integer) val);
                    count++;
                } else if (val instanceof Long) {
                    editor.putLong(key, (Long) val);
                    count++;
                } else if (val instanceof String) {
                    editor.putString(key, (String) val);
                    count++;
                }
            }
            editor.apply();
            return count;
        } catch (Exception e) {
            return 0;
        }
    }

    public static int getAccentColor(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_ACCENT_COLOR, ACCENT_COLORS[0]);
    }

    public static void setAccentColor(Context context, int color) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_ACCENT_COLOR, color).apply();
    }

    public static int getSurfaceThemeIndex(Context context) {
        int idx = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_SURFACE_THEME, 0);
        return (idx >= 0 && idx < SURFACE_BGS.length) ? idx : 0;
    }

    public static void setSurfaceThemeIndex(Context context, int index) {
        int safe = (index >= 0 && index < SURFACE_BGS.length) ? index : 0;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putInt(KEY_SURFACE_THEME, safe).apply();
    }

    public static boolean isWallpaperBgEnabled(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_WALLPAPER_BG, false);
    }

    public static void setWallpaperBgEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_WALLPAPER_BG, enabled).apply();
    }

    public static List<Integer> getWidgetIds(Context context) {
        String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_WIDGET_IDS, "");
        List<Integer> list = new ArrayList<>();
        if (raw != null && !raw.trim().isEmpty()) {
            for (String p : raw.split(",")) {
                try {
                    list.add(Integer.parseInt(p.trim()));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return list;
    }

    public static void addWidgetId(Context context, int id) {
        List<Integer> list = getWidgetIds(context);
        if (!list.contains(id)) {
            list.add(id);
            saveWidgetIds(context, list);
        }
    }

    public static void removeWidgetId(Context context, int id) {
        List<Integer> list = getWidgetIds(context);
        list.remove(Integer.valueOf(id));
        saveWidgetIds(context, list);
    }

    private static void saveWidgetIds(Context context, List<Integer> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_WIDGET_IDS, sb.toString()).apply();
    }

    public static boolean isAzDrawerMode(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AZ_DRAWER, false);
    }

    public static void setAzDrawerMode(Context context, boolean az) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AZ_DRAWER, az).apply();
    }

    public static boolean isReduceMotion(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_REDUCE_MOTION, false);
    }

    public static void setReduceMotion(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_REDUCE_MOTION, enabled).apply();
    }

    public static boolean isPackageLocked(Context context, String pkg) {
        return isInStringSet(context, KEY_LOCKED_PKGS, pkg);
    }

    public static void setPackageLocked(Context context, String pkg, boolean locked) {
        setInStringSet(context, KEY_LOCKED_PKGS, pkg, locked);
    }

    public static boolean isCategoryLocked(Context context, String cat) {
        return isInStringSet(context, KEY_LOCKED_CATS, cat);
    }

    public static void setCategoryLocked(Context context, String cat, boolean locked) {
        setInStringSet(context, KEY_LOCKED_CATS, cat, locked);
    }

    public static boolean isPackageMuted(Context context, String pkg) {
        return isInStringSet(context, KEY_MUTED_PKGS, pkg);
    }

    public static void setPackageMuted(Context context, String pkg, boolean muted) {
        setInStringSet(context, KEY_MUTED_PKGS, pkg, muted);
    }

    public static int getUsageGoalMinutes(Context context, String pkg) {
        if (pkg == null) return 0;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_USAGE_GOAL_PREFIX + pkg, 0);
    }

    public static void setUsageGoalMinutes(Context context, String pkg, int mins) {
        if (pkg == null || pkg.isEmpty()) return;
        SharedPreferences.Editor ed = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit();
        if (mins <= 0) {
            ed.remove(KEY_USAGE_GOAL_PREFIX + pkg);
        } else {
            ed.putInt(KEY_USAGE_GOAL_PREFIX + pkg, mins);
        }
        ed.apply();
    }

    public static String getSearchEngine(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SEARCH_ENGINE, "https://duckduckgo.com/?q=");
    }

    public static void setSearchEngine(Context context, String urlPrefix) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_SEARCH_ENGINE, urlPrefix).apply();
    }

    public static String getIconPack(Context context) {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_ICON_PACK, "");
    }

    public static void setIconPack(Context context, String pkg) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_ICON_PACK, pkg != null ? pkg : "").apply();
    }

    public static class CustomDrawerConfig {
        public final String id;
        public String name;
        public String colorHex;

        public CustomDrawerConfig(String id, String name, String colorHex) {
            this.id = id;
            this.name = name;
            this.colorHex = colorHex;
        }
    }

    public static List<CustomDrawerConfig> getCustomDrawers(Context context) {
        String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM_DRAWERS, null);
        List<CustomDrawerConfig> list = new ArrayList<>();
        if (raw != null && !raw.isEmpty()) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    list.add(new CustomDrawerConfig(
                            o.optString("id"),
                            o.optString("name"),
                            o.optString("color", "#FFFFFF")));
                }
                if (!list.isEmpty()) return list;
            } catch (Exception ignored) {
            }
        }
        list.add(new CustomDrawerConfig("Favorites", "Favorites", "#FFFFFF"));
        list.add(new CustomDrawerConfig("Most used", "Most used", "#FFFFFF"));
        list.add(new CustomDrawerConfig("Essentials", "Essentials", "#FFFFFF"));
        return list;
    }

    public static void saveCustomDrawers(Context context, List<CustomDrawerConfig> list) {
        JSONArray arr = new JSONArray();
        try {
            for (CustomDrawerConfig cfg : list) {
                JSONObject o = new JSONObject();
                o.put("id", cfg.id);
                o.put("name", cfg.name);
                o.put("color", cfg.colorHex);
                arr.put(o);
            }
        } catch (Exception ignored) {
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_CUSTOM_DRAWERS, arr.toString()).apply();
    }

    private static boolean isInStringSet(Context context, String key, String value) {
        if (value == null) return false;
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getStringSet(key, new java.util.HashSet<String>())
                .contains(value);
    }

    private static void setInStringSet(Context context, String key, String value, boolean present) {
        if (value == null || value.isEmpty()) return;
        SharedPreferences sp = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        java.util.Set<String> set = new java.util.HashSet<>(
                sp.getStringSet(key, new java.util.HashSet<String>()));
        if (present) set.add(value); else set.remove(value);
        sp.edit().putStringSet(key, set).apply();
    }

    public static List<String> getRecentSearchQueries(Context context) {
        List<String> out = new ArrayList<>();
        String raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_RECENT_SEARCHES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length() && i < 20; i++) {
                String s = arr.optString(i, "").trim();
                if (!s.isEmpty()) out.add(s);
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static void addRecentSearchQuery(Context context, String query) {
        if (query == null) return;
        String trimmed = query.trim();
        if (trimmed.length() < 2) return;
        List<String> existing = getRecentSearchQueries(context);
        JSONArray arr = new JSONArray();
        arr.put(trimmed);
        for (String item : existing) {
            if (!item.equalsIgnoreCase(trimmed) && arr.length() < 20) {
                arr.put(item);
            }
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_RECENT_SEARCHES, arr.toString()).apply();
    }

    public static void clearRecentSearchQueries(Context context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().remove(KEY_RECENT_SEARCHES).apply();
    }
}
