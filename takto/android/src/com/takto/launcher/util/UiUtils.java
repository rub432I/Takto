package com.takto.launcher.util;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.widget.EditText;
import android.widget.LinearLayout;

/**
 * UiUtils: Screen density conversion and shared Brutalist dialog helpers.
 * Ensures consistent layout sizing across varying device DPI scales.
 */
public class UiUtils {

    public interface OnEditConfirmListener {
        void onEditConfirmed(String newContent);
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
        input.setTypeface(Typeface.MONOSPACE);
        input.setBackgroundColor(Color.parseColor("#11161D"));
        int pad = dpToPx(ctx, 12);
        input.setPadding(pad, pad, pad, pad);

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, pad, pad, 0);
        container.addView(input);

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
