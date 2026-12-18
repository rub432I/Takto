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
import android.content.pm.PackageInfo;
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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.IconPackManager;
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
public class AppDrawerView extends FrameLayout {

    public interface OnAppPinChangeListener {
        void onPinnedAppsChanged();
    }

    public interface OnAppLaunchedListener {
        void onAppLaunched(AppEntry app);
    }

    public interface OnAppLongPressListener {
        void onAppLongPressed(AppEntry app);
    }

    public interface OnDrawerNavListener {
        void onOpenAzDrawer();
        void onCloseAzDrawer();
        void onOpenStream();
    }

    public static class AppEntry {
        public String label;
        public String packageName;
        public String category;
        public long usageMinutes;
        public boolean isNew;
    }

    private OnAppPinChangeListener pinChangeListener;
    private OnAppLaunchedListener appLaunchedListener;
    private OnAppLongPressListener appLongPressListener;
    private OnDrawerNavListener drawerNavListener;
    private boolean fixedAzMode = false;
    private LinearLayout alphaPickerOverlay;
    private TextView drawerTitleView;
    private TextView streamBtn;
    private final List<AppEntry> allApps = new ArrayList<>();
    private final LruCache<String, Drawable> iconCache = new LruCache<>(96);
    private final ColorMatrixColorFilter monoFilter;
    private boolean monochromeIcons;
    private String currentQuery = "";
    private Map<String, Integer> notifCounts = new HashMap<>();
    private String topUsedPackage = "";
    private long maxUsageMins = 0L;

    private ScrollView scrollView;
    private LinearLayout rootContainer;
    private LinearLayout headerBar;
    private TextView usageBanner;
    private TextView modeToggleBtn;
    private LinearLayout categoriesContainer;
    private LinearLayout scrubberView;
    private TextView letterBubble;
    private boolean azMode;
    private final Map<String, View> azSectionHeaders = new LinkedHashMap<>();
    private final List<String> azSectionKeys = new ArrayList<>();
    private String lastScrubbedKey = "";
    private float azDownX;
    private float azDownY;
    private boolean azStartedAtTop = false;
    private BroadcastReceiver packageReceiver;

    public AppDrawerView(Context context) {
        super(context);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(0f);
        this.monoFilter = new ColorMatrixColorFilter(cm);
        this.monochromeIcons = TaktoPrefs.isMonochromeIcons(context);
        this.azMode = TaktoPrefs.isAzDrawerMode(context);
        init();
    }

    @Override
    public void setClipToPadding(boolean clipToPadding) {
        if (scrollView != null) {
            scrollView.setClipToPadding(clipToPadding);
        } else {
            super.setClipToPadding(clipToPadding);
        }
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {
        if (scrollView != null) {
            scrollView.setPadding(left, top, right, bottom);
        } else {
            super.setPadding(left, top, right, bottom);
        }
    }

    @Override
    public boolean canScrollVertically(int direction) {
        return scrollView != null && scrollView.canScrollVertically(direction);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (fixedAzMode && drawerNavListener != null) {
            View alphaScroll = findViewWithTag("alpha_scroll");
            boolean pickerOpen = alphaScroll != null && alphaScroll.getVisibility() == View.VISIBLE;
            if (!pickerOpen) {
                int action = ev.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    azDownX = ev.getX();
                    azDownY = ev.getY();
                    azStartedAtTop = scrollView != null && !scrollView.canScrollVertically(-1);
                } else if (action == MotionEvent.ACTION_UP && azStartedAtTop) {
                    float dy = ev.getY() - azDownY;
                    float dx = Math.abs(ev.getX() - azDownX);
                    boolean stillAtTop = scrollView == null || !scrollView.canScrollVertically(-1);
                    if (stillAtTop && dy > UiUtils.dpToPx(getContext(), 75) && dy > dx * 1.4f) {
                        drawerNavListener.onCloseAzDrawer();
                        return true;
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    public void setOnAppPinChangeListener(OnAppPinChangeListener listener) {
        this.pinChangeListener = listener;
    }

    public void setOnAppLaunchedListener(OnAppLaunchedListener listener) {
        this.appLaunchedListener = listener;
    }

    public void setOnAppLongPressListener(OnAppLongPressListener listener) {
        this.appLongPressListener = listener;
    }

    public void setOnDrawerNavListener(OnDrawerNavListener listener) {
        this.drawerNavListener = listener;
    }

    public void setFixedAzMode(boolean fixedAz) {
        this.fixedAzMode = fixedAz;
        this.azMode = fixedAz;
        if (drawerTitleView != null) {
            drawerTitleView.setText(fixedAz ? "All Apps" : "Home");
        }
        if (modeToggleBtn != null) {
            modeToggleBtn.setText(fixedAz ? "↓ Home" : "A–Z ↑");
        }
        if (headerBar != null) {
            headerBar.setVisibility(fixedAz ? View.VISIBLE : View.GONE);
        }
        if (streamBtn != null) {
            streamBtn.setVisibility(View.GONE);
        }
        if (rootContainer != null) {
            Context ctx = getContext();
            rootContainer.setPadding(
                    UiUtils.dpToPx(ctx, 16),
                    UiUtils.dpToPx(ctx, fixedAz ? 16 : 6),
                    UiUtils.dpToPx(ctx, 22),
                    UiUtils.dpToPx(ctx, 16));
        }
        setBackgroundColor(fixedAz ? Theme.SOLID_BG : Theme.BG);
        renderCategories();
    }

    private void init() {
        final Context ctx = getContext();
        setBackgroundColor(fixedAzMode ? Theme.SOLID_BG : Theme.BG);
        setClickable(true);
        setFocusable(true);

        scrollView = new ScrollView(ctx);
        scrollView.setVerticalScrollBarEnabled(false);

        rootContainer = new LinearLayout(ctx);
        rootContainer.setOrientation(LinearLayout.VERTICAL);
        rootContainer.setPadding(
                UiUtils.dpToPx(ctx, 16),
                UiUtils.dpToPx(ctx, 16),
                UiUtils.dpToPx(ctx, 22),
                UiUtils.dpToPx(ctx, 16));
        UiUtils.enableSmoothLayout(rootContainer);

        headerBar = new LinearLayout(ctx);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 10));
        headerBar.setVisibility(fixedAzMode ? View.VISIBLE : View.GONE);

        drawerTitleView = new TextView(ctx);
        drawerTitleView.setText(fixedAzMode ? "All Apps" : "Home");
        drawerTitleView.setTextSize(Theme.TEXT_XL);
        drawerTitleView.setTypeface(TaktoFont.bold(ctx));
        drawerTitleView.setTextColor(Theme.WHITE);
        headerBar.addView(drawerTitleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        if (!fixedAzMode) {
            rootContainer.setPadding(
                    UiUtils.dpToPx(ctx, 16),
                    UiUtils.dpToPx(ctx, 8),
                    UiUtils.dpToPx(ctx, 22),
                    UiUtils.dpToPx(ctx, 12));
        }
        streamBtn = new TextView(ctx);
        streamBtn.setVisibility(View.GONE);

        modeToggleBtn = new TextView(ctx);
        modeToggleBtn.setText(fixedAzMode ? "↓ Home" : "A–Z ↑");
        modeToggleBtn.setTextSize(Theme.TEXT_XS);
        modeToggleBtn.setTypeface(TaktoFont.bold(ctx));
        modeToggleBtn.setTextColor(Theme.BLACK);
        modeToggleBtn.setBackground(Theme.accentCard(ctx, Theme.RADIUS_PILL));
        modeToggleBtn.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 5));
        modeToggleBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (fixedAzMode) {
                    if (drawerNavListener != null) drawerNavListener.onCloseAzDrawer();
                } else if (drawerNavListener != null) {
                    drawerNavListener.onOpenAzDrawer();
                } else {
                    azMode = !azMode;
                    TaktoPrefs.setAzDrawerMode(ctx, azMode);
                    modeToggleBtn.setText(azMode ? "A–Z" : "CAT");
                    scrollView.scrollTo(0, 0);
                    renderCategories();
                }
            }
        });
        headerBar.addView(modeToggleBtn);
        rootContainer.addView(headerBar);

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
        rootContainer.addView(categoriesContainer);

        scrollView.addView(rootContainer);
        addView(scrollView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        scrubberView = new LinearLayout(ctx);
        scrubberView.setOrientation(LinearLayout.VERTICAL);
        scrubberView.setGravity(Gravity.CENTER);
        scrubberView.setPadding(UiUtils.dpToPx(ctx, 4), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4), UiUtils.dpToPx(ctx, 8));
        FrameLayout.LayoutParams scrubLp = new FrameLayout.LayoutParams(
                UiUtils.dpToPx(ctx, 22), ViewGroup.LayoutParams.WRAP_CONTENT);
        scrubLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        scrubLp.setMargins(0, 0, UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 40));
        scrubberView.setOnTouchListener(new OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                return handleScrubTouch(event);
            }
        });
        addView(scrubberView, scrubLp);

        letterBubble = new TextView(ctx);
        letterBubble.setTextSize(26);
        letterBubble.setTypeface(TaktoFont.bold(ctx));
        letterBubble.setTextColor(Theme.BLACK);
        letterBubble.setGravity(Gravity.CENTER);
        letterBubble.setBackground(Theme.circle(Theme.ACCENT));
        letterBubble.setVisibility(View.GONE);
        int bSize = UiUtils.dpToPx(ctx, 56);
        FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(bSize, bSize);
        bLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        bLp.setMargins(0, 0, UiUtils.dpToPx(ctx, 40), UiUtils.dpToPx(ctx, 40));
        addView(letterBubble, bLp);

        ScrollView alphaScroll = new ScrollView(ctx);
        alphaScroll.setVerticalScrollBarEnabled(false);
        alphaScroll.setClipToPadding(false);
        alphaScroll.setClickable(true);
        alphaScroll.setBackgroundColor(Theme.SOLID_BG);
        alphaScroll.setPadding(UiUtils.dpToPx(ctx, 24), UiUtils.dpToPx(ctx, 48), UiUtils.dpToPx(ctx, 24), UiUtils.dpToPx(ctx, 180));
        alphaScroll.setVisibility(View.GONE);

        alphaPickerOverlay = new LinearLayout(ctx);
        alphaPickerOverlay.setOrientation(LinearLayout.VERTICAL);
        alphaPickerOverlay.setGravity(Gravity.CENTER);
        alphaScroll.addView(alphaPickerOverlay);
        alphaScroll.setTag("alpha_scroll");
        alphaScroll.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                v.setVisibility(View.GONE);
            }
        });
        addView(alphaScroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        reloadApps();
        registerPackageReceiver();
    }

    private boolean handleScrubTouch(MotionEvent event) {
        if (azSectionKeys.isEmpty() || scrubberView.getHeight() <= 0) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            letterBubble.setVisibility(View.GONE);
            lastScrubbedKey = "";
            return true;
        }
        float ratio = Math.max(0f, Math.min(0.999f, event.getY() / (float) scrubberView.getHeight()));
        int idx = Math.min(azSectionKeys.size() - 1, (int) (ratio * azSectionKeys.size()));
        String key = azSectionKeys.get(idx);
        if (!key.equals(lastScrubbedKey)) {
            lastScrubbedKey = key;
            scrubberView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            letterBubble.setText(key);
            letterBubble.setVisibility(View.VISIBLE);
            View target = azSectionHeaders.get(key);
            if (target != null) {
                scrollView.scrollTo(0, target.getTop());
            }
        }
        return true;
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
                    try {
                        PackageInfo pi = pm.getPackageInfo(pkg, 0);
                        entry.isNew = (System.currentTimeMillis() - pi.firstInstallTime) <= 48L * 3600L * 1000L;
                    } catch (Exception ignored) {
                        entry.isNew = false;
                    }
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

    public static Map<String, Long> queryTodayUsageMinutes(Context ctx) {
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
        iconCache.evictAll();
        renderCategories();
    }

    public void filter(String query) {
        this.currentQuery = query != null ? query.trim().toLowerCase(Locale.US) : "";
        renderCategories();
    }

    public List<AppEntry> getMatchingApps(String query) {
        Context ctx = getContext();
        String q = query != null ? query.trim().toLowerCase(Locale.US) : "";
        List<AppEntry> res = new ArrayList<>();
        for (AppEntry app : allApps) {
            if (TaktoPrefs.isAppHidden(ctx, app.packageName)) continue;
            if (q.isEmpty()) {
                if (app.usageMinutes > 0 || TaktoPrefs.isPinned(ctx, app.packageName)) {
                    res.add(app);
                }
            } else if (app.label.toLowerCase(Locale.US).contains(q)
                    || app.packageName.toLowerCase(Locale.US).contains(q)) {
                res.add(app);
            }
        }
        return res;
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
            scrubberView.setVisibility(View.GONE);
            List<AppEntry> matches = new ArrayList<>();
            for (AppEntry app : visibleApps) {
                if (app.label.toLowerCase(Locale.US).contains(currentQuery)
                        || app.packageName.toLowerCase(Locale.US).contains(currentQuery)) {
                    matches.add(app);
                }
            }
            addCategorySection(ctx, "Search results", matches, false, 4);
            return;
        }

        if (azMode) {
            renderAzGrid(ctx, visibleApps);
            return;
        }
        scrubberView.setVisibility(View.GONE);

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
        List<TaktoPrefs.CustomDrawerConfig> customDrawers = TaktoPrefs.getCustomDrawers(ctx);
        for (final TaktoPrefs.CustomDrawerConfig cfg : customDrawers) {
            List<AppEntry> items = new ArrayList<>();
            if ("Favorites".equals(cfg.id)) {
                items.addAll(favorites);
            } else if ("Most used".equals(cfg.id)) {
                if (!mostUsed.isEmpty()) {
                    Collections.sort(mostUsed, new Comparator<AppEntry>() {
                        @Override
                        public int compare(AppEntry a, AppEntry b) {
                            return Long.compare(b.usageMinutes, a.usageMinutes);
                        }
                    });
                    items.addAll(mostUsed.subList(0, Math.min(8, mostUsed.size())));
                }
            } else {
                for (AppEntry app : visibleApps) {
                    String override = TaktoPrefs.getAppCategoryOverride(ctx, app.packageName);
                    String effectiveCat = override != null ? override : app.category;
                    if (cfg.id.equals(effectiveCat) && ("Essentials".equals(cfg.id) || override != null)) {
                        items.add(app);
                    }
                }
            }
            if (!items.isEmpty()) {
                View header = addCategorySection(ctx, cfg.name, cfg.id, cfg.colorHex, items, true, 4);
                header.setOnLongClickListener(new OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        showCustomizeDrawerDialog(cfg);
                        return true;
                    }
                });
            }
        }
    }

    private void showCustomizeDrawerDialog(final TaktoPrefs.CustomDrawerConfig cfg) {
        final Context ctx = getContext();
        String[] actions = new String[]{"Rename Drawer", "Change Color", "Move Up", "Move Down", "Add Custom Drawer"};
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Customize // " + cfg.name)
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        final List<TaktoPrefs.CustomDrawerConfig> list = TaktoPrefs.getCustomDrawers(ctx);
                        int idx = -1;
                        for (int i = 0; i < list.size(); i++) {
                            if (list.get(i).id.equals(cfg.id)) { idx = i; break; }
                        }
                        if (which == 0 && idx >= 0) {
                            final android.widget.EditText et = new android.widget.EditText(ctx);
                            et.setText(cfg.name);
                            et.setTextColor(android.graphics.Color.WHITE);
                            final int fIdx = idx;
                            new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                    .setTitle("Rename Drawer")
                                    .setView(et)
                                    .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            String n = et.getText().toString().trim();
                                            if (!n.isEmpty()) {
                                                list.get(fIdx).name = n;
                                                TaktoPrefs.saveCustomDrawers(ctx, list);
                                                renderCategories();
                                            }
                                        }
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                        } else if (which == 1 && idx >= 0) {
                            final String[] colorNames = new String[]{"White", "Accent", "Cyan", "Emerald", "Coral"};
                            final String[] colorHexes = new String[]{"#FFFFFF", "#E8EE00", "#00E5FF", "#00E676", "#FF5252"};
                            final int fIdx = idx;
                            new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                    .setTitle("Drawer Color")
                                    .setItems(colorNames, new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            list.get(fIdx).colorHex = colorHexes[w];
                                            TaktoPrefs.saveCustomDrawers(ctx, list);
                                            renderCategories();
                                        }
                                    })
                                    .show();
                        } else if (which == 2 && idx > 0) {
                            Collections.swap(list, idx, idx - 1);
                            TaktoPrefs.saveCustomDrawers(ctx, list);
                            renderCategories();
                        } else if (which == 3 && idx >= 0 && idx < list.size() - 1) {
                            Collections.swap(list, idx, idx + 1);
                            TaktoPrefs.saveCustomDrawers(ctx, list);
                            renderCategories();
                        } else if (which == 4) {
                            final android.widget.EditText et = new android.widget.EditText(ctx);
                            et.setHint("New drawer name");
                            et.setTextColor(android.graphics.Color.WHITE);
                            et.setHintTextColor(android.graphics.Color.GRAY);
                            new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                    .setTitle("Add Custom Drawer")
                                    .setView(et)
                                    .setPositiveButton("Add", new DialogInterface.OnClickListener() {
                                        @Override
                                        public void onClick(DialogInterface d, int w) {
                                            String n = et.getText().toString().trim();
                                            if (!n.isEmpty()) {
                                                list.add(new TaktoPrefs.CustomDrawerConfig(n, n, "#FFFFFF"));
                                                TaktoPrefs.saveCustomDrawers(ctx, list);
                                                renderCategories();
                                            }
                                        }
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                        }
                    }
                })
                .show();
    }

    private void renderAzGrid(Context ctx, List<AppEntry> visibleApps) {
        azSectionHeaders.clear();
        azSectionKeys.clear();
        scrubberView.removeAllViews();

        Map<String, List<AppEntry>> azMap = new LinkedHashMap<>();
        List<AppEntry> favs = new ArrayList<>();
        for (AppEntry app : visibleApps) {
            if (TaktoPrefs.isPinned(ctx, app.packageName)) {
                favs.add(app);
            }
        }
        if (!favs.isEmpty()) {
            azMap.put("*", favs);
        }

        for (AppEntry app : visibleApps) {
            String lbl = app.label != null ? app.label.trim() : "";
            char c = lbl.isEmpty() ? '#' : Character.toUpperCase(lbl.charAt(0));
            String key = (c >= 'A' && c <= 'Z') ? String.valueOf(c) : "#";
            List<AppEntry> bucket = azMap.get(key);
            if (bucket == null) {
                bucket = new ArrayList<>();
                azMap.put(key, bucket);
            }
            bucket.add(app);
        }

        for (Map.Entry<String, List<AppEntry>> sec : azMap.entrySet()) {
            final String key = sec.getKey();
            View header = addCategorySection(ctx, key, sec.getValue(), false, 5);
            header.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAlphabetPicker();
                }
            });
            azSectionHeaders.put(key, header);
            azSectionKeys.add(key);

            TextView idxTv = new TextView(ctx);
            idxTv.setText(key);
            idxTv.setTextSize(9);
            idxTv.setTypeface(TaktoFont.bold(ctx));
            idxTv.setTextColor("*".equals(key) ? Theme.ACCENT : Theme.MUTED);
            idxTv.setGravity(Gravity.CENTER);
            idxTv.setPadding(0, UiUtils.dpToPx(ctx, 1), 0, UiUtils.dpToPx(ctx, 1));
            scrubberView.addView(idxTv);
        }
        scrubberView.setVisibility(azSectionKeys.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showAlphabetPicker() {
        if (azSectionKeys.isEmpty()) return;
        Context ctx = getContext();
        alphaPickerOverlay.removeAllViews();

        TextView title = new TextView(ctx);
        title.setText("Jump to");
        title.setTextSize(Theme.TEXT_LG);
        title.setTypeface(TaktoFont.bold(ctx));
        title.setTextColor(Theme.ACCENT);
        title.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 16));
        alphaPickerOverlay.addView(title);

        int cols = 4;
        int gap = UiUtils.dpToPx(ctx, 10);
        for (int i = 0; i < azSectionKeys.size(); i += cols) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum((float) cols);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.setMargins(0, 0, 0, gap);
            for (int c = 0; c < cols; c++) {
                LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, UiUtils.dpToPx(ctx, 56), 1.0f);
                if (c < cols - 1) cLp.setMargins(0, 0, gap, 0);
                if (i + c < azSectionKeys.size()) {
                    final String key = azSectionKeys.get(i + c);
                    TextView cell = new TextView(ctx);
                    cell.setText(key);
                    cell.setTextSize(20);
                    cell.setTypeface(TaktoFont.bold(ctx));
                    cell.setTextColor(Theme.WHITE);
                    cell.setBackground(Theme.card(ctx));
                    cell.setGravity(Gravity.CENTER);
                    cell.setOnClickListener(new OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            View alphaScroll = findViewWithTag("alpha_scroll");
                            if (alphaScroll != null) alphaScroll.setVisibility(View.GONE);
                            View target = azSectionHeaders.get(key);
                            if (target != null) {
                                scrollView.smoothScrollTo(0, target.getTop());
                            }
                        }
                    });
                    UiUtils.attachPressAnimation(cell);
                    row.addView(cell, cLp);
                } else {
                    row.addView(new View(ctx), cLp);
                }
            }
            alphaPickerOverlay.addView(row, rLp);
        }
        View alphaScroll = findViewWithTag("alpha_scroll");
        if (alphaScroll != null) alphaScroll.setVisibility(View.VISIBLE);
    }

    private View addCategorySection(final Context ctx, final String title, List<AppEntry> apps, boolean collapsible, int cols) {
        return addCategorySection(ctx, title, title, "#FFFFFF", apps, collapsible, cols);
    }

    private View addCategorySection(final Context ctx, final String title, final String collapseKey, String colorHex, List<AppEntry> apps, boolean collapsible, int cols) {
        long totalMins = 0;
        for (AppEntry a : apps) totalMins += a.usageMinutes;

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setMinimumHeight(UiUtils.dpToPx(ctx, 44));
        headerRow.setClickable(true);
        headerRow.setPadding(UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 10));

        TextView titleTv = new TextView(ctx);
        titleTv.setText(title);
        titleTv.setTextSize(Theme.TEXT_LG);
        titleTv.setTypeface(TaktoFont.bold(ctx));
        try {
            titleTv.setTextColor(android.graphics.Color.parseColor(colorHex != null ? colorHex : "#FFFFFF"));
        } catch (Exception e) {
            titleTv.setTextColor(Theme.WHITE);
        }
        headerRow.addView(titleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String rightStr = totalMins > 0 ? formatMinutes(totalMins) : (apps.size() + " apps");
        TextView metaTv = new TextView(ctx);
        metaTv.setText(rightStr);
        metaTv.setTextSize(Theme.TEXT_XS);
        metaTv.setTypeface(TaktoFont.medium(ctx));
        metaTv.setTextColor(Theme.MUTED);
        headerRow.addView(metaTv);

        final LinearLayout gridHolder = new LinearLayout(ctx);
        gridHolder.setOrientation(LinearLayout.VERTICAL);
        boolean collapsed = collapsible && TaktoPrefs.isCategoryCollapsed(ctx, collapseKey);
        gridHolder.setVisibility(collapsed ? View.GONE : View.VISIBLE);

        if (collapsible) {
            headerRow.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean nowCollapsed = TaktoPrefs.toggleCategoryCollapsed(ctx, collapseKey);
                    gridHolder.setVisibility(nowCollapsed ? View.GONE : View.VISIBLE);
                }
            });
        }

        int gap = UiUtils.dpToPx(ctx, 8);
        for (int i = 0; i < apps.size(); i += cols) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum((float) cols);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.setMargins(0, 0, 0, gap);

            for (int col = 0; col < cols; col++) {
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (col < cols - 1) cellLp.setMargins(0, 0, gap, 0);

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
        boolean isTopApp = !fixedAzMode && maxUsageMins > 0 && app.packageName.equals(topUsedPackage);
        boolean isLocked = TaktoPrefs.isPackageLocked(ctx, app.packageName);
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
        int iconSize = UiUtils.dpToPx(ctx, fixedAzMode ? 24 : 28);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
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
                        final Drawable raw = IconPackManager.loadAppIcon(ctx, app.packageName);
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
        label.setText((isLocked ? "🔒 " : "") + app.label);
        label.setTextSize(fixedAzMode ? 11f : Theme.TEXT_XS);
        label.setTypeface(TaktoFont.medium(ctx));
        label.setTextColor(isTopApp ? Theme.BLACK : Theme.WHITE);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setEllipsize(TextUtils.TruncateAt.END);
        tile.addView(label);

        if (app.isNew) {
            TextView newBadge = new TextView(ctx);
            newBadge.setText("NEW");
            newBadge.setTextSize(8);
            newBadge.setTypeface(TaktoFont.bold(ctx));
            newBadge.setTextColor(isTopApp ? Theme.ACCENT : Theme.BLACK);
            newBadge.setBackground(UiUtils.flatCard(ctx, isTopApp ? Theme.BLACK : Theme.ACCENT, 6f));
            newBadge.setPadding(UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 1), UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 1));
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nLp.setMargins(0, UiUtils.dpToPx(ctx, 2), 0, 0);
            tile.addView(newBadge, nLp);
        }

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
                if (appLaunchedListener != null) {
                    appLaunchedListener.onAppLaunched(app);
                } else {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(app.packageName);
                    if (launch != null) ctx.startActivity(launch);
                }
            }
        });

        tile.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (appLongPressListener != null) {
                    appLongPressListener.onAppLongPressed(app);
                } else {
                    showAppActionDialog(app);
                }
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
