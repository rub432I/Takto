package com.takto.launcher.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.MathEvaluator;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.List;
import java.util.Map;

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
        void onRunTerminalCommand(String command);
        void onOpenHelp();
        void onSearchFocusChanged(boolean hasFocus);
        void onSwipeUpFromBar();
    }

    private LinearLayout dockRow;
    private LinearLayout prefixPillsRow;
    private TextView modeIndicator;
    private TextView pillJournal;
    private TextView pillTask;
    private TextView pillExpense;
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
        return UiUtils.flatCard(getContext(), Theme.PILL, Theme.RADIUS_PILL);
    }

    private GradientDrawable createButtonDrawable(boolean active) {
        return Theme.circle(active ? Theme.ACCENT : Theme.WHITE);
    }

    private void init() {
        Context ctx = getContext();
        setOrientation(VERTICAL);
        setBackgroundColor(Theme.SOLID_BG);
        setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 14));

        // 0. Ratio 5-App Dock (pinned apps + unread dots)
        dockRow = new LinearLayout(ctx);
        dockRow.setOrientation(HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER_VERTICAL);
        dockRow.setBackground(Theme.card(ctx));
        int dp = UiUtils.dpToPx(ctx, 6);
        dockRow.setPadding(dp, dp, dp, dp);
        LinearLayout.LayoutParams dockLp = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        dockLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 6));
        dockRow.setLayoutParams(dockLp);
        addView(dockRow);
        refreshDock();

        // 1. Tappable prefix pills (j note, t task, $ exp) + contextual mode indicator (hidden until search focus)
        prefixPillsRow = new LinearLayout(ctx);
        prefixPillsRow.setOrientation(HORIZONTAL);
        prefixPillsRow.setGravity(Gravity.CENTER_VERTICAL);
        prefixPillsRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 6));
        prefixPillsRow.setVisibility(GONE);

        pillJournal = createPrefixPill("j note", "j ");
        pillTask = createPrefixPill("t task", "t ");
        pillExpense = createPrefixPill("$ exp", "$ ");
        prefixPillsRow.addView(pillJournal);
        prefixPillsRow.addView(pillTask);
        prefixPillsRow.addView(pillExpense);

        modeIndicator = new TextView(ctx);
        modeIndicator.setText("");
        modeIndicator.setTextSize(Theme.TEXT_XS);
        modeIndicator.setTypeface(TaktoFont.bold(ctx));
        modeIndicator.setTextColor(Theme.ACCENT);
        modeIndicator.setGravity(Gravity.END);
        modeIndicator.setSingleLine(true);
        prefixPillsRow.addView(modeIndicator, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f));
        addView(prefixPillsRow);

        // 2. Ratio-style rounded pill search/capture bar
        LinearLayout inputRow = new LinearLayout(ctx);
        inputRow.setOrientation(HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        inputRow.setBackground(createBarDrawable());
        inputRow.setPadding(UiUtils.dpToPx(ctx, 18), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 7));

        searchInput = new EditText(ctx);
        searchInput.setHint("Tap to search or capture...");
        searchInput.setHintTextColor(Theme.MUTED);
        searchInput.setTextColor(Theme.WHITE);
        searchInput.setTextSize(Theme.TEXT_MD);
        searchInput.setTypeface(TaktoFont.regular(ctx));
        searchInput.setBackground(null);
        searchInput.setSingleLine(true);
        searchInput.setImeOptions(EditorInfo.IME_ACTION_GO);

        LinearLayout.LayoutParams inputParams = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f);
        inputRow.addView(searchInput, inputParams);

        // 3. Circular Ratio button (opens Settings when idle)
        actionButton = new TextView(ctx);
        actionButton.setText("⊙");
        actionButton.setTextSize(Theme.TEXT_MD);
        actionButton.setTypeface(TaktoFont.bold(ctx));
        actionButton.setTextColor(Theme.BLACK);
        actionButton.setGravity(Gravity.CENTER);
        int btnSize = UiUtils.dpToPx(ctx, 36);
        actionButton.setBackground(createButtonDrawable(false));
        UiUtils.attachPressAnimation(actionButton);
        inputRow.addView(actionButton, new LinearLayout.LayoutParams(btnSize, btnSize));

        addView(inputRow);
        setupEvents();
    }

    private TextView createPrefixPill(String label, final String prefix) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.medium(ctx));
        tv.setTextColor(Theme.WHITE);
        tv.setBackground(Theme.pill(ctx, false));
        tv.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
        tv.setLayoutParams(lp);
        UiUtils.attachPressAnimation(tv);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                searchInput.setText(prefix);
                searchInput.setSelection(prefix.length());
                searchInput.requestFocus();
            }
        });
        return tv;
    }

    private void updatePrefixPills(String activeMode) {
        Context ctx = getContext();
        stylePill(ctx, pillJournal, "journal".equals(activeMode));
        stylePill(ctx, pillTask, "task".equals(activeMode));
        stylePill(ctx, pillExpense, "expense".equals(activeMode));
    }

    private void stylePill(Context ctx, TextView tv, boolean active) {
        tv.setBackground(Theme.pill(ctx, active));
        tv.setTextColor(active ? Theme.BLACK : Theme.WHITE);
        tv.setTypeface(active ? TaktoFont.bold(ctx) : TaktoFont.medium(ctx));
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

        searchInput.setOnFocusChangeListener(new OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (prefixPillsRow != null) {
                    prefixPillsRow.setVisibility(hasFocus || hasInput() ? VISIBLE : GONE);
                }
                if (dockRow != null && !TaktoPrefs.getPinnedApps(getContext()).isEmpty()) {
                    dockRow.setVisibility(hasFocus ? GONE : VISIBLE);
                }
                if (listener != null) {
                    listener.onSearchFocusChanged(hasFocus);
                }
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
            updatePrefixPills("");
            actionButton.setText("⊙");
            actionButton.setBackground(createButtonDrawable(false));
            if (listener != null) listener.onFilterApps("");
            return;
        }

        if (trimmed.equals("?") || trimmed.equalsIgnoreCase("help")) {
            updatePrefixPills("");
            modeIndicator.setText("HELP");
            modeIndicator.setTextColor(Theme.ACCENT);
            actionButton.setText("?");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith("j ") || trimmed.startsWith("j\t") || trimmed.equals("j")) {
            updatePrefixPills("journal");
            modeIndicator.setText("LOG");
            modeIndicator.setTextColor(Theme.ACCENT);
            actionButton.setText("+");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith("t ") || trimmed.startsWith("t\t") || trimmed.equals("t")) {
            updatePrefixPills("task");
            modeIndicator.setText("TODO");
            modeIndicator.setTextColor(Theme.ACCENT);
            actionButton.setText("✓");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith("$ ") || trimmed.startsWith("$\t") || trimmed.equals("$")) {
            updatePrefixPills("expense");
            modeIndicator.setText("#EXP");
            modeIndicator.setTextColor(Theme.ACCENT);
            actionButton.setText("$");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (trimmed.startsWith(">") || trimmed.equals("agy") || trimmed.startsWith("agy ")
                || trimmed.equals("claude") || trimmed.startsWith("claude ")) {
            updatePrefixPills("");
            String tag = trimmed.startsWith("agy") ? "AGY"
                    : (trimmed.startsWith("claude") ? "CLAUDE" : "TERM");
            modeIndicator.setText(tag);
            modeIndicator.setTextColor(Theme.ACCENT);
            actionButton.setText(">");
            actionButton.setBackground(createButtonDrawable(true));
            if (listener != null) listener.onFilterApps("");
        } else if (MathEvaluator.isPotentialMath(trimmed)) {
            updatePrefixPills("");
            String mathRes = MathEvaluator.evaluate(trimmed);
            if (mathRes != null) {
                currentMathResult = mathRes;
                modeIndicator.setText("= " + mathRes);
                modeIndicator.setTextColor(Theme.ACCENT);
                actionButton.setText("=");
                actionButton.setBackground(createButtonDrawable(true));
            } else {
                modeIndicator.setText("CALC");
                modeIndicator.setTextColor(Theme.MUTED);
                actionButton.setText("=");
                actionButton.setBackground(createButtonDrawable(false));
            }
            if (listener != null) listener.onFilterApps("");
        } else {
            updatePrefixPills("");
            modeIndicator.setText("APPS");
            modeIndicator.setTextColor(Theme.MUTED);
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

        if (trimmed.equals("?") || trimmed.equalsIgnoreCase("help")) {
            if (listener != null) {
                listener.onOpenHelp();
                clearInput();
            }
        } else if (trimmed.startsWith("j ") || trimmed.startsWith("j\t")) {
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
        } else if (trimmed.startsWith(">") || trimmed.equals("agy") || trimmed.startsWith("agy ")
                || trimmed.equals("claude") || trimmed.startsWith("claude ")) {
            if (listener != null) {
                listener.onRunTerminalCommand(trimmed);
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

    public void refreshDock() {
        if (dockRow == null) return;
        final Context ctx = getContext();
        dockRow.removeAllViews();
        List<TaktoPrefs.PinnedApp> pinned = TaktoPrefs.getPinnedApps(ctx);
        if (pinned.isEmpty()) {
            dockRow.setVisibility(GONE);
            return;
        }
        dockRow.setVisibility(VISIBLE);
        Map<String, Integer> counts = TaktoNotificationService.getCountsByPackage();
        Map<String, Long> usageMins = AppDrawerView.queryTodayUsageMinutes(ctx);
        List<TaktoPrefs.PinnedApp> validPinned = new java.util.ArrayList<>();
        for (TaktoPrefs.PinnedApp pa : pinned) {
            if (ctx.getPackageManager().getLaunchIntentForPackage(pa.packageName) != null) {
                validPinned.add(pa);
            }
        }
        if (validPinned.isEmpty()) {
            dockRow.setVisibility(GONE);
            return;
        }
        int limit = Math.min(5, validPinned.size());
        for (int i = 0; i < limit; i++) {
            final TaktoPrefs.PinnedApp pa = validPinned.get(i);
            LinearLayout slot = new LinearLayout(ctx);
            slot.setOrientation(VERTICAL);
            slot.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams slotLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f);
            slot.setLayoutParams(slotLp);

            ImageView iv = new ImageView(ctx);
            int sz = UiUtils.dpToPx(ctx, 44);
            iv.setLayoutParams(new LinearLayout.LayoutParams(sz, sz));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            try {
                Drawable icon = com.takto.launcher.util.IconPackManager.loadAppIcon(ctx, pa.packageName);
                iv.setImageDrawable(icon);
            } catch (Exception ignored) {
            }
            slot.addView(iv);

            Long minsObj = usageMins != null ? usageMins.get(pa.packageName) : null;
            long mins = minsObj != null ? minsObj : 0L;
            Integer unread = counts != null ? counts.get(pa.packageName) : null;
            boolean hasUnread = unread != null && unread > 0;

            // Reserve fixed baseline height across all dock slots so icons never misalign vertically
            LinearLayout metaRow = new LinearLayout(ctx);
            metaRow.setOrientation(HORIZONTAL);
            metaRow.setGravity(Gravity.CENTER);
            metaRow.setLayoutParams(new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, UiUtils.dpToPx(ctx, 16)));
            if (hasUnread) {
                View dot = new View(ctx);
                dot.setBackground(Theme.circle(Theme.ACCENT));
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                        UiUtils.dpToPx(ctx, 5), UiUtils.dpToPx(ctx, 5));
                if (mins > 0) dotLp.setMargins(0, 0, UiUtils.dpToPx(ctx, 3), 0);
                metaRow.addView(dot, dotLp);
            }
            if (mins > 0) {
                TextView minsTv = new TextView(ctx);
                minsTv.setText(AppDrawerView.formatMinutes(mins));
                minsTv.setTextSize(10);
                minsTv.setTypeface(TaktoFont.regular(ctx));
                minsTv.setTextColor(Theme.MUTED);
                metaRow.addView(minsTv);
            }
            slot.addView(metaRow);

            slot.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(pa.packageName);
                    if (launch != null) ctx.startActivity(launch);
                }
            });
            UiUtils.attachPressAnimation(slot);
            dockRow.addView(slot);
        }
    }

    public void setCurrentPage(int pageIndex) {
        if (searchInput == null) return;
        boolean isConvos = (pageIndex == 2);
        if (prefixPillsRow != null) {
            prefixPillsRow.setVisibility(!isConvos && (searchInput.hasFocus() || hasInput()) ? VISIBLE : GONE);
        }
        searchInput.setHint(isConvos ? "Tap to search conversations..." : "Tap to search or capture...");
    }

    private float barDownY;
    private float barDownX;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == android.view.MotionEvent.ACTION_DOWN) {
            barDownX = ev.getX();
            barDownY = ev.getY();
        } else if (action == android.view.MotionEvent.ACTION_UP) {
            float dy = barDownY - ev.getY();
            float dx = Math.abs(ev.getX() - barDownX);
            if (listener != null && dy > UiUtils.dpToPx(getContext(), 55) && dy > dx * 1.4f) {
                listener.onSwipeUpFromBar();
                return true;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    public void clearFocusAndKeyboard() {
        if (searchInput != null) {
            searchInput.clearFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
            }
        }
        if (prefixPillsRow != null && !hasInput()) {
            prefixPillsRow.setVisibility(GONE);
        }
        if (dockRow != null && !TaktoPrefs.getPinnedApps(getContext()).isEmpty()) {
            dockRow.setVisibility(VISIBLE);
        }
    }

    public boolean hasInput() {
        return searchInput != null && searchInput.getText().length() > 0;
    }

    public String getInputText() {
        return searchInput != null ? searchInput.getText().toString() : "";
    }

    public void setInputText(String text) {
        if (searchInput == null) return;
        String safe = text != null ? text : "";
        searchInput.setText(safe);
        searchInput.setSelection(safe.length());
    }

    public void clearInput() {
        searchInput.setText("");
        currentMathResult = null;
        updateMode("");
    }
}
