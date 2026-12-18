package com.takto.launcher.ui;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.app.role.RoleManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.AnimUtils;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.IconPackManager;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * OnboardingActivity: Ratio-faithful 6-step interactive setup walkthrough:
 * 1. Welcome & 3-Plane Architecture
 * 2. Linux / Omarchy Theme, Accent & Wallpaper
 * 3. Interactive 5-App Dock Picker
 * 4. Icon Pack & Visual Style
 * 5. Live Permissions Checklist (Default Home, Notifications, Usage, Contacts)
 * 6. Ready to Launch
 */
public class OnboardingActivity extends Activity {

    private static final int TOTAL_STEPS = 6;
    private static final int REQ_ROLE_HOME = 5101;
    private static final int REQ_CONTACTS = 5102;

    private int currentStep = 0;
    private LinearLayout rootLayout;
    private TextView stepBadge;
    private TextView titleView;
    private TextView subtitleView;
    private ScrollView contentScroll;
    private LinearLayout stepContainer;
    private LinearLayout dotsContainer;
    private TextView backBtn;
    private TextView skipBtn;
    private TextView nextBtn;

    private final List<String[]> installedApps = new ArrayList<>(); // [label, pkg]

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.applyFromPrefs(this);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Theme.SOLID_BG);
        final int p = UiUtils.dpToPx(this, 22);
        rootLayout.setPadding(p, UiUtils.dpToPx(this, 36), p, UiUtils.dpToPx(this, 24));
        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = Build.VERSION.SDK_INT >= 30
                        ? insets.getInsets(WindowInsets.Type.statusBars()).top
                        : insets.getSystemWindowInsetTop();
                int bot = Build.VERSION.SDK_INT >= 30
                        ? insets.getInsets(WindowInsets.Type.navigationBars()).bottom
                        : insets.getSystemWindowInsetBottom();
                rootLayout.setPadding(p, p + top, p, p + bot);
                return insets;
            }
        });

        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        stepBadge = new TextView(this);
        stepBadge.setTextSize(Theme.TEXT_XS);
        stepBadge.setTypeface(TaktoFont.bold(this));
        stepBadge.setTextColor(Theme.ACCENT);
        topBar.addView(stepBadge, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        skipBtn = new TextView(this);
        skipBtn.setText("SKIP");
        skipBtn.setTextSize(Theme.TEXT_XS);
        skipBtn.setTypeface(TaktoFont.bold(this));
        skipBtn.setTextColor(Theme.MUTED);
        skipBtn.setPadding(UiUtils.dpToPx(this, 10), UiUtils.dpToPx(this, 6), 0, UiUtils.dpToPx(this, 6));
        skipBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishOnboarding();
            }
        });
        topBar.addView(skipBtn);
        rootLayout.addView(topBar);

        titleView = new TextView(this);
        titleView.setTextSize(28);
        titleView.setTypeface(TaktoFont.bold(this));
        titleView.setTextColor(Theme.WHITE);
        titleView.setPadding(0, UiUtils.dpToPx(this, 10), 0, UiUtils.dpToPx(this, 6));
        rootLayout.addView(titleView);

        subtitleView = new TextView(this);
        subtitleView.setTextSize(14);
        subtitleView.setTypeface(TaktoFont.regular(this));
        subtitleView.setTextColor(Theme.MUTED);
        subtitleView.setLineSpacing(UiUtils.dpToPx(this, 3), 1.15f);
        subtitleView.setPadding(0, 0, 0, UiUtils.dpToPx(this, 14));
        rootLayout.addView(subtitleView);

        contentScroll = new ScrollView(this);
        contentScroll.setVerticalScrollBarEnabled(false);
        stepContainer = new LinearLayout(this);
        stepContainer.setOrientation(LinearLayout.VERTICAL);
        contentScroll.addView(stepContainer);
        rootLayout.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        dotsContainer = new LinearLayout(this);
        dotsContainer.setOrientation(LinearLayout.HORIZONTAL);
        dotsContainer.setGravity(Gravity.CENTER);
        dotsContainer.setPadding(0, UiUtils.dpToPx(this, 12), 0, UiUtils.dpToPx(this, 12));
        rootLayout.addView(dotsContainer);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);

        backBtn = new TextView(this);
        backBtn.setText("← BACK");
        backBtn.setTextSize(Theme.TEXT_SM);
        backBtn.setTypeface(TaktoFont.bold(this));
        backBtn.setTextColor(Theme.MUTED);
        backBtn.setPadding(UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 16), UiUtils.dpToPx(this, 12));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentStep > 0) {
                    currentStep--;
                    renderStep();
                }
            }
        });
        navRow.addView(backBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        nextBtn = new TextView(this);
        nextBtn.setText("NEXT →");
        nextBtn.setTextSize(Theme.TEXT_SM);
        nextBtn.setTypeface(TaktoFont.bold(this));
        nextBtn.setTextColor(Theme.BLACK);
        nextBtn.setBackground(Theme.accentCard(this, Theme.RADIUS_PILL));
        nextBtn.setPadding(UiUtils.dpToPx(this, 24), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 24), UiUtils.dpToPx(this, 12));
        nextBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentStep < TOTAL_STEPS - 1) {
                    currentStep++;
                    renderStep();
                } else {
                    finishOnboarding();
                }
            }
        });
        UiUtils.attachPressAnimation(nextBtn);
        navRow.addView(nextBtn);
        rootLayout.addView(navRow);

        setContentView(rootLayout);
        loadAppsAsync();
        renderStep();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (currentStep == 4) {
            renderStep();
        }
    }

    private void loadAppsAsync() {
        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                PackageManager pm = getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
                final List<String[]> loaded = new ArrayList<>();
                String self = getPackageName();
                for (ResolveInfo ri : list) {
                    String pkg = ri.activityInfo.packageName;
                    if (!self.equals(pkg)) {
                        loaded.add(new String[]{ri.loadLabel(pm).toString(), pkg});
                    }
                }
                Collections.sort(loaded, new Comparator<String[]>() {
                    @Override
                    public int compare(String[] a, String[] b) {
                        return a[0].compareToIgnoreCase(b[0]);
                    }
                });
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        installedApps.clear();
                        installedApps.addAll(loaded);
                        if (currentStep == 2) renderStep();
                    }
                });
            }
        });
    }

    private void renderStep() {
        Theme.applyFromPrefs(this);
        rootLayout.setBackgroundColor(Theme.SOLID_BG);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Theme.SOLID_BG);
            getWindow().setNavigationBarColor(Theme.SOLID_BG);
        }

        stepBadge.setText("TAKTO // STEP " + (currentStep + 1) + " OF " + TOTAL_STEPS);
        stepBadge.setTextColor(Theme.ACCENT);
        backBtn.setVisibility(currentStep > 0 ? View.VISIBLE : View.INVISIBLE);
        skipBtn.setVisibility(currentStep == TOTAL_STEPS - 1 ? View.INVISIBLE : View.VISIBLE);
        nextBtn.setBackground(Theme.accentCard(this, Theme.RADIUS_PILL));
        nextBtn.setText(currentStep == TOTAL_STEPS - 1 ? "START LAUNCHER →" : "NEXT →");

        stepContainer.removeAllViews();
        contentScroll.scrollTo(0, 0);

        switch (currentStep) {
            case 0:
                renderWelcomeStep();
                break;
            case 1:
                renderThemeStep();
                break;
            case 2:
                renderDockPickerStep();
                break;
            case 3:
                renderIconStyleStep();
                break;
            case 4:
                renderPermissionsStep();
                break;
            default:
                renderFinishStep();
                break;
        }

        dotsContainer.removeAllViews();
        for (int i = 0; i < TOTAL_STEPS; i++) {
            View dot = new View(this);
            dot.setBackground(Theme.circle(i == currentStep ? Theme.ACCENT : Theme.PILL));
            int sz = UiUtils.dpToPx(this, i == currentStep ? 8 : 6);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
            lp.setMargins(UiUtils.dpToPx(this, 4), 0, UiUtils.dpToPx(this, 4), 0);
            dotsContainer.addView(dot, lp);
        }
    }

    private void renderWelcomeStep() {
        titleView.setText("Focus, Not Noise.");
        subtitleView.setText("A pure-Java, zero-telemetry Android launcher built around three focused planes and a swipe-up A–Z drawer.");

        addInfoCard("LEFT // METRO", "Weather & AQI, Military DTG + World Clock, Digital Wellbeing, Widgets, Timer & Termux Agent (agy / claude).");
        addInfoCard("CENTER // HOME", "Live Logseq/SQLite Thread stream at the top + bottom-anchored customizable drawers + 5-app Dock.");
        addInfoCard("RIGHT // CONVERSATIONS", "Unified messaging hub with All / Unread / Individual / Group filters and inline replies.");
        addInfoCard("SWIPE UP // ALL APPS", "Windows 11-style 5-column A–Z drawer with right-edge haptic scrubber and Jump-to grid.");
    }

    private void renderThemeStep() {
        titleView.setText("Choose Your Theme");
        subtitleView.setText("Pick a Linux / Omarchy palette and accent color. You can customize these anytime in Settings.");

        TextView accLbl = sectionLabel("ACCENT");
        stepContainer.addView(accLbl);

        LinearLayout swatchRow = new LinearLayout(this);
        swatchRow.setOrientation(LinearLayout.HORIZONTAL);
        swatchRow.setPadding(0, 0, 0, UiUtils.dpToPx(this, 14));
        int curAccent = TaktoPrefs.getAccentColor(this);
        for (final int color : TaktoPrefs.ACCENT_COLORS) {
            View dot = new View(this);
            dot.setBackground(Theme.circle(color));
            int sz = UiUtils.dpToPx(this, color == curAccent ? 38 : 30);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sz, sz);
            lp.setMargins(0, 0, UiUtils.dpToPx(this, 12), 0);
            dot.setLayoutParams(lp);
            dot.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    TaktoPrefs.setAccentColor(OnboardingActivity.this, color);
                    renderStep();
                }
            });
            swatchRow.addView(dot);
        }
        stepContainer.addView(swatchRow);

        addChoiceRow("System Wallpaper Background",
                TaktoPrefs.isWallpaperBgEnabled(this) ? "ON (Dimmed Wallpaper)" : "OFF (Solid Surface)",
                TaktoPrefs.isWallpaperBgEnabled(this),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaktoPrefs.setWallpaperBgEnabled(OnboardingActivity.this,
                                !TaktoPrefs.isWallpaperBgEnabled(OnboardingActivity.this));
                        renderStep();
                    }
                });

        stepContainer.addView(sectionLabel("PALETTE"));
        int curSurf = TaktoPrefs.getSurfaceThemeIndex(this);
        for (int i = 0; i < TaktoPrefs.SURFACE_NAMES.length; i++) {
            final int idx = i;
            addChoiceRow(TaktoPrefs.SURFACE_NAMES[i],
                    i == curSurf ? "Selected" : "Tap to apply",
                    i == curSurf,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            TaktoPrefs.setSurfaceThemeIndex(OnboardingActivity.this, idx);
                            TaktoPrefs.setAccentColor(OnboardingActivity.this, TaktoPrefs.SURFACE_ACCENTS[idx]);
                            renderStep();
                        }
                    });
        }
    }

    private void renderDockPickerStep() {
        List<TaktoPrefs.PinnedApp> pinned = TaktoPrefs.getPinnedApps(this);
        titleView.setText("Build Your Dock");
        subtitleView.setText("Tap up to 5 essential apps to pin at the bottom of your Home screen (" + pinned.size() + " / 5 selected).");

        if (installedApps.isEmpty()) {
            addInfoCard("Loading Apps...", "Scanning installed applications.");
            return;
        }
        for (final String[] app : installedApps) {
            boolean isPinned = TaktoPrefs.isPinned(this, app[1]);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(isPinned ? Theme.accentCard(this, Theme.RADIUS_CARD) : Theme.card(this));
            int p = UiUtils.dpToPx(this, 10);
            row.setPadding(p, p, p, p);
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rLp.setMargins(0, 0, 0, UiUtils.dpToPx(this, 6));
            row.setLayoutParams(rLp);

            ImageView iv = new ImageView(this);
            int sz = UiUtils.dpToPx(this, 28);
            iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            try {
                Drawable ic = getPackageManager().getApplicationIcon(app[1]);
                iv.setImageDrawable(ic);
            } catch (Exception ignored) {
            }
            row.addView(iv);

            TextView tv = new TextView(this);
            tv.setText(app[0]);
            tv.setTextSize(Theme.TEXT_SM);
            tv.setTypeface(TaktoFont.bold(this));
            tv.setTextColor(isPinned ? Theme.BLACK : Theme.WHITE);
            tv.setPadding(UiUtils.dpToPx(this, 12), 0, 0, 0);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView st = new TextView(this);
            st.setText(isPinned ? "PINNED ✓" : "PIN");
            st.setTextSize(Theme.TEXT_XS);
            st.setTypeface(TaktoFont.bold(this));
            st.setTextColor(isPinned ? Theme.BLACK : Theme.ACCENT);
            row.addView(st);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    TaktoPrefs.togglePinnedApp(OnboardingActivity.this, app[0], app[1]);
                    renderStep();
                }
            });
            stepContainer.addView(row);
        }
    }

    private void renderIconStyleStep() {
        titleView.setText("Icons & Style");
        subtitleView.setText("Keep icons monochrome for distraction-free focus, or apply any installed third-party icon pack.");

        final boolean mono = TaktoPrefs.isMonochromeIcons(this);
        addChoiceRow("Monochrome App Icons", mono ? "ON (Minimalist)" : "OFF (Full Color)", mono,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaktoPrefs.setMonochromeIcons(OnboardingActivity.this, !mono);
                        renderStep();
                    }
                });

        stepContainer.addView(sectionLabel("ICON PACKS"));
        String curPack = TaktoPrefs.getIconPack(this);
        addChoiceRow("System Default", curPack.isEmpty() ? "Active" : "Tap to reset", curPack.isEmpty(),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaktoPrefs.setIconPack(OnboardingActivity.this, "");
                        IconPackManager.invalidateCache();
                        renderStep();
                    }
                });

        List<IconPackManager.PackInfo> packs = IconPackManager.getInstalledIconPacks(this);
        for (final IconPackManager.PackInfo pack : packs) {
            boolean active = pack.packageName.equals(curPack);
            addChoiceRow(pack.label, pack.packageName, active, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    TaktoPrefs.setIconPack(OnboardingActivity.this, pack.packageName);
                    IconPackManager.invalidateCache();
                    renderStep();
                }
            });
        }
    }

    private void renderPermissionsStep() {
        titleView.setText("Permissions & Setup");
        subtitleView.setText("Grant optional Android permissions below. Live status updates automatically when you return.");

        boolean isHome = isDefaultHome();
        addChoiceRow("Default Home Launcher", isHome ? "ACTIVE ✓" : "Tap to set Takto as Home", isHome,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestDefaultHome();
                    }
                });

        boolean notifOk = TaktoNotificationService.isNotificationAccessEnabled(this);
        addChoiceRow("Notification Access", notifOk ? "GRANTED ✓" : "Required for Conversations & Badges", notifOk,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        safeStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    }
                });

        boolean usageOk = hasUsageAccess();
        addChoiceRow("Usage Stats Access", usageOk ? "GRANTED ✓" : "Required for Screen Time & Wellbeing", usageOk,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        safeStart(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                    }
                });

        boolean contactsOk = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        addChoiceRow("Contacts Access", contactsOk ? "GRANTED ✓" : "Shows starred contacts in Search", contactsOk,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, REQ_CONTACTS);
                    }
                });
    }

    private void renderFinishStep() {
        titleView.setText("You're Ready.");
        subtitleView.setText("Swipe left for Metro Tools, right for Conversations, and up for All Apps (A–Z). Type ? anytime for syntax help.");

        addInfoCard("Quick Syntax", "• j <note>  → Journal\n• t <task>  → TODO\n• $ <amt>   → Expense\n• agy / claude / > <cmd> → Terminal");
        addInfoCard("Zero Telemetry", "All notes, tasks, expenses, and conversations stay strictly on your device.");
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.bold(this));
        tv.setTextColor(Theme.ACCENT);
        tv.setPadding(0, UiUtils.dpToPx(this, 8), 0, UiUtils.dpToPx(this, 6));
        return tv;
    }

    private void addInfoCard(String title, String body) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.card(this));
        int p = UiUtils.dpToPx(this, 14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, UiUtils.dpToPx(this, 10));
        card.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(Theme.TEXT_SM);
        t.setTypeface(TaktoFont.bold(this));
        t.setTextColor(Theme.ACCENT);
        card.addView(t);

        TextView b = new TextView(this);
        b.setText(body);
        b.setTextSize(Theme.TEXT_SM);
        b.setTypeface(TaktoFont.regular(this));
        b.setTextColor(Theme.WHITE);
        b.setPadding(0, UiUtils.dpToPx(this, 4), 0, 0);
        card.addView(b);

        stepContainer.addView(card);
        AnimUtils.popIn(card, stepContainer.getChildCount() * 35L);
    }

    private void addChoiceRow(String title, String subtitle, boolean active, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(active ? Theme.accentCard(this, Theme.RADIUS_CARD) : Theme.card(this));
        int p = UiUtils.dpToPx(this, 14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, UiUtils.dpToPx(this, 8));
        card.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(Theme.TEXT_SM);
        t.setTypeface(TaktoFont.bold(this));
        t.setTextColor(active ? Theme.BLACK : Theme.WHITE);
        card.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(Theme.TEXT_XS);
        s.setTypeface(TaktoFont.regular(this));
        s.setTextColor(active ? Theme.BLACK : Theme.MUTED);
        s.setPadding(0, UiUtils.dpToPx(this, 2), 0, 0);
        card.addView(s);

        card.setOnClickListener(click);
        UiUtils.attachPressAnimation(card);
        stepContainer.addView(card);
    }

    private boolean isDefaultHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    return rm.isRoleHeld(RoleManager.ROLE_HOME);
                }
            }
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Exception e) {
            return false;
        }
    }

    private void requestDefaultHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_ROLE_HOME);
                    return;
                }
            }
            safeStart(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            safeStart(new Intent(Settings.ACTION_HOME_SETTINGS));
        }
    }

    private boolean hasUsageAccess() {
        try {
            AppOpsManager appOps = (AppOpsManager) getSystemService(Context.APP_OPS_SERVICE);
            if (appOps == null) return false;
            int mode = appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            return false;
        }
    }

    private void safeStart(Intent intent) {
        try {
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void finishOnboarding() {
        TaktoPrefs.setFirstRunDone(this, true);
        setResult(RESULT_OK);
        finish();
    }
}
