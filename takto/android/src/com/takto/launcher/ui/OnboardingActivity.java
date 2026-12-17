package com.takto.launcher.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;

/**
 * OnboardingActivity: Ratio-faithful 6-step walkthrough with SKIP / NEXT controls,
 * step dots, interactive permission triggers, and theme selection.
 */
public class OnboardingActivity extends Activity {

    private int currentStep = 0;
    private static final int TOTAL_STEPS = 6;

    private TextView stepBadge;
    private TextView titleView;
    private TextView bodyView;
    private LinearLayout actionContainer;
    private LinearLayout dotsContainer;
    private TextView skipBtn;
    private TextView nextBtn;

    private static final String[] TITLES = new String[]{
            "Welcome to Takto",
            "Left Plane // Metro",
            "Center Plane // Stream",
            "Right Plane // Tree",
            "Permissions & Sync",
            "Make It Yours"
    };

    private static final String[] BODIES = new String[]{
            "A distraction-free, zero-telemetry Android launcher built for speed.\n\nSwipe across three focused planes. Capture thoughts, tasks, expenses, and run AI agents without leaving your home screen.",
            "Your command center:\n\n• Live Weather & US AQI\n• 12h, 24h, or Military DTG (with seconds) + World Clock\n• Android Widgets, Device Status & Torch\n• Focus Timer, Unit Converter & Termux Agent Terminal (agy / claude)",
            "Dual-write capture bar:\n\n• j <note>  → Logseq & SQLite note\n• t <task>  → TODO checklist item\n• $ <amt> #tag → Expense tracker + budget\n• 25 * 40   → Instant offline math\n• > <cmd>   → Run shell or agy/claude",
            "Clean, categorized app drawer:\n\n• Collapsible categories & quick-jump pills\n• Screen-time usage & unread notification badges\n• Long-press any app to Pin, Hide bloatware, or Move category",
            "Grant optional Android permissions to unlock every feature. You can also configure these later in Settings.",
            "Pick your accent color and surface style. You're ready to launch."
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Theme.applyFromPrefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.BLACK);
        int p = UiUtils.dpToPx(this, 24);
        root.setPadding(p, UiUtils.dpToPx(this, 48), p, UiUtils.dpToPx(this, 28));

        stepBadge = new TextView(this);
        stepBadge.setTextSize(Theme.TEXT_XS);
        stepBadge.setTypeface(TaktoFont.bold(this));
        stepBadge.setTextColor(Theme.ACCENT);
        root.addView(stepBadge);

        titleView = new TextView(this);
        titleView.setTextSize(28);
        titleView.setTypeface(TaktoFont.bold(this));
        titleView.setTextColor(Theme.WHITE);
        titleView.setPadding(0, UiUtils.dpToPx(this, 10), 0, UiUtils.dpToPx(this, 14));
        root.addView(titleView);

        bodyView = new TextView(this);
        bodyView.setTextSize(15);
        bodyView.setTypeface(TaktoFont.regular(this));
        bodyView.setTextColor(Color.parseColor("#D1D5DB"));
        bodyView.setLineSpacing(UiUtils.dpToPx(this, 4), 1.15f);
        root.addView(bodyView);

        actionContainer = new LinearLayout(this);
        actionContainer.setOrientation(LinearLayout.VERTICAL);
        actionContainer.setPadding(0, UiUtils.dpToPx(this, 20), 0, 0);
        root.addView(actionContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        dotsContainer = new LinearLayout(this);
        dotsContainer.setOrientation(LinearLayout.HORIZONTAL);
        dotsContainer.setGravity(Gravity.CENTER);
        dotsContainer.setPadding(0, 0, 0, UiUtils.dpToPx(this, 16));
        root.addView(dotsContainer);

        LinearLayout navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);

        skipBtn = new TextView(this);
        skipBtn.setText("SKIP");
        skipBtn.setTextSize(Theme.TEXT_SM);
        skipBtn.setTypeface(TaktoFont.bold(this));
        skipBtn.setTextColor(Theme.MUTED);
        skipBtn.setPadding(UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 12), UiUtils.dpToPx(this, 12));
        skipBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finishOnboarding();
            }
        });
        navRow.addView(skipBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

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
        navRow.addView(nextBtn);
        root.addView(navRow);

        setContentView(root);
        renderStep();
    }

    private void renderStep() {
        stepBadge.setText("STEP " + (currentStep + 1) + " / " + TOTAL_STEPS);
        stepBadge.setTextColor(Theme.ACCENT);
        titleView.setText(TITLES[currentStep]);
        bodyView.setText(BODIES[currentStep]);
        nextBtn.setBackground(Theme.accentCard(this, Theme.RADIUS_PILL));
        nextBtn.setText(currentStep == TOTAL_STEPS - 1 ? "LAUNCH TAKTO →" : "NEXT →");
        skipBtn.setVisibility(currentStep == TOTAL_STEPS - 1 ? View.INVISIBLE : View.VISIBLE);

        actionContainer.removeAllViews();
        if (currentStep == 4) {
            addActionButton("Set as Default Home Launcher", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    safeStart(new Intent(Settings.ACTION_HOME_SETTINGS));
                }
            });
            addActionButton("Grant Notification Access (Badges & Hub)", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    safeStart(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                }
            });
            addActionButton("Grant Usage Access (Screen Time)", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    safeStart(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                }
            });
        } else if (currentStep == 5) {
            TextView lbl = new TextView(this);
            lbl.setText("ACCENT COLOR");
            lbl.setTextSize(Theme.TEXT_XS);
            lbl.setTypeface(TaktoFont.bold(this));
            lbl.setTextColor(Theme.MUTED);
            lbl.setPadding(0, 0, 0, UiUtils.dpToPx(this, 8));
            actionContainer.addView(lbl);

            LinearLayout swatchRow = new LinearLayout(this);
            swatchRow.setOrientation(LinearLayout.HORIZONTAL);
            int curAccent = TaktoPrefs.getAccentColor(this);
            for (int i = 0; i < TaktoPrefs.ACCENT_COLORS.length; i++) {
                final int color = TaktoPrefs.ACCENT_COLORS[i];
                View dot = new View(this);
                dot.setBackground(Theme.circle(color));
                int size = UiUtils.dpToPx(this, color == curAccent ? 38 : 30);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
                lp.setMargins(0, 0, UiUtils.dpToPx(this, 12), 0);
                dot.setLayoutParams(lp);
                dot.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        TaktoPrefs.setAccentColor(OnboardingActivity.this, color);
                        Theme.applyFromPrefs(OnboardingActivity.this);
                        renderStep();
                    }
                });
                swatchRow.addView(dot);
            }
            actionContainer.addView(swatchRow);

            addActionButton("Toggle Wallpaper Background: " + (TaktoPrefs.isWallpaperBgEnabled(this) ? "ON" : "OFF"),
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            boolean next = !TaktoPrefs.isWallpaperBgEnabled(OnboardingActivity.this);
                            TaktoPrefs.setWallpaperBgEnabled(OnboardingActivity.this, next);
                            Theme.applyFromPrefs(OnboardingActivity.this);
                            renderStep();
                        }
                    });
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

    private void addActionButton(String label, View.OnClickListener listener) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(Theme.TEXT_SM);
        btn.setTypeface(TaktoFont.medium(this));
        btn.setTextColor(Theme.WHITE);
        btn.setBackground(Theme.card(this));
        int p = UiUtils.dpToPx(this, 14);
        btn.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, UiUtils.dpToPx(this, 8), 0, 0);
        btn.setLayoutParams(lp);
        btn.setOnClickListener(listener);
        actionContainer.addView(btn);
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
