package com.takto.launcher.util;

import android.animation.LayoutTransition;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * UiUtils: Screen density conversion, Ratio OLED palette, and shared dialog helpers.
 */
public class UiUtils {

    public static final int COLOR_BLACK = Color.BLACK;
    public static final int COLOR_SURFACE = Color.parseColor("#141416");
    public static final int COLOR_PILL = Color.parseColor("#18181B");
    public static final int COLOR_BORDER = Color.parseColor("#242428");
    public static final int COLOR_YELLOW = Color.parseColor("#E8EE00");
    public static final int COLOR_WHITE = Color.WHITE;
    public static final int COLOR_MUTED = Color.parseColor("#7A7A82");

    public interface OnEditConfirmListener {
        void onEditConfirmed(String newContent);
    }

    public static GradientDrawable card(Context ctx, int bgColor, int borderColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(bgColor);
        if (borderColor != Color.TRANSPARENT) {
            gd.setStroke(dpToPx(ctx, 1), borderColor);
        }
        gd.setCornerRadius(dpToPx(ctx, radiusDp));
        return gd;
    }

    public static GradientDrawable flatCard(Context ctx, int bgColor, float radiusDp) {
        return card(ctx, bgColor, Color.TRANSPARENT, radiusDp);
    }

    public static void enableSmoothLayout(ViewGroup group) {
        if (group == null) return;
        LayoutTransition lt = new LayoutTransition();
        lt.enableTransitionType(LayoutTransition.CHANGING);
        lt.setDuration(200);
        lt.setInterpolator(LayoutTransition.APPEARING, new DecelerateInterpolator(1.5f));
        lt.setInterpolator(LayoutTransition.CHANGE_APPEARING, new DecelerateInterpolator(1.5f));
        group.setLayoutTransition(lt);
    }

    public static void attachPressAnimation(final View view) {
        if (view == null) return;
        view.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.animate().scaleX(0.96f).scaleY(0.96f).alpha(0.85f).setDuration(90).start();
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.animate().scaleX(1.0f).scaleY(1.0f).alpha(1.0f).setDuration(140).start();
                        break;
                }
                return false;
            }
        });
    }

    public static int dpToPx(Context context, float dp) {
        float density = context.getResources().getDisplayMetrics().density;
        return (int) (dp * density + 0.5f);
    }

    public static int dpToPx(int dp) {
        return dp;
    }

    public static void showEntryActionDialog(
            final Context ctx,
            String title,
            final String currentContent,
            final OnEditConfirmListener onEdit,
            final Runnable onDelete) {
        final EditText input = new EditText(ctx);
        input.setText(currentContent);
        input.setSelection(currentContent != null ? currentContent.length() : 0);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(Color.parseColor("#667085"));
        input.setTypeface(TaktoFont.regular(ctx));
        input.setBackgroundColor(COLOR_SURFACE);
        int pad = dpToPx(ctx, 12);
        input.setPadding(pad, pad, pad, pad);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, 0);
        container.addView(input);

        LinearLayout quickRow = new LinearLayout(ctx);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(0, dpToPx(ctx, 10), 0, 0);

        TextView copyBtn = new TextView(ctx);
        copyBtn.setText("COPY");
        copyBtn.setTextSize(11);
        copyBtn.setTypeface(TaktoFont.bold(ctx));
        copyBtn.setTextColor(Color.parseColor("#E8EE00"));
        copyBtn.setPadding(0, dpToPx(ctx, 4), dpToPx(ctx, 16), dpToPx(ctx, 4));
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Takto", input.getText().toString()));
                    Toast.makeText(ctx, "Copied to clipboard", Toast.LENGTH_SHORT).show();
                }
            }
        });
        quickRow.addView(copyBtn);

        TextView shareBtn = new TextView(ctx);
        shareBtn.setText("SHARE");
        shareBtn.setTextSize(11);
        shareBtn.setTypeface(TaktoFont.bold(ctx));
        shareBtn.setTextColor(Color.WHITE);
        shareBtn.setPadding(0, dpToPx(ctx, 4), dpToPx(ctx, 16), dpToPx(ctx, 4));
        shareBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent share = new Intent(Intent.ACTION_SEND);
                share.setType("text/plain");
                share.putExtra(Intent.EXTRA_TEXT, input.getText().toString());
                ctx.startActivity(Intent.createChooser(share, "Share Entry"));
            }
        });
        quickRow.addView(shareBtn);
        container.addView(quickRow);

        new AlertDialog.Builder(ctx, AlertDialog.THEME_DEVICE_DEFAULT_DARK)
                .setTitle(title)
                .setView(container)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String updated = input.getText().toString().trim();
                        if (!updated.isEmpty() && !updated.equals(currentContent) && onEdit != null) {
                            onEdit.onEditConfirmed(updated);
                        }
                    }
                })
                .setNeutralButton("Delete", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (onDelete != null) {
                            onDelete.run();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
