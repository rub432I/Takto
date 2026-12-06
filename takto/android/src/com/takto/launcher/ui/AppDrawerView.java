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
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.provider.Settings;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import com.takto.launcher.util.AppExecutors;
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
    private ListView listView;
    private AppListAdapter adapter;
    private BroadcastReceiver packageReceiver;

    public AppDrawerView(Context context) {
        super(context);
        this.iconCache = new LruCache<String, Drawable>(64);
        init();
    }

    private GradientDrawable createItemDrawable() {
        Context ctx = getContext();
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor("#080A0E"));
        gd.setStroke(UiUtils.dpToPx(ctx, 1), Color.parseColor("#151B23"));
        gd.setCornerRadius(UiUtils.dpToPx(ctx, 6));
        return gd;
    }

    private void init() {
        Context ctx = getContext();
        setOrientation(VERTICAL);
        setBackgroundColor(Color.BLACK);
        setPadding(UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 16), UiUtils.dpToPx(ctx, 90));

        TextView header = new TextView(ctx);
        header.setText("// APPLICATION REGISTRY");
        header.setTextSize(10);
        header.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        header.setTextColor(Color.parseColor("#DF9E38"));
        header.setPadding(0, 0, 0, UiUtils.dpToPx(ctx, 10));
        addView(header);

        listView = new ListView(ctx);
        listView.setDivider(null);
        listView.setDividerHeight(UiUtils.dpToPx(ctx, 8));
        listView.setVerticalScrollBarEnabled(false);

        adapter = new AppListAdapter();
        listView.setAdapter(adapter);
        addView(listView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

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
                isPinned ? "Unpin from Metro" : "Pin to Metro",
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
                } else if (which == 2) {
                    Intent infoIntent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    infoIntent.setData(Uri.parse("package:" + app.packageName));
                    getContext().startActivity(infoIntent);
                } else if (which == 3) {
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
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 10), UiUtils.dpToPx(ctx, 14), UiUtils.dpToPx(ctx, 10));
                row.setBackground(createItemDrawable());

                ImageView iconView = new ImageView(ctx);
                int iconSize = UiUtils.dpToPx(ctx, 32);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(iconSize, iconSize);
                iconParams.setMargins(0, 0, UiUtils.dpToPx(ctx, 14), 0);
                row.addView(iconView, iconParams);

                TextView tv = new TextView(ctx);
                tv.setTextSize(12);
                tv.setTypeface(Typeface.MONOSPACE);
                tv.setTextColor(Color.WHITE);
                row.addView(tv, new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.0f));

                holder = new ViewHolder();
                holder.iconView = iconView;
                holder.labelView = tv;
                row.setTag(holder);
                convertView = row;
            } else {
                holder = (ViewHolder) convertView.getTag();
            }

            final AppEntry app = filteredApps.get(pos);
            holder.labelView.setText(app.label);
            holder.iconView.setTag(app.packageName);

            // Lazy icon loading via LRU cache and appScanner executor
            Drawable cached = iconCache.get(app.packageName);
            if (cached != null) {
                holder.iconView.setImageDrawable(cached);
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
        ImageView iconView;
        TextView labelView;
    }
}
