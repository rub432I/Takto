package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.Editable;
import android.text.InputType;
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
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import com.takto.launcher.util.UnitConverter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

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

    private final SimpleDateFormat dateFormat = new SimpleDateFormat("EEEE, MMMM dd, yyyy", Locale.US);
    private SimpleDateFormat timeFormat;

    private TextView clockView;
    private TextView dateView;
    private TextView statNotesView;
    private TextView statTasksView;
    private TextView statExpensesView;
    private TextView expenseBreakdownView;
    private TextView deviceStatusView;
    private TextView torchToggleBtn;
    private boolean torchEnabled = false;
    private String torchCameraId = null;
    private CameraManager.TorchCallback torchCallback;
    private LinearLayout quickLaunchContainer;
    private LinearLayout taskContainer;
    private OnTaskActionListener taskListener;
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

    private GradientDrawable createCardDrawable(String bgColor, String borderColor) {
        return Theme.card(getContext());
    }

    private void updateTimeFormat() {
        boolean is24 = TaktoPrefs.is24HourClock(getContext());
        timeFormat = new SimpleDateFormat(is24 ? "HH:mm" : "h:mm a", Locale.US);
    }

    public void refreshClockFormat() {
        updateTimeFormat();
        if (clockView != null) {
            clockView.setText(timeFormat.format(new Date()));
        }
    }

    private void init() {
        Context ctx = getContext();
        updateTimeFormat();
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(Color.BLACK);

        LinearLayout contentLayout = new LinearLayout(ctx);
        contentLayout.setOrientation(LinearLayout.VERTICAL);
        contentLayout.setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 36), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 96));
        UiUtils.enableSmoothLayout(contentLayout);

        // 1. Ratio "Today ->" Hero Card (Date on left, Clock on right)
        LinearLayout heroCard = new LinearLayout(ctx);
        heroCard.setOrientation(LinearLayout.HORIZONTAL);
        heroCard.setGravity(Gravity.CENTER_VERTICAL);
        heroCard.setBackground(createCardDrawable(null, null));
        int hp = UiUtils.dpToPx(ctx, 16);
        heroCard.setPadding(hp, hp, hp, hp);

        LinearLayout heroLeft = new LinearLayout(ctx);
        heroLeft.setOrientation(LinearLayout.VERTICAL);

        TextView todayTitle = new TextView(ctx);
        todayTitle.setText("Today →");
        todayTitle.setTextSize(22);
        todayTitle.setTypeface(TaktoFont.bold(ctx));
        todayTitle.setTextColor(UiUtils.COLOR_WHITE);
        heroLeft.addView(todayTitle);

        dateView = new TextView(ctx);
        dateView.setText(dateFormat.format(new Date()));
        dateView.setTextSize(12);
        dateView.setTypeface(TaktoFont.medium(ctx));
        dateView.setTextColor(UiUtils.COLOR_MUTED);
        dateView.setPadding(0, UiUtils.dpToPx(ctx, 2), 0, 0);
        heroLeft.addView(dateView);

        heroCard.addView(heroLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        clockView = new TextView(ctx);
        clockView.setText(timeFormat.format(new Date()));
        clockView.setTextSize(Theme.TEXT_HERO);
        clockView.setTypeface(TaktoFont.bold(ctx));
        clockView.setTextColor(Theme.ACCENT);
        heroCard.addView(clockView);

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        heroLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 10));
        contentLayout.addView(heroCard, heroLp);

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
        contentLayout.addView(expenseBreakdownView);

        // 2b. Compact Device Status & Torch Strip
        contentLayout.addView(createDeviceStatusTile(ctx));

        // 3. Quick Action Tiles Container (Pinned Apps)
        TextView quickTitle = new TextView(ctx);
        quickTitle.setText("Quick Launch");
        quickTitle.setTextSize(Theme.TEXT_MD);
        quickTitle.setTypeface(TaktoFont.bold(ctx));
        quickTitle.setTextColor(Theme.WHITE);
        quickTitle.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(quickTitle);

        quickLaunchContainer = new LinearLayout(ctx);
        quickLaunchContainer.setOrientation(LinearLayout.VERTICAL);
        contentLayout.addView(quickLaunchContainer);
        refreshQuickLaunch();

        // 4. Active Tasks Container
        TextView taskSectionTitle = new TextView(ctx);
        taskSectionTitle.setText("Tasks");
        taskSectionTitle.setTextSize(Theme.TEXT_MD);
        taskSectionTitle.setTypeface(TaktoFont.bold(ctx));
        taskSectionTitle.setTextColor(Theme.WHITE);
        taskSectionTitle.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(taskSectionTitle);

        taskContainer = new LinearLayout(ctx);
        taskContainer.setOrientation(LinearLayout.VERTICAL);
        taskContainer.setBackground(Theme.card(ctx));
        taskContainer.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 14));
        UiUtils.enableSmoothLayout(taskContainer);
        contentLayout.addView(taskContainer);

        // 5. Focus Timer Tile
        TextView timerTitle = new TextView(ctx);
        timerTitle.setText("Timer");
        timerTitle.setTextSize(Theme.TEXT_MD);
        timerTitle.setTypeface(TaktoFont.bold(ctx));
        timerTitle.setTextColor(Theme.WHITE);
        timerTitle.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(timerTitle);
        contentLayout.addView(createTimerTile(ctx));

        // 6. Unit Converter Tile
        TextView convTitle = new TextView(ctx);
        convTitle.setText("Converter");
        convTitle.setTextSize(Theme.TEXT_MD);
        convTitle.setTypeface(TaktoFont.bold(ctx));
        convTitle.setTextColor(Theme.WHITE);
        convTitle.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, UiUtils.dpToPx(ctx, 8));
        contentLayout.addView(convTitle);
        contentLayout.addView(createConverterTile(ctx));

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
        refreshDeviceStatus();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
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
        Date now = new Date();
        clockView.setText(timeFormat.format(now));
        dateView.setText(dateFormat.format(now).toUpperCase(Locale.US));
        refreshDeviceStatus();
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
        updateTimeDisplay();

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
                        expenseBreakdownView.setText(String.format(
                                Locale.US, "WEEK: $%.2f  //  MONTH: $%.2f",
                                stats.weeklyExpenseTotal, stats.monthlyExpenseTotal));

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
}
