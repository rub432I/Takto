package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.UiUtils;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * InternalThreadView: Center page personal stream with multi-day history navigation,
 * full-text search, filter chips, direct task toggles, and edit/delete support.
 */
public class InternalThreadView extends ScrollView {

    public interface OnThreadActionListener {
        void onTaskToggled(long taskId, String content, boolean isDone);
        void onEntryEdited(long entryId, String type, String oldContent, String newContent);
        void onEntryDeleted(long entryId, String type, String content);
        void onDateChanged(LocalDate newDate);
    }

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US);
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US);
    private static final DateTimeFormatter HEADER_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.US);

    private LinearLayout streamContainer;
    private OnThreadActionListener actionListener;
    private String currentFilter = "ALL"; // ALL, NOTES, TASKS, EXPENSES
    private LocalDate selectedDate = LocalDate.now();
    private String searchQuery = "";
    private TaktoDbHelper lastDb;
    private List<TaktoDbHelper.Entry> cachedEntries = new ArrayList<>();

    private TextView dateLabel;
    private TextView nextDayBtn;
    private EditText searchInput;
    private LinearLayout recentTagsRow;
    private TextView chipAll;
    private TextView chipNotes;
    private TextView chipTasks;
    private TextView chipExpenses;

    public InternalThreadView(Context context) {
        super(context);
        init();
    }

    public void setOnThreadActionListener(OnThreadActionListener listener) {
        this.actionListener = listener;
    }

    private GradientDrawable createCardDrawable(String bgColor, String borderColor) {
        return Theme.card(getContext());
    }

    private GradientDrawable createChipDrawable(boolean active) {
        return Theme.pill(getContext(), active);
    }

    private void init() {
        Context ctx = getContext();
        setVerticalScrollBarEnabled(false);
        setBackgroundColor(Color.BLACK);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 36), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 96));
        UiUtils.enableSmoothLayout(root);

        // Header & Multi-Day Date Navigator
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 12));

        TextView header = new TextView(ctx);
        header.setText("Thread");
        header.setTextSize(22);
        header.setTypeface(TaktoFont.bold(ctx));
        header.setTextColor(UiUtils.COLOR_WHITE);
        headerRow.addView(header, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView prevBtn = createNavButton("<");
        prevBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSelectedDate(selectedDate.minusDays(1));
            }
        });

        dateLabel = new TextView(ctx);
        dateLabel.setTextSize(10);
        dateLabel.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        dateLabel.setTextColor(Color.WHITE);
        dateLabel.setPadding(UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4));
        dateLabel.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setSelectedDate(LocalDate.now());
            }
        });

        nextDayBtn = createNavButton(">");
        nextDayBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selectedDate.isBefore(LocalDate.now())) {
                    setSelectedDate(selectedDate.plusDays(1));
                }
            }
        });

        headerRow.addView(prevBtn);
        headerRow.addView(dateLabel);
        headerRow.addView(nextDayBtn);
        root.addView(headerRow);
        updateDateLabel();

        // Full-text Search Input
        searchInput = new EditText(ctx);
        searchInput.setHint("Search all entries...");
        searchInput.setHintTextColor(Color.parseColor("#4B5565"));
        searchInput.setTextColor(UiUtils.COLOR_WHITE);
        searchInput.setTextSize(13);
        searchInput.setTypeface(TaktoFont.regular(ctx));
        searchInput.setSingleLine(true);
        searchInput.setBackground(UiUtils.flatCard(ctx, UiUtils.COLOR_PILL, 18));
        searchInput.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 9), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 9));
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 10));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s.toString().trim();
                if (lastDb != null) {
                    refreshData(lastDb);
                }
            }
        });
        root.addView(searchInput, searchLp);

        // Recent #tags row (Ratio "Recent" equivalent)
        recentTagsRow = new LinearLayout(ctx);
        recentTagsRow.setOrientation(LinearLayout.HORIZONTAL);
        recentTagsRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 8));
        recentTagsRow.setVisibility(View.GONE);
        root.addView(recentTagsRow);

        // Filter Chips Row
        LinearLayout chipsRow = new LinearLayout(ctx);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 12));

        chipAll = createFilterChip("ALL", "ALL");
        chipNotes = createFilterChip("NOTES", "NOTES");
        chipTasks = createFilterChip("TASKS", "TASKS");
        chipExpenses = createFilterChip("EXPENSES", "EXPENSES");

        chipsRow.addView(chipAll);
        chipsRow.addView(chipNotes);
        chipsRow.addView(chipTasks);
        chipsRow.addView(chipExpenses);
        root.addView(chipsRow);

        // Stream container
        streamContainer = new LinearLayout(ctx);
        streamContainer.setOrientation(LinearLayout.VERTICAL);
        UiUtils.enableSmoothLayout(streamContainer);
        root.addView(streamContainer);

        addView(root);
        updateChipStyles();
    }

    private TextView createFilterChip(String label, final String filterKey) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.bold(ctx));
        tv.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 6));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 8), 0);
        tv.setLayoutParams(lp);

        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                currentFilter = filterKey;
                updateChipStyles();
                renderFilteredCards();
            }
        });
        UiUtils.attachPressAnimation(tv);
        return tv;
    }

    private void updateChipStyles() {
        chipAll.setBackground(createChipDrawable("ALL".equals(currentFilter)));
        chipAll.setTextColor("ALL".equals(currentFilter) ? Theme.BLACK : Theme.MUTED);

        chipNotes.setBackground(createChipDrawable("NOTES".equals(currentFilter)));
        chipNotes.setTextColor("NOTES".equals(currentFilter) ? Theme.BLACK : Theme.MUTED);

        chipTasks.setBackground(createChipDrawable("TASKS".equals(currentFilter)));
        chipTasks.setTextColor("TASKS".equals(currentFilter) ? Theme.BLACK : Theme.MUTED);

        chipExpenses.setBackground(createChipDrawable("EXPENSES".equals(currentFilter)));
        chipExpenses.setTextColor("EXPENSES".equals(currentFilter) ? Theme.BLACK : Theme.MUTED);
    }

    private TextView createNavButton(String text) {
        Context ctx = getContext();
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(11);
        tv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        tv.setTextColor(Color.parseColor("#FFC86B"));
        tv.setBackground(createCardDrawable("#0E1218", "#1E2630"));
        tv.setPadding(UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 4));
        UiUtils.attachPressAnimation(tv);
        return tv;
    }

    private void setSelectedDate(LocalDate date) {
        selectedDate = date;
        updateDateLabel();
        if (lastDb != null) {
            refreshData(lastDb);
        }
        if (actionListener != null) {
            actionListener.onDateChanged(selectedDate);
        }
    }

    private void updateDateLabel() {
        if (dateLabel == null) return;
        LocalDate today = LocalDate.now();
        if (selectedDate.equals(today)) {
            dateLabel.setText("TODAY");
            dateLabel.setTextColor(Color.parseColor("#FFC86B"));
            nextDayBtn.setTextColor(Color.parseColor("#333B48"));
        } else {
            dateLabel.setText(selectedDate.format(HEADER_DATE_FMT));
            dateLabel.setTextColor(Color.WHITE);
            nextDayBtn.setTextColor(Color.parseColor("#FFC86B"));
        }
    }

    public LocalDate getSelectedDate() {
        return selectedDate;
    }

    public void refreshData(final TaktoDbHelper db) {
        this.lastDb = db;
        final LocalDate targetDate = selectedDate;
        final String query = searchQuery;

        AppExecutors.getInstance().diskIO().execute(new Runnable() {
            @Override
            public void run() {
                final List<TaktoDbHelper.Entry> entries = !query.isEmpty()
                        ? db.searchEntries(query)
                        : db.getEntriesForDate(targetDate);

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        cachedEntries = entries;
                        renderFilteredCards();
                    }
                });
            }
        });
    }

    private void renderRecentTags() {
        if (recentTagsRow == null) return;
        Context ctx = getContext();
        recentTagsRow.removeAllViews();
        Set<String> tags = new LinkedHashSet<>();
        Pattern p = Pattern.compile("#[A-Za-z0-9_\\-]+");
        for (TaktoDbHelper.Entry e : cachedEntries) {
            if (e.content == null) continue;
            Matcher m = p.matcher(e.content);
            while (m.find() && tags.size() < 6) {
                tags.add(m.group());
            }
        }
        if (tags.isEmpty()) {
            recentTagsRow.setVisibility(View.GONE);
            return;
        }
        recentTagsRow.setVisibility(View.VISIBLE);
        for (final String tag : tags) {
            TextView tv = new TextView(ctx);
            tv.setText(tag);
            tv.setTextSize(Theme.TEXT_XS);
            tv.setTypeface(TaktoFont.medium(ctx));
            tv.setTextColor(Theme.WHITE);
            tv.setBackground(Theme.pill(ctx, false));
            tv.setPadding(UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 4), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 4));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
            tv.setLayoutParams(lp);
            UiUtils.attachPressAnimation(tv);
            tv.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    searchInput.setText(tag);
                    searchInput.setSelection(tag.length());
                }
            });
            recentTagsRow.addView(tv);
        }
    }

    private void renderFilteredCards() {
        renderRecentTags();
        streamContainer.removeAllViews();
        Context ctx = getContext();

        List<TaktoDbHelper.Entry> displayed = new ArrayList<>();
        for (TaktoDbHelper.Entry e : cachedEntries) {
            if ("NOTES".equals(currentFilter) && !"journal".equalsIgnoreCase(e.type)) continue;
            if ("TASKS".equals(currentFilter) && !"task".equalsIgnoreCase(e.type)) continue;
            if ("EXPENSES".equals(currentFilter) && !"expense".equalsIgnoreCase(e.type)) continue;
            displayed.add(e);
        }

        if (displayed.isEmpty()) {
            TextView emptyTv = new TextView(ctx);
            emptyTv.setText("No entries matching filter: " + currentFilter + "\n\nQuick Prefixes:\n  j <note>    Journal thought\n  t <task>    - TODO item\n  $ <amount>  Expense item");
            emptyTv.setTextSize(11);
            emptyTv.setTypeface(Typeface.MONOSPACE);
            emptyTv.setTextColor(Color.parseColor("#8892B0"));
            emptyTv.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 16));
            emptyTv.setBackground(createCardDrawable("#0E1218", "#1E2630"));
            streamContainer.addView(emptyTv);
            return;
        }

        for (final TaktoDbHelper.Entry entry : displayed) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 12));
            card.setBackground(createCardDrawable("#0E1218", "#1E2630"));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
            card.setLayoutParams(lp);

            // Header row: [TAG] HH:mm:ss
            LinearLayout tagRow = new LinearLayout(ctx);
            tagRow.setOrientation(LinearLayout.HORIZONTAL);

            TextView tagView = new TextView(ctx);
            tagView.setTextSize(Theme.TEXT_XS);
            tagView.setTypeface(TaktoFont.bold(ctx));

            if ("task".equalsIgnoreCase(entry.type)) {
                tagView.setText(entry.isDone() ? "DONE" : "TODO");
                tagView.setTextColor(entry.isDone() ? Theme.MUTED : Theme.ACCENT);
            } else if ("expense".equalsIgnoreCase(entry.type)) {
                tagView.setText("EXPENSE");
                tagView.setTextColor(Theme.ACCENT);
            } else {
                tagView.setText("NOTE");
                tagView.setTextColor(Theme.WHITE);
            }
            tagRow.addView(tagView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            TextView timeView = new TextView(ctx);
            String formattedTime = Instant.ofEpochMilli(entry.timestamp)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDateTime()
                    .format(!searchQuery.isEmpty() ? DATE_TIME_FMT : TIME_FMT);
            timeView.setText(formattedTime);
            timeView.setTextSize(Theme.TEXT_XS);
            timeView.setTypeface(Typeface.MONOSPACE);
            timeView.setTextColor(Theme.MUTED);
            tagRow.addView(timeView);

            card.addView(tagRow);

            // Body text
            TextView bodyView = new TextView(ctx);
            bodyView.setText(entry.content);
            bodyView.setTextSize(Theme.TEXT_MD);
            bodyView.setTypeface(TaktoFont.regular(ctx));
            bodyView.setTextColor(entry.isDone() ? Theme.MUTED : Theme.WHITE);
            bodyView.setPadding(0, UiUtils.dpToPx(ctx, 6), 0, 0);
            card.addView(bodyView);

            // Tap task to toggle status
            if ("task".equalsIgnoreCase(entry.type)) {
                card.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (actionListener != null) {
                            actionListener.onTaskToggled(entry.id, entry.content, !entry.isDone());
                        }
                    }
                });
            }

            // Long-press to edit or delete entry
            card.setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showEntryActionDialog(entry);
                    return true;
                }
            });
            UiUtils.attachPressAnimation(card);

            streamContainer.addView(card);
        }
    }

    private void showEntryActionDialog(final TaktoDbHelper.Entry entry) {
        UiUtils.showEntryActionDialog(
                getContext(),
                "Edit " + entry.type.toUpperCase(Locale.US),
                entry.content,
                new UiUtils.OnEditConfirmListener() {
                    @Override
                    public void onEditConfirmed(String newContent) {
                        if (actionListener != null) {
                            actionListener.onEntryEdited(entry.id, entry.type, entry.content, newContent);
                        }
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        showDeleteConfirmDialog(entry);
                    }
                });
    }

    private void showDeleteConfirmDialog(final TaktoDbHelper.Entry entry) {
        new AlertDialog.Builder(getContext(), AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Delete Entry")
                .setMessage("Delete this " + entry.type + " from SQLite and today's Logseq file?\n\n\"" + entry.content + "\"")
                .setPositiveButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (actionListener != null) {
                            actionListener.onEntryDeleted(entry.id, entry.type, entry.content);
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
