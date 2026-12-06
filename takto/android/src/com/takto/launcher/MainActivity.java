package com.takto.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.ui.AppDrawerView;
import com.takto.launcher.ui.BottomBarView;
import com.takto.launcher.ui.InternalThreadView;
import com.takto.launcher.ui.MetroDashboardView;
import com.takto.launcher.ui.TaktoPager;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.LogseqSync;
import com.takto.launcher.util.SafStorageManager;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.io.File;
import java.time.LocalDate;
import java.util.List;

/**
 * MainActivity: Takto Launcher Root Activity
 * Orchestrates the 3-page TaktoPager, SAF tree document persistence,
 * and direct file storage dual-write engine.
 */
public class MainActivity extends Activity {

    private static final int REQUEST_CODE_SAF = 4201;

    private TaktoDbHelper dbHelper;
    private TaktoPager pager;
    private MetroDashboardView metroView;
    private InternalThreadView threadView;
    private AppDrawerView drawerView;
    private BottomBarView bottomBar;
    private TextView storageWarningBanner;

    private TextView tabMetro;
    private TextView tabThread;
    private TextView tabApps;

    private int currentPage = 1; // Default: Center Thread

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().getDecorView().setBackgroundColor(Color.BLACK);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            getWindow().setStatusBarColor(Color.BLACK);
            getWindow().setNavigationBarColor(Color.BLACK);
        }

        dbHelper = TaktoDbHelper.getInstance(this);

        FrameLayout rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.BLACK);

        LinearLayout contentVertical = new LinearLayout(this);
        contentVertical.setOrientation(LinearLayout.VERTICAL);
        contentVertical.setBackgroundColor(Color.BLACK);

        // 1. Top Navigation Tabs
        LinearLayout tabRow = createTopTabIndicator();
        contentVertical.addView(tabRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. Storage Status / SAF Configuration Banner
        storageWarningBanner = new TextView(this);
        storageWarningBanner.setTextSize(10);
        storageWarningBanner.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        storageWarningBanner.setGravity(Gravity.CENTER);
        storageWarningBanner.setPadding(UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 8));
        storageWarningBanner.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                requestSafDirectoryAccess();
            }
        });
        contentVertical.addView(storageWarningBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. Custom TaktoPager (Pure ViewGroup touch interception)
        pager = new TaktoPager(this);
        metroView = new MetroDashboardView(this);
        threadView = new InternalThreadView(this);
        drawerView = new AppDrawerView(this);

        pager.addView(metroView);
        pager.addView(threadView);
        pager.addView(drawerView);

        contentVertical.addView(pager, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        rootLayout.addView(contentVertical, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 4. Bottom Universal Capture Bar
        bottomBar = new BottomBarView(this);
        FrameLayout.LayoutParams bottomParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bottomParams.gravity = Gravity.BOTTOM;
        rootLayout.addView(bottomBar, bottomParams);

        setContentView(rootLayout);

        wireEventListeners();

        pager.post(new Runnable() {
            @Override
            public void run() {
                pager.snapToPage(1, false);
                highlightTab(1);
            }
        });

        refreshAllViews();
        checkStorageAccess();
    }

    private void checkStorageAccess() {
        LogseqSync.StorageStatus status = LogseqSync.getStorageStatus(this);
        if (status == LogseqSync.StorageStatus.APP_PRIVATE_FALLBACK) {
            storageWarningBanner.setVisibility(View.VISIBLE);
            storageWarningBanner.setBackgroundColor(Color.parseColor("#3D1E06"));
            storageWarningBanner.setTextColor(Color.parseColor("#FFC86B"));
            storageWarningBanner.setText("[!] LOGSEQ UNLINKED // TAP TO CONNECT FOLDER VIA SAF");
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
        }
    }

    private LinearLayout createTopTabIndicator() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiUtils.dpToPx(this, 16), UiUtils.dpToPx(this, 28), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 4));
        row.setBackgroundColor(Color.BLACK);

        tabMetro = createTabButton("// METRO", 0);
        tabThread = createTabButton("// THREAD", 1);
        tabApps = createTabButton("// APPS", 2);

        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        row.addView(tabMetro, p);
        row.addView(tabThread, p);
        row.addView(tabApps, p);

        TextView settingsBtn = new TextView(this);
        settingsBtn.setText("[*]");
        settingsBtn.setTextSize(11);
        settingsBtn.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        settingsBtn.setGravity(Gravity.CENTER);
        settingsBtn.setPadding(UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8));
        settingsBtn.setTextColor(Color.parseColor("#8892B0"));
        settingsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettingsDialog();
            }
        });
        row.addView(settingsBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return row;
    }

    private TextView createTabButton(final String title, final int targetPage) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8), UiUtils.dpToPx(this, 8));
        tv.setTextColor(Color.parseColor("#8892B0"));

        tv.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                smoothScrollToPage(targetPage);
            }
        });
        return tv;
    }

    private void smoothScrollToPage(int page) {
        currentPage = page;
        pager.snapToPage(page, true);
        highlightTab(page);
    }

    private void highlightTab(int page) {
        currentPage = page;
        tabMetro.setTextColor(page == 0 ? Color.parseColor("#FFC86B") : Color.parseColor("#444F60"));
        tabThread.setTextColor(page == 1 ? Color.parseColor("#FFC86B") : Color.parseColor("#444F60"));
        tabApps.setTextColor(page == 2 ? Color.parseColor("#FFC86B") : Color.parseColor("#444F60"));
    }

    private void wireEventListeners() {
        pager.setOnPageChangeListener(new TaktoPager.OnPageChangeListener() {
            @Override
            public void onPageSelected(int pageIndex) {
                highlightTab(pageIndex);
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
        });

        drawerView.setOnAppPinChangeListener(new AppDrawerView.OnAppPinChangeListener() {
            @Override
            public void onPinnedAppsChanged() {
                metroView.refreshQuickLaunch();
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
                drawerView.filter(query);
            }

            @Override
            public void onLaunchTopMatch() {
                AppDrawerView.AppEntry top = drawerView.getTopMatch();
                if (top != null) {
                    Intent intent = getPackageManager().getLaunchIntentForPackage(top.packageName);
                    if (intent != null) {
                        startActivity(intent);
                        bottomBar.clearInput();
                    }
                } else if (currentPage != 2) {
                    smoothScrollToPage(2);
                }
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
                    Uri treeUri = LogseqSync.getPersistedSafUri(MainActivity.this);
                    if (treeUri != null) {
                        Uri docUri = SafStorageManager.findOrCreateFile(
                                getContentResolver(), treeUri, "journals", entry.logseqFile);
                        SafStorageManager.updateTaskStatus(
                                getContentResolver(), treeUri, "journals", entry.logseqFile,
                                docUri, entry.logseqId, content, isDone);
                    } else {
                        File journalsDir = LogseqSync.getJournalsDirectory(MainActivity.this);
                        File targetFile = new File(journalsDir, entry.logseqFile);
                        LogseqSync.updateTaskStatusInFile(targetFile, entry.logseqId, content, isDone);
                    }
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
                    Uri treeUri = LogseqSync.getPersistedSafUri(MainActivity.this);
                    if (treeUri != null) {
                        Uri docUri = SafStorageManager.findOrCreateFile(
                                getContentResolver(), treeUri, "journals", entry.logseqFile);
                        SafStorageManager.updateEntryContent(
                                getContentResolver(), treeUri, "journals", entry.logseqFile,
                                docUri, entry.type, entry.logseqId,
                                oldContent, newContent, entry.status, entry.timestamp);
                    } else {
                        File journalsDir = LogseqSync.getJournalsDirectory(MainActivity.this);
                        File targetFile = new File(journalsDir, entry.logseqFile);
                        LogseqSync.updateEntryContentInFile(
                                targetFile, entry.type, entry.logseqId,
                                oldContent, newContent, entry.status, entry.timestamp);
                    }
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
                    Uri treeUri = LogseqSync.getPersistedSafUri(MainActivity.this);
                    if (treeUri != null) {
                        Uri docUri = SafStorageManager.findOrCreateFile(
                                getContentResolver(), treeUri, "journals", entry.logseqFile);
                        SafStorageManager.deleteEntry(
                                getContentResolver(), treeUri, "journals", entry.logseqFile,
                                docUri, entry.logseqId, content);
                    } else {
                        File journalsDir = LogseqSync.getJournalsDirectory(MainActivity.this);
                        File targetFile = new File(journalsDir, entry.logseqFile);
                        LogseqSync.deleteEntryFromFile(targetFile, entry.logseqId, content);
                    }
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
        final Uri safUri = LogseqSync.getPersistedSafUri(this);
        LogseqSync.StorageStatus status = LogseqSync.getStorageStatus(this);
        String storageLabel = status == LogseqSync.StorageStatus.SAF_CONFIGURED
                ? "SAF Folder Linked"
                : (status == LogseqSync.StorageStatus.DIRECT_SHARED_WRITABLE ? "Direct Shared Storage" : "App-Private Fallback");

        String[] items = safUri != null
                ? new String[]{
                        "Sync Logseq Journal Now",
                        "Clock Format: " + TaktoPrefs.getClockModeLabel(this),
                        "Change Logseq Folder (SAF)",
                        "Unlink Logseq SAF Folder"
                }
                : new String[]{
                        "Sync Logseq Journal Now",
                        "Clock Format: " + TaktoPrefs.getClockModeLabel(this),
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
                            requestSafDirectoryAccess();
                        } else if (which == 3 && safUri != null) {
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

    private void showClockModeDialog() {
        final String[] labels = new String[]{"System default", "12-hour", "24-hour"};
        final String[] modes = new String[]{TaktoPrefs.CLOCK_SYSTEM, TaktoPrefs.CLOCK_12H, TaktoPrefs.CLOCK_24H};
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
        Uri treeUri = LogseqSync.getPersistedSafUri(this);
        if (treeUri != null) {
            Uri docUri = SafStorageManager.findOrCreateFile(
                    getContentResolver(), treeUri, "journals", entry.logseqFile);
            String block = LogseqSync.formatLogseqBlock(
                    entry.type, entry.content, entry.status, entry.timestamp, entry.logseqId);
            return SafStorageManager.appendBlock(
                    getContentResolver(), treeUri, "journals", entry.logseqFile, docUri, block);
        } else {
            File journalsDir = LogseqSync.getJournalsDirectory(this);
            File targetFile = new File(journalsDir, entry.logseqFile);
            return LogseqSync.appendEntryToFile(
                    targetFile, entry.type, entry.content, entry.status, entry.timestamp, entry.logseqId);
        }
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
                Uri treeUri = LogseqSync.getPersistedSafUri(MainActivity.this);
                List<String> lines;

                if (treeUri != null) {
                    Uri docUri = SafStorageManager.findFile(getContentResolver(), treeUri, "journals", targetFileName);
                    lines = SafStorageManager.readLines(getContentResolver(), docUri);
                } else {
                    File journalsDir = LogseqSync.getJournalsDirectory(MainActivity.this);
                    File targetFile = new File(journalsDir, targetFileName);
                    lines = LogseqSync.readLines(targetFile);
                }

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
        refreshAllViews();
        checkStorageAccess();
        syncFromLogseqAsync(false);
    }

    @Override
    public void onBackPressed() {
        if (currentPage != 1) {
            smoothScrollToPage(1);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (drawerView != null) {
            drawerView.cleanup();
        }
    }
}
