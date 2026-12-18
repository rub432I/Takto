package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.TermuxBridge;
import com.takto.launcher.util.UiUtils;
import com.takto.launcher.util.UnitConverter;
import com.takto.launcher.util.WeatherService;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MetroDashboardView: Left-page live widget dashboard.
 * Displays real-time auto-ticking clock, date, aggregate daily metrics, quick launch tiles, and active tasks.
 */
public class MetroDashboardView extends ScrollView {

    public interface OnTaskActionListener {
        void onTaskToggled(long taskId, String content, boolean isDone);
        void onTaskEdited(long taskId, String oldContent, String newContent);
        void onTaskDeleted(long taskId, String content);
    }

    public interface OnTerminalAgentListener {
        void onLaunchAgentInTermux(String rawCommand);
    }

    public interface OnWidgetActionListener {
        void onRequestAddWidget();
        void onRemoveWidget(int appWidgetId);
    }

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEEE, MMMM dd, yyyy", Locale.US);
    private SimpleDateFormat timeFormat;

    private TextView clockView;
    private TextView dtgClockView;
    private TextView dateView;
    private TextView weatherPrimaryView;
    private TextView weatherMetaView;
    private HourlySparklineView weatherSparklineView;
    private WeatherService.WeatherData cachedWeather;
    private TextView worldClockView;
    private boolean dtgTickerActive = false;
    private final Runnable clockSecondsRunnable = new Runnable() {
        @Override
        public void run() {
            if (!dtgTickerActive) return;
            updateTimeDisplay();
            timerHandler.postDelayed(this, 1000);
        }
    };
    private TextView statNotesView;
    private TextView statTasksView;
    private TextView statExpensesView;
    private TextView expenseBreakdownView;
    private double lastWeeklyExpense = 0.0;
    private double lastMonthlyExpense = 0.0;
    private TaktoDbHelper lastDbHelper;
    private View deviceStatusTile;
    private TextView deviceStatusView;
    private TextView wellbeingTitleView;
    private LinearLayout wellbeingContainer;
    private TextView torchToggleBtn;
    private boolean torchEnabled = false;
    private String torchCameraId = null;
    private CameraManager.TorchCallback torchCallback;
    private TextView quickTitleView;
    private LinearLayout quickLaunchContainer;
    private TextView notifTitleView;
    private LinearLayout notifContainer;
    private LinearLayout mediaContainer;
    private TextView taskSectionTitleView;
    private LinearLayout taskContainer;
    private TextView timerTitleView;
    private View timerTileView;
    private TextView convTitleView;
    private View converterTileView;
    private TextView terminalTitleView;
    private View terminalTileView;
    private TextView widgetsTitleView;
    private LinearLayout widgetsContainer;
    private TextView terminalOutputView;
    private final StringBuilder terminalLog = new StringBuilder("$ ready (agy / claude / local sh)");
    private OnTaskActionListener taskListener;
    private OnTerminalAgentListener terminalAgentListener;
    private OnWidgetActionListener widgetActionListener;
    private BroadcastReceiver timeTickReceiver;

    // Focus Timer state
    private final Handler timerHandler = new Handler(Looper.getMainLooper());
    private TextView timerDisplayView;
    private int timerSecondsLeft = 0;
    private boolean timerRunning = false;
    private final Runnable timerTick = new Runnable() {
        @Override
        public void run() {
            if (!timerRunning) return;
            if (timerSecondsLeft > 0) {
                timerSecondsLeft--;
                updateTimerDisplay();
                timerHandler.postDelayed(this, 1000);
            } else {
                timerRunning = false;
                updateTimerDisplay();
                Toast.makeText(getContext(), "Focus timer finished!", Toast.LENGTH_SHORT).show();
            }
        }
    };

    public MetroDashboardView(Context context) {
        super(context);
        init();
    }

    public void setOnTaskActionListener(OnTaskActionListener listener) {
        this.taskListener = listener;
    }

    public void setOnTerminalAgentListener(OnTerminalAgentListener listener) {
        this.terminalAgentListener = listener;
    }

    public void setOnWidgetActionListener(OnWidgetActionListener listener) {
        this.widgetActionListener = listener;
    }

    public void applyThemeSurface() {
        setBackgroundColor(Theme.BG);
        if (clockView != null) {
            clockView.setTextColor(Theme.ACCENT);
        }
    }

    public void refreshWidgets(AppWidgetManager mgr, AppWidgetHost host) {
        if (widgetsContainer == null) return;
        Context ctx = getContext();
        widgetsContainer.removeAllViews();
        List<Integer> ids = TaktoPrefs.getWidgetIds(ctx);
        if (ids.isEmpty() || mgr == null || host == null) {
            TextView empty = new TextView(ctx);
            empty.setText("No widgets pinned. Tap + WIDGET above to add.");
            empty.setTextSize(Theme.TEXT_XS);
            empty.setTypeface(Typeface.MONOSPACE);
            empty.setTextColor(Theme.MUTED);
            widgetsContainer.addView(empty);
            return;
        }
        for (final int widgetId : ids) {
            AppWidgetProviderInfo info = mgr.getAppWidgetInfo(widgetId);
            if (info == null) continue;
            LinearLayout wrapper = new LinearLayout(ctx);
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setBackground(Theme.card(ctx));
            int p = UiUtils.dpToPx(ctx, 10);
            wrapper.setPadding(p, p, p, p);
            LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 10));
            wrapper.setLayoutParams(wLp);

            LinearLayout bar = new LinearLayout(ctx);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = new TextView(ctx);
            name.setText(info.loadLabel(ctx.getPackageManager()));
            name.setTextSize(Theme.TEXT_XS);
            name.setTypeface(TaktoFont.medium(ctx));
            name.setTextColor(Theme.MUTED);
            bar.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView rm = new TextView(ctx);
            rm.setText("REMOVE");
            rm.setTextSize(10);
            rm.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            rm.setTextColor(Color.parseColor("#FF5555"));
            rm.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (widgetActionListener != null) {
                        widgetActionListener.onRemoveWidget(widgetId);
                    }
                }
            });
            bar.addView(rm);
            wrapper.addView(bar);

            try {
                AppWidgetHostView hostView = host.createView(ctx, widgetId, info);
                hostView.setAppWidget(widgetId, info);
                int minH = Math.max(UiUtils.dpToPx(ctx, 90), info.minHeight);
                wrapper.addView(hostView, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, minH));
            } catch (Exception ignored) {
            }
            widgetsContainer.addView(wrapper);
        }
    }

    private GradientDrawable createCardDrawable(String bgColor, String borderColor) {
        return Theme.card(getContext());
    }

    private void updateTimeFormat() {
        boolean is24 = TaktoPrefs.is24HourClock(getContext());
        timeFormat = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm a", Locale.US);
    }

    public void refreshWellbeing() {
        if (wellbeingContainer == null) return;
        final Context ctx = getContext();
        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                final java.util.Map<String, Long> minsMap = AppDrawerView.queryTodayUsageMinutes(ctx);
                long total = 0L;
                final java.util.List<java.util.Map.Entry<String, Long>> sorted = new java.util.ArrayList<>();
                if (minsMap != null) {
                    for (java.util.Map.Entry<String, Long> e : minsMap.entrySet()) {
                        if (e.getValue() > 0) {
                            total += e.getValue();
                            sorted.add(e);
                        }
                    }
                }
                java.util.Collections.sort(sorted, new java.util.Comparator<java.util.Map.Entry<String, Long>>() {
                    @Override
                    public int compare(java.util.Map.Entry<String, Long> a, java.util.Map.Entry<String, Long> b) {
                        return Long.compare(b.getValue(), a.getValue());
                    }
                });
                final long finalTotal = total;
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        wellbeingContainer.removeAllViews();
                        TextView head = new TextView(ctx);
                        head.setText("TODAY SCREEN TIME: " + (finalTotal > 0 ? AppDrawerView.formatMinutes(finalTotal) : "0min"));
                        head.setTextSize(Theme.TEXT_SM);
                        head.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
                        head.setTextColor(Theme.ACCENT);
                        head.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 8));
                        wellbeingContainer.addView(head);

                        if (sorted.isEmpty()) {
                            TextView empty = new TextView(ctx);
                            empty.setText("No usage stats yet (enable Usage Access in Android Settings).");
                            empty.setTextSize(Theme.TEXT_XS);
                            empty.setTextColor(Theme.MUTED);
                            wellbeingContainer.addView(empty);
                            return;
                        }
                        int limit = Math.min(4, sorted.size());
                        long topMins = Math.max(1L, sorted.get(0).getValue());
                        for (int i = 0; i < limit; i++) {
                            java.util.Map.Entry<String, Long> e = sorted.get(i);
                            String appLabel = e.getKey();
                            try {
                                appLabel = ctx.getPackageManager().getApplicationLabel(
                                        ctx.getPackageManager().getApplicationInfo(e.getKey(), 0)).toString();
                            } catch (Exception ignored) {
                            }
                            int goal = TaktoPrefs.getUsageGoalMinutes(ctx, e.getKey());
                            String goalSuffix = goal > 0 ? (" / " + goal + "m goal") : "";
                            TextView row = new TextView(ctx);
                            row.setText(appLabel + "  ·  " + AppDrawerView.formatMinutes(e.getValue()) + goalSuffix);
                            row.setTextSize(Theme.TEXT_XS);
                            row.setTypeface(TaktoFont.medium(ctx));
                            row.setTextColor(Theme.WHITE);
                            row.setPadding(0, UiUtils.dpToPx(ctx, 3), 0, UiUtils.dpToPx(ctx, 2));
                            wellbeingContainer.addView(row);

                            View bar = new View(ctx);
                            bar.setBackgroundColor(Theme.ACCENT);
                            int wPx = (int) Math.max(UiUtils.dpToPx(ctx, 16),
                                    UiUtils.dpToPx(ctx, 180) * (e.getValue() / (float) topMins));
                            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(wPx, UiUtils.dpToPx(ctx, 3));
                            bLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 6));
                            wellbeingContainer.addView(bar, bLp);
                        }
                    }
                });
            }
        });
    }

    public void refreshMediaControls() {
        if (mediaContainer == null) return;
        final Context ctx = getContext();
        mediaContainer.removeAllViews();
        if (!TaktoNotificationService.isNotificationAccessEnabled(ctx)) {
            mediaContainer.setVisibility(View.GONE);
            return;
        }
        MediaController active = null;
        try {
            MediaSessionManager msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (msm != null) {
                List<MediaController> controllers = msm.getActiveSessions(
                        new ComponentName(ctx, TaktoNotificationService.class));
                if (controllers != null) {
                    for (MediaController mc : controllers) {
                        PlaybackState ps = mc.getPlaybackState();
                        if (ps != null && (ps.getState() == PlaybackState.STATE_PLAYING
                                || ps.getState() == PlaybackState.STATE_PAUSED
                                || ps.getState() == PlaybackState.STATE_BUFFERING)) {
                            active = mc;
                            break;
                        }
                    }
                    if (active == null && !controllers.isEmpty()) {
                        active = controllers.get(0);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        if (active == null) {
            mediaContainer.setVisibility(View.GONE);
            return;
        }
        final MediaController controller = active;
        MediaMetadata meta = controller.getMetadata();
        String title = meta != null ? meta.getString(MediaMetadata.METADATA_KEY_TITLE) : null;
        String artist = meta != null ? meta.getString(MediaMetadata.METADATA_KEY_ARTIST) : null;
        if (title == null || title.trim().isEmpty()) {
            title = "Media Active";
        }
        PlaybackState ps = controller.getPlaybackState();
        final boolean isPlaying = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;

        mediaContainer.setVisibility(View.VISIBLE);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout textCol = new LinearLayout(ctx);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView trackView = new TextView(ctx);
        trackView.setText(title);
        trackView.setTextSize(Theme.TEXT_SM);
        trackView.setTypeface(TaktoFont.bold(ctx));
        trackView.setTextColor(Theme.WHITE);
        trackView.setMaxLines(1);
        trackView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(trackView);

        TextView subView = new TextView(ctx);
        subView.setText((artist != null && !artist.trim().isEmpty()) ? artist : controller.getPackageName());
        subView.setTextSize(Theme.TEXT_XS);
        subView.setTypeface(TaktoFont.regular(ctx));
        subView.setTextColor(Theme.ACCENT);
        subView.setMaxLines(1);
        subView.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(subView);

        textCol.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(controller.getPackageName());
                    if (launch != null) ctx.startActivity(launch);
                } catch (Exception ignored) {
                }
            }
        });
        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String[] labels = new String[]{"←", isPlaying ? "⏸" : "▶", "→"};
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView btn = new TextView(ctx);
            btn.setText(labels[i]);
            btn.setTextSize(Theme.TEXT_MD);
            btn.setTypeface(TaktoFont.bold(ctx));
            btn.setTextColor(i == 1 ? Theme.BLACK : Theme.WHITE);
            btn.setBackground(UiUtils.flatCard(ctx, i == 1 ? Theme.ACCENT : Theme.BLACK, Theme.RADIUS_TILE));
            btn.setGravity(Gravity.CENTER);
            int bw = UiUtils.dpToPx(ctx, 36);
            int bh = UiUtils.dpToPx(ctx, 34);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(bw, bh);
            if (i > 0) bLp.leftMargin = UiUtils.dpToPx(ctx, 6);
            btn.setLayoutParams(bLp);
            btn.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        MediaController.TransportControls tc = controller.getTransportControls();
                        if (idx == 0) tc.skipToPrevious();
                        else if (idx == 1) {
                            if (isPlaying) tc.pause();
                            else tc.play();
                        } else tc.skipToNext();
                        postDelayed(new Runnable() {
                            @Override
                            public void run() {
                                refreshMediaControls();
                            }
                        }, 200);
                    } catch (Exception ignored) {
                    }
                }
            });
            UiUtils.attachPressAnimation(btn);
            row.addView(btn);
        }
        mediaContainer.addView(row);
    }

    public void refreshNotifications() {
        refreshMediaControls();
        if (notifContainer == null) return;
        final Context ctx = getContext();
        notifContainer.removeAllViews();

        if (!TaktoNotificationService.isNotificationAccessEnabled(ctx)) {
            TextView prompt = new TextView(ctx);
            prompt.setText("Tap to enable Notification Access →");
            prompt.setTextSize(Theme.TEXT_SM);
            prompt.setTypeface(TaktoFont.medium(ctx));
            prompt.setTextColor(Theme.ACCENT);
            prompt.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    try {
                        ctx.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                    } catch (Exception ignored) {
                    }
                }
            });
            notifContainer.addView(prompt);
            return;
        }

        List<TaktoNotificationService.NotifItem> items = TaktoNotificationService.getActiveNotificationsSnapshot();
        if (items.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("No unread notifications");
            empty.setTextSize(Theme.TEXT_XS);
            empty.setTypeface(Typeface.MONOSPACE);
            empty.setTextColor(Theme.MUTED);
            notifContainer.addView(empty);
            return;
        }

        int limit = Math.min(5, items.size());
        for (int i = 0; i < limit; i++) {
            final TaktoNotificationService.NotifItem item = items.get(i);
            String appLabel = item.packageName;
            try {
                appLabel = ctx.getPackageManager().getApplicationLabel(
                        ctx.getPackageManager().getApplicationInfo(item.packageName, 0)).toString();
            } catch (Exception ignored) {
            }

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, UiUtils.dpToPx(ctx, 4), 0, UiUtils.dpToPx(ctx, 6));

            TextView head = new TextView(ctx);
            head.setText(appLabel + (item.title.isEmpty() ? "" : "  ·  " + item.title));
            head.setTextSize(Theme.TEXT_SM);
            head.setTypeface(TaktoFont.bold(ctx));
            head.setTextColor(Theme.WHITE);
            head.setMaxLines(1);
            head.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(head);

            if (!item.text.isEmpty()) {
                TextView body = new TextView(ctx);
                body.setText(item.text);
                body.setTextSize(Theme.TEXT_XS);
                body.setTypeface(TaktoFont.regular(ctx));
                body.setTextColor(Theme.MUTED);
                body.setMaxLines(1);
                body.setEllipsize(TextUtils.TruncateAt.END);
                row.addView(body);
            }

            row.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(item.packageName);
                    if (launch != null) ctx.startActivity(launch);
                }
            });
            row.setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    TaktoNotificationService.dismissNotification(item.key);
                    Toast.makeText(ctx, "Dismissed notification", Toast.LENGTH_SHORT).show();
                    return true;
                }
            });
            notifContainer.addView(row);
        }

        if (items.size() > 0) {
            TextView clearAll = new TextView(ctx);
            clearAll.setText("CLEAR ALL (" + items.size() + ")");
            clearAll.setTextSize(Theme.TEXT_XS);
            clearAll.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
            clearAll.setTextColor(Theme.ACCENT);
            clearAll.setGravity(Gravity.END);
            clearAll.setPadding(0, UiUtils.dpToPx(ctx, 6), 0, 0);
            clearAll.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    TaktoNotificationService.dismissAllNotifications();
                    Toast.makeText(ctx, "Cleared notifications", Toast.LENGTH_SHORT).show();
                }
            });
            notifContainer.addView(clearAll);
        }
    }

    public void refreshClockFormat() {
        updateTimeFormat();
        updateTimeDisplay();
        syncDtgTicker();
    }

    private void syncDtgTicker() {
        boolean wantDtg = TaktoPrefs.CLOCK_DTG.equals(TaktoPrefs.getClockMode(getContext()));
        if (wantDtg && !dtgTickerActive) {
            dtgTickerActive = true;
            timerHandler.removeCallbacks(clockSecondsRunnable);
            timerHandler.postDelayed(clockSecondsRunnable, 1000);
        } else if (!wantDtg && dtgTickerActive) {
            dtgTickerActive = false;
            timerHandler.removeCallbacks(clockSecondsRunnable);
        }
    }

    public void applyTileVisibility() {
        Context ctx = getContext();
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_DEVICE), deviceStatusTile);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_WELLBEING), wellbeingTitleView, wellbeingContainer);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_NOTIFICATIONS), notifTitleView, notifContainer);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_QUICK_LAUNCH), quickTitleView, quickLaunchContainer);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_TERMINAL), terminalTitleView, terminalTileView);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_TASKS), taskSectionTitleView, taskContainer);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_TIMER), timerTitleView, timerTileView);
        setSectionVisible(TaktoPrefs.isTileVisible(ctx, TaktoPrefs.TILE_CONVERTER), convTitleView, converterTileView);
    }

    private static void setSectionVisible(boolean visible, View... views) {
        int vis = visible ? View.VISIBLE : View.GONE;
        for (View v : views) {
            if (v != null) v.setVisibility(vis);
        }
    }

    private void updateExpenseBreakdownDisplay() {
        if (expenseBreakdownView == null) return;
        double budget = TaktoPrefs.getMonthlyBudget(getContext());
        expenseBreakdownView.setText(TaktoPrefs.formatExpenseBreakdown(lastWeeklyExpense, lastMonthlyExpense, budget));
        if (budget > 0.0 && lastMonthlyExpense > budget) {
            expenseBreakdownView.setTextColor(Color.parseColor("#FF5555"));
        } else if (budget > 0.0 && lastMonthlyExpense >= budget * 0.8) {
            expenseBreakdownView.setTextColor(Theme.ACCENT);
        } else {
            expenseBreakdownView.setTextColor(Theme.MUTED);
        }
    }

    private void showExpenseSummaryDialog() {
        final Context ctx = getContext();
        if (lastDbHelper == null) {
            showBudgetDialog();
            return;
        }
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                final List<Map.Entry<String, Double>> breakdown = lastDbHelper.getMonthlyExpenseTagBreakdown();
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        StringBuilder sb = new StringBuilder();
                        sb.append(String.format(Locale.US, "Week: $%.2f\nMonth: $%.2f", lastWeeklyExpense, lastMonthlyExpense));
                        double budget = TaktoPrefs.getMonthlyBudget(ctx);
                        if (budget > 0.0) {
                            sb.append(String.format(Locale.US, " / $%.0f", budget));
                        }
                        sb.append("\n\nMonthly Breakdown by Tag:\n");
                        if (breakdown.isEmpty()) {
                            sb.append("  No expenses logged this month.");
                        } else {
                            for (Map.Entry<String, Double> e : breakdown) {
                                sb.append(String.format(Locale.US, "  %-16s $%.2f\n", e.getKey(), e.getValue()));
                            }
                        }

                        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                                .setTitle("Expense Summary")
                                .setMessage(sb.toString().trim())
                                .setPositiveButton("Set Budget", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        showBudgetDialog();
                                    }
                                })
                                .setNeutralButton("Export CSV", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface dialog, int which) {
                                        exportCsvFromDashboard();
                                    }
                                })
                                .setNegativeButton("Close", null)
                                .show();
                    }
                });
            }
        });
    }

    private void exportCsvFromDashboard() {
        if (lastDbHelper == null) return;
        final Context ctx = getContext();
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    final File out = lastDbHelper.exportToDefaultCsv(ctx);
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(ctx, "Exported: " + out.getAbsolutePath(), Toast.LENGTH_LONG).show();
                        }
                    });
                } catch (final Exception e) {
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(ctx, "Export failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }

    private void showBudgetDialog() {
        final Context ctx = getContext();
        final EditText input = new EditText(ctx);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        double current = TaktoPrefs.getMonthlyBudget(ctx);
        if (current > 0.0) {
            input.setText(String.format(Locale.US, "%.0f", current));
        }
        input.setHint("Monthly budget (e.g. 500)");
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.GRAY);

        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Monthly Expense Budget")
                .setView(input)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String raw = input.getText().toString().trim();
                        double val = 0.0;
                        if (!raw.isEmpty()) {
                            try {
                                val = Double.parseDouble(raw);
                            } catch (NumberFormatException ignored) {
                                Toast.makeText(ctx, "Invalid amount", Toast.LENGTH_SHORT).show();
                                return;
                            }
                        }
                        TaktoPrefs.setMonthlyBudget(ctx, val);
                        updateExpenseBreakdownDisplay();
                    }
                })
                .setNeutralButton("Clear", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setMonthlyBudget(ctx, 0.0);
                        updateExpenseBreakdownDisplay();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void init() {
        Context ctx = getContext();
        updateTimeFormat();
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(Color.BLACK);

        LinearLayout contentLayout = new LinearLayout(ctx);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 16));
        UiUtils.enableSmoothLayout(contentLayout);

        // 1. Hero Card (Weather & AQI on left, 12h/24h Clock on right; DTG on its own line)
        LinearLayout heroOuter = new LinearLayout(ctx);
        heroOuter.setOrientation(LinearLayout.VERTICAL);
        heroOuter.setBackground(createCardDrawable(null, null));
        int hp = UiUtils.dpToPx(ctx, 16);
        heroOuter.setPadding(hp, hp, hp, hp);

        LinearLayout heroCard = new LinearLayout(ctx);
        heroCard.setOrientation(LinearLayout.HORIZONTAL);
        heroCard.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout heroLeft = new LinearLayout(ctx);
        heroLeft.setOrientation(LinearLayout.VERTICAL);
        heroLeft.setPadding(0, 0, UiUtils.dpToPx(ctx, 12), 0);

        cachedWeather = TaktoPrefs.loadWeatherCache(ctx);

        weatherPrimaryView = new TextView(ctx);
        weatherPrimaryView.setText(WeatherService.formatHeroPrimary(cachedWeather));
        weatherPrimaryView.setTextSize(19);
        weatherPrimaryView.setTypeface(TaktoFont.bold(ctx));
        weatherPrimaryView.setTextColor(UiUtils.COLOR_WHITE);
        heroLeft.addView(weatherPrimaryView);

        weatherMetaView = new TextView(ctx);
        weatherMetaView.setText(WeatherService.formatHeroMeta(cachedWeather));
        weatherMetaView.setTextSize(10);
        weatherMetaView.setTypeface(Typeface.MONOSPACE);
        weatherMetaView.setTextColor(Theme.ACCENT);
        weatherMetaView.setPadding(0, UiUtils.dpToPx(ctx, 2), 0, 0);
        heroLeft.addView(weatherMetaView);

        dateView = new TextView(ctx);
        dateView.setText(dateFormat.format(new Date()));
        dateView.setTextSize(11);
        dateView.setTypeface(TaktoFont.medium(ctx));
        dateView.setTextColor(UiUtils.COLOR_MUTED);
        dateView.setPadding(0, UiUtils.dpToPx(ctx, 2), 0, 0);
        heroLeft.addView(dateView);

        heroLeft.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showWeatherDialog();
            }
        });

        heroCard.addView(heroLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        clockView = new TextView(ctx);
        clockView.setText(timeFormat.format(new Date()));
        clockView.setTextSize(Theme.TEXT_HERO);
        clockView.setTypeface(TaktoFont.bold(ctx));
        clockView.setTextColor(Theme.ACCENT);
        clockView.setSingleLine(true);
        heroCard.addView(clockView);

        heroOuter.addView(heroCard);

        dtgClockView = new TextView(ctx);
        dtgClockView.setTextSize(18);
        dtgClockView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        dtgClockView.setTextColor(Theme.ACCENT);
        dtgClockView.setPadding(0, UiUtils.dpToPx(ctx, 8), 0, 0);
        dtgClockView.setVisibility(View.GONE);
        heroOuter.addView(dtgClockView);

        weatherSparklineView = new HourlySparklineView(ctx);
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtils.dpToPx(ctx, 40));
        spLp.topMargin = UiUtils.dpToPx(ctx, 10);
        weatherSparklineView.setLayoutParams(spLp);
        if (cachedWeather != null && cachedWeather.hourlyTemps != null && cachedWeather.hourlyTemps.length >= 4) {
            weatherSparklineView.setHourlyTemps(cachedWeather.hourlyTemps);
            weatherSparklineView.setVisibility(View.VISIBLE);
        } else {
            weatherSparklineView.setVisibility(View.GONE);
        }
        heroOuter.addView(weatherSparklineView);

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 4));
        contentLayout.addView(heroOuter, heroLp);

        worldClockView = new TextView(ctx);
        worldClockView.setTextSize(Theme.TEXT_XS);
        worldClockView.setTypeface(Typeface.MONOSPACE);
        worldClockView.setTextColor(Theme.MUTED);
        worldClockView.setPadding(UiUtils.dpToPx(ctx, 2), 0, UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 10));
        worldClockView.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                showWorldClockDialog();
            }
        });
        contentLayout.addView(worldClockView);

        // 2. Metrics Row (3-Column)
        LinearLayout statsRow = new LinearLayout(ctx);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setWeightSum(3.0f);

        statNotesView = createStatCard("NOTES", "0", "#FFFFFF");
        statTasksView = createStatCard("TASKS", "0", "#FFFFFF");
        statExpensesView = createStatCard("EXPENSE", "$0", "#E8EE00");

        int m = UiUtils.dpToPx(ctx, 4);
        LinearLayout.LayoutParams p1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        p1.setMargins(0, 0, m, 0);
        statsRow.addView(statNotesView, p1);

        LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        p2.setMargins(m, 0, m, 0);
        statsRow.addView(statTasksView, p2);

        LinearLayout.LayoutParams p3 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
        p3.setMargins(m, 0, 0, 0);
        statsRow.addView(statExpensesView, p3);

        contentLayout.addView(statsRow);

        expenseBreakdownView = new TextView(ctx);
        expenseBreakdownView.setText("Week $0.00  ·  Month $0.00");
        expenseBreakdownView.setTextSize(Theme.TEXT_XS);
        expenseBreakdownView.setTypeface(Typeface.MONOSPACE);
        expenseBreakdownView.setTextColor(Theme.MUTED);
        expenseBreakdownView.setGravity(Gravity.END);
        expenseBreakdownView.setPadding(0, UiUtils.dpToPx(ctx, 6), 0, 0);
        OnClickListener budgetClick = new OnClickListener() {
            @Override
            public void onClick(View v) {
                showExpenseSummaryDialog();
            }
        };
        statExpensesView.setOnClickListener(budgetClick);
        expenseBreakdownView.setOnClickListener(budgetClick);
        contentLayout.addView(expenseBreakdownView);

        // 2b. Compact Device Status & Torch Strip
        deviceStatusTile = createDeviceStatusTile(ctx);
        contentLayout.addView(deviceStatusTile);

        // 2b2. Digital Wellbeing Card
        wellbeingTitleView = new TextView(ctx);
        wellbeingTitleView.setText("Digital Wellbeing");
        wellbeingTitleView.setTextSize(Theme.TEXT_MD);
        wellbeingTitleView.setTypeface(TaktoFont.bold(ctx));
        wellbeingTitleView.setTextColor(Theme.WHITE);
        wellbeingTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(wellbeingTitleView);

        wellbeingContainer = new LinearLayout(ctx);
        wellbeingContainer.setOrientation(LinearLayout.VERTICAL);
        wellbeingContainer.setBackground(Theme.card(ctx));
        int wp = UiUtils.dpToPx(ctx, 14);
        wellbeingContainer.setPadding(wp, wp, wp, wp);
        contentLayout.addView(wellbeingContainer);
        refreshWellbeing();

        // 2b3. Inline Media Controls Card (shown when active MediaSession is playing/paused)
        mediaContainer = new LinearLayout(ctx);
        mediaContainer.setOrientation(LinearLayout.VERTICAL);
        mediaContainer.setBackground(Theme.card(ctx));
        int mp = UiUtils.dpToPx(ctx, 14);
        mediaContainer.setPadding(mp, UiUtils.dpToPx(ctx, 12), mp, UiUtils.dpToPx(ctx, 12));
        LinearLayout.LayoutParams mediaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mediaLp.topMargin = UiUtils.dpToPx(ctx, 12);
        mediaContainer.setVisibility(View.GONE);
        contentLayout.addView(mediaContainer, mediaLp);

        // 2c. Compact Notifications Hub
        notifTitleView = new TextView(ctx);
        notifTitleView.setText("Notifications");
        notifTitleView.setTextSize(Theme.TEXT_MD);
        notifTitleView.setTypeface(TaktoFont.bold(ctx));
        notifTitleView.setTextColor(Theme.WHITE);
        notifTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(notifTitleView);

        notifContainer = new LinearLayout(ctx);
        notifContainer.setOrientation(LinearLayout.VERTICAL);
        notifContainer.setBackground(Theme.card(ctx));
        notifContainer.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 12));
        UiUtils.enableSmoothLayout(notifContainer);
        contentLayout.addView(notifContainer);
        refreshNotifications();

        // 3. Quick Action Tiles Container (Pinned Apps)
        quickTitleView = new TextView(ctx);
        quickTitleView.setText("Quick Launch");
        quickTitleView.setTextSize(Theme.TEXT_MD);
        quickTitleView.setTypeface(TaktoFont.bold(ctx));
        quickTitleView.setTextColor(Theme.WHITE);
        quickTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(quickTitleView);

        quickLaunchContainer = new LinearLayout(ctx);
        quickLaunchContainer.setOrientation(LinearLayout.VERTICAL);
        contentLayout.addView(quickLaunchContainer);
        refreshQuickLaunch();

        // 4. Active Tasks Container
        taskSectionTitleView = new TextView(ctx);
        taskSectionTitleView.setText("Tasks");
        taskSectionTitleView.setTextSize(Theme.TEXT_MD);
        taskSectionTitleView.setTypeface(TaktoFont.bold(ctx));
        taskSectionTitleView.setTextColor(Theme.WHITE);
        taskSectionTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(taskSectionTitleView);

        taskContainer = new LinearLayout(ctx);
        taskContainer.setOrientation(LinearLayout.VERTICAL);
        taskContainer.setBackground(Theme.card(ctx));
        taskContainer.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14));
        UiUtils.enableSmoothLayout(taskContainer);
        contentLayout.addView(taskContainer);

        // 5. Focus Timer Tile
        timerTitleView = new TextView(ctx);
        timerTitleView.setText("Timer");
        timerTitleView.setTextSize(Theme.TEXT_MD);
        timerTitleView.setTypeface(TaktoFont.bold(ctx));
        timerTitleView.setTextColor(Theme.WHITE);
        timerTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(timerTitleView);
        timerTileView = createTimerTile(ctx);
        contentLayout.addView(timerTileView);

        // 6. Unit Converter Tile
        convTitleView = new TextView(ctx);
        convTitleView.setText("Converter");
        convTitleView.setTextSize(Theme.TEXT_MD);
        convTitleView.setTypeface(TaktoFont.bold(ctx));
        convTitleView.setTextColor(Theme.WHITE);
        convTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(convTitleView);
        converterTileView = createConverterTile(ctx);
        contentLayout.addView(converterTileView);

        // 7. Native Terminal & Agent Tile (agy / claude / sh)
        terminalTitleView = new TextView(ctx);
        terminalTitleView.setText("Terminal & Agent");
        terminalTitleView.setTextSize(Theme.TEXT_MD);
        terminalTitleView.setTypeface(TaktoFont.bold(ctx));
        terminalTitleView.setTextColor(Theme.WHITE);
        terminalTitleView.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(terminalTitleView);
        terminalTileView = createTerminalTile(ctx);
        contentLayout.addView(terminalTileView);

        // 8. Android AppWidgets Host Section
        LinearLayout widgetsHeader = new LinearLayout(ctx);
        widgetsHeader.setOrientation(LinearLayout.HORIZONTAL);
        widgetsHeader.setGravity(Gravity.CENTER_VERTICAL);
        widgetsHeader.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));

        widgetsTitleView = new TextView(ctx);
        widgetsTitleView.setText("Widgets");
        widgetsTitleView.setTextSize(Theme.TEXT_MD);
        widgetsTitleView.setTypeface(TaktoFont.bold(ctx));
        widgetsTitleView.setTextColor(Theme.WHITE);
        widgetsHeader.addView(widgetsTitleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView addWidgetBtn = createUtilityChip("+ WIDGET", "#E8EE00");
        addWidgetBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (widgetActionListener != null) {
                    widgetActionListener.onRequestAddWidget();
                }
            }
        });
        widgetsHeader.addView(addWidgetBtn);
        contentLayout.addView(widgetsHeader);

        widgetsContainer = new LinearLayout(ctx);
        widgetsContainer.setOrientation(LinearLayout.VERTICAL);
        contentLayout.addView(widgetsContainer);

        applyTileVisibility();
        addView(contentLayout);
    }

    private TextView timerActionBtn;
    private int timerLastPresetMins = 5;

    private View createTimerTile(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createCardDrawable(null, null));
        int pad = UiUtils.dpToPx(ctx, 14);
        card.setPadding(pad, pad, pad, pad);

        LinearLayout mainRow = new LinearLayout(ctx);
        mainRow.setOrientation(LinearLayout.HORIZONTAL);
        mainRow.setGravity(Gravity.CENTER_VERTICAL);

        timerDisplayView = new TextView(ctx);
        timerDisplayView.setText("00  05  00");
        timerDisplayView.setTextSize(26);
        timerDisplayView.setTypeface(TaktoFont.bold(ctx));
        timerDisplayView.setTextColor(UiUtils.COLOR_MUTED);
        mainRow.addView(timerDisplayView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView resetBtn = new TextView(ctx);
        resetBtn.setText("Reset");
        resetBtn.setTextSize(13);
        resetBtn.setTypeface(TaktoFont.medium(ctx));
        resetBtn.setTextColor(UiUtils.COLOR_MUTED);
        resetBtn.setPadding(UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 8));
        resetBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (timerRunning) {
                    timerHandler.removeCallbacks(timerTick);
                    timerRunning = false;
                } else {
                    if (timerLastPresetMins == 1) timerLastPresetMins = 5;
                    else if (timerLastPresetMins == 5) timerLastPresetMins = 15;
                    else if (timerLastPresetMins == 15) timerLastPresetMins = 25;
                    else timerLastPresetMins = 1;
                }
                timerSecondsLeft = timerLastPresetMins * 60;
                updateTimerDisplay();
            }
        });
        mainRow.addView(resetBtn);

        timerActionBtn = new TextView(ctx);
        timerActionBtn.setText("Start");
        timerActionBtn.setTextSize(14);
        timerActionBtn.setTypeface(TaktoFont.bold(ctx));
        timerActionBtn.setTextColor(Color.BLACK);
        timerActionBtn.setGravity(Gravity.CENTER);
        timerActionBtn.setBackground(UiUtils.flatCard(ctx, UiUtils.COLOR_YELLOW, 10));
        UiUtils.attachPressAnimation(timerActionBtn);
        timerActionBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (timerRunning) {
                    timerHandler.removeCallbacks(timerTick);
                    timerRunning = false;
                } else {
                    if (timerSecondsLeft <= 0) {
                        timerSecondsLeft = timerLastPresetMins * 60;
                    }
                    timerRunning = true;
                    timerHandler.postDelayed(timerTick, 1000);
                }
                updateTimerDisplay();
            }
        });
        mainRow.addView(timerActionBtn, new LinearLayout.LayoutParams(
                UiUtils.dpToPx(ctx, 78), UiUtils.dpToPx(ctx, 54)));
        card.addView(mainRow);
        return card;
    }

    private void updateTimerDisplay() {
        if (timerDisplayView == null) return;
        int h = timerSecondsLeft / 3600;
        int m = (timerSecondsLeft % 3600) / 60;
        int s = timerSecondsLeft % 60;
        timerDisplayView.setText(String.format(Locale.US, "%02d  %02d  %02d", h, m, s));
        timerDisplayView.setTextColor(timerRunning ? UiUtils.COLOR_WHITE : UiUtils.COLOR_MUTED);
        if (timerActionBtn != null) {
            timerActionBtn.setText(timerRunning ? "Stop" : "Start");
        }
    }

    private View createConverterTile(Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(createCardDrawable("#080A0E", "#1E2630"));
        int pad = UiUtils.dpToPx(ctx, 14);
        card.setPadding(pad, pad, pad, pad);

        final int[] modeIndex = new int[]{0};

        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText input = new EditText(ctx);
        input.setHint("100");
        input.setHintTextColor(Color.parseColor("#4B5565"));
        input.setTextColor(Color.WHITE);
        input.setTextSize(14);
        input.setTypeface(Typeface.MONOSPACE);
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        input.setBackgroundColor(Color.TRANSPARENT);

        final TextView modeBtn = createUtilityChip(UnitConverter.LABELS[0], "#BD93F9");

        final TextView output = new TextView(ctx);
        output.setText("—");
        output.setTextSize(16);
        output.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        output.setTextColor(Color.parseColor("#BD93F9"));
        output.setPadding(0, UiUtils.dpToPx(ctx, 4), 0, 0);

        final Runnable updateOutput = new Runnable() {
            @Override
            public void run() {
                String raw = input.getText().toString().trim();
                if (raw.isEmpty()) {
                    output.setText("—");
                    return;
                }
                try {
                    double v = Double.parseDouble(raw);
                    output.setText(UnitConverter.convert(v, UnitConverter.MODES[modeIndex[0]]));
                } catch (Exception e) {
                    output.setText("—");
                }
            }
        };

        modeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                modeIndex[0] = (modeIndex[0] + 1) % UnitConverter.MODES.length;
                modeBtn.setText(UnitConverter.LABELS[modeIndex[0]]);
                updateOutput.run();
            }
        });

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { updateOutput.run(); }
        });

        inputRow.addView(input, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        inputRow.addView(modeBtn);
        card.addView(inputRow);
        card.addView(output);
        return card;
    }

    private View createTerminalTile(final Context ctx) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Theme.card(ctx));
        int p = UiUtils.dpToPx(ctx, 14);
        card.setPadding(p, p, p, p);

        LinearLayout chipsRow = new LinearLayout(ctx);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 8));

        TextView agyBtn = createUtilityChip("AGY", "#E8EE00");
        agyBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                executeTerminalCommand("agy");
            }
        });
        chipsRow.addView(agyBtn);

        TextView claudeBtn = createUtilityChip("CLAUDE", "#FFFFFF");
        claudeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                executeTerminalCommand("claude");
            }
        });
        chipsRow.addView(claudeBtn);

        TextView termuxBtn = createUtilityChip("TERMUX", "#8892B0");
        termuxBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!TermuxBridge.openTermuxApp(ctx)) {
                    Toast.makeText(ctx, "Termux not installed", Toast.LENGTH_SHORT).show();
                }
            }
        });
        chipsRow.addView(termuxBtn);

        TextView clearBtn = createUtilityChip("CLEAR", "#8892B0");
        clearBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                terminalLog.setLength(0);
                terminalLog.append("$ ready");
                if (terminalOutputView != null) {
                    terminalOutputView.setText(terminalLog.toString());
                }
            }
        });
        chipsRow.addView(clearBtn);
        card.addView(chipsRow);

        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        final EditText cmdInput = new EditText(ctx);
        cmdInput.setHint("> command or agy <prompt>");
        cmdInput.setHintTextColor(Color.parseColor("#5A6275"));
        cmdInput.setTextColor(Color.WHITE);
        cmdInput.setTextSize(12);
        cmdInput.setTypeface(Typeface.MONOSPACE);
        cmdInput.setSingleLine(true);
        cmdInput.setBackgroundColor(Color.TRANSPARENT);
        inputRow.addView(cmdInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView runBtn = createUtilityChip("RUN", "#E8EE00");
        runBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                String cmd = cmdInput.getText().toString().trim();
                if (!cmd.isEmpty()) {
                    cmdInput.setText("");
                    executeTerminalCommand(cmd);
                }
            }
        });
        inputRow.addView(runBtn);
        card.addView(inputRow);

        terminalOutputView = new TextView(ctx);
        terminalOutputView.setText(terminalLog.toString());
        terminalOutputView.setTextSize(11);
        terminalOutputView.setTypeface(Typeface.MONOSPACE);
        terminalOutputView.setTextColor(Color.parseColor("#C8D0E0"));
        terminalOutputView.setPadding(0, UiUtils.dpToPx(ctx, 8), 0, 0);
        terminalOutputView.setMaxLines(10);
        card.addView(terminalOutputView);

        return card;
    }

    public void executeTerminalCommand(final String rawCommand) {
        String cmd = rawCommand != null ? rawCommand.trim() : "";
        if (cmd.isEmpty()) return;

        if (cmd.equals("agy") || cmd.startsWith("agy ")
                || cmd.equals("claude") || cmd.startsWith("claude ")
                || cmd.startsWith("termux ")) {
            String forwarded = cmd.startsWith("termux ") ? cmd.substring(7).trim() : cmd;
            appendTerminalLine("$ termux -> " + forwarded);
            if (terminalAgentListener != null) {
                terminalAgentListener.onLaunchAgentInTermux(forwarded);
            }
            return;
        }

        final String clean = cmd.startsWith(">") ? cmd.substring(1).trim() : cmd;
        appendTerminalLine("$ " + clean);
        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                final String result = TermuxBridge.runLocalShell(clean);
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        appendTerminalLine(result);
                    }
                });
            }
        });
    }

    private void appendTerminalLine(String text) {
        if (text == null || text.isEmpty()) return;
        terminalLog.append('\n').append(text);
        if (terminalLog.length() > 1400) {
            terminalLog.delete(0, terminalLog.length() - 1000);
        }
        if (terminalOutputView != null) {
            terminalOutputView.setText(terminalLog.toString());
        }
    }

    private TextView createUtilityChip(String text, String colorHex) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(10);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setBackground(createCardDrawable("#0E1218", "#1E2630"));
        tv.setPadding(UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
        tv.setLayoutParams(lp);
        return tv;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        timeTickReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateTimeDisplay();
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_TIME_TICK);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        filter.addAction(Intent.ACTION_BATTERY_CHANGED);
        try {
            getContext().registerReceiver(timeTickReceiver, filter);
        } catch (Exception ignored) {
        }
        registerTorchCallback();
        updateTimeDisplay();
        syncDtgTicker();
        refreshDeviceStatus();
        maybeRefreshWeather(false);
    }

    private void maybeRefreshWeather(boolean force) {
        final Context ctx = getContext();
        if (!force && !TaktoPrefs.isWeatherEnabled(ctx)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!force && cachedWeather != null && (now - cachedWeather.updatedAtMs) < 30 * 60 * 1000L) {
            return;
        }
        if (force) {
            TaktoPrefs.setWeatherEnabled(ctx, true);
        }
        String city = TaktoPrefs.getWeatherLocationName(ctx);
        double lat = TaktoPrefs.getWeatherLat(ctx);
        double lon = TaktoPrefs.getWeatherLon(ctx);
        WeatherService.fetchWeatherAsync(ctx, lat, lon, city, new WeatherService.WeatherCallback() {
            @Override
            public void onWeatherResult(WeatherService.WeatherData data, String error) {
                if (data != null) {
                    cachedWeather = data;
                    if (weatherPrimaryView != null) {
                        weatherPrimaryView.setText(WeatherService.formatHeroPrimary(data));
                    }
                    if (weatherMetaView != null) {
                        weatherMetaView.setText(WeatherService.formatHeroMeta(data));
                    }
                    if (weatherSparklineView != null) {
                        if (data.hourlyTemps != null && data.hourlyTemps.length >= 4) {
                            weatherSparklineView.setHourlyTemps(data.hourlyTemps);
                            weatherSparklineView.setVisibility(View.VISIBLE);
                        } else {
                            weatherSparklineView.setVisibility(View.GONE);
                        }
                    }
                }
            }
        });
    }

    private void showWeatherDialog() {
        final Context ctx = getContext();
        String title = "Weather & AQI // " + TaktoPrefs.getWeatherLocationName(ctx);
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(title)
                .setMessage(WeatherService.formatFullDetails(cachedWeather))
                .setPositiveButton("Refresh", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Toast.makeText(ctx, "Refreshing weather...", Toast.LENGTH_SHORT).show();
                        maybeRefreshWeather(true);
                    }
                })
                .setNeutralButton("Set City", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        showCityPickerDialog();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showCityPickerDialog() {
        final Context ctx = getContext();
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Select Weather City")
                .setItems(WeatherService.CITY_NAMES, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        TaktoPrefs.setWeatherLocation(ctx,
                                WeatherService.CITY_NAMES[which],
                                WeatherService.CITY_LATS[which],
                                WeatherService.CITY_LONS[which]);
                        maybeRefreshWeather(true);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        dtgTickerActive = false;
        timerHandler.removeCallbacks(clockSecondsRunnable);
        timerHandler.removeCallbacks(timerTick);
        if (timeTickReceiver != null) {
            try {
                getContext().unregisterReceiver(timeTickReceiver);
            } catch (Exception ignored) {
            }
            timeTickReceiver = null;
        }
        if (torchCallback != null) {
            try {
                CameraManager cm = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
                if (cm != null) cm.unregisterTorchCallback(torchCallback);
            } catch (Exception ignored) {
            }
            torchCallback = null;
        }
    }

    private void updateTimeDisplay() {
        updateTimeFormat();
        long nowMs = System.currentTimeMillis();
        Date now = new Date(nowMs);
        String mode = TaktoPrefs.getClockMode(getContext());
        if (clockView != null && dtgClockView != null) {
            if (TaktoPrefs.CLOCK_DTG.equals(mode)) {
                clockView.setVisibility(View.GONE);
                dtgClockView.setVisibility(View.VISIBLE);
                dtgClockView.setTextColor(Theme.ACCENT);
                dtgClockView.setText(TaktoPrefs.formatMilitaryDtg(nowMs, java.time.ZoneId.systemDefault()));
            } else {
                dtgClockView.setVisibility(View.GONE);
                clockView.setVisibility(View.VISIBLE);
                clockView.setTextSize(Theme.TEXT_HERO);
                clockView.setTypeface(TaktoFont.bold(getContext()));
                clockView.setTextColor(Theme.ACCENT);
                clockView.setText(timeFormat.format(now));
            }
        }
        if (dateView != null) {
            dateView.setText(dateFormat.format(now).toUpperCase(Locale.US));
        }
        if (worldClockView != null) {
            List<String> zones = TaktoPrefs.getWorldClockZones(getContext());
            if (zones.isEmpty()) {
                worldClockView.setText("World Clock: Tap to configure");
            } else {
                worldClockView.setText(TaktoPrefs.formatWorldClocks(nowMs, zones));
            }
        }
        refreshDeviceStatus();
    }

    private void showWorldClockDialog() {
        final Context ctx = getContext();
        final String[] zones = TaktoPrefs.AVAILABLE_WORLD_ZONES;
        final String[] labels = TaktoPrefs.AVAILABLE_WORLD_LABELS;
        final List<String> current = TaktoPrefs.getWorldClockZones(ctx);
        final boolean[] checked = new boolean[zones.length];
        for (int i = 0; i < zones.length; i++) {
            checked[i] = current.contains(zones[i]);
        }
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("World Clock Timezones")
                .setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                        checked[which] = isChecked;
                    }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        List<String> next = new java.util.ArrayList<>();
                        for (int i = 0; i < zones.length; i++) {
                            if (checked[i]) next.add(zones[i]);
                        }
                        TaktoPrefs.setWorldClockZones(ctx, next);
                        updateTimeDisplay();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private View createDeviceStatusTile(final Context ctx) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Theme.card(ctx));
        int p = UiUtils.dpToPx(ctx, 12);
        row.setPadding(p, p, p, p);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.setMargins(0, UiUtils.dpToPx(ctx, 10), 0, 0);
        row.setLayoutParams(rowLp);

        deviceStatusView = new TextView(ctx);
        deviceStatusView.setText("BAT --%  ·  FREE -- GB");
        deviceStatusView.setTextSize(Theme.TEXT_XS);
        deviceStatusView.setTypeface(Typeface.MONOSPACE);
        deviceStatusView.setTextColor(Theme.WHITE);
        row.addView(deviceStatusView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        torchToggleBtn = createUtilityChip("TORCH OFF", "#FFFFFF");
        LinearLayout.LayoutParams btnLp = (LinearLayout.LayoutParams) torchToggleBtn.getLayoutParams();
        btnLp.setMargins(UiUtils.dpToPx(ctx, 8), 0, 0, 0);
        torchToggleBtn.setLayoutParams(btnLp);
        torchToggleBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleTorch();
            }
        });
        row.addView(torchToggleBtn);
        return row;
    }

    private void refreshDeviceStatus() {
        if (deviceStatusView == null) return;
        Context ctx = getContext();
        int pct = -1;
        boolean charging = false;
        try {
            Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int plugged = bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (level >= 0 && scale > 0) {
                    pct = (level * 100) / scale;
                }
                charging = plugged != 0;
            }
        } catch (Exception ignored) {
        }

        String freeStr = "--";
        try {
            StatFs stat = new StatFs(Environment.getDataDirectory().getPath());
            double freeGb = stat.getAvailableBytes() / (1024.0 * 1024.0 * 1024.0);
            freeStr = String.format(Locale.US, "%.1f GB", freeGb);
        } catch (Exception ignored) {
        }

        String batStr = pct >= 0 ? (pct + "%" + (charging ? " ⚡" : "")) : "--%";
        deviceStatusView.setText("BAT " + batStr + "  ·  FREE " + freeStr);
    }

    private String resolveTorchCameraId(CameraManager cm) {
        if (torchCameraId != null) return torchCameraId;
        try {
            for (String id : cm.getCameraIdList()) {
                Boolean hasFlash = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (Boolean.TRUE.equals(hasFlash)) {
                    torchCameraId = id;
                    return id;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void registerTorchCallback() {
        if (torchCallback != null) return;
        try {
            final CameraManager cm = (CameraManager) getContext().getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) return;
            final String camId = resolveTorchCameraId(cm);
            if (camId == null) return;
            torchCallback = new CameraManager.TorchCallback() {
                @Override
                public void onTorchModeChanged(String cameraId, boolean enabled) {
                    if (camId.equals(cameraId)) {
                        torchEnabled = enabled;
                        updateTorchButton();
                    }
                }
            };
            cm.registerTorchCallback(torchCallback, timerHandler);
        } catch (Exception ignored) {
        }
    }

    private void toggleTorch() {
        Context ctx = getContext();
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) {
                Toast.makeText(ctx, "Camera service unavailable", Toast.LENGTH_SHORT).show();
                return;
            }
            String camId = resolveTorchCameraId(cm);
            if (camId == null) {
                Toast.makeText(ctx, "No flashlight hardware found", Toast.LENGTH_SHORT).show();
                return;
            }
            boolean next = !torchEnabled;
            cm.setTorchMode(camId, next);
            torchEnabled = next;
            updateTorchButton();
        } catch (Exception e) {
            Toast.makeText(ctx, "Torch unavailable: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void updateTorchButton() {
        if (torchToggleBtn == null) return;
        torchToggleBtn.setText(torchEnabled ? "TORCH ON" : "TORCH OFF");
        torchToggleBtn.setTextColor(torchEnabled ? Theme.ACCENT : Theme.WHITE);
    }

    private TextView createStatCard(String label, String value, String colorHex) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(label + "\n" + value);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.bold(ctx));
        tv.setTextColor(Color.parseColor(colorHex));
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 12));
        tv.setBackground(createCardDrawable("#0E1218", "#1E2630"));
        return tv;
    }

    public void refreshQuickLaunch() {
        if (quickLaunchContainer == null) return;
        Context ctx = getContext();
        quickLaunchContainer.removeAllViews();

        List<TaktoPrefs.PinnedApp> pinned = TaktoPrefs.getPinnedApps(ctx);
        if (pinned.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("Long-press any app in // APPS to pin here");
            empty.setTextSize(11);
            empty.setTypeface(Typeface.MONOSPACE);
            empty.setTextColor(Color.parseColor("#667085"));
            empty.setPadding(0, UiUtils.dpToPx(ctx, 4), 0, UiUtils.dpToPx(ctx, 4));
            quickLaunchContainer.addView(empty);
            return;
        }

        int m = UiUtils.dpToPx(ctx, 4);
        for (int i = 0; i < pinned.size(); i += 2) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setWeightSum(2.0f);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rowParams.setMargins(0, UiUtils.dpToPx(ctx, 8), 0, 0);
            }

            TaktoPrefs.PinnedApp left = pinned.get(i);
            LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
            lp1.setMargins(0, 0, m, 0);
            row.addView(createActionTile(left.label.toUpperCase(Locale.US), left.packageName), lp1);

            if (i + 1 < pinned.size()) {
                TaktoPrefs.PinnedApp right = pinned.get(i + 1);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f);
                lp2.setMargins(m, 0, 0, 0);
                row.addView(createActionTile(right.label.toUpperCase(Locale.US), right.packageName), lp2);
            } else {
                View spacer = new View(ctx);
                LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, 0, 1.0f);
                lp2.setMargins(m, 0, 0, 0);
                row.addView(spacer, lp2);
            }

            quickLaunchContainer.addView(row, rowParams);
        }
    }

    private View createActionTile(final String label, final String packageName) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextColor(Color.WHITE);
        tv.setSingleLine(true);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 12));
        tv.setBackground(createCardDrawable("#0E1218", "#FFC86B"));

        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent intent = getContext().getPackageManager().getLaunchIntentForPackage(packageName);
                if (intent != null) {
                    getContext().startActivity(intent);
                } else {
                    Toast.makeText(getContext(), label + " not installed", Toast.LENGTH_SHORT).show();
                }
            }
        });

        tv.setOnLongClickListener(new OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                TaktoPrefs.unpinApp(getContext(), packageName);
                Toast.makeText(getContext(), "Unpinned " + label, Toast.LENGTH_SHORT).show();
                refreshQuickLaunch();
                return true;
            }
        });
        UiUtils.attachPressAnimation(tv);
        return tv;
    }

    public void refreshData(final TaktoDbHelper db) {
        this.lastDbHelper = db;
        updateTimeDisplay();
        refreshWellbeing();

        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                final TaktoDbHelper.Stats stats = db.getTodayStats();
                final List<TaktoDbHelper.Entry> tasks = db.getActiveTasks();

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        statNotesView.setText("NOTES\n" + stats.noteCount);
                        statTasksView.setText("TASKS\n" + stats.activeTaskCount);
                        statExpensesView.setText(String.format(Locale.US, "EXPENSE\n$%.2f", stats.expenseTotal));
                        lastWeeklyExpense = stats.weeklyExpenseTotal;
                        lastMonthlyExpense = stats.monthlyExpenseTotal;
                        updateExpenseBreakdownDisplay();

                        taskContainer.removeAllViews();
                        if (tasks.isEmpty()) {
                            TextView emptyTv = new TextView(getContext());
                            emptyTv.setText("No active tasks.\nType 't <task>' below to capture.");
                            emptyTv.setTextSize(11);
                            emptyTv.setTypeface(Typeface.MONOSPACE);
                            emptyTv.setTextColor(Color.parseColor("#8892B0"));
                            emptyTv.setPadding(UiUtils.dpToPx(getContext(), 4), UiUtils.dpToPx(getContext(), 8), 0, 0);
                            taskContainer.addView(emptyTv);
                        } else {
                            for (final TaktoDbHelper.Entry t : tasks) {
                                LinearLayout taskRow = new LinearLayout(getContext());
                                taskRow.setOrientation(LinearLayout.HORIZONTAL);
                                taskRow.setGravity(Gravity.CENTER_VERTICAL);
                                taskRow.setPadding(0, UiUtils.dpToPx(getContext(), 6), 0, UiUtils.dpToPx(getContext(), 6));

                                CheckBox cb = new CheckBox(getContext());
                                cb.setChecked(t.isDone());
                                cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                                    @Override
                                    public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                                        if (taskListener != null) {
                                            taskListener.onTaskToggled(t.id, t.content, isChecked);
                                        }
                                    }
                                });
                                taskRow.addView(cb);

                                TextView taskText = new TextView(getContext());
                                taskText.setText(t.content);
                                taskText.setTextSize(12);
                                taskText.setTypeface(Typeface.MONOSPACE);
                                taskText.setTextColor(Color.WHITE);
                                taskText.setPadding(UiUtils.dpToPx(getContext(), 6), 0, 0, 0);
                                taskRow.addView(taskText);

                                taskRow.setOnLongClickListener(new OnLongClickListener() {
                                    @Override
                                    public boolean onLongClick(View v) {
                                        showTaskActionDialog(t);
                                        return true;
                                    }
                                });

                                taskContainer.addView(taskRow);
                            }
                        }
                    }
                });
            }
        });
    }

    private void showTaskActionDialog(final TaktoDbHelper.Entry task) {
        UiUtils.showEntryActionDialog(
                getContext(),
                "Edit TASK",
                task.content,
                new UiUtils.OnEditConfirmListener() {
                    @Override
                    public void onEditConfirmed(String newContent) {
                        if (taskListener != null) {
                            taskListener.onTaskEdited(task.id, task.content, newContent);
                        }
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        showDeleteTaskDialog(task);
                    }
                });
    }

    private void showDeleteTaskDialog(final TaktoDbHelper.Entry task) {
        new AlertDialog.Builder(getContext(), AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Delete Task")
                .setMessage("Delete task from SQLite and Logseq?\n\n\"" + task.content + "\"")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (taskListener != null) {
                            taskListener.onTaskDeleted(task.id, task.content);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /**
     * Smooth 24-hour temperature sparkline curve with translucent accent fill and current-hour marker.
     */
    private static class HourlySparklineView extends View {
        private double[] temps = new double[0];
        private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path linePath = new Path();
        private final Path fillPath = new Path();

        HourlySparklineView(Context ctx) {
            super(ctx);
            linePaint.setStyle(Paint.Style.STROKE);
            linePaint.setStrokeWidth(UiUtils.dpToPx(ctx, 2));
            linePaint.setStrokeCap(Paint.Cap.ROUND);
            linePaint.setStrokeJoin(Paint.Join.ROUND);

            fillPaint.setStyle(Paint.Style.FILL);
            dotPaint.setStyle(Paint.Style.FILL);

            textPaint.setTextSize(UiUtils.dpToPx(ctx, 10));
            textPaint.setTypeface(Typeface.MONOSPACE);
        }

        void setHourlyTemps(double[] temps) {
            this.temps = temps != null ? temps : new double[0];
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (temps == null || temps.length < 4) return;
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            double min = temps[0], max = temps[0];
            for (double t : temps) {
                if (t < min) min = t;
                if (t > max) max = t;
            }
            double span = Math.max(1.0, max - min);

            int padL = UiUtils.dpToPx(getContext(), 28);
            int padR = UiUtils.dpToPx(getContext(), 28);
            int padT = UiUtils.dpToPx(getContext(), 6);
            int padB = UiUtils.dpToPx(getContext(), 6);
            float plotW = Math.max(1f, w - padL - padR);
            float plotH = Math.max(1f, h - padT - padB);

            linePath.reset();
            fillPath.reset();

            int n = temps.length;
            float prevX = 0f, prevY = 0f;
            for (int i = 0; i < n; i++) {
                float x = padL + (plotW * i) / (n - 1);
                float norm = (float) ((temps[i] - min) / span);
                float y = padT + plotH * (1f - norm);
                if (i == 0) {
                    linePath.moveTo(x, y);
                    fillPath.moveTo(x, padT + plotH);
                    fillPath.lineTo(x, y);
                } else {
                    float midX = (prevX + x) * 0.5f;
                    linePath.cubicTo(midX, prevY, midX, y, x, y);
                    fillPath.cubicTo(midX, prevY, midX, y, x, y);
                }
                prevX = x;
                prevY = y;
            }
            fillPath.lineTo(padL + plotW, padT + plotH);
            fillPath.close();

            int accent = Theme.ACCENT;
            int topAlpha = Color.argb(64, Color.red(accent), Color.green(accent), Color.blue(accent));
            int botAlpha = Color.argb(0, Color.red(accent), Color.green(accent), Color.blue(accent));
            fillPaint.setShader(new LinearGradient(0, padT, 0, padT + plotH, topAlpha, botAlpha, Shader.TileMode.CLAMP));
            canvas.drawPath(fillPath, fillPaint);

            linePaint.setColor(accent);
            canvas.drawPath(linePath, linePaint);

            int curHour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
            int idx = Math.max(0, Math.min(n - 1, curHour));
            float dotX = padL + (plotW * idx) / (n - 1);
            float dotY = padT + plotH * (1f - (float) ((temps[idx] - min) / span));
            dotPaint.setColor(accent);
            canvas.drawCircle(dotX, dotY, UiUtils.dpToPx(getContext(), 3.5f), dotPaint);

            textPaint.setColor(Theme.MUTED);
            textPaint.setTextAlign(Paint.Align.LEFT);
            canvas.drawText(Math.round(min) + "°", 0, h - padB, textPaint);
            textPaint.setTextAlign(Paint.Align.RIGHT);
            canvas.drawText(Math.round(max) + "°", w, padT + UiUtils.dpToPx(getContext(), 8), textPaint);
        }
    }
}
