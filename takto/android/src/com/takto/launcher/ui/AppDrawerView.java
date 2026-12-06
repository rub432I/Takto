package com.takto.launcher.ui;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoFont;
import com.takto.launcher.util.TaktoPrefs;
import com.takto.launcher.util.UiUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * AppDrawerView: Right page application registry & fast launcher.
 * Features asynchronous manifest discovery on appScanner executor,
 * lazy LRU icon decoding, real-time filtering, and long-press management actions.
 */
public class AppDrawerView extends LinearLayout {

    public interface OnAppPinChangeListener {
        void onPinnedAppsChanged();
    }

    public static class AppEntry {
        public String label;
        public String packageName;
        public String activityName;
    }

    private OnAppPinChangeListener pinChangeListener;

    public void setOnAppPinChangeListener(OnAppPinChangeListener listener) {
        this.pinChangeListener = listener;
    }

    private final List<AppEntry> allApps = new ArrayList<>();
    private final List<AppEntry> filteredApps = new ArrayList<>();
    private final LruCache<String, Drawable> iconCache;
    private final ColorMatrixColorFilter monoFilter;
    private boolean monochromeIcons;
    private TextView monoToggleBtn;
    private TextView countLabel;
    private GridView gridView;
    private AppListAdapter adapter;
    private BroadcastReceiver packageReceiver;

    public AppDrawerView(Context context) {
        super(context);
        this.iconCache = new LruCache<String, Drawable>(64);
        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(0f);
        this.monoFilter = new ColorMatrixColorFilter(cm);
        this.monochromeIcons = TaktoPrefs.isMonochromeIcons(context);
        init();
    }

    private GradientDrawable createItemDrawable() {
        return UiUtils.flatCard(getContext(), UiUtils.COLOR_SURFACE, 10);
    }

    private void init() {
        Context ctx = getContext();
        setOrientation(VERTICAL);
        setBackgroundColor(UiUtils.COLOR_BLACK);
        setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 36), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 84));

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(UiUtils.dpToPx(ctx, 2), 0, UiUtils.dpToPx(ctx, 2), UiUtils.dpToPx(ctx, 12));

        TextView header = new TextView(ctx);
        header.setText("All Apps");
        header.setTextSize(22);
        header.setTypeface(TaktoFont.bold(ctx));
        header.setTextColor(UiUtils.COLOR_WHITE);
        headerRow.addView(header, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f));

        countLabel = new TextView(ctx);
        countLabel.setText("0");
        countLabel.setTextSize(11);
        countLabel.setTypeface(TaktoFont.medium(ctx));
        countLabel.setTextColor(UiUtils.COLOR_MUTED);
        headerRow.addView(countLabel);
        addView(headerRow);

        gridView = new GridView(ctx);
        gridView.setNumColumns(4);
        gridView.setHorizontalSpacing(UiUtils.dpToPx(ctx, 8));
        gridView.setVerticalSpacing(UiUtils.dpToPx(ctx, 8));
        gridView.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gridView.setVerticalScrollBarEnabled(false);

        adapter = new AppListAdapter();
        gridView.setAdapter(adapter);
        addView(gridView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        reloadApps();
        registerPackageReceiver();
    }

    public void reloadApps() {
        // Runs on separate appScanner executor to prevent blocking SQLite/file sync
        AppExecutors.getInstance().appScanner().execute(new Runnable() {
            @Override
            public void run() {
                PackageManager pm = getContext().getPackageManager();
                Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
                mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);

                List<ResolveInfo> pkgAppsList = pm.queryIntentActivities(mainIntent, 0);
                final List<AppEntry> loaded = new ArrayList<>();

                for (ResolveInfo info : pkgAppsList) {
                    if (info.activityInfo.packageName.equals(getContext().getPackageName())) {
                        continue;
                    }
                    AppEntry entry = new AppEntry();
                    entry.label = info.loadLabel(pm).toString();
                    entry.packageName = info.activityInfo.packageName;
                    entry.activityName = info.activityInfo.name;
                    loaded.add(entry);
                }

                Collections.sort(loaded, new Comparator<AppEntry>() {
                    @Override
                    public int compare(AppEntry a, AppEntry b) {
                        return a.label.compareToIgnoreCase(b.label);
                    }
                });

                AppExecutors.getInstance().mainThread().execute(new Runnable() {
                    @Override
                    public void run() {
                        allApps.clear();
                        allApps.addAll(loaded);
                        filter(null);
                    }
                });
            }
        });
    }

    private void registerPackageReceiver() {
        packageReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                iconCache.evictAll();
                reloadApps();
            }
        };
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        try {
            getContext().registerReceiver(packageReceiver, filter);
        } catch (Exception ignored) {
        }
    }

    public void cleanup() {
        if (packageReceiver != null) {
            try {
                getContext().unregisterReceiver(packageReceiver);
            } catch (Exception ignored) {
            }
            packageReceiver = null;
        }
    }

    public void filter(String query) {
        filteredApps.clear();
        if (query == null || query.trim().isEmpty()) {
            filteredApps.addAll(allApps);
        } else {
            String lower = query.trim().toLowerCase(Locale.US);
            for (AppEntry app : allApps) {
                if (app.label.toLowerCase(Locale.US).contains(lower) ||
                    app.packageName.toLowerCase(Locale.US).contains(lower)) {
                    filteredApps.add(app);
                }
            }
        }
        adapter.notifyDataSetChanged();
        if (countLabel != null) {
            countLabel.setText(filteredApps.size() + " apps");
        }
    }

    public AppEntry getTopMatch() {
        if (!filteredApps.isEmpty()) {
            return filteredApps.get(0);
        }
        return null;
    }

    private void showAppActionDialog(final AppEntry app) {
        boolean isPinned = TaktoPrefs.isPinned(getContext(), app.packageName);
        CharSequence[] options = new CharSequence[]{
                "Launch",
                isPinned ? "Unpin from Root" : "Pin to Root",
                "Monochrome Icons: " + (monochromeIcons ? "ON" : "OFF"),
                "App Info",
                "Uninstall"
        };
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext(), AlertDialog.THEME_DEVICE_DEFAULT_DARK);
        builder.setTitle(app.label);
        builder.setItems(options, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                if (which == 0) {
                    Intent launchIntent = getContext().getPackageManager().getLaunchIntentForPackage(app.packageName);
                    if (launchIntent != null) {
                        getContext().startActivity(launchIntent);
                    }
                } else if (which == 1) {
                    boolean nowPinned = TaktoPrefs.togglePinnedApp(getContext(), app.label, app.packageName);
                    Toast.makeText(getContext(),
                            (nowPinned ? "Pinned " : "Unpinned ") + app.label,
                            Toast.LENGTH_SHORT).show();
                    if (pinChangeListener != null) {
                        pinChangeListener.onPinnedAppsChanged();
                    }
                    adapter.notifyDataSetChanged();
                } else if (which == 2) {
                    monochromeIcons = !monochromeIcons;
                    TaktoPrefs.setMonochromeIcons(getContext(), monochromeIcons);
                    adapter.notifyDataSetChanged();
                } else if (which == 3) {
                    Intent infoIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    infoIntent.setData(Uri.parse("package:" + app.packageName));
                    getContext().startActivity(infoIntent);
                } else if (which == 4) {
                    Intent deleteIntent = new Intent(Intent.ACTION_DELETE);
                    deleteIntent.setData(Uri.parse("package:" + app.packageName));
                    getContext().startActivity(deleteIntent);
                }
            }
        });
        builder.show();
    }

    private class AppListAdapter extends BaseAdapter {
        @Override
        public int getCount() { return filteredApps.size(); }
        @Override
        public Object getItem(int pos) { return filteredApps.get(pos); }
        @Override
        public long getItemId(int pos) { return pos; }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            Context ctx = getContext();
            final ViewHolder holder;

            if (convertView == null) {
                LinearLayout tile = new LinearLayout(ctx);
                tile.setOrientation(VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 8), UiUtils.dpToPx(ctx, 6), UiUtils.dpToPx(ctx, 10));
                tile.setMinimumHeight(UiUtils.dpToPx(ctx, 88));
                tile.setBackground(createItemDrawable());

                View accentBar = new View(ctx);
                accentBar.setBackgroundColor(UiUtils.COLOR_YELLOW);
                LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                        UiUtils.dpToPx(ctx, 24), UiUtils.dpToPx(ctx, 2));
                barLp.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
                tile.addView(accentBar, barLp);

                ImageView iconView = new ImageView(ctx);
                int iconSize = UiUtils.dpToPx(ctx, 28);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
                iconParams.setMargins(0, 0, 0, UiUtils.dpToPx(ctx, 8));
                tile.addView(iconView, iconParams);

                TextView tv = new TextView(ctx);
                tv.setTextSize(11);
                tv.setTypeface(TaktoFont.medium(ctx));
                tv.setTextColor(UiUtils.COLOR_WHITE);
                tv.setGravity(Gravity.CENTER);
                tv.setMaxLines(2);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                tile.addView(tv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

                holder = new ViewHolder();
                holder.accentBar = accentBar;
                holder.iconView = iconView;
                holder.labelView = tv;
                tile.setTag(holder);
                UiUtils.attachPressAnimation(tile);
                convertView = tile;
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            final AppEntry app = filteredApps.get(pos);
            boolean pinned = TaktoPrefs.isPinned(ctx, app.packageName);
            holder.accentBar.setVisibility(pinned ? View.VISIBLE : View.INVISIBLE);
            holder.labelView.setText(app.label);
            holder.iconView.setTag(app.packageName);

            // Lazy icon loading via LRU cache and appScanner executor
            Drawable cached = iconCache.get(app.packageName);
            if (cached != null) {
                holder.iconView.setImageDrawable(cached);
                holder.iconView.setColorFilter(monochromeIcons ? monoFilter : null);
                holder.iconView.setVisibility(View.VISIBLE);
            } else {
                holder.iconView.setImageDrawable(null);
                AppExecutors.getInstance().appScanner().execute(new Runnable() {
                    @Override
                    public void run() {
                        try {
                            PackageManager pm = getContext().getPackageManager();
                            final Drawable icon = pm.getApplicationIcon(app.packageName);
                            iconCache.put(app.packageName, icon);

                            AppExecutors.getInstance().mainThread().execute(new Runnable() {
                                @Override
                                public void run() {
                                    if (app.packageName.equals(holder.iconView.getTag())) {
                                        holder.iconView.setImageDrawable(icon);
                                        holder.iconView.setColorFilter(monochromeIcons ? monoFilter : null);
                                        holder.iconView.setVisibility(View.VISIBLE);
                                    }
                                }
                            });
                        } catch (Exception ignored) {
                        }
                    }
                });
            }

            convertView.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    Intent launchIntent = getContext().getPackageManager().getLaunchIntentForPackage(app.packageName);
                    if (launchIntent != null) {
                        getContext().startActivity(launchIntent);
                    }
                }
            });

            convertView.setOnLongClickListener(new OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showAppActionDialog(app);
                    return true;
                }
            });

            return convertView;
        }
    }

    private static class ViewHolder {
        View accentBar;
        ImageView iconView;
        TextView labelView;
    }
}
