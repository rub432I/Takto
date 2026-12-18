package com.takto.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.ui.AppDrawerView;
import com.takto.launcher.ui.AppSheetView;
import com.takto.launcher.ui.BottomBarView;
import com.takto.launcher.ui.ConversationsView;
import com.takto.launcher.ui.FingerprintLockView;
import com.takto.launcher.ui.HomePageView;
import com.takto.launcher.ui.InternalThreadView;
import com.takto.launcher.ui.MetroDashboardView;
import com.takto.launcher.ui.OnboardingActivity;
import com.takto.launcher.ui.PillMenu;
import com.takto.launcher.ui.SearchOverlayView;
import com.takto.launcher.ui.SettingsActivity;
import com.takto.launcher.ui.TaktoPager;
import com.takto.launcher.ui.Theme;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.BiometricGate;
import com.takto.launcher.util.JournalStore;
import com.takto.launcher.util.LogseqSync;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.TermuxBridge;
import com.takto.launcher.util.UiUtils;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * MainActivity: Takto Launcher Root Activity
 * Orchestrates the 3-page TaktoPager, SAF tree document persistence,
 * and direct file storage dual-write engine.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_CODE_SAF = 4201;
    private static final int REQUEST_CODE_TERMUX_PERM = 4202;
    private static final int REQUEST_CODE_SETTINGS = 4203;
    private static final int REQUEST_CODE_ONBOARDING = 4204;
    private static final int REQUEST_PICK_APPWIDGET = 4205;
    private static final int REQUEST_CREATE_APPWIDGET = 4206;
    private static final int REQUEST_CODE_ROLE_HOME = 4207;
    private static final int APPWIDGET_HOST_ID = 1024;
    private String pendingTermuxCommand = null;
    private String appliedThemeSignature = "";
    private boolean needsDataRefresh = false;
    private boolean needsDrawerRefresh = false;
    private boolean needsNotifRefresh = true;

    private TaktoDbHelper dbHelper;
    private AppWidgetManager appWidgetManager;
    private AppWidgetHost appWidgetHost;
    private FrameLayout rootLayout;
    private TaktoPager pager;
    private MetroDashboardView metroView;
    private HomePageView homePageView;
    private InternalThreadView threadView;
    private AppDrawerView drawerView;
    private AppDrawerView azDrawerOverlay;
    private ConversationsView conversationsView;
    private SearchOverlayView searchOverlay;
    private AppSheetView appSheetView;
    private PillMenu pillMenu;
    private FingerprintLockView fingerprintOverlay;
    private BottomBarView bottomBar;
    private TextView defaultHomeBanner;
    private TextView storageWarningBanner;

    private int lastTopInset = 0;
    private int lastBottomBarPad = 0;
    private int currentPage = 1; // Default: Home

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.applyFromPrefs(this);

        dbHelper = TaktoDbHelper.getInstance(this);
        appWidgetManager = AppWidgetManager.getInstance(this);
        appWidgetHost = new AppWidgetHost(this, APPWIDGET_HOST_ID);

        rootLayout = new FrameLayout(this);
        applyThemeAndWallpaperWindow();

        LinearLayout contentVertical = new LinearLayout(this);
        contentVertical.setOrientation(LinearLayout.VERTICAL);
        contentVertical.setBackgroundColor(Color.BLACK);

        // 1. Storage Status / SAF Configuration Banner (shown only when unlinked)
        defaultHomeBanner = new TextView(this);
        defaultHomeBanner.setTextSize(11);
        defaultHomeBanner.setTypeface(TaktoFont.bold(this));
        defaultHomeBanner.setGravity(Gravity.CENTER);
        defaultHomeBanner.setPadding(UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 24), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 8));
        defaultHomeBanner.setText("SET TAKTO AS DEFAULT HOME LAUNCHER →");
        defaultHomeBanner.setBackgroundColor(Theme.CARD);
        defaultHomeBanner.setTextColor(Theme.ACCENT);
        defaultHomeBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestDefaultHomeRole();
            }
        });
        contentVertical.addView(defaultHomeBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        storageWarningBanner = new TextView(this);
        storageWarningBanner.setTextSize(11);
        storageWarningBanner.setTypeface(TaktoFont.bold(this));
        storageWarningBanner.setGravity(Gravity.CENTER);
        storageWarningBanner.setPadding(UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 24), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 8));
        storageWarningBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestSafDirectoryAccess();
            }
        });
        contentVertical.addView(storageWarningBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. Custom TaktoPager: [0: Metro Tools/Widgets] <-> [1: Home (Thread Top + Curated Drawers Bottom)] <-> [2: Conversations]
        pager = new TaktoPager(this);
        metroView = new MetroDashboardView(this);
        threadView = new InternalThreadView(this);
        drawerView = new AppDrawerView(this);
        drawerView.setFixedAzMode(false);
        homePageView = new HomePageView(this, threadView, drawerView);
        conversationsView = new ConversationsView(this);

        pager.addView(metroView);
        pager.addView(homePageView);
        pager.addView(conversationsView);

        contentVertical.addView(pager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        rootLayout.addView(contentVertical, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        azDrawerOverlay = new AppDrawerView(this);
        azDrawerOverlay.setFixedAzMode(true);
        azDrawerOverlay.setVisibility(View.GONE);
        rootLayout.addView(azDrawerOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        searchOverlay = new SearchOverlayView(this);
        rootLayout.addView(searchOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4. Bottom Universal Capture Bar
        bottomBar = new BottomBarView(this);
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bottomParams.gravity = Gravity.BOTTOM;
        rootLayout.addView(bottomBar, bottomParams);

        appSheetView = new AppSheetView(this);
        rootLayout.addView(appSheetView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        pillMenu = new PillMenu(this);
        rootLayout.addView(pillMenu, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        fingerprintOverlay = new FingerprintLockView(this);
        fingerprintOverlay.setBackground(Theme.card(this));
        int fpPad = UiUtils.dpToPx(this, 10);
        fingerprintOverlay.setPadding(fpPad, fpPad, fpPad, fpPad);
        fingerprintOverlay.setVisibility(View.GONE);
        int fpSize = UiUtils.dpToPx(this, 72);
        FrameLayout.LayoutParams fpLp = new FrameLayout.LayoutParams(fpSize, fpSize);
        fpLp.gravity = Gravity.CENTER;
        rootLayout.addView(fingerprintOverlay, fpLp);

        metroView.setClipToPadding(false);
        threadView.setClipToPadding(false);
        drawerView.setClipToPadding(false);
        azDrawerOverlay.setClipToPadding(false);
        conversationsView.setClipToPadding(false);
        rootLayout.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int topInset;
                int navInset;
                if (Build.VERSION.SDK_INT >= 30) {
                    topInset = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    navInset = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                } else {
                    topInset = insets.getSystemWindowInsetTop();
                    navInset = insets.getSystemWindowInsetBottom();
                }
                lastTopInset = topInset;
                contentVertical.setPadding(0, topInset, 0, 0);
                azDrawerOverlay.setPadding(0, topInset, 0, lastBottomBarPad);
                searchOverlay.setPadding(0, topInset, 0, lastBottomBarPad);
                appSheetView.setPadding(0, topInset, 0, navInset);
                pillMenu.setPadding(0, topInset, 0, navInset);
                bottomBar.setPadding(UiUtils.dpToPx(MainActivity.this, 16),
                        UiUtils.dpToPx(MainActivity.this, 10),
                        UiUtils.dpToPx(MainActivity.this, 16),
                        UiUtils.dpToPx(MainActivity.this, 14) + navInset);
                return insets;
            }
        });
        bottomBar.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                int barHeight = bottom - top;
                if (barHeight > 0) {
                    lastBottomBarPad = barHeight + UiUtils.dpToPx(MainActivity.this, 16);
                    metroView.setPadding(0, 0, 0, lastBottomBarPad);
                    homePageView.applyBottomInset(lastBottomBarPad);
                    azDrawerOverlay.setPadding(0, lastTopInset, 0, lastBottomBarPad);
                    searchOverlay.setPadding(0, lastTopInset, 0, lastBottomBarPad);
                    conversationsView.setPadding(0, 0, 0, lastBottomBarPad);
                }
            }
        });

        setContentView(rootLayout);

        wireEventListeners();

        pager.post(new Runnable() {
            @Override
            public void run() {
                pager.snapToPage(1, false);
                currentPage = 1;
            }
        });

        refreshAllViews();
        checkDefaultHomeStatus();
        checkStorageAccess();
        metroView.refreshWidgets(appWidgetManager, appWidgetHost);

        if (!TaktoPrefs.isFirstRunDone(this)) {
            startActivityForResult(new Intent(this, OnboardingActivity.class), REQUEST_CODE_ONBOARDING);
        }
    }

    private void applyThemeAndWallpaperWindow() {
        Theme.applyFromPrefs(this);
        String newSig = TaktoPrefs.getAccentColor(this) + ":"
                + TaktoPrefs.getSurfaceThemeIndex(this) + ":"
                + TaktoPrefs.isWallpaperBgEnabled(this);
        if (!appliedThemeSignature.isEmpty() && !appliedThemeSignature.equals(newSig)) {
            appliedThemeSignature = newSig;
            recreate();
            return;
        }
        appliedThemeSignature = newSig;
        boolean wp = TaktoPrefs.isWallpaperBgEnabled(this);
        if (wp) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().getDecorView().setBackgroundColor(Color.TRANSPARENT);
            if (rootLayout != null) rootLayout.setBackgroundColor(Theme.BG);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER);
            getWindow().getDecorView().setBackgroundColor(Theme.BG);
            if (rootLayout != null) rootLayout.setBackgroundColor(Theme.BG);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(wp ? Color.TRANSPARENT : Theme.BG);
            getWindow().setNavigationBarColor(wp ? Color.TRANSPARENT : Theme.BG);
        }
        if (metroView != null) {
            metroView.applyThemeSurface();
            metroView.refreshClockFormat();
        }
        if (drawerView != null) {
            drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
        }
        if (bottomBar != null) {
            bottomBar.refreshDock();
        }
        if (conversationsView != null) {
            conversationsView.refresh();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (appWidgetHost != null) {
            try {
                appWidgetHost.startListening();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        needsDataRefresh = true;
        needsDrawerRefresh = true;
        needsNotifRefresh = true;
        if (appWidgetHost != null) {
            try {
                appWidgetHost.stopListening();
            } catch (Exception ignored) {
            }
        }
    }

    private void checkDefaultHomeStatus() {
        if (defaultHomeBanner == null) return;
        boolean held = isDefaultHomeLauncher();
        defaultHomeBanner.setVisibility(held ? View.GONE : View.VISIBLE);
    }

    private boolean isDefaultHomeLauncher() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    return rm.isRoleHeld(RoleManager.ROLE_HOME);
                }
            }
            Intent homeIntent = new Intent(Intent.ACTION_MAIN);
            homeIntent.addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = getPackageManager().resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Exception e) {
            return false;
        }
    }

    private void requestDefaultHomeRole() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                RoleManager rm = getSystemService(RoleManager.class);
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_CODE_ROLE_HOME);
                    return;
                }
            }
            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
        } catch (Exception e) {
            try {
                startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
            } catch (Exception ignored) {
            }
        }
    }

    private void checkStorageAccess() {
        LogseqSync.StorageStatus status = LogseqSync.getStorageStatus(this);
        if (status == LogseqSync.StorageStatus.APP_PRIVATE_FALLBACK) {
            storageWarningBanner.setVisibility(View.VISIBLE);
            storageWarningBanner.setBackgroundColor(UiUtils.COLOR_YELLOW);
            storageWarningBanner.setTextColor(UiUtils.COLOR_BLACK);
            storageWarningBanner.setText("TAP TO CONNECT LOGSEQ FOLDER (SAF)");
        } else {
            storageWarningBanner.setVisibility(View.GONE);
        }
    }

    private void requestSafDirectoryAccess() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION |
                        Intent.FLAG_GRANT_WRITE_URI_PERMISSION |
                        Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQUEST_CODE_SAF);
        } catch (Exception e) {
            Toast.makeText(this, "SAF file picker not available: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_SAF && resultCode == RESULT_OK && data != null) {
            Uri treeUri = data.getData();
            if (treeUri != null) {
                try {
                    int takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    getContentResolver().takePersistableUriPermission(treeUri, takeFlags);
                    LogseqSync.setPersistedSafUri(this, treeUri);
                    Toast.makeText(this, "Logseq folder connected via SAF", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(this, "Failed taking persistable permission: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
                checkStorageAccess();
                syncFromLogseqAsync(false);
            }
        } else if (requestCode == REQUEST_CODE_ONBOARDING) {
            needsDataRefresh = true;
            needsDrawerRefresh = true;
            applyThemeAndWallpaperWindow();
            checkDefaultHomeStatus();
        } else if (requestCode == REQUEST_CODE_ROLE_HOME) {
            checkDefaultHomeStatus();
        } else if (requestCode == BiometricGate.REQUEST_CODE_KEYGUARD) {
            BiometricGate.handleKeyguardResult(resultCode);
        } else if (requestCode == REQUEST_CODE_SETTINGS) {
            needsDataRefresh = true;
            needsDrawerRefresh = true;
            needsNotifRefresh = true;
            applyThemeAndWallpaperWindow();
            if (resultCode == RESULT_OK && data != null) {
                handleSettingsAction(data.getStringExtra(SettingsActivity.EXTRA_ACTION));
            }
        } else if (requestCode == REQUEST_PICK_APPWIDGET && data != null) {
            int appWidgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (resultCode == RESULT_OK && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                AppWidgetProviderInfo info = appWidgetManager.getAppWidgetInfo(appWidgetId);
                if (info != null && info.configure != null) {
                    Intent cfgIntent = new Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
                    cfgIntent.setComponent(info.configure);
                    cfgIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
                    try {
                        startActivityForResult(cfgIntent, REQUEST_CREATE_APPWIDGET);
                    } catch (Exception e) {
                        addWidgetToMetro(appWidgetId);
                    }
                } else {
                    addWidgetToMetro(appWidgetId);
                }
            } else if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                appWidgetHost.deleteAppWidgetId(appWidgetId);
            }
        } else if (requestCode == REQUEST_CREATE_APPWIDGET && data != null) {
            int appWidgetId = data.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
            if (resultCode == RESULT_OK && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                addWidgetToMetro(appWidgetId);
            } else if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                appWidgetHost.deleteAppWidgetId(appWidgetId);
            }
        }
    }

    private void launchAddWidgetPicker() {
        try {
            int appWidgetId = appWidgetHost.allocateAppWidgetId();
            Intent pickIntent = new Intent(AppWidgetManager.ACTION_APPWIDGET_PICK);
            pickIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId);
            startActivityForResult(pickIntent, REQUEST_PICK_APPWIDGET);
        } catch (Exception e) {
            Toast.makeText(this, "Widget picker unavailable: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void addWidgetToMetro(int appWidgetId) {
        TaktoPrefs.addWidgetId(this, appWidgetId);
        metroView.refreshWidgets(appWidgetManager, appWidgetHost);
        smoothScrollToPage(0);
    }

    private void handleSettingsAction(String action) {
        if (action == null) return;
        if (SettingsActivity.ACTION_SYNC_LOGSEQ.equals(action)) {
            syncFromLogseqAsync(true);
        } else if (SettingsActivity.ACTION_CONNECT_SAF.equals(action)) {
            requestSafDirectoryAccess();
        } else if (SettingsActivity.ACTION_UNLINK_SAF.equals(action)) {
            Uri safUri = LogseqSync.getPersistedSafUri(this);
            if (safUri != null) {
                try {
                    int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                    getContentResolver().releasePersistableUriPermission(safUri, flags);
                } catch (Exception ignored) {
                }
            }
            LogseqSync.setPersistedSafUri(this, null);
            checkStorageAccess();
            Toast.makeText(this, "SAF folder unlinked", Toast.LENGTH_SHORT).show();
        } else if (SettingsActivity.ACTION_BACKUP.equals(action)) {
            performBackupAsync(TaktoDbHelper.getDefaultBackupDir(this));
        } else if (SettingsActivity.ACTION_RESTORE.equals(action)) {
            performRestoreAsync(TaktoDbHelper.getDefaultBackupDir(this));
        } else if (SettingsActivity.ACTION_EXPORT_CSV.equals(action)) {
            AppExecutors.getInstance().diskIO().execute(new Runnable() {
                @Override
                public void run() {
                    try {
                        final java.io.File out = dbHelper.exportToDefaultCsv(MainActivity.this);
                        AppExecutors.getInstance().mainThread().execute(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "Exported: " + out.getAbsolutePath(), Toast.LENGTH_LONG).show();
                            }
                        });
                    } catch (final Exception e) {
                        AppExecutors.getInstance().mainThread().execute(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "Export failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                }
            });
        } else if (SettingsActivity.ACTION_ADD_WIDGET.equals(action)) {
            launchAddWidgetPicker();
        } else if (SettingsActivity.ACTION_HIDDEN_APPS.equals(action)) {
            showHiddenAppsDialog();
        } else if (SettingsActivity.ACTION_METRO_TILES.equals(action)) {
            showMetroTilesDialog();
        } else if (SettingsActivity.ACTION_REPLAY_ONBOARDING.equals(action)) {
            startActivityForResult(new Intent(this, OnboardingActivity.class), REQUEST_CODE_ONBOARDING);
        } else if (SettingsActivity.ACTION_SHOW_HELP.equals(action)) {
            showSetupAndHelpDialog();
        } else if (SettingsActivity.ACTION_CLEAR_CONVERSATIONS.equals(action)) {
            AppExecutors.getInstance().diskIO().execute(new Runnable() {
                @Override
                public void run() {
                    dbHelper.clearAllConversations();
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            if (conversationsView != null) conversationsView.refresh();
                            Toast.makeText(MainActivity.this, "Cleared conversations history", Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            });
        }
    }

    private void smoothScrollToPage(int page) {
        currentPage = page;
        pager.snapToPage(page, true);
    }

    private void wireEventListeners() {
        pager.setOnPageChangeListener(new TaktoPager.OnPageChangeListener() {
            @Override
            public void onPageSelected(int pageIndex) {
                currentPage = pageIndex;
            }
        });

        pager.setOnSwipeDownListener(new TaktoPager.OnSwipeDownListener() {
            @Override
            public void onSwipeDown() {
                expandNotificationShade();
            }
        });

        pager.setOnSwipeUpListener(new TaktoPager.OnSwipeUpListener() {
            @Override
            public void onSwipeUp() {
                if (currentPage == 1 && azDrawerOverlay != null) {
                    openAzDrawerOverlay();
                }
            }
        });

        metroView.setOnTaskActionListener(new MetroDashboardView.OnTaskActionListener() {
            @Override
            public void onTaskToggled(final long taskId, final String content, final boolean isDone) {
                handleTaskToggle(taskId, content, isDone);
            }

            @Override
            public void onTaskEdited(final long taskId, final String oldContent, final String newContent) {
                handleEntryEdit(taskId, "task", oldContent, newContent);
            }

            @Override
            public void onTaskDeleted(final long taskId, final String content) {
                handleEntryDelete(taskId, "task", content);
            }
        });

        metroView.setOnTerminalAgentListener(new MetroDashboardView.OnTerminalAgentListener() {
            @Override
            public void onLaunchAgentInTermux(String rawCommand) {
                dispatchTermuxCommand(rawCommand);
            }
        });

        metroView.setOnWidgetActionListener(new MetroDashboardView.OnWidgetActionListener() {
            @Override
            public void onRequestAddWidget() {
                launchAddWidgetPicker();
            }

            @Override
            public void onRemoveWidget(int appWidgetId) {
                if (appWidgetHost != null) {
                    appWidgetHost.deleteAppWidgetId(appWidgetId);
                }
                TaktoPrefs.removeWidgetId(MainActivity.this, appWidgetId);
                metroView.refreshWidgets(appWidgetManager, appWidgetHost);
            }
        });

        threadView.setOnThreadActionListener(new InternalThreadView.OnThreadActionListener() {
            @Override
            public void onTaskToggled(final long taskId, final String content, final boolean isDone) {
                handleTaskToggle(taskId, content, isDone);
            }

            @Override
            public void onEntryEdited(final long entryId, final String type, final String oldContent, final String newContent) {
                handleEntryEdit(entryId, type, oldContent, newContent);
            }

            @Override
            public void onEntryDeleted(final long entryId, final String type, final String content) {
                handleEntryDelete(entryId, type, content);
            }

            @Override
            public void onDateChanged(LocalDate newDate) {
                syncFromLogseqAsync(LogseqSync.formatJournalFileName(newDate), false);
            }

            @Override
            public void onCloseStream() {
                if (threadView != null) threadView.setVisibility(View.GONE);
            }
        });

        drawerView.setOnAppPinChangeListener(new AppDrawerView.OnAppPinChangeListener() {
            @Override
            public void onPinnedAppsChanged() {
                metroView.refreshQuickLaunch();
                if (bottomBar != null) bottomBar.refreshDock();
            }
        });

        drawerView.setOnAppLaunchedListener(new AppDrawerView.OnAppLaunchedListener() {
            @Override
            public void onAppLaunched(final AppDrawerView.AppEntry app) {
                launchPackageGated(app.packageName, app.label, app.category);
            }
        });

        drawerView.setOnAppLongPressListener(new AppDrawerView.OnAppLongPressListener() {
            @Override
            public void onAppLongPressed(final AppDrawerView.AppEntry app) {
                showRatioPillMenuForApp(app);
            }
        });

        AppDrawerView.OnDrawerNavListener navListener = new AppDrawerView.OnDrawerNavListener() {
            @Override
            public void onOpenAzDrawer() {
                openAzDrawerOverlay();
            }

            @Override
            public void onCloseAzDrawer() {
                closeAzDrawerOverlay();
            }

            @Override
            public void onOpenStream() {
            }
        };
        drawerView.setOnDrawerNavListener(navListener);
        azDrawerOverlay.setOnDrawerNavListener(navListener);
        azDrawerOverlay.setOnAppLaunchedListener(new AppDrawerView.OnAppLaunchedListener() {
            @Override
            public void onAppLaunched(AppDrawerView.AppEntry app) {
                launchPackageGated(app.packageName, app.label, app.category);
            }
        });
        azDrawerOverlay.setOnAppLongPressListener(new AppDrawerView.OnAppLongPressListener() {
            @Override
            public void onAppLongPressed(AppDrawerView.AppEntry app) {
                showRatioPillMenuForApp(app);
            }
        });
        azDrawerOverlay.setOnAppPinChangeListener(new AppDrawerView.OnAppPinChangeListener() {
            @Override
            public void onPinnedAppsChanged() {
                metroView.refreshQuickLaunch();
                if (bottomBar != null) bottomBar.refreshDock();
            }
        });

        searchOverlay.setOnSearchActionListener(new SearchOverlayView.OnSearchActionListener() {
            @Override
            public void onOpenApp(String packageName) {
                launchPackageGated(packageName, packageName, null);
            }

            @Override
            public void onSelectQuery(String query) {
                if (bottomBar != null) bottomBar.setInputText(query);
                searchOverlay.updateQuery(query, dbHelper, drawerView.getMatchingApps(query));
            }

            @Override
            public void onClose() {
                searchOverlay.setVisibility(View.GONE);
                if (bottomBar != null) bottomBar.clearFocusAndKeyboard();
            }
        });

        appSheetView.setOnAppSheetActionListener(new AppSheetView.OnAppSheetActionListener() {
            @Override
            public void onAppStateChanged() {
                drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
                conversationsView.refresh();
                bottomBar.refreshDock();
            }

            @Override
            public void onClose() {
                setWindowBlur(false);
            }
        });

        bottomBar.setOnBottomActionListener(new BottomBarView.OnBottomActionListener() {
            @Override
            public void onCaptureEntry(final String type, final String content) {
                AppExecutors.getInstance().diskIO().execute(new Runnable() {
                    @Override
                    public void run() {
                        String status = "task".equalsIgnoreCase(type) ? "todo" : "logged";
                        TaktoDbHelper.Entry entry = dbHelper.insertEntry(type, content, status);
                        boolean fileOk = appendEntryToStorage(entry);
                        if (fileOk) {
                            dbHelper.markEntrySynced(entry.id);
                        }

                        final boolean success = fileOk;
                        AppExecutors.getInstance().mainThread().execute(new Runnable() {
                            @Override
                            public void run() {
                                triggerHaptic();
                                refreshAllViews();
                                if (!success) {
                                    Toast.makeText(MainActivity.this, "Warning: SQLite saved, Logseq write failed", Toast.LENGTH_SHORT).show();
                                }
                                if (currentPage == 2) {
                                    smoothScrollToPage(1);
                                }
                            }
                        });
                    }
                });
            }

            @Override
            public void onFilterApps(String query) {
                if (currentPage == 2 && conversationsView != null) {
                    conversationsView.filter(query);
                    return;
                }
                drawerView.filter(query);
                if (azDrawerOverlay != null && azDrawerOverlay.getVisibility() == View.VISIBLE) {
                    azDrawerOverlay.filter(query);
                }
                if (searchOverlay != null && searchOverlay.getVisibility() == View.VISIBLE) {
                    searchOverlay.updateQuery(query, dbHelper, drawerView.getMatchingApps(query));
                }
                if (TaktoPrefs.isAutoLaunchSingleMatch(MainActivity.this)
                        && query != null && !query.trim().isEmpty()
                        && drawerView.getMatchingAppsCount() == 1) {
                    AppDrawerView.AppEntry match = drawerView.getTopMatch();
                    if (match != null) {
                        TaktoPrefs.addRecentSearchQuery(MainActivity.this, query.trim());
                        launchPackageGated(match.packageName, match.label, null);
                        bottomBar.clearInput();
                        drawerView.filter("");
                    }
                }
            }

            @Override
            public void onLaunchTopMatch() {
                String q = bottomBar != null ? bottomBar.getInputText().trim() : "";
                AppDrawerView.AppEntry top = drawerView.getTopMatch();
                if (top != null) {
                    if (!q.isEmpty()) TaktoPrefs.addRecentSearchQuery(MainActivity.this, q);
                    launchPackageGated(top.packageName, top.label, null);
                    if (bottomBar != null) bottomBar.clearInput();
                    drawerView.filter("");
                } else if (!q.isEmpty() && searchOverlay != null) {
                    searchOverlay.launchCurrentWebSearch();
                }
            }

            @Override
            public void onOpenSettings() {
                showSettingsDialog();
            }

            @Override
            public void onRunTerminalCommand(String command) {
                if (currentPage != 0) {
                    smoothScrollToPage(0);
                }
                metroView.executeTerminalCommand(command);
            }

            @Override
            public void onOpenHelp() {
                showSetupAndHelpDialog();
            }

            @Override
            public void onSearchFocusChanged(boolean hasFocus) {
                if (searchOverlay == null) return;
                if (hasFocus && currentPage == 1) {
                    String q = bottomBar != null ? bottomBar.getInputText() : "";
                    searchOverlay.updateQuery(q, dbHelper, drawerView.getMatchingApps(q));
                    searchOverlay.setVisibility(View.VISIBLE);
                }
            }

            @Override
            public void onSwipeUpFromBar() {
                if (currentPage == 1) {
                    openAzDrawerOverlay();
                }
            }
        });

        TaktoNotificationService.setOnNotificationsChangedListener(new TaktoNotificationService.OnNotificationsChangedListener() {
            @Override
            public void onNotificationsChanged() {
                if (metroView != null) metroView.refreshNotifications();
                if (drawerView != null) drawerView.refreshFromPrefs();
                if (conversationsView != null) conversationsView.refresh();
                if (bottomBar != null) bottomBar.refreshDock();
            }
        });
    }

    private void handleTaskToggle(final long taskId, final String content, final boolean isDone) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                TaktoDbHelper.Entry entry = dbHelper.getEntry(taskId);
                dbHelper.toggleTaskStatus(taskId, isDone);

                if (entry != null && entry.logseqFile != null) {
                    JournalStore.forContext(MainActivity.this)
                            .updateTaskStatus(entry.logseqFile, entry.logseqId, content, isDone);
                }

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        triggerHaptic();
                        refreshAllViews();
                    }
                });
            }
        });
    }

    private void handleEntryEdit(final long entryId, final String type, final String oldContent, final String newContent) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                TaktoDbHelper.Entry entry = dbHelper.getEntry(entryId);
                dbHelper.updateEntryContent(entryId, type, newContent);

                if (entry != null && entry.logseqFile != null) {
                    JournalStore.forContext(MainActivity.this).updateContent(
                            entry.logseqFile, entry.type, entry.logseqId,
                            oldContent, newContent, entry.status, entry.timestamp);
                }

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        triggerHaptic();
                        refreshAllViews();
                    }
                });
            }
        });
    }

    private void handleEntryDelete(final long entryId, final String type, final String content) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                TaktoDbHelper.Entry entry = dbHelper.getEntry(entryId);
                dbHelper.deleteEntry(entryId);

                if (entry != null && entry.logseqFile != null) {
                    JournalStore.forContext(MainActivity.this)
                            .delete(entry.logseqFile, entry.logseqId, content);
                }

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        triggerHaptic();
                        refreshAllViews();
                    }
                });
            }
        });
    }

    private void showSettingsDialog() {
        startActivityForResult(new Intent(this, SettingsActivity.class), REQUEST_CODE_SETTINGS);
    }

    @SuppressWarnings("unused")
    private void showLegacySettingsDialog() {
        final Uri safUri = LogseqSync.getPersistedSafUri(this);
        LogseqSync.StorageStatus status = LogseqSync.getStorageStatus(this);
        String storageLabel = status == LogseqSync.StorageStatus.SAF_CONFIGURED
                ? "SAF Folder Linked"
                : (status == LogseqSync.StorageStatus.DIRECT_SHARED_WRITABLE ? "Direct Shared Storage" : "App-Private Fallback");

        int hiddenCount = TaktoPrefs.getHiddenApps(this).size();
        String notifStatus = TaktoNotificationService.isNotificationAccessEnabled(this) ? "ON" : "OFF";
        String autoLaunchStatus = TaktoPrefs.isAutoLaunchSingleMatch(this) ? "ON" : "OFF";
        String[] items = safUri != null
                ? new String[]{
                        "Sync Logseq Journal Now",
                        "Clock Format: " + TaktoPrefs.getClockModeLabel(this),
                        "Metro Tiles",
                        "Auto-Launch Single Match: " + autoLaunchStatus,
                        "Notification Access: " + notifStatus,
                        "Hidden Apps (" + hiddenCount + ")",
                        "Backup & Restore",
                        "Setup & Help (?)",
                        "Change Logseq Folder (SAF)",
                        "Unlink Logseq SAF Folder"
                }
                : new String[]{
                        "Sync Logseq Journal Now",
                        "Clock Format: " + TaktoPrefs.getClockModeLabel(this),
                        "Metro Tiles",
                        "Auto-Launch Single Match: " + autoLaunchStatus,
                        "Notification Access: " + notifStatus,
                        "Hidden Apps (" + hiddenCount + ")",
                        "Backup & Restore",
                        "Setup & Help (?)",
                        "Connect Logseq Folder (SAF)"
                };

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("TAKTO SETTINGS // " + storageLabel)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            syncFromLogseqAsync(true);
                        } else if (which == 1) {
                            showClockModeDialog();
                        } else if (which == 2) {
                            showMetroTilesDialog();
                        } else if (which == 3) {
                            boolean next = !TaktoPrefs.isAutoLaunchSingleMatch(MainActivity.this);
                            TaktoPrefs.setAutoLaunchSingleMatch(MainActivity.this, next);
                            Toast.makeText(MainActivity.this,
                                    "Auto-Launch Single Match: " + (next ? "ON" : "OFF"),
                                    Toast.LENGTH_SHORT).show();
                        } else if (which == 4) {
                            try {
                                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                            } catch (Exception ignored) {
                            }
                        } else if (which == 5) {
                            showHiddenAppsDialog();
                        } else if (which == 6) {
                            showBackupRestoreDialog();
                        } else if (which == 7) {
                            showSetupAndHelpDialog();
                        } else if (which == 8) {
                            requestSafDirectoryAccess();
                        } else if (which == 9 && safUri != null) {
                            try {
                                int flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                                getContentResolver().releasePersistableUriPermission(safUri, flags);
                            } catch (Exception ignored) {
                            }
                            LogseqSync.setPersistedSafUri(MainActivity.this, null);
                            checkStorageAccess();
                            Toast.makeText(MainActivity.this, "SAF folder unlinked", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showSetupAndHelpDialog() {
        String safState = LogseqSync.getStorageStatus(this) == LogseqSync.StorageStatus.SAF_CONFIGURED ? "OK" : "OPTIONAL";
        String notifState = TaktoNotificationService.isNotificationAccessEnabled(this) ? "OK" : "OFF";
        String termuxState = TermuxBridge.isTermuxInstalled(this)
                ? (TermuxBridge.hasRunCommandPermission(this) ? "OK" : "NEEDS PERM")
                : "NOT INSTALLED";

        String msg = "PERMISSIONS & INTEGRATIONS\n"
                + "• Logseq SAF Folder: " + safState + "\n"
                + "• Notification Access: " + notifState + "\n"
                + "• Termux Agent Bridge: " + termuxState + "\n\n"
                + "UNIVERSAL BAR SYNTAX\n"
                + "• j <note>      Log journal note\n"
                + "• t <task>      Add TODO task\n"
                + "• $ <amt> #tag  Log expense\n"
                + "• 25 * 40       Offline calculator\n"
                + "• agy [prompt]  Launch Antigravity CLI\n"
                + "• claude [msg]  Launch Claude Code\n"
                + "• > <cmd>       Run local shell command\n"
                + "• ? or help     Show this guide\n\n"
                + "GESTURES\n"
                + "• Swipe left/right: Metro ↔ Thread ↔ Apps\n"
                + "• Swipe down (at top): Notification shade\n"
                + "• Long-press app: Pin, Hide, Category, Shortcuts";

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("TAKTO // SETUP & CHEAT SHEET")
                .setMessage(msg)
                .setPositiveButton("Set Default Home", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNeutralButton("Notification Access", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Done", null)
                .show();
    }

    private void showBackupRestoreDialog() {
        final File backupDir = TaktoDbHelper.getDefaultBackupDir(this);
        String[] options = new String[]{
                "Backup DB & Settings Now",
                "Restore from TaktoBackup"
        };
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Backup // " + backupDir.getName())
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            performBackupAsync(backupDir);
                        } else if (which == 1) {
                            performRestoreAsync(backupDir);
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void performBackupAsync(final File backupDir) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File prefsFile = new File(backupDir, "takto_prefs.json");
                    String json = TaktoPrefs.exportAllToJson(MainActivity.this);
                    try (BufferedWriter bw = new BufferedWriter(new FileWriter(prefsFile, false))) {
                        bw.write(json);
                    }
                    File dbFile = new File(backupDir, "takto.db");
                    dbHelper.backupDatabaseToFile(MainActivity.this, dbFile);
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MainActivity.this, "Backed up to " + backupDir.getAbsolutePath(), Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Exception e) {
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MainActivity.this, "Backup failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private void performRestoreAsync(final File backupDir) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File prefsFile = new File(backupDir, "takto_prefs.json");
                    int restoredKeys = 0;
                    if (prefsFile.exists()) {
                        StringBuilder sb = new StringBuilder();
                        try (BufferedReader br = new BufferedReader(new FileReader(prefsFile))) {
                            String line;
                            while ((line = br.readLine()) != null) {
                                sb.append(line).append('\n');
                            }
                        }
                        restoredKeys = TaktoPrefs.importAllFromJson(MainActivity.this, sb.toString());
                    }
                    File dbFile = new File(backupDir, "takto.db");
                    boolean dbRestored = dbHelper.restoreDatabaseFromFile(MainActivity.this, dbFile);
                    final int finalKeys = restoredKeys;
                    final boolean finalDb = dbRestored;
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            metroView.refreshClockFormat();
                            metroView.applyTileVisibility();
                            metroView.refreshQuickLaunch();
                            drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
                            refreshAllViews();
                            Toast.makeText(MainActivity.this,
                                    "Restored " + finalKeys + " prefs" + (finalDb ? " + DB" : ""),
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Exception e) {
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MainActivity.this, "Restore failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private void dispatchTermuxCommand(String rawCommand) {
        if (!TermuxBridge.isTermuxInstalled(this)) {
            Toast.makeText(this, "Termux is not installed", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!TermuxBridge.hasRunCommandPermission(this)) {
            pendingTermuxCommand = rawCommand;
            TermuxBridge.requestRunCommandPermission(this, REQUEST_CODE_TERMUX_PERM);
            return;
        }
        String shellCmd = TermuxBridge.buildAgentCommand(rawCommand);
        boolean ok = TermuxBridge.launchInTermux(this, shellCmd, false);
        if (!ok) {
            Toast.makeText(this, "Enable allow-external-apps=true in Termux; opening Termux", Toast.LENGTH_LONG).show();
            TermuxBridge.openTermuxApp(this);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CODE_TERMUX_PERM) {
            String cmd = pendingTermuxCommand;
            pendingTermuxCommand = null;
            if (cmd != null && TermuxBridge.hasRunCommandPermission(this)) {
                dispatchTermuxCommand(cmd);
            } else if (cmd != null) {
                Toast.makeText(this, "Termux RUN_COMMAND permission denied; opening Termux", Toast.LENGTH_SHORT).show();
                TermuxBridge.openTermuxApp(this);
            }
        }
    }

    private void expandNotificationShade() {
        try {
            Object sbService = getSystemService("statusbar");
            if (sbService != null) {
                Class<?> sbManager = Class.forName("android.app.StatusBarManager");
                sbManager.getMethod("expandNotificationsPanel").invoke(sbService);
            }
        } catch (Exception ignored) {
        }
    }

    private void showMetroTilesDialog() {
        final String[] keys = new String[]{
                TaktoPrefs.TILE_DEVICE,
                TaktoPrefs.TILE_WELLBEING,
                TaktoPrefs.TILE_NOTIFICATIONS,
                TaktoPrefs.TILE_QUICK_LAUNCH,
                TaktoPrefs.TILE_TERMINAL,
                TaktoPrefs.TILE_TASKS,
                TaktoPrefs.TILE_TIMER,
                TaktoPrefs.TILE_CONVERTER
        };
        final String[] labels = new String[]{
                "Device Status & Torch",
                "Digital Wellbeing",
                "Notifications",
                "Quick Launch",
                "Terminal & Agent",
                "Tasks",
                "Focus Timer",
                "Unit Converter"
        };
        final boolean[] checked = new boolean[keys.length];
        for (int i = 0; i < keys.length; i++) {
            checked[i] = TaktoPrefs.isTileVisible(this, keys[i]);
        }

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Metro Dashboard Tiles")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        TaktoPrefs.setTileVisible(MainActivity.this, keys[which], isChecked);
                        metroView.applyTileVisibility();
                    }
                })
                .setNegativeButton("Done", null)
                .show();
    }

    private void showHiddenAppsDialog() {
        Set<String> hidden = TaktoPrefs.getHiddenApps(this);
        if (hidden.isEmpty()) {
            Toast.makeText(this, "No hidden apps", Toast.LENGTH_SHORT).show();
            return;
        }
        final List<String> pkgs = new ArrayList<>(hidden);
        Collections.sort(pkgs);
        final PackageManager pm = getPackageManager();
        final String[] labels = new String[pkgs.size()];
        for (int i = 0; i < pkgs.size(); i++) {
            String pkg = pkgs.get(i);
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                labels[i] = pm.getApplicationLabel(ai).toString() + " (" + pkg + ")";
            } catch (Exception e) {
                labels[i] = pkg;
            }
        }

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Hidden Apps (Tap to Unhide)")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String pkg = pkgs.get(which);
                        TaktoPrefs.setAppHidden(MainActivity.this, pkg, false);
                        drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
                        Toast.makeText(MainActivity.this, "Restored " + labels[which], Toast.LENGTH_SHORT).show();
                    }
                })
                .setPositiveButton("Unhide All", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.clearHiddenApps(MainActivity.this);
                        drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
                        Toast.makeText(MainActivity.this, "All hidden apps restored", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showClockModeDialog() {
        final String[] labels = new String[]{"System default", "12-hour", "24-hour", "Military DTG (with seconds)"};
        final String[] modes = new String[]{TaktoPrefs.CLOCK_SYSTEM, TaktoPrefs.CLOCK_12H, TaktoPrefs.CLOCK_24H, TaktoPrefs.CLOCK_DTG};
        String current = TaktoPrefs.getClockMode(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(current)) {
                checked = i;
                break;
            }
        }

        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Clock Format")
                .setSingleChoiceItems(labels, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setClockMode(MainActivity.this, modes[which]);
                        metroView.refreshClockFormat();
                        dialog.dismiss();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private boolean appendEntryToStorage(TaktoDbHelper.Entry entry) {
        if (entry == null || entry.logseqFile == null) {
            return false;
        }
        return JournalStore.forContext(this).append(
                entry.logseqFile, entry.type, entry.content, entry.status, entry.timestamp, entry.logseqId);
    }

    private int retryPendingSyncs() {
        List<TaktoDbHelper.Entry> pending = dbHelper.getPendingSyncEntries();
        int retried = 0;
        for (TaktoDbHelper.Entry entry : pending) {
            if (appendEntryToStorage(entry)) {
                dbHelper.markEntrySynced(entry.id);
                retried++;
            }
        }
        return retried;
    }

    private void syncFromLogseqAsync(final boolean showFeedback) {
        syncFromLogseqAsync(LogseqSync.getTodayJournalFileName(), showFeedback);
    }

    private void syncFromLogseqAsync(final String journalFileName, final boolean showFeedback) {
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                final int pushed = retryPendingSyncs();

                String targetFileName = journalFileName != null ? journalFileName : LogseqSync.getTodayJournalFileName();
                List<String> lines = JournalStore.forContext(MainActivity.this).readLines(targetFileName);

                if (lines.isEmpty()) {
                    if (showFeedback) {
                        AppExecutors.getInstance().mainThread().execute(new Runnable() {
                            @Override
                            public void run() {
                                Toast.makeText(MainActivity.this, "No Logseq journal found for today", Toast.LENGTH_SHORT).show();
                            }
                        });
                    }
                    return;
                }

                List<LogseqSync.ParsedEntry> parsed = LogseqSync.parseJournalLines(targetFileName, lines);
                final int changes = dbHelper.reconcileFromLogseq(targetFileName, parsed);
                if (changes > 0 || showFeedback) {
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            if (changes > 0) {
                                refreshAllViews();
                            }
                            if (showFeedback) {
                                String msg;
                                if (pushed > 0 || changes > 0) {
                                    msg = "Synced (" + pushed + " pushed, " + changes + " pulled)";
                                } else {
                                    msg = "Logseq journal already up to date";
                                }
                                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                }
            }
        });
    }

    private void refreshAllViews() {
        metroView.refreshData(dbHelper);
        threadView.refreshData(dbHelper);
    }

    private void triggerHaptic() {
        try {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null && v.hasVibrator()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    v.vibrate(VibrationEffect.createOneShot(20, VibrationEffect.DEFAULT_AMPLITUDE));
                } else {
                    v.vibrate(20);
                }
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (needsDataRefresh) {
            needsDataRefresh = false;
            refreshAllViews();
            checkStorageAccess();
            syncFromLogseqAsync(false);
        }
        if (needsNotifRefresh) {
            needsNotifRefresh = false;
            if (metroView != null) {
                metroView.refreshNotifications();
            }
            if (conversationsView != null) {
                conversationsView.refresh();
            }
        }
        if (needsDrawerRefresh) {
            needsDrawerRefresh = false;
            if (drawerView != null) {
                drawerView.refreshFromPrefs();
            }
            if (azDrawerOverlay != null) {
                azDrawerOverlay.refreshFromPrefs();
            }
            if (bottomBar != null) {
                bottomBar.refreshDock();
            }
        }
    }

    private void openAzDrawerOverlay() {
        if (azDrawerOverlay != null) {
            azDrawerOverlay.setVisibility(View.VISIBLE);
        }
        if (pager != null) {
            pager.setVisibility(View.GONE);
        }
    }

    private void closeAzDrawerOverlay() {
        if (azDrawerOverlay != null) {
            azDrawerOverlay.setVisibility(View.GONE);
        }
        if (pager != null) {
            pager.setVisibility(View.VISIBLE);
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        boolean azOpen = azDrawerOverlay != null && azDrawerOverlay.getVisibility() == View.VISIBLE;
        boolean searchOpen = searchOverlay != null && searchOverlay.getVisibility() == View.VISIBLE;
        boolean pillOpen = pillMenu != null && pillMenu.getVisibility() == View.VISIBLE;
        boolean sheetOpen = appSheetView != null && appSheetView.getVisibility() == View.VISIBLE;
        boolean hasInput = bottomBar != null && bottomBar.hasInput();
        if (!azOpen && !searchOpen && !pillOpen && !sheetOpen && !hasInput && currentPage == 1) {
            return;
        }
        if (azOpen) closeAzDrawerOverlay();
        if (searchOpen) searchOverlay.setVisibility(View.GONE);
        if (pillOpen) pillMenu.dismiss();
        if (sheetOpen) {
            appSheetView.setVisibility(View.GONE);
            setWindowBlur(false);
        }
        if (hasInput) {
            bottomBar.clearInput();
            if (drawerView != null) {
                drawerView.filter("");
            }
        }
        if (pager != null && currentPage != 1) {
            smoothScrollToPage(1);
        }
    }

    private void setWindowBlur(boolean enabled) {
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                getWindow().setBackgroundBlurRadius(enabled ? 32 : 0);
            } catch (Exception ignored) {
            }
        }
    }

    private void launchPackageGated(final String pkg, final String label, final String category) {
        if (BiometricGate.isLocked(this, pkg, category)) {
            BiometricGate.authenticate(this, pkg, "Unlock " + label, new BiometricGate.GateCallback() {
                @Override
                public void onUnlocked() {
                    if (fingerprintOverlay != null) {
                        fingerprintOverlay.setVisibility(View.VISIBLE);
                        fingerprintOverlay.playUnlock(new Runnable() {
                            @Override
                            public void run() {
                                fingerprintOverlay.setVisibility(View.GONE);
                                checkUsageGoalAndStart(pkg, label);
                            }
                        });
                    } else {
                        checkUsageGoalAndStart(pkg, label);
                    }
                }

                @Override
                public void onFailed() {
                    Toast.makeText(MainActivity.this, "Authentication required", Toast.LENGTH_SHORT).show();
                }
            });
        } else {
            checkUsageGoalAndStart(pkg, label);
        }
    }

    private void checkUsageGoalAndStart(final String pkg, final String label) {
        final int goalMins = TaktoPrefs.getUsageGoalMinutes(this, pkg);
        if (goalMins > 0) {
            Long usedObj = AppDrawerView.queryTodayUsageMinutes(this).get(pkg);
            long used = usedObj != null ? usedObj : 0L;
            if (used >= goalMins) {
                final AlertDialog dlg = new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                        .setTitle("Usage Goal Reached")
                        .setMessage(label + " has reached your " + goalMins + " min/day limit (" + used + " min used today).")
                        .setPositiveButton("Open anyway", new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                startAppPackage(pkg);
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
                final android.widget.Button okBtn = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
                if (okBtn != null) {
                    okBtn.setEnabled(false);
                    okBtn.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (dlg.isShowing()) okBtn.setEnabled(true);
                        }
                    }, 2000L);
                }
                return;
            }
        }
        startAppPackage(pkg);
    }

    private void startAppPackage(String pkg) {
        Intent intent = getPackageManager().getLaunchIntentForPackage(pkg);
        if (intent != null) {
            startActivity(intent);
            bottomBar.clearInput();
            drawerView.filter("");
            closeAzDrawerOverlay();
            if (searchOverlay != null) searchOverlay.setVisibility(View.GONE);
        }
    }

    private void showRatioPillMenuForApp(final AppDrawerView.AppEntry app) {
        List<PillMenu.ActionItem> items = new ArrayList<>();
        final boolean isPinned = TaktoPrefs.isPinned(this, app.packageName);
        items.add(new PillMenu.ActionItem(isPinned ? "Undock" : "Dock", true, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                TaktoPrefs.togglePinnedApp(MainActivity.this, app.label, app.packageName);
                bottomBar.refreshDock();
                drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
            }
        }));
        items.add(new PillMenu.ActionItem("App dashboard", false, new Runnable() {
            @Override
            public void run() {
                items.add(new PillMenu.ActionItem("Uninstall", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                Intent i = new Intent(Intent.ACTION_DELETE);
                i.setData(Uri.parse("package:" + app.packageName));
                startActivity(i);
            }
        }));
        setWindowBlur(true);
                appSheetView.showForApp(app.packageName, app.label);
            }
        }));
        items.add(new PillMenu.ActionItem("Usage goal", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                showUsageGoalDialog(app);
            }
        }));
        final boolean locked = TaktoPrefs.isPackageLocked(this, app.packageName);
        items.add(new PillMenu.ActionItem(locked ? "Unlock" : "Lock", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                TaktoPrefs.setPackageLocked(MainActivity.this, app.packageName, !locked);
                drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
                conversationsView.refresh();
                Toast.makeText(MainActivity.this, (!locked ? "Locked " : "Unlocked ") + app.label, Toast.LENGTH_SHORT).show();
            }
        }));
        items.add(new PillMenu.ActionItem("Hide", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                TaktoPrefs.setAppHidden(MainActivity.this, app.packageName, true);
                drawerView.refreshFromPrefs();
            if (azDrawerOverlay != null) azDrawerOverlay.refreshFromPrefs();
            }
        }));
        items.add(new PillMenu.ActionItem("App info", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + app.packageName));
                startActivity(i);
            }
        }));
        items.add(new PillMenu.ActionItem("Uninstall", false, new Runnable() {
            @Override
            public void run() {
                setWindowBlur(false);
                Intent i = new Intent(Intent.ACTION_DELETE);
                i.setData(Uri.parse("package:" + app.packageName));
                startActivity(i);
            }
        }));
        setWindowBlur(true);
        pillMenu.show(app.label, items);
    }

    private void showUsageGoalDialog(final AppDrawerView.AppEntry app) {
        final android.widget.EditText input = new android.widget.EditText(this);
        input.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        int cur = TaktoPrefs.getUsageGoalMinutes(this, app.packageName);
        if (cur > 0) input.setText(String.valueOf(cur));
        input.setHint("Daily limit in minutes (0 = off)");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.GRAY);
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Usage Goal // " + app.label)
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String raw = input.getText().toString().trim();
                        int mins = 0;
                        try {
                            if (!raw.isEmpty()) mins = Integer.parseInt(raw);
                        } catch (NumberFormatException ignored) {
                        }
                        TaktoPrefs.setUsageGoalMinutes(MainActivity.this, app.packageName, mins);
                        Toast.makeText(MainActivity.this,
                                mins > 0 ? ("Goal set: " + mins + " min/day") : "Goal cleared",
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onBackPressed() {
        if (pillMenu != null && pillMenu.getVisibility() == View.VISIBLE) {
            pillMenu.dismiss();
            setWindowBlur(false);
            return;
        }
        if (appSheetView != null && appSheetView.getVisibility() == View.VISIBLE) {
            appSheetView.setVisibility(View.GONE);
            setWindowBlur(false);
            return;
        }
        if (searchOverlay != null && searchOverlay.getVisibility() == View.VISIBLE) {
            searchOverlay.setVisibility(View.GONE);
            if (bottomBar != null) bottomBar.clearFocusAndKeyboard();
            return;
        }
        if (azDrawerOverlay != null && azDrawerOverlay.getVisibility() == View.VISIBLE) {
            closeAzDrawerOverlay();
            return;
        }
        if (bottomBar != null && bottomBar.hasInput()) {
            bottomBar.clearInput();
            if (drawerView != null) drawerView.filter("");
            return;
        }
        if (currentPage != 1) {
            smoothScrollToPage(1);
        }
        // Home launcher consumes Back when already on center page instead of exiting.
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (drawerView != null) {
            drawerView.cleanup();
        }
    }
}
