package com.takto.launcher.ui;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.provider.ContactsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.db.TaktoDbHelper;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.MathEvaluator;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * SearchOverlayView: Unified search panel showing default search engine banner,
 * starred contacts strip (when READ_CONTACTS granted), recent apps, and live DB entry hits.
 */
public class SearchOverlayView extends ScrollView {

    public interface OnSearchActionListener {
        void onOpenApp(String packageName);
        void onSelectQuery(String query);
        void onClose();
    }

    private LinearLayout container;
    private LinearLayout appsContainer;
    private LinearLayout contactsRow;
    private LinearLayout recentSection;
    private LinearLayout recentRow;
    private LinearLayout entriesContainer;
    private TextView mathCard;
    private TextView webSearchCard;
    private OnSearchActionListener listener;
    private String currentQuery = "";
    private String currentMathValue = null;

    public SearchOverlayView(Context context) {
        super(context);
        init();
    }

    public void setOnSearchActionListener(OnSearchActionListener listener) {
        this.listener = listener;
    }

    private void init() {
        Context ctx = getContext();
        setBackgroundColor(Theme.SOLID_BG);
        setClickable(true);
        setVerticalScrollBarEnabled(false);
        setVisibility(GONE);

        container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        int p = UiUtils.dpToPx(ctx, 16);
        container.setPadding(p, UiUtils.dpToPx(ctx, 36), p, UiUtils.dpToPx(ctx, 110));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("Search");
        title.setTextSize(Theme.TEXT_LG);
        title.setTypeface(TaktoFont.bold(ctx));
        title.setTextColor(Theme.WHITE);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView close = new TextView(ctx);
        close.setText("CLOSE");
        close.setTextSize(Theme.TEXT_XS);
        close.setTypeface(TaktoFont.bold(ctx));
        close.setTextColor(Theme.ACCENT);
        close.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) listener.onClose();
            }
        });
        header.addView(close);
        container.addView(header);

        webSearchCard = new TextView(ctx);
        webSearchCard.setTextSize(Theme.TEXT_SM);
        webSearchCard.setTypeface(TaktoFont.medium(ctx));
        webSearchCard.setTextColor(Theme.ACCENT);
        webSearchCard.setBackground(Theme.card(ctx));
        int cp = UiUtils.dpToPx(ctx, 12);
        webSearchCard.setPadding(cp, cp, cp, cp);
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wLp.setMargins(0, UiUtils.dpToPx(ctx, 12), 0, UiUtils.dpToPx(ctx, 12));
        webSearchCard.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                launchWebSearch(currentQuery);
            }
        });
        container.addView(webSearchCard, wLp);

        mathCard = new TextView(ctx);
        mathCard.setTextSize(Theme.TEXT_MD);
        mathCard.setTypeface(TaktoFont.bold(ctx));
        mathCard.setTextColor(Theme.BLACK);
        mathCard.setBackground(UiUtils.flatCard(ctx, Theme.ACCENT, Theme.RADIUS_TILE));
        mathCard.setPadding(cp, cp, cp, cp);
        mathCard.setVisibility(GONE);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 12));
        mathCard.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (currentMathValue != null) {
                    ClipboardManager cm = (ClipboardManager) getContext().getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("Takto Math", currentMathValue));
                        Toast.makeText(getContext(), "Copied: " + currentMathValue, Toast.LENGTH_SHORT).show();
                    }
                }
            }
        });
        container.addView(mathCard, mLp);

        recentSection = new LinearLayout(ctx);
        recentSection.setOrientation(LinearLayout.VERTICAL);
        LinearLayout recentHeader = new LinearLayout(ctx);
        recentHeader.setOrientation(LinearLayout.HORIZONTAL);
        recentHeader.setGravity(Gravity.CENTER_VERTICAL);
        TextView rTitle = new TextView(ctx);
        rTitle.setText("RECENT");
        rTitle.setTextSize(Theme.TEXT_XS);
        rTitle.setTypeface(TaktoFont.bold(ctx));
        rTitle.setTextColor(Theme.MUTED);
        recentHeader.addView(rTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        TextView rClear = new TextView(ctx);
        rClear.setText("CLEAR");
        rClear.setTextSize(Theme.TEXT_XS);
        rClear.setTypeface(TaktoFont.bold(ctx));
        rClear.setTextColor(Theme.ACCENT);
        rClear.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                TaktoPrefs.clearRecentSearchQueries(getContext());
                renderRecentQueries();
            }
        });
        recentHeader.addView(rClear);
        recentHeader.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 6));
        recentSection.addView(recentHeader);

        HorizontalScrollView rScroll = new HorizontalScrollView(ctx);
        rScroll.setHorizontalScrollBarEnabled(false);
        recentRow = new LinearLayout(ctx);
        recentRow.setOrientation(LinearLayout.HORIZONTAL);
        rScroll.addView(recentRow);
        recentSection.addView(rScroll);
        recentSection.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 12));
        container.addView(recentSection);

        TextView aTitle = new TextView(ctx);
        aTitle.setText("APPS");
        aTitle.setTextSize(Theme.TEXT_XS);
        aTitle.setTypeface(TaktoFont.bold(ctx));
        aTitle.setTextColor(Theme.MUTED);
        aTitle.setPadding(0, UiUtils.dpToPx(ctx, 2), 0, UiUtils.dpToPx(ctx, 6));
        container.addView(aTitle);

        appsContainer = new LinearLayout(ctx);
        appsContainer.setOrientation(LinearLayout.HORIZONTAL);
        appsContainer.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 12));
        HorizontalScrollView aScroll = new HorizontalScrollView(ctx);
        aScroll.setHorizontalScrollBarEnabled(false);
        aScroll.addView(appsContainer);
        container.addView(aScroll);

        TextView cTitle = new TextView(ctx);
        cTitle.setText("STARRED CONTACTS");
        cTitle.setTextSize(Theme.TEXT_XS);
        cTitle.setTypeface(TaktoFont.bold(ctx));
        cTitle.setTextColor(Theme.MUTED);
        cTitle.setPadding(0, UiUtils.dpToPx(ctx, 4), 0, UiUtils.dpToPx(ctx, 6));
        container.addView(cTitle);

        HorizontalScrollView cScroll = new HorizontalScrollView(ctx);
        cScroll.setHorizontalScrollBarEnabled(false);
        contactsRow = new LinearLayout(ctx);
        contactsRow.setOrientation(LinearLayout.HORIZONTAL);
        cScroll.addView(contactsRow);
        container.addView(cScroll);

        TextView eTitle = new TextView(ctx);
        eTitle.setText("NOTES, TASKS & EXPENSES");
        eTitle.setTextSize(Theme.TEXT_XS);
        eTitle.setTypeface(TaktoFont.bold(ctx));
        eTitle.setTextColor(Theme.MUTED);
        eTitle.setPadding(0, UiUtils.dpToPx(ctx, 14), 0, UiUtils.dpToPx(ctx, 6));
        container.addView(eTitle);

        entriesContainer = new LinearLayout(ctx);
        entriesContainer.setOrientation(LinearLayout.VERTICAL);
        container.addView(entriesContainer);

        addView(container);
    }

    public void updateQuery(final String query, final TaktoDbHelper db, List<AppDrawerView.AppEntry> matchingApps) {
        currentQuery = query != null ? query.trim() : "";
        Context ctx = getContext();
        setBackgroundColor(Theme.SOLID_BG);
        String engine = TaktoPrefs.getSearchEngine(ctx);
        String host = engine.contains("duckduckgo") ? "DuckDuckGo" : (engine.contains("google") ? "Google" : "Web");
        webSearchCard.setText(currentQuery.isEmpty()
                ? ("Default Search Engine: " + host)
                : ("Search " + host + " for \"" + currentQuery + "\" →"));

        currentMathValue = MathEvaluator.isPotentialMath(currentQuery) ? MathEvaluator.evaluate(currentQuery) : null;
        if (currentMathValue != null) {
            mathCard.setText("= " + currentMathValue + "  (tap to copy)");
            mathCard.setVisibility(VISIBLE);
        } else {
            mathCard.setVisibility(GONE);
        }

        renderRecentQueries();
        renderApps(matchingApps);
        loadStarredContactsAsync();
        if (db != null) {
            AppExecutors.getInstance().diskIO().execute(new Runnable() {
                @Override
                public void run() {
                    final List<TaktoDbHelper.Entry> list = currentQuery.isEmpty()
                            ? db.getTodayEntries()
                            : db.searchEntries(currentQuery);
                    AppExecutors.getInstance().mainThread().execute(new Runnable() {
                        @Override
                        public void run() {
                            renderEntries(list);
                        }
                    });
                }
            });
        }
    }

    private void renderRecentQueries() {
        Context ctx = getContext();
        recentRow.removeAllViews();
        if (!currentQuery.isEmpty()) {
            recentSection.setVisibility(GONE);
            return;
        }
        List<String> recents = TaktoPrefs.getRecentSearchQueries(ctx);
        if (recents.isEmpty()) {
            recentSection.setVisibility(GONE);
            return;
        }
        recentSection.setVisibility(VISIBLE);
        for (final String q : recents) {
            TextView pill = new TextView(ctx);
            pill.setText(q);
            pill.setTextSize(Theme.TEXT_XS);
            pill.setTypeface(TaktoFont.medium(ctx));
            pill.setTextColor(Theme.WHITE);
            pill.setBackground(Theme.pill(ctx, false));
            pill.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 7));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
            pill.setLayoutParams(lp);
            pill.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (listener != null) listener.onSelectQuery(q);
                }
            });
            UiUtils.attachPressAnimation(pill);
            recentRow.addView(pill);
        }
    }

    private void renderApps(List<AppDrawerView.AppEntry> apps) {
        Context ctx = getContext();
        appsContainer.removeAllViews();
        if (apps == null || apps.isEmpty()) {
            TextView none = new TextView(ctx);
            none.setText(currentQuery.isEmpty() ? "Type to search apps..." : "No matching apps");
            none.setTextSize(Theme.TEXT_XS);
            none.setTextColor(Theme.MUTED);
            appsContainer.addView(none);
            return;
        }
        int limit = Math.min(8, apps.size());
        for (int i = 0; i < limit; i++) {
            final AppDrawerView.AppEntry app = apps.get(i);
            boolean topHit = (i == 0 && !currentQuery.isEmpty());
            TextView pill = new TextView(ctx);
            pill.setText(app.label);
            pill.setTextSize(Theme.TEXT_SM);
            pill.setTypeface(TaktoFont.bold(ctx));
            pill.setTextColor(topHit ? Theme.BLACK : Theme.WHITE);
            pill.setBackground(UiUtils.flatCard(ctx, topHit ? Theme.ACCENT : Theme.CARD, Theme.RADIUS_TILE));
            pill.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 8), 0);
            pill.setLayoutParams(lp);
            pill.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!currentQuery.isEmpty()) {
                        TaktoPrefs.addRecentSearchQuery(getContext(), currentQuery);
                    }
                    if (listener != null) listener.onOpenApp(app.packageName);
                }
            });
            UiUtils.attachPressAnimation(pill);
            appsContainer.addView(pill);
        }
    }

    private void renderEntries(List<TaktoDbHelper.Entry> list) {
        Context ctx = getContext();
        entriesContainer.removeAllViews();
        if (list == null || list.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("No matching entries.");
            empty.setTextSize(Theme.TEXT_XS);
            empty.setTextColor(Theme.MUTED);
            entriesContainer.addView(empty);
            return;
        }
        int limit = Math.min(8, list.size());
        for (int i = 0; i < limit; i++) {
            TaktoDbHelper.Entry e = list.get(i);
            TextView row = new TextView(ctx);
            row.setText("[" + e.type.toUpperCase() + "] " + e.content);
            row.setTextSize(Theme.TEXT_SM);
            row.setTypeface(TaktoFont.regular(ctx));
            row.setTextColor(Theme.WHITE);
            row.setBackground(Theme.card(ctx));
            int p = UiUtils.dpToPx(ctx, 10);
            row.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 6));
            entriesContainer.addView(row, lp);
        }
    }

    private void loadStarredContactsAsync() {
        final Context ctx = getContext();
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            contactsRow.removeAllViews();
            TextView hint = new TextView(ctx);
            hint.setText("Tap to grant Contacts access for starred contacts →");
            hint.setTextSize(Theme.TEXT_XS);
            hint.setTextColor(Theme.ACCENT);
            hint.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (ctx instanceof Activity) {
                        ((Activity) ctx).requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 4302);
                    }
                }
            });
            contactsRow.addView(hint);
            return;
        }
        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                final List<String[]> contacts = new ArrayList<>();
                try (Cursor c = ctx.getContentResolver().query(
                        ContactsContract.Contacts.CONTENT_URI,
                        new String[]{ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME, ContactsContract.Contacts.LOOKUP_KEY},
                        ContactsContract.Contacts.STARRED + " = 1",
                        null, ContactsContract.Contacts.DISPLAY_NAME + " ASC")) {
                    if (c != null) {
                        while (c.moveToNext() && contacts.size() < 10) {
                            contacts.add(new String[]{c.getString(0), c.getString(1), c.getString(2)});
                        }
                    }
                } catch (Exception ignored) {
                }
                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        contactsRow.removeAllViews();
                        for (final String[] ct : contacts) {
                            TextView pill = new TextView(ctx);
                            pill.setText(ct[1]);
                            pill.setTextSize(Theme.TEXT_XS);
                            pill.setTypeface(TaktoFont.medium(ctx));
                            pill.setTextColor(Theme.WHITE);
                            pill.setBackground(Theme.pill(ctx, false));
                            pill.setPadding(UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 7), UiUtils.dpToPx(ctx, 12), UiUtils.dpToPx(ctx, 7));
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 6), 0);
                            pill.setLayoutParams(lp);
                            pill.setOnClickListener(new OnClickListener() {
                                @Override
                                public void onClick(View v) {
                                    Uri lookup = ContactsContract.Contacts.getLookupUri(Long.parseLong(ct[0]), ct[2]);
                                    Intent intent = new Intent(Intent.ACTION_VIEW, lookup);
                                    ctx.startActivity(intent);
                                }
                            });
                            contactsRow.addView(pill);
                        }
                    }
                });
            }
        });
    }

    public void launchCurrentWebSearch() {
        launchWebSearch(currentQuery);
    }

    private void launchWebSearch(String query) {
        if (query == null || query.isEmpty()) return;
        TaktoPrefs.addRecentSearchQuery(getContext(), query);
        try {
            String url = TaktoPrefs.getSearchEngine(getContext()) + URLEncoder.encode(query, "UTF-8");
            getContext().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) {
        }
    }
}
