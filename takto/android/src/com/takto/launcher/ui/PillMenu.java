package com.takto.launcher.ui;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.takto.launcher.util.AnimUtils;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.UiUtils;
import java.util.List;

/**
 * PillMenu: Ratio-style hold-to-lift contextual pill menu with dimmed backdrop
 * and 40ms staggered OvershootInterpolator pill buttons.
 */
public class PillMenu extends FrameLayout {

    public static class ActionItem {
        public final String label;
        public final boolean accent;
        public final Runnable action;

        public ActionItem(String label, boolean accent, Runnable action) {
            this.label = label;
            this.accent = accent;
            this.action = action;
        }
    }

    private final LinearLayout pillColumn;

    public PillMenu(Context context) {
        super(context);
        setBackgroundColor(Color.parseColor("#CC000000"));
        setVisibility(GONE);
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss();
            }
        });

        pillColumn = new LinearLayout(context);
        pillColumn.setOrientation(LinearLayout.VERTICAL);
        pillColumn.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams lp = new LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER;
        addView(pillColumn, lp);
    }

    public void show(String title, List<ActionItem> items) {
        Context ctx = getContext();
        pillColumn.removeAllViews();

        TextView header = new TextView(ctx);
        header.setText(title);
        header.setTextSize(Theme.TEXT_LG);
        header.setTypeface(TaktoFont.bold(ctx));
        header.setTextColor(Theme.WHITE);
        header.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 14));
        pillColumn.addView(header);
        AnimUtils.popIn(header, 0);

        for (int i = 0; i < items.size(); i++) {
            final ActionItem item = items.get(i);
            TextView pill = new TextView(ctx);
            pill.setText(item.label);
            pill.setTextSize(Theme.TEXT_SM);
            pill.setTypeface(TaktoFont.bold(ctx));
            pill.setTextColor(item.accent ? Theme.BLACK : Theme.WHITE);
            pill.setBackground(UiUtils.flatCard(ctx, item.accent ? Theme.ACCENT : Theme.CARD, Theme.RADIUS_PILL));
            int px = UiUtils.dpToPx(ctx, 22);
            int py = UiUtils.dpToPx(ctx, 11);
            pill.setPadding(px, py, px, py);
            pill.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    UiUtils.dpToPx(ctx, 220), ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
            pill.setLayoutParams(lp);
            pill.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    dismiss();
                    if (item.action != null) item.action.run();
                }
            });
            UiUtils.attachPressAnimation(pill);
            pillColumn.addView(pill);
            AnimUtils.popIn(pill, (i + 1) * 40L);
        }

        setVisibility(VISIBLE);
    }

    public void dismiss() {
        setVisibility(GONE);
    }
}
