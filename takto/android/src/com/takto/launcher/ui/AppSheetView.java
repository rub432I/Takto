package com.takto.launcher.ui;

import android.animation.ValueAnimator;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Process;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.util.AnimUtils;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.Calendar;
import java.util.Locale;

/**
 * AppSheetView: Full-screen per-app dashboard with StorageStatsManager count-up,
 * 24-hour queryEvents bar chart, Info/Uninstall, and Lock/Mute/Goal controls.
 */
public class AppSheetView extends ScrollView {

    public interface OnAppSheetActionListener {
        void onAppStateChanged();
        void onClose();
    }

    private LinearLayout container;
    private TextView titleView;
    private TextView versionView;
    private TextView storageValueView;
    private TextView dataValueView;
    private HourlyBarChartView chartView;
    private TextView lockBtn;
    private TextView muteBtn;
    private String currentPkg;
    private String currentLabel;
    private OnAppSheetActionListener listener;

    public AppSheetView(Context context) {
        super(context);
        init();
    }

    public void setOnAppSheetActionListener(OnAppSheetActionListener listener) {
        this.listener = listener;
    }

    private void init() {
        Context ctx = getContext();
        setBackgroundColor(Color.parseColor("#EC000000"));
        setVerticalScrollBarEnabled(false);
        setVisibility(GONE);

        container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        int p = UiUtils.dpToPx(ctx, 20);
        container.setPadding(p, UiUtils.dpToPx(ctx, 36), p, UiUtils.dpToPx(ctx, 40));

        titleView = new TextView(ctx);
        titleView.setTextSize(28);
        titleView.setTypeface(TaktoFont.bold(ctx));
        titleView.setTextColor(Theme.WHITE);
        container.addView(titleView);

        versionView = new TextView(ctx);
        versionView.setTextSize(Theme.TEXT_XS);
        versionView.setTextColor(Theme.MUTED);
        versionView.setPadding(0, UiUtils.dpToPx(ctx, 2), 0, UiUtils.dpToPx(ctx, 16));
        container.addView(versionView);

        LinearLayout statsRow = new LinearLayout(ctx);
        statsRow.setOrientation(LinearLayout.HORIZONTAL);
        statsRow.setWeightSum(2.0f);

        storageValueView = createMetricBox(ctx, "STORAGE", "0 B");
        dataValueView = createMetricBox(ctx, "APP + CACHE", "0 B");
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp1.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
        statsRow.addView(storageValueView, lp1);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp2.setMargins(UiUtils.dpToPx(ctx, 6), 0, 0, 0);
        statsRow.addView(dataValueView, lp2);
        container.addView(statsRow);

        TextView chartTitle = new TextView(ctx);
        chartTitle.setText("24-HOUR ACTIVITY (00:00 – 20:00)");
        chartTitle.setTextSize(Theme.TEXT_XS);
        chartTitle.setTypeface(TaktoFont.bold(ctx));
        chartTitle.setTextColor(Theme.MUTED);
        chartTitle.setPadding(0, UiUtils.dpToPx(ctx, 18), 0, UiUtils.dpToPx(ctx, 8));
        container.addView(chartTitle);

        chartView = new HourlyBarChartView(ctx);
        chartView.setBackground(Theme.card(ctx));
        container.addView(chartView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtils.dpToPx(ctx, 130)));

        LinearLayout toggleRow = new LinearLayout(ctx);
        toggleRow.setOrientation(LinearLayout.HORIZONTAL);
        toggleRow.setWeightSum(2.0f);
        toggleRow.setPadding(0, UiUtils.dpToPx(ctx, 16), 0, 0);

        lockBtn = createActionPill(ctx, "Lock: OFF", false);
        lockBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPkg == null) return;
                boolean next = !TaktoPrefs.isPackageLocked(getContext(), currentPkg);
                TaktoPrefs.setPackageLocked(getContext(), currentPkg, next);
                refreshToggles();
                if (listener != null) listener.onAppStateChanged();
            }
        });
        LinearLayout.LayoutParams t1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        t1.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
        toggleRow.addView(lockBtn, t1);

        muteBtn = createActionPill(ctx, "Mute: OFF", false);
        muteBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPkg == null) return;
                boolean next = !TaktoPrefs.isPackageMuted(getContext(), currentPkg);
                TaktoPrefs.setPackageMuted(getContext(), currentPkg, next);
                refreshToggles();
                if (listener != null) listener.onAppStateChanged();
            }
        });
        LinearLayout.LayoutParams t2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        t2.setMargins(UiUtils.dpToPx(ctx, 6), 0, 0, 0);
        toggleRow.addView(muteBtn, t2);
        container.addView(toggleRow);

        LinearLayout sysRow = new LinearLayout(ctx);
        sysRow.setOrientation(LinearLayout.HORIZONTAL);
        sysRow.setWeightSum(2.0f);
        sysRow.setPadding(0, UiUtils.dpToPx(ctx, 10), 0, 0);

        TextView infoBtn = createActionPill(ctx, "App Info", false);
        infoBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPkg == null) return;
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + currentPkg));
                getContext().startActivity(i);
            }
        });
        sysRow.addView(infoBtn, t1);

        TextView uninstallBtn = createActionPill(ctx, "Uninstall", false);
        uninstallBtn.setTextColor(Color.parseColor("#FF5555"));
        uninstallBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentPkg == null) return;
                Intent i = new Intent(Intent.ACTION_DELETE);
                i.setData(Uri.parse("package:" + currentPkg));
                getContext().startActivity(i);
            }
        });
        sysRow.addView(uninstallBtn, t2);
        container.addView(sysRow);

        TextView closeBtn = createActionPill(ctx, "Close and save changes", true);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMargins(0, UiUtils.dpToPx(ctx, 20), 0, 0);
        closeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setVisibility(GONE);
                if (listener != null) listener.onClose();
            }
        });
        container.addView(closeBtn, cLp);

        addView(container);
    }

    public void showForApp(final String pkg, final String label) {
        this.currentPkg = pkg;
        this.currentLabel = label;
        titleView.setText(label);
        refreshToggles();
        setVisibility(VISIBLE);

        final Context ctx = getContext();
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            versionView.setText("v" + (pi.versionName != null ? pi.versionName : "1.0") + "  ·  " + pkg);
        } catch (Exception e) {
            versionView.setText(pkg);
        }

        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                long appBytes = 0L;
                long dataCacheBytes = 0L;
                try {
                    StorageStatsManager ssm = (StorageStatsManager) ctx.getSystemService(Context.STORAGE_STATS_SERVICE);
                    if (ssm != null) {
                        StorageStats ss = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle());
                        appBytes = ss.getAppBytes();
                        dataCacheBytes = ss.getDataBytes() + ss.getCacheBytes();
                    }
                } catch (Exception ignored) {
                }

                final float[] hourlyMins = queryHourlyMinutes(ctx, pkg);
                final long finalApp = appBytes;
                final long finalData = dataCacheBytes;
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        animateByteCounter(storageValueView, "STORAGE", finalApp);
                        animateByteCounter(dataValueView, "APP DATA", finalData);
                        chartView.setBuckets(hourlyMins);
                    }
                });
            }
        });
    }

    private void refreshToggles() {
        if (currentPkg == null) return;
        boolean locked = TaktoPrefs.isPackageLocked(getContext(), currentPkg);
        boolean muted = TaktoPrefs.isPackageMuted(getContext(), currentPkg);
        lockBtn.setText("Lock: " + (locked ? "ON" : "OFF"));
        lockBtn.setTextColor(locked ? Theme.ACCENT : Theme.WHITE);
        muteBtn.setText("Mute: " + (muted ? "ON" : "OFF"));
        muteBtn.setTextColor(muted ? Theme.ACCENT : Theme.WHITE);
    }

    private void animateByteCounter(final TextView tv, final String prefix, final long targetBytes) {
        if (AnimUtils.reduceMotion(getContext()) || targetBytes <= 0) {
            tv.setText(prefix + "\n" + formatBytes(targetBytes));
            return;
        }
        ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
        va.setDuration(1100);
        va.setInterpolator(new DecelerateInterpolator(2.0f));
        va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                long cur = (long) (targetBytes * (Float) animation.getAnimatedValue());
                tv.setText(prefix + "\n" + formatBytes(cur));
            }
        });
        va.start();
    }

    public static String formatBytes(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024L * 1024L) return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        return String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0));
    }

    private static float[] queryHourlyMinutes(Context ctx, String pkg) {
        float[] buckets = new float[24];
        try {
            UsageStatsManager usm = (UsageStatsManager) ctx.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return buckets;
            Calendar cal = Calendar.getInstance();
            long end = cal.getTimeInMillis();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            long start = cal.getTimeInMillis();
            UsageEvents events = usm.queryEvents(start, end);
            UsageEvents.Event ev = new UsageEvents.Event();
            long lastResume = -1L;
            while (events.hasNextEvent()) {
                events.getNextEvent(ev);
                if (!pkg.equals(ev.getPackageName())) continue;
                if (ev.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND) {
                    lastResume = ev.getTimeStamp();
                } else if (ev.getEventType() == UsageEvents.Event.MOVE_TO_BACKGROUND && lastResume > 0) {
                    long durMs = Math.max(0L, ev.getTimeStamp() - lastResume);
                    cal.setTimeInMillis(lastResume);
                    int hr = Math.max(0, Math.min(23, cal.get(Calendar.HOUR_OF_DAY)));
                    buckets[hr] += durMs / 60000f;
                    lastResume = -1L;
                }
            }
        } catch (Exception ignored) {
        }
        return buckets;
    }

    private TextView createMetricBox(Context ctx, String label, String val) {
        TextView tv = new TextView(ctx);
        tv.setText(label + "\n" + val);
        tv.setTextSize(Theme.TEXT_SM);
        tv.setTypeface(TaktoFont.bold(ctx));
        tv.setTextColor(Theme.WHITE);
        tv.setBackground(Theme.card(ctx));
        int p = UiUtils.dpToPx(ctx, 14);
        tv.setPadding(p, p, p, p);
        return tv;
    }

    private TextView createActionPill(Context ctx, String label, boolean accent) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(Theme.TEXT_SM);
        tv.setTypeface(TaktoFont.bold(ctx));
        tv.setTextColor(accent ? Theme.BLACK : Theme.WHITE);
        tv.setBackground(UiUtils.flatCard(ctx, accent ? Theme.ACCENT : Theme.CARD, Theme.RADIUS_PILL));
        tv.setGravity(Gravity.CENTER);
        int p = UiUtils.dpToPx(ctx, 12);
        tv.setPadding(p, p, p, p);
        UiUtils.attachPressAnimation(tv);
        return tv;
    }

    private static class HourlyBarChartView extends View {
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float[] buckets = new float[24];

        HourlyBarChartView(Context ctx) {
            super(ctx);
            barPaint.setColor(Theme.ACCENT);
            labelPaint.setColor(Theme.MUTED);
            labelPaint.setTextSize(UiUtils.dpToPx(ctx, 9));
        }

        void setBuckets(float[] b) {
            this.buckets = b != null ? b : new float[24];
            barPaint.setColor(Theme.ACCENT);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth();
            int h = getHeight();
            if (w <= 0 || h <= 0) return;

            int pad = UiUtils.dpToPx(getContext(), 12);
            int bottomH = UiUtils.dpToPx(getContext(), 20);
            float maxVal = 1f;
            for (float v : buckets) if (v > maxVal) maxVal = v;

            float slotW = (w - 2f * pad) / 24f;
            float chartH = h - pad - bottomH;
            for (int i = 0; i < 24; i++) {
                float ratio = buckets[i] / maxVal;
                float barH = Math.max(UiUtils.dpToPx(getContext(), 2), ratio * chartH);
                float left = pad + i * slotW + slotW * 0.2f;
                float right = pad + (i + 1) * slotW - slotW * 0.2f;
                canvas.drawRect(left, pad + chartH - barH, right, pad + chartH, barPaint);
                if (i % 4 == 0) {
                    canvas.drawText(i + ":00", left, h - UiUtils.dpToPx(getContext(), 5), labelPaint);
                }
            }
        }
    }
}
