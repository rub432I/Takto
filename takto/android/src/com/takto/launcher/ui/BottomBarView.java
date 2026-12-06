package com.takto.launcher.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.takto.launcher.util.MathEvaluator;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.UiUtils;

/**
 * BottomBarView: Universal Capture Bar & Prefix Router
 * Supports trimmed prefixes (j , t , $ ), offline math calculation, and app search.
 */
public class BottomBarView extends LinearLayout {

    public interface OnBottomActionListener {
        void onCaptureEntry(String type, String content);
        void onFilterApps(String query);
        void onLaunchTopMatch();
        void onOpenSettings();
    }

    private TextView modeIndicator;
    private EditText searchInput;
    private TextView actionButton;
    private OnBottomActionListener listener;
    private String currentMathResult = null;

    public BottomBarView(Context context) {
        super(context);
        init();
    }

    public void setOnBottomActionListener(OnBottomActionListener listener) {
        this.listener = listener;
    }

    private GradientDrawable createBarDrawable() {
        return UiUtils.flatCard(getContext(), UiUtils.COLOR_PILL, 24);
    }

    private GradientDrawable createButtonDrawable(boolean active) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(active ? UiUtils.COLOR_YELLOW : UiUtils.COLOR_WHITE);
        return gd;
    }

    private void init() {
        Context ctx = getContext();
        setOrientation(VERTICAL);
        GradientDrawable fadeBg = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.TRANSPARENT, Color.parseColor("#E6000000"), Color.BLACK});
        setBackground(fadeBg);
        setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 14));

        // 1. Contextual mode indicator (hidden when idle to match Ratio)
        modeIndicator = new TextView(ctx);
        modeIndicator.setText("");
        modeIndicator.setTextSize(10);
        modeIndicator.setTypeface(TaktoFont.bold(ctx));
        modeIndicator.setTextColor(UiUtils.COLOR_YELLOW);
        modeIndicator.setGravity(Gravity.END);
        modeIndicator.setPadding(UiUtils.dpToPx(ctx, 8), 0, UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4));
        modeIndicator.setVisibility(View.GONE);
        addView(modeIndicator);

        // 2. Ratio-style rounded pill search/capture bar
        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setBackground(createBarDrawable());
        inputRow.setPadding(UiUtils.dpToPx(ctx, 18), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 7));

        searchInput = new EditText(ctx);
        searchInput.setHint("Tap to search, j / t / $ / math");
        searchInput.setHintTextColor(UiUtils.COLOR_MUTED);
        searchInput.setTextColor(UiUtils.COLOR_WHITE);
        searchInput.setTextSize(14);
        searchInput.setTypeface(TaktoFont.regular(ctx));
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_GO);

        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f);
        inputRow.addView(searchInput, inputParams);

        // 3. Circular Ratio button (opens Settings when idle)
        actionButton = new TextView(ctx);
        actionButton.setText("⊙");
        actionButton.setTextSize(15);
        actionButton.setTypeface(TaktoFont.bold(ctx));
        actionButton.setTextColor(Color.BLACK);
        actionButton.setGravity(Gravity.CENTER);
        int btnSize = UiUtils.dpToPx(ctx, 34);
        actionButton.setBackground(createButtonDrawable(false));
        UiUtils.attachPressAnimation(actionButton);
        inputRow.addView(actionButton, new LinearLayout.LayoutParams(btnSize, btnSize));

        addView(inputRow);
        setupEvents();
    }

    private void setupEvents() {
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateMode(s != null ? s.toString() : "");
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        searchInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_GO ||
                    (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    triggerAction();
                    return true;
                }
                return false;
            }
        });

        actionButton.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                triggerAction();
            }
        });
    }

    private void updateMode(String text) {
        String trimmed = text.trim();
        currentMathResult = null;

        if (trimmed.isEmpty()) {
            modeIndicator.setText("");
            modeIndicator.setVisibility(View.GONE);
            actionButton.setText("⊙");
            actionButton.setBackground(createButtonDrawable(false));
            if (listener != null) listener.onFilterApps("");
            return;
        }
        modeIndicator.setVisibility(View.VISIBLE);

        // Check trimmed prefixes
        if (trimmed.startsWith("j ") || trimmed.startsWith("j\t") || trimmed.equals("j")) {
            modeIndicator.setText("JOURNAL");
            modeIndicator.setTextColor(UiUtils.COLOR_YELLOW);
            actionButton.setText("+");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith("t ") || trimmed.startsWith("t\t") || trimmed.equals("t")) {
            modeIndicator.setText("TASK");
            modeIndicator.setTextColor(UiUtils.COLOR_YELLOW);
            actionButton.setText("✓");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith("$ ") || trimmed.startsWith("$\t") || trimmed.equals("$")) {
            modeIndicator.setText("EXPENSE");
            modeIndicator.setTextColor(UiUtils.COLOR_YELLOW);
            actionButton.setText("$");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (MathEvaluator.isPotentialMath(trimmed)) {
            String mathRes = MathEvaluator.evaluate(trimmed);
            if (mathRes != null) {
                currentMathResult = mathRes;
                modeIndicator.setText("= " + mathRes);
                modeIndicator.setTextColor(UiUtils.COLOR_YELLOW);
                actionButton.setText("=");
                actionButton.setBackground(createButtonDrawable(true));
            } else {
                modeIndicator.setText("CALC");
                modeIndicator.setTextColor(UiUtils.COLOR_MUTED);
                actionButton.setText("=");
                actionButton.setBackground(createButtonDrawable(false));
            }
            if (listener != null) listener.onFilterApps("");
        } else {
            modeIndicator.setText("APPS · " + trimmed);
            modeIndicator.setTextColor(UiUtils.COLOR_MUTED);
            actionButton.setText("→");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps(trimmed);
        }
    }

    private void triggerAction() {
        String raw = searchInput.getText().toString();
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            if (listener != null) {
                listener.onOpenSettings();
            }
            return;
        }

        if (trimmed.startsWith("j ") || trimmed.startsWith("j\t")) {
            String content = trimmed.substring(2).trim();
            if (!content.isEmpty() && listener != null) {
                listener.onCaptureEntry("journal", content);
                clearInput();
            }
        } else if (trimmed.startsWith("t ") || trimmed.startsWith("t\t")) {
            String content = trimmed.substring(2).trim();
            if (!content.isEmpty() && listener != null) {
                listener.onCaptureEntry("task", content);
                clearInput();
            }
        } else if (trimmed.startsWith("$ ") || trimmed.startsWith("$\t")) {
            String content = trimmed.substring(2).trim();
            if (!content.isEmpty() && listener != null) {
                listener.onCaptureEntry("expense", content);
                clearInput();
            }
        } else if (currentMathResult != null) {
            searchInput.setText(currentMathResult);
            searchInput.setSelection(currentMathResult.length());
        } else {
            if (listener != null) {
                listener.onLaunchTopMatch();
            }
        }
    }

    public void clearInput() {
        searchInput.setText("");
        currentMathResult = null;
        updateMode("");
    }
}
