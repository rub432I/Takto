package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.service.TaktoNotificationService;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.ArrayList;
import java.util.List;

/**
 * ConversationsView: Ratio-style Conversations Hub (4th pager plane).
 * Displays active messaging threads with Unread / Individual / Group pills,
 * respects locked-app privacy, and supports inline RemoteInput replies.
 */
public class ConversationsView extends ScrollView {

    private LinearLayout listContainer;
    private TextView pillAll;
    private TextView pillUnread;
    private TextView pillIndividual;
    private TextView pillGroup;
    private String activeFilter = "all"; // all, unread, individual, group
    private String searchQuery = "";

    public ConversationsView(Context context) {
        super(context);
        init();
    }

    private void init() {
        final Context ctx = getContext();
        setBackgroundColor(Theme.BG);
        setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = UiUtils.dpToPx(ctx, 16);
        root.setPadding(p, UiUtils.dpToPx(ctx, 36), p, UiUtils.dpToPx(ctx, 110));

        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(ctx);
        title.setText("Conversations");
        title.setTextSize(Theme.TEXT_XL);
        title.setTypeface(TaktoFont.bold(ctx));
        title.setTextColor(Theme.WHITE);
        header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView composeBtn = new TextView(ctx);
        composeBtn.setText("✎");
        composeBtn.setTextSize(18);
        composeBtn.setTextColor(Theme.ACCENT);
        composeBtn.setPadding(UiUtils.dpToPx(ctx, 8), 0, 0, 0);
        composeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    Intent sms = new Intent(Intent.ACTION_MAIN);
                    sms.addCategory(Intent.CATEGORY_APP_MESSAGING);
                    ctx.startActivity(sms);
                } catch (Exception e) {
                    Toast.makeText(ctx, "No default messaging app found", Toast.LENGTH_SHORT).show();
                }
            }
        });
        header.addView(composeBtn);
        root.addView(header);

        LinearLayout pillsRow = new LinearLayout(ctx);
        pillsRow.setOrientation(LinearLayout.HORIZONTAL);
        pillsRow.setPadding(0, UiUtils.dpToPx(ctx, 10), 0, UiUtils.dpToPx(ctx, 12));

        pillAll = createFilterPill(ctx, "All", "all");
        pillUnread = createFilterPill(ctx, "Unread", "unread");
        pillIndividual = createFilterPill(ctx, "Individual", "individual");
        pillGroup = createFilterPill(ctx, "Groups", "group");
        pillsRow.addView(pillAll);
        pillsRow.addView(pillUnread);
        pillsRow.addView(pillIndividual);
        pillsRow.addView(pillGroup);
        root.addView(pillsRow);

        listContainer = new LinearLayout(ctx);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(listContainer);

        addView(root);
        refresh();
    }

    private TextView createFilterPill(Context ctx, String label, final String mode) {
        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextSize(Theme.TEXT_XS);
        tv.setTypeface(TaktoFont.bold(ctx));
        tv.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, UiUtils.dpToPx(ctx, 8), 0);
        tv.setLayoutParams(lp);
        tv.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                activeFilter = mode;
                refresh();
            }
        });
        return tv;
    }

    public void filter(String query) {
        this.searchQuery = query != null ? query.trim().toLowerCase(java.util.Locale.US) : "";
        refresh();
    }

    public void refresh() {
        if (listContainer == null) return;
        final Context ctx = getContext();
        stylePills();
        listContainer.removeAllViews();

        List<TaktoNotificationService.NotifItem> all = TaktoNotificationService.getActiveNotificationsSnapshot();
        List<TaktoNotificationService.NotifItem> visible = new ArrayList<>();
        for (TaktoNotificationService.NotifItem item : all) {
            if (TaktoPrefs.isPackageLocked(ctx, item.packageName)) continue;
            if ("group".equals(activeFilter) && !item.isGroup) continue;
            if ("individual".equals(activeFilter) && item.isGroup) continue;
            if (!searchQuery.isEmpty()) {
                String t = item.title != null ? item.title.toLowerCase(java.util.Locale.US) : "";
                String b = item.text != null ? item.text.toLowerCase(java.util.Locale.US) : "";
                if (!t.contains(searchQuery) && !b.contains(searchQuery)) continue;
            }
            visible.add(item);
        }

        if (visible.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText("No active conversations.");
            empty.setTextSize(Theme.TEXT_SM);
            empty.setTextColor(Theme.MUTED);
            empty.setBackground(Theme.card(ctx));
            int p = UiUtils.dpToPx(ctx, 16);
            empty.setPadding(p, p, p, p);
            listContainer.addView(empty);
            return;
        }

        for (final TaktoNotificationService.NotifItem item : visible) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Theme.card(ctx));
            int p = UiUtils.dpToPx(ctx, 14);
            card.setPadding(p, p, p, p);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
            card.setLayoutParams(lp);

            TextView head = new TextView(ctx);
            head.setText((item.isGroup ? "[GRP] " : "") + (item.title.isEmpty() ? item.packageName : item.title));
            head.setTextSize(Theme.TEXT_MD);
            head.setTypeface(TaktoFont.bold(ctx));
            head.setTextColor(Theme.WHITE);
            head.setMaxLines(1);
            head.setEllipsize(TextUtils.TruncateAt.END);
            card.addView(head);

            if (!item.text.isEmpty()) {
                TextView body = new TextView(ctx);
                body.setText(item.text);
                body.setTextSize(Theme.TEXT_SM);
                body.setTypeface(TaktoFont.regular(ctx));
                body.setTextColor(Color.parseColor("#D1D5DB"));
                body.setPadding(0, UiUtils.dpToPx(ctx, 4), 0, 0);
                card.addView(body);
            }

            if (item.replyAction != null) {
                TextView reply = new TextView(ctx);
                reply.setText("REPLY →");
                reply.setTextSize(Theme.TEXT_XS);
                reply.setTypeface(TaktoFont.bold(ctx));
                reply.setTextColor(Theme.ACCENT);
                reply.setPadding(0, UiUtils.dpToPx(ctx, 8), 0, 0);
                reply.setOnClickListener(new OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showInlineReplyDialog(item);
                    }
                });
                card.addView(reply);
            }

            card.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent launch = ctx.getPackageManager().getLaunchIntentForPackage(item.packageName);
                    if (launch != null) ctx.startActivity(launch);
                }
            });
            listContainer.addView(card);
        }
    }

    private void showInlineReplyDialog(final TaktoNotificationService.NotifItem item) {
        final Context ctx = getContext();
        final EditText input = new EditText(ctx);
        input.setHint("Reply to " + item.title);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.GRAY);
        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle("Reply")
                .setView(input)
                .setPositiveButton("Send", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String msg = input.getText().toString().trim();
                        if (!msg.isEmpty()) {
                            boolean ok = TaktoNotificationService.sendInlineReply(ctx, item, msg);
                            Toast.makeText(ctx, ok ? "Reply sent" : "Reply failed", Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void stylePills() {
        stylePill(pillAll, "all".equals(activeFilter));
        stylePill(pillUnread, "unread".equals(activeFilter));
        stylePill(pillIndividual, "individual".equals(activeFilter));
        stylePill(pillGroup, "group".equals(activeFilter));
    }

    private void stylePill(TextView tv, boolean active) {
        if (tv == null) return;
        tv.setBackground(Theme.pill(getContext(), active));
        tv.setTextColor(active ? Theme.BLACK : Theme.WHITE);
    }
}
