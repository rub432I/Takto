package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ShortcutInfo;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AppDrawerView: Ratio-inspired collapsible category drawer ("The Tree")
 * with ApplicationInfo.category grouping, UsageStatsManager minutes,
 * API 33+ AdaptiveIconDrawable monochrome tinting, and LauncherApps shortcuts.
 */
public class AppDrawerView extends ScrollView {

    public interface OnAppPinChangeListener {
        void onPinnedAppsChanged();
    }

    public interface OnAppLaunchedListener {
        void onAppLaunched(AppEntry app);
    }

    public static class AppEntry {
        public String label;
        public String packageName;
        public String category;
        public long usageMinutes;
    }

    private OnAppPinChangeListener pinChangeListener;
    private OnAppLaunchedListener appLaunchedListener;
    private final List<AppEntry> allApps = new ArrayList<>();
    private final LruCache<String, Drawable> iconCache = new LruCache<>(96);
    private final ColorMatrixColorFilter monoFilter;
    private boolean monochromeIcons;
    private String currentQuery = "";
    private Map<String, Integer> notifCounts = new HashMap<>();
    private String topUsedPackage = "";
    private long maxUsageMins = 0L;

    private LinearLayout rootContainer;
    private TextView usageBanner;
    private LinearLayout categoriesContainer;
    private BroadcastReceiver packageReceiver;

    public AppDrawerView(Context context) {
        super(context);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(0f);
        this.monoFilter = new ColorMatrixColorFilter(cm);
        this.monochromeIcons = TaktoPrefs.isMonochromeIcons(context);
        init();
    }

    public void setOnAppPinChangeListener(OnAppPinChangeListener listener) {
        this.pinChangeListener = listener;
    }

    public void setOnAppLaunchedListener(OnAppLaunchedListener listener) {
        this.appLaunchedListener = listener;
    }

    private void init() {
        Context ctx = getContext();
        setBackgroundColor(Theme.BLACK);
        setVerticalScrollBarEnabled(false);

        rootContainer = new LinearLayout(ctx);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setPadding(
                UiUtils.dpToPx(ctx, 16),
                UiUtils.dpToPx(ctx, 36),
                UiUtils.dpToPx(ctx, 16),
                UiUtils.dpToPx(ctx, 110));
        UiUtils.enableSmoothLayout(rootContainer);

        usageBanner = new TextView(ctx);
        usageBanner.setText("Tap to enable Usage Access for app minutes");
        usageBanner.setTextSize(Theme.TEXT_XS);
        usageBanner.setTypeface(TaktoFont.medium(ctx));
        usageBanner.setTextColor(Theme.MUTED);
        usageBanner.setGravity(Gravity.CENTER);
        usageBanner.setBackground(Theme.card(ctx));
        int bp = UiUtils.dpToPx(ctx, 10);
        usageBanner.setPadding(bp, bp, bp, bp);
        LinearLayout.LayoutParams bannerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 14));
        usageBanner.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    getContext().startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                } catch (Exception ignored) {
                }
            }
        });
        UiUtils.attachPressAnimation(usageBanner);
        rootContainer.addView(usageBanner, bannerLp);

        categoriesContainer = new LinearLayout(ctx);
        categoriesContainer.setOrientation(LinearLayout.VERTICAL);
        UiUtils.enableSmoothLayout(categoriesContainer);
        rootContainer.addView(categoriesContainer);

        addView(rootContainer);

        reloadApps();
        registerPackageReceiver();
    }

    public void reloadApps() {
        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                Context ctx = getContext();
                PackageManager pm = ctx.getPackageManager();
                final boolean hasUsage = hasUsageStatsPermission(ctx);
                Map<String, Long> usageMinsMap = hasUsage ? queryTodayUsageMinutes(ctx) : new HashMap<String, Long>();

                Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(mainIntent, 0);
                final List<AppEntry> loaded = new ArrayList<>();
                String selfPkg = ctx.getPackageName();

                for (ResolveInfo info : resolved) {
                    String pkg = info.activityInfo.packageName;
                    if (selfPkg.equals(pkg)) continue;
                    AppEntry entry = new AppEntry();
                    entry.label = info.loadLabel(pm).toString();
                    entry.packageName = pkg;
                    entry.category = resolveCategory(info.activityInfo.applicationInfo);
                    Long mins = usageMinsMap.get(pkg);
                    entry.usageMinutes = mins != null ? mins : 0L;
                    loaded.add(entry);
                }

                Collections.sort(loaded, new Comparator<AppEntry>() {
                    @Override
                    public int compare(AppEntry a, AppEntry b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        usageBanner.setVisibility(hasUsage ? View.GONE : View.VISIBLE);
                        allApps.clear();
                        allApps.addAll(loaded);
                        renderCategories();
                    }
                });
            }
        });
    }

    private static String resolveCategory(ApplicationInfo ai) {
        if (ai == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return "Other";
        }
        switch (ai.category) {
            case ApplicationInfo.CATEGORY_PRODUCTIVITY:
                return "Productivity";
            case ApplicationInfo.CATEGORY_SOCIAL:
                return "Social";
            case ApplicationInfo.CATEGORY_AUDIO:
            case ApplicationInfo.CATEGORY_VIDEO:
            case ApplicationInfo.CATEGORY_IMAGE:
                return "Media";
            case ApplicationInfo.CATEGORY_GAME:
                return "Games";
            case ApplicationInfo.CATEGORY_MAPS:
            case ApplicationInfo.CATEGORY_NEWS:
                return "Essentials";
            default:
                return "Other";
        }
    }

    private static boolean hasUsageStatsPermission(Context ctx) {
        try {
            AppOpsManager appOps = (AppOpsManager) ctx.getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private static Map<String, Long> queryTodayUsageMinutes(Context ctx) {
        Map<String, Long> map = new HashMap<>();
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return map;
            long now = System.currentTimeMillis();
            long dayAgo = now - 24L * 60L * 60L * 1000L;
            List<UsageStats> stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, dayAgo, now);
            if (stats != null) {
                for (UsageStats u : stats) {
                    long mins = u.getTotalTimeInForeground() / 60000L;
                    if (mins > 0) {
                        Long prev = map.get(u.getPackageName());
                        map.put(u.getPackageName(), (prev != null ? prev : 0L) + mins);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    public static String formatMinutes(long mins) {
        if (mins <= 0) return "";
        if (mins < 60) return mins + "min";
        long h = mins / 60;
        long m = mins % 60;
        return m > 0 ? (h + "h " + m + "m") : (h + "h");
    }

    public void refreshFromPrefs() {
        renderCategories();
    }

    public void filter(String query) {
        this.currentQuery = query != null ? query.trim().toLowerCase(Locale.US) : "";
        renderCategories();
    }

    public int getMatchingAppsCount() {
        if (currentQuery.isEmpty()) return 0;
        Context ctx = getContext();
        int count = 0;
        for (AppEntry app : allApps) {
            if (TaktoPrefs.isAppHidden(ctx, app.packageName)) continue;
            if (app.label.toLowerCase(Locale.US).contains(currentQuery)
                    || app.packageName.toLowerCase(Locale.US).contains(currentQuery)) {
                count++;
            }
        }
        return count;
    }

    public AppEntry getTopMatch() {
        Context ctx = getContext();
        if (currentQuery.isEmpty()) {
            for (AppEntry app : allApps) {
                if (!TaktoPrefs.isAppHidden(ctx, app.packageName)) {
                    return app;
                }
            }
            return null;
        }
        for (AppEntry app : allApps) {
            if (TaktoPrefs.isAppHidden(ctx, app.packageName)) continue;
            if (app.label.toLowerCase(Locale.US).contains(currentQuery)
                    || app.packageName.toLowerCase(Locale.US).contains(currentQuery)) {
                return app;
            }
        }
        return null;
    }

    private void renderCategories() {
        Context ctx = getContext();
        categoriesContainer.removeAllViews();

        Map<String, Integer> latestCounts = TaktoNotificationService.getCountsByPackage();
        notifCounts = latestCounts != null ? latestCounts : new HashMap<String, Integer>();

        List<AppEntry> visibleApps = new ArrayList<>();
        topUsedPackage = "";
        maxUsageMins = 0L;
        for (AppEntry app : allApps) {
            if (!TaktoPrefs.isAppHidden(ctx, app.packageName)) {
                visibleApps.add(app);
                if (app.usageMinutes > maxUsageMins) {
                    maxUsageMins = app.usageMinutes;
                    topUsedPackage = app.packageName;
                }
            }
        }

        if (!currentQuery.isEmpty()) {
            List<AppEntry> matches = new ArrayList<>();
            for (AppEntry app : visibleApps) {
                if (app.label.toLowerCase(Locale.US).contains(currentQuery)
                        || app.packageName.toLowerCase(Locale.US).contains(currentQuery)) {
                    matches.add(app);
                }
            }
            addCategorySection(ctx, "Search results", matches, false);
            return;
        }

        Map<String, List<AppEntry>> grouped = new LinkedHashMap<>();
        List<AppEntry> favorites = new ArrayList<>();
        List<AppEntry> mostUsed = new ArrayList<>();

        for (AppEntry app : visibleApps) {
            if (TaktoPrefs.isPinned(ctx, app.packageName)) {
                favorites.add(app);
            }
            if (app.usageMinutes >= 5) {
                mostUsed.add(app);
            }
        }
        if (!favorites.isEmpty()) {
            grouped.put("Favorites", favorites);
        }
        if (!mostUsed.isEmpty()) {
            Collections.sort(mostUsed, new Comparator<AppEntry>() {
                @Override
                public int compare(AppEntry a, AppEntry b) {
                    return Long.compare(b.usageMinutes, a.usageMinutes);
                }
            });
            grouped.put("Most used", mostUsed.subList(0, Math.min(8, mostUsed.size())));
        }

        String[] order = new String[]{"Essentials", "Productivity", "Social", "Media", "Games", "Other"};
        for (String cat : order) {
            List<AppEntry> items = new ArrayList<>();
            for (AppEntry app : visibleApps) {
                String override = TaktoPrefs.getAppCategoryOverride(ctx, app.packageName);
                String effectiveCat = override != null ? override : app.category;
                if (cat.equals(effectiveCat)) {
                    items.add(app);
                }
            }
            if (!items.isEmpty()) {
                grouped.put(cat, items);
            }
        }

        if (!grouped.isEmpty()) {
            HorizontalScrollView jumpScroll = new HorizontalScrollView(ctx);
            jumpScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout jumpRow = new LinearLayout(ctx);
            jumpRow.setOrientation(LinearLayout.HORIZONTAL);
            jumpRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 8));
            final Map<String, View> sectionHeaders = new LinkedHashMap<>();
            for (final String key : grouped.keySet()) {
                TextView pill = new TextView(ctx);
                pill.setText(key);
                pill.setTextSize(Theme.TEXT_XS);
                pill.setTypeface(TaktoFont.medium(ctx));
                pill.setTextColor(Theme.WHITE);
                pill.setBackground(Theme.pill(ctx, false));
                pill.setPadding(UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 5));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
                pill.setLayoutParams(lp);
                pill.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        View target = sectionHeaders.get(key);
                        if (target != null) {
                            smoothScrollTo(0, target.getTop());
                        }
                    }
                });
                jumpRow.addView(pill);
            }
            jumpScroll.addView(jumpRow);
            categoriesContainer.addView(jumpScroll);

            for (Map.Entry<String, List<AppEntry>> sec : grouped.entrySet()) {
                View header = addCategorySection(ctx, sec.getKey(), sec.getValue(), true);
                sectionHeaders.put(sec.getKey(), header);
            }
        }
    }

    private View addCategorySection(final Context ctx, final String title, List<AppEntry> apps, boolean collapsible) {
        long totalMins = 0;
        for (AppEntry a : apps) totalMins += a.usageMinutes;

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 10));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(Theme.TEXT_LG);
        titleTv.setTypeface(TaktoFont.bold(ctx));
        titleTv.setTextColor(Theme.WHITE);
        headerRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String rightStr = totalMins > 0 ? formatMinutes(totalMins) : (apps.size() + "");
        TextView metaTv = new TextView(ctx);
        metaTv.setText(rightStr);
        metaTv.setTextSize(Theme.TEXT_XS);
        metaTv.setTypeface(TaktoFont.medium(ctx));
        metaTv.setTextColor(Theme.MUTED);
        headerRow.addView(metaTv);

        final LinearLayout gridHolder = new LinearLayout(ctx);
        gridHolder.setOrientation(LinearLayout.VERTICAL);
        boolean collapsed = collapsible && TaktoPrefs.isCategoryCollapsed(ctx, title);
        gridHolder.setVisibility(collapsed ? View.GONE : View.VISIBLE);

        if (collapsible) {
            UiUtils.attachPressAnimation(headerRow);
            headerRow.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean nowCollapsed = TaktoPrefs.toggleCategoryCollapsed(ctx, title);
                    gridHolder.setVisibility(nowCollapsed ? View.GONE : View.VISIBLE);
                }
            });
        }

        int gap = UiUtils.dpToPx(ctx, 8);
        for (int i = 0; i < apps.size(); i += 4) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum(4.0f);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, 0, 0, gap);

            for (int col = 0; col < 4; col++) {
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (col < 3) cellLp.setMargins(0, 0, gap, 0);

                if (i + col < apps.size()) {
                    row.addView(createAppTile(ctx, apps.get(i + col)), cellLp);
                } else {
                    row.addView(new View(ctx), cellLp);
                }
            }
            gridHolder.addView(row, rowLp);
        }

        categoriesContainer.addView(headerRow);
        categoriesContainer.addView(gridHolder);
        return headerRow;
    }

    private View createAppTile(final Context ctx, final AppEntry app) {
        boolean isTopApp = maxUsageMins > 0 && app.packageName.equals(topUsedPackage);
        LinearLayout tile = new LinearLayout(ctx);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(isTopApp ? Theme.accentCard(ctx, Theme.RADIUS_TILE) : Theme.tile(ctx));
        tile.setPadding(UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 10));
        tile.setMinimumHeight(UiUtils.dpToPx(ctx, 92));

        boolean pinned = TaktoPrefs.isPinned(ctx, app.packageName);
        int barWidthDp = 0;
        if (maxUsageMins > 0 && app.usageMinutes > 0) {
            barWidthDp = (int) Math.max(8, Math.round(44.0 * app.usageMinutes / (double) maxUsageMins));
        } else if (pinned) {
            barWidthDp = 22;
        }
        View accentBar = new View(ctx);
        accentBar.setBackgroundColor(isTopApp ? Theme.BLACK : Theme.ACCENT);
        accentBar.setVisibility(barWidthDp > 0 ? View.VISIBLE : View.INVISIBLE);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                UiUtils.dpToPx(ctx, Math.max(1, barWidthDp)), UiUtils.dpToPx(ctx, 2));
        barLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
        tile.addView(accentBar, barLp);

        final ImageView iconView = new ImageView(ctx);
        int iconSize = UiUtils.dpToPx(ctx, 28);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(iconSize, iconSize);
        iconLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 6));
        tile.addView(iconView, iconLp);

        iconView.setTag(app.packageName);
        Drawable cached = iconCache.get(app.packageName);
        if (cached != null) {
            applyIconDrawable(iconView, cached);
        } else {
            AppExecutors.getInstance().appScanner().execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        final Drawable raw = ctx.getPackageManager().getApplicationIcon(app.packageName);
                        iconCache.put(app.packageName, raw);
                        AppExecutors.getInstance().mainThread().execute(new Runnable() {
                            @Override
                            public void run() {
                                if (app.packageName.equals(iconView.getTag())) {
                                    applyIconDrawable(iconView, raw);
                                }
                            }
                        });
                    } catch (Exception ignored) {
                    }
                }
            });
        }

        TextView label = new TextView(ctx);
        label.setText(app.label);
        label.setTextSize(Theme.TEXT_XS);
        label.setTypeface(TaktoFont.medium(ctx));
        label.setTextColor(isTopApp ? Theme.BLACK : Theme.WHITE);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(label);

        String minsStr = formatMinutes(app.usageMinutes);
        Integer unread = notifCounts.get(app.packageName);
        int unreadCount = unread != null ? unread : 0;
        if (unreadCount > 0 || !minsStr.isEmpty()) {
            TextView metaTv = new TextView(ctx);
            if (unreadCount > 0 && !minsStr.isEmpty()) {
                metaTv.setText("● " + unreadCount + " · " + minsStr);
                metaTv.setTextColor(isTopApp ? Theme.BLACK : Theme.ACCENT);
            } else if (unreadCount > 0) {
                metaTv.setText("● " + unreadCount);
                metaTv.setTextColor(isTopApp ? Theme.BLACK : Theme.ACCENT);
            } else {
                metaTv.setText(minsStr);
                metaTv.setTextColor(isTopApp ? Theme.BLACK : Theme.MUTED);
            }
            metaTv.setTextSize(Theme.TEXT_XS);
            metaTv.setTypeface(TaktoFont.regular(ctx));
            metaTv.setGravity(Gravity.CENTER);
            tile.addView(metaTv);
        }

        tile.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(app.packageName);
                if (launch != null) {
                    ctx.startActivity(launch);
                    if (appLaunchedListener != null) {
                        appLaunchedListener.onAppLaunched(app);
                    }
                }
            }
        });

        tile.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                showAppActionDialog(app);
                return true;
            }
        });

        UiUtils.attachPressAnimation(tile);
        return tile;
    }

    private void applyIconDrawable(ImageView iv, Drawable raw) {
        if (!monochromeIcons) {
            iv.setColorFilter(null);
            iv.setImageDrawable(raw);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && raw instanceof AdaptiveIconDrawable) {
            Drawable mono = ((AdaptiveIconDrawable) raw).getMonochrome();
            if (mono != null) {
                Drawable mutated = mono.mutate();
                mutated.setTint(Theme.WHITE);
                iv.setColorFilter(null);
                iv.setImageDrawable(mutated);
                return;
            }
        }
        iv.setImageDrawable(raw);
        iv.setColorFilter(monoFilter);
    }

    private void showAppActionDialog(final AppEntry app) {
        final Context ctx = getContext();
        final List<ShortcutInfo> shortcuts = queryAppShortcuts(ctx, app.packageName);
        boolean isPinned = TaktoPrefs.isPinned(ctx, app.packageName);

        final List<String> labels = new ArrayList<>();
        labels.add("Launch");
        for (ShortcutInfo s : shortcuts) {
            CharSequence sl = s.getShortLabel();
            if (sl != null) labels.add("Shortcut: " + sl);
        }
        labels.add(isPinned ? "Unpin from Favorites" : "Pin to Favorites");
        labels.add("Monochrome Icons: " + (monochromeIcons ? "ON" : "OFF"));
        labels.add("Hide from Drawer");
        labels.add("Move to Category");
        labels.add("App Info");
        labels.add("Uninstall");

        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(app.label)
                .setItems(labels.toArray(new CharSequence[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        int shortcutCount = shortcuts.size();
                        if (which == 0) {
                            Intent launchIntent = ctx.getPackageManager().getLaunchIntentForPackage(app.packageName);
                            if (launchIntent != null) ctx.startActivity(launchIntent);
                        } else if (which <= shortcutCount) {
                            launchShortcut(ctx, shortcuts.get(which - 1));
                        } else {
                            int idx = which - shortcutCount;
                            if (idx == 1) {
                                boolean nowPinned = TaktoPrefs.togglePinnedApp(ctx, app.label, app.packageName);
                                Toast.makeText(ctx, (nowPinned ? "Pinned " : "Unpinned ") + app.label, Toast.LENGTH_SHORT).show();
                                if (pinChangeListener != null) pinChangeListener.onPinnedAppsChanged();
                                renderCategories();
                            } else if (idx == 2) {
                                monochromeIcons = !monochromeIcons;
                                TaktoPrefs.setMonochromeIcons(ctx, monochromeIcons);
                                renderCategories();
                            } else if (idx == 3) {
                                if (TaktoPrefs.isPinned(ctx, app.packageName)) {
                                    TaktoPrefs.unpinApp(ctx, app.packageName);
                                    if (pinChangeListener != null) pinChangeListener.onPinnedAppsChanged();
                                }
                                TaktoPrefs.setAppHidden(ctx, app.packageName, true);
                                Toast.makeText(ctx, "Hid " + app.label + " (manage in Settings)", Toast.LENGTH_SHORT).show();
                                renderCategories();
                            } else if (idx == 4) {
                                showMoveCategoryDialog(app);
                            } else if (idx == 5) {
                                Intent infoIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                                infoIntent.setData(Uri.parse("package:" + app.packageName));
                                ctx.startActivity(infoIntent);
                            } else if (idx == 6) {
                                Intent deleteIntent = new Intent(Intent.ACTION_DELETE);
                                deleteIntent.setData(Uri.parse("package:" + app.packageName));
                                ctx.startActivity(deleteIntent);
                            }
                        }
                    }
                })
                .show();
    }

    private void showMoveCategoryDialog(final AppEntry app) {
        final Context ctx = getContext();
        final String[] cats = new String[]{
                "Essentials", "Productivity", "Social", "Media", "Games", "Other", "Reset to Default"
        };
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Move " + app.label)
                .setItems(cats, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == cats.length - 1) {
                            TaktoPrefs.setAppCategoryOverride(ctx, app.packageName, null);
                            Toast.makeText(ctx, "Reset category for " + app.label, Toast.LENGTH_SHORT).show();
                        } else {
                            TaktoPrefs.setAppCategoryOverride(ctx, app.packageName, cats[which]);
                            Toast.makeText(ctx, "Moved " + app.label + " -> " + cats[which], Toast.LENGTH_SHORT).show();
                        }
                        renderCategories();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private List<ShortcutInfo> queryAppShortcuts(Context ctx, String pkg) {
        List<ShortcutInfo> result = new ArrayList<>();
        try {
            LauncherApps la = (LauncherApps) ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (la == null || !la.hasShortcutHostPermission()) return result;
            LauncherApps.ShortcutQuery q = new LauncherApps.ShortcutQuery();
            q.setPackage(pkg);
            q.setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                    | LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
            List<ShortcutInfo> found = la.getShortcuts(q, Process.myUserHandle());
            if (found != null) {
                for (int i = 0; i < Math.min(3, found.size()); i++) {
                    result.add(found.get(i));
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    private void launchShortcut(Context ctx, ShortcutInfo si) {
        try {
            LauncherApps la = (LauncherApps) ctx.getSystemService(Context.LAUNCHER_APPS_SERVICE);
            if (la != null) {
                la.startShortcut(si, null, null);
            }
        } catch (Exception ignored) {
        }
    }

    private void registerPackageReceiver() {
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                iconCache.evictAll();
                reloadApps();
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        try {
            getContext().registerReceiver(packageReceiver, filter);
        } catch (Exception ignored) {
        }
    }

    public void cleanup() {
        if (packageReceiver != null) {
            try {
                getContext().unregisterReceiver(packageReceiver);
            } catch (Exception ignored) {
            }
            packageReceiver = null;
        }
    }
}
