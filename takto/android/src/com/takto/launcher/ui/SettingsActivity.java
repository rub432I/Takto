package com.takto.launcher.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.IconPackManager;
import com.takto.launcher.util.LogseqSync;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;

/**
 * SettingsActivity: Dedicated full-screen OLED settings interface for Takto Launcher.
 * Returns action codes to MainActivity for SAF, Sync, Backup/Restore, Widgets, and Theme reload.
 */
public class SettingsActivity extends Activity {

    public static final String EXTRA_ACTION = "takto_settings_action";
    public static final String ACTION_SYNC_LOGSEQ = "sync_logseq";
    public static final String ACTION_CONNECT_SAF = "connect_saf";
    public static final String ACTION_UNLINK_SAF = "unlink_saf";
    public static final String ACTION_BACKUP = "backup";
    public static final String ACTION_RESTORE = "restore";
    public static final String ACTION_EXPORT_CSV = "export_csv";
    public static final String ACTION_ADD_WIDGET = "add_widget";
    public static final String ACTION_HIDDEN_APPS = "hidden_apps";
    public static final String ACTION_METRO_TILES = "metro_tiles";
    public static final String ACTION_REPLAY_ONBOARDING = "replay_onboarding";
    public static final String ACTION_SHOW_HELP = "show_help";
    public static final String ACTION_CLEAR_CONVERSATIONS = "clear_conversations";

    private LinearLayout listContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.applyFromPrefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BLACK);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        int hp = UiUtils.dpToPx(this, 16);
        header.setPadding(hp, UiUtils.dpToPx(this, 24), hp, UiUtils.dpToPx(this, 12));

        TextView title = new TextView(this);
        title.setText("TAKTO SETTINGS");
        title.setTextSize(Theme.TEXT_LG);
        title.setTypeface(TaktoFont.bold(this));
        title.setTextColor(Theme.WHITE);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView closeBtn = new TextView(this);
        closeBtn.setText("DONE");
        closeBtn.setTextSize(Theme.TEXT_SM);
        closeBtn.setTypeface(TaktoFont.bold(this));
        closeBtn.setTextColor(Theme.ACCENT);
        closeBtn.setPadding(UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 8), 0, UiUtils.dpToPx(this, 8));
        closeBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                setResult(RESULT_OK);
                finish();
            }
        });
        header.addView(closeBtn);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        listContainer = new LinearLayout(this);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        listContainer.setPadding(hp, 0, hp, UiUtils.dpToPx(this, 36));
        scroll.addView(listContainer);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        setContentView(root);
        renderSettings();
    }

    private void renderSettings() {
        listContainer.removeAllViews();
        Theme.applyFromPrefs(this);

        // 1. APPEARANCE & THEME
        addSectionHeader("APPEARANCE & THEME");

        int curAccent = TaktoPrefs.getAccentColor(this);
        String accentLabel = "Custom";
        for (int i = 0; i < TaktoPrefs.ACCENT_COLORS.length; i++) {
            if (TaktoPrefs.ACCENT_COLORS[i] == curAccent) {
                accentLabel = TaktoPrefs.ACCENT_NAMES[i];
                break;
            }
        }
        addRow("Accent Color", accentLabel, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAccentPicker();
            }
        });

        int surfIdx = TaktoPrefs.getSurfaceThemeIndex(this);
        addRow("Surface Theme", TaktoPrefs.SURFACE_NAMES[surfIdx], new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSurfacePicker();
            }
        });

        final boolean wpEnabled = TaktoPrefs.isWallpaperBgEnabled(this);
        addRow("Wallpaper Background", wpEnabled ? "ON (Dimmed System Wallpaper)" : "OFF (Solid Surface)", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TaktoPrefs.setWallpaperBgEnabled(SettingsActivity.this, !wpEnabled);
                renderSettings();
            }
        });

        final boolean mono = TaktoPrefs.isMonochromeIcons(this);
        addRow("Monochrome App Icons", mono ? "ON" : "OFF", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TaktoPrefs.setMonochromeIcons(SettingsActivity.this, !mono);
                renderSettings();
            }
        });

        String curPack = TaktoPrefs.getIconPack(this);
        addRow("Third-Party Icon Pack", curPack.isEmpty() ? "System Default" : curPack, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showIconPackPicker();
            }
        });

        final boolean reduceMotion = TaktoPrefs.isReduceMotion(this);
        addRow("Reduce Motion", reduceMotion ? "ON (Skip Animations)" : "OFF", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TaktoPrefs.setReduceMotion(SettingsActivity.this, !reduceMotion);
                renderSettings();
            }
        });

        addRow("Clock Format", TaktoPrefs.getClockModeLabel(this), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showClockModePicker();
            }
        });

        // 2. METRO & WIDGETS
        addSectionHeader("METRO & WIDGETS");
        addRow("Add Android Widget", "Pin widget to leftmost Metro page", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_ADD_WIDGET);
            }
        });
        addRow("Metro Dashboard Tiles", "Show or hide individual tiles", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_METRO_TILES);
            }
        });

        // 3. DRAWER & SEARCH
        addSectionHeader("DRAWER & SEARCH");
        final boolean autoLaunch = TaktoPrefs.isAutoLaunchSingleMatch(this);
        addRow("Auto-Launch Single Match", autoLaunch ? "ON" : "OFF", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TaktoPrefs.setAutoLaunchSingleMatch(SettingsActivity.this, !autoLaunch);
                renderSettings();
            }
        });

        int hiddenCount = TaktoPrefs.getHiddenApps(this).size();
        addRow("Hidden Apps", hiddenCount + " hidden", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_HIDDEN_APPS);
            }
        });

        // 4. SYNC, BACKUP & SYSTEM
        addSectionHeader("SYNC, BACKUP & SYSTEM");
        boolean hasSaf = LogseqSync.getPersistedSafUri(this) != null;
        addRow("Logseq Journal Sync", "Sync today's Markdown file now", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_SYNC_LOGSEQ);
            }
        });
        addRow(hasSaf ? "Change Logseq SAF Folder" : "Connect Logseq SAF Folder",
                hasSaf ? "SAF Folder Linked" : "Tap to grant graph folder access", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        finishWithAction(ACTION_CONNECT_SAF);
                    }
                });
        if (hasSaf) {
            addRow("Unlink Logseq SAF Folder", "Revert to shared/app storage", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    finishWithAction(ACTION_UNLINK_SAF);
                }
            });
        }
        addRow("Export All Entries (CSV)", "Save to Download/takto_export_*.csv", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_EXPORT_CSV);
            }
        });
        addRow("Backup DB & Settings", "Save takto.db + prefs JSON", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_BACKUP);
            }
        });
        addRow("Restore Backup", "Restore from TaktoBackup", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_RESTORE);
            }
        });
        addRow("Clear Conversations History", "Purge cached messaging threads", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_CLEAR_CONVERSATIONS);
            }
        });
        addRow("Notification Access", TaktoNotificationService.isNotificationAccessEnabled(this) ? "ON" : "OFF",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        try {
                            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                });
        addRow("Set Default Home App", "Open Android Home settings", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(Settings.ACTION_HOME_SETTINGS));
                } catch (Exception ignored) {
                }
            }
        });
        addRow("Replay Onboarding Walkthrough", "6-step Ratio-style guide", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_REPLAY_ONBOARDING);
            }
        });
        addRow("Setup & Cheat Sheet (?)", "Permissions & command syntax", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishWithAction(ACTION_SHOW_HELP);
            }
        });
    }

    private void finishWithAction(String action) {
        Intent data = new Intent();
        data.putExtra(EXTRA_ACTION, action);
        setResult(RESULT_OK, data);
        finish();
    }

    private void addSectionHeader(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.bold(this));
        tv.setTextColor(Theme.ACCENT);
        tv.setPadding(UiUtils.dpToPx(this, 4), UiUtils.dpToPx(this, 18), 0, UiUtils.dpToPx(this, 8));
        listContainer.addView(tv);
    }

    private void addRow(String title, String subtitle, View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.card(this));
        int p = UiUtils.dpToPx(this, 14);
        card.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, UiUtils.dpToPx(this, 8));
        card.setLayoutParams(lp);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(Theme.TEXT_MD);
        t.setTypeface(TaktoFont.bold(this));
        t.setTextColor(Theme.WHITE);
        card.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(Theme.TEXT_XS);
        s.setTypeface(TaktoFont.regular(this));
        s.setTextColor(Theme.MUTED);
        s.setPadding(0, UiUtils.dpToPx(this, 2), 0, 0);
        card.addView(s);

        card.setOnClickListener(click);
        UiUtils.attachPressAnimation(card);
        listContainer.addView(card);
    }

    private void showAccentPicker() {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Accent Color")
                .setItems(TaktoPrefs.ACCENT_NAMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setAccentColor(SettingsActivity.this, TaktoPrefs.ACCENT_COLORS[which]);
                        renderSettings();
                    }
                })
                .show();
    }

    private void showSurfacePicker() {
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Linux / Surface Theme")
                .setItems(TaktoPrefs.SURFACE_NAMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setSurfaceThemeIndex(SettingsActivity.this, which);
                        TaktoPrefs.setAccentColor(SettingsActivity.this, TaktoPrefs.SURFACE_ACCENTS[which]);
                        renderSettings();
                    }
                })
                .show();
    }

    private void showIconPackPicker() {
        final java.util.List<IconPackManager.PackInfo> packs = IconPackManager.getInstalledIconPacks(this);
        final String[] names = new String[packs.size() + 1];
        names[0] = "System Default";
        for (int i = 0; i < packs.size(); i++) {
            names[i + 1] = packs.get(i).label + " (" + packs.get(i).packageName + ")";
        }
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Select Icon Pack")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String pkg = which == 0 ? "" : packs.get(which - 1).packageName;
                        TaktoPrefs.setIconPack(SettingsActivity.this, pkg);
                        IconPackManager.invalidateCache();
                        renderSettings();
                    }
                })
                .show();
    }

    private void showClockModePicker() {
        final String[] labels = new String[]{"System default", "12-hour", "24-hour", "Military DTG (with seconds)"};
        final String[] modes = new String[]{TaktoPrefs.CLOCK_SYSTEM, TaktoPrefs.CLOCK_12H, TaktoPrefs.CLOCK_24H, TaktoPrefs.CLOCK_DTG};
        new AlertDialog.Builder(this, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Clock Format")
                .setItems(labels, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setClockMode(SettingsActivity.this, modes[which]);
                        renderSettings();
                    }
                })
                .show();
    }

    @Override
    public void onBackPressed() {
        setResult(RESULT_OK);
        finish();
    }
}
