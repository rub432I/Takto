package com.takto.launcher.service;

import android.app.Notification;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import com.takto.launcher.util.AppExecutors;
import com.takto.launcher.util.TaktoPrefs;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * TaktoNotificationService: Local-only, zero-cloud NotificationListenerService.
 * Tracks active non-ongoing notifications in memory for drawer badges and Metro summary.
 */
public class TaktoNotificationService extends NotificationListenerService {

    public static class NotifItem {
        public final String key;
        public final String packageName;
        public final String title;
        public final String text;
        public final long postTime;
        public final boolean isGroup;
        public final Notification.Action replyAction;

        public NotifItem(String key, String packageName, String title, String text,
                         long postTime, boolean isGroup, Notification.Action replyAction) {
            this.key = key;
            this.packageName = packageName;
            this.title = title;
            this.text = text;
            this.postTime = postTime;
            this.isGroup = isGroup;
            this.replyAction = replyAction;
        }
    }

    public interface OnNotificationsChangedListener {
        void onNotificationsChanged();
    }

    private static volatile TaktoNotificationService instance;
    private static final CopyOnWriteArrayList<NotifItem> activeItems = new CopyOnWriteArrayList<>();
    private static volatile OnNotificationsChangedListener listener;

    public static void setOnNotificationsChangedListener(OnNotificationsChangedListener l) {
        listener = l;
    }

    public static boolean isNotificationAccessEnabled(Context context) {
        try {
            String flat = Settings.Secure.getString(
                    context.getContentResolver(), "enabled_notification_listeners");
            if (flat == null || flat.isEmpty()) return false;
            ComponentName cn = new ComponentName(context, TaktoNotificationService.class);
            return flat.contains(cn.flattenToString());
        } catch (Exception e) {
            return false;
        }
    }

    public static List<NotifItem> getActiveNotificationsSnapshot() {
        return new ArrayList<>(activeItems);
    }

    public static Map<String, Integer> getCountsByPackage() {
        Map<String, Integer> counts = new HashMap<>();
        for (NotifItem item : activeItems) {
            Integer cur = counts.get(item.packageName);
            counts.put(item.packageName, cur == null ? 1 : cur + 1);
        }
        return counts;
    }

    public static void dismissNotification(String key) {
        TaktoNotificationService svc = instance;
        if (svc != null && key != null) {
            try {
                svc.cancelNotification(key);
            } catch (Exception ignored) {
            }
        }
    }

    public static void dismissAllNotifications() {
        TaktoNotificationService svc = instance;
        if (svc != null) {
            try {
                for (NotifItem item : activeItems) {
                    svc.cancelNotification(item.key);
                }
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
        rebuildSnapshot();
    }

    @Override
    public void onListenerDisconnected() {
        super.onListenerDisconnected();
        if (instance == this) {
            instance = null;
        }
        activeItems.clear();
        notifyListener();
    }

    public static boolean sendInlineReply(Context ctx, NotifItem item, String replyText) {
        if (ctx == null || item == null || item.replyAction == null || replyText == null) return false;
        try {
            RemoteInput[] inputs = item.replyAction.getRemoteInputs();
            if (inputs == null || inputs.length == 0) return false;
            Intent intent = new Intent();
            Bundle bundle = new Bundle();
            for (RemoteInput ri : inputs) {
                bundle.putCharSequence(ri.getResultKey(), replyText);
            }
            RemoteInput.addResultsToIntent(inputs, intent, bundle);
            item.replyAction.actionIntent.send(ctx, 0, intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn != null && TaktoPrefs.isPackageMuted(this, sbn.getPackageName())) {
            try {
                cancelNotification(sbn.getKey());
            } catch (Exception ignored) {
            }
            return;
        }
        rebuildSnapshot();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        rebuildSnapshot();
    }

    private void rebuildSnapshot() {
        try {
            StatusBarNotification[] list = getActiveNotifications();
            List<NotifItem> next = new ArrayList<>();
            if (list != null) {
                for (StatusBarNotification sbn : list) {
                    if (sbn == null) continue;
                    Notification n = sbn.getNotification();
                    if (n == null) continue;
                    if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) continue;
                    if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) continue;

                    String pkg = sbn.getPackageName();
                    if (pkg == null || pkg.equals(getPackageName())) continue;
                    if (TaktoPrefs.isPackageLocked(this, pkg)) continue;

                    Bundle extras = n.extras;
                    String title = "";
                    String text = "";
                    boolean isGroup = false;
                    if (extras != null) {
                        CharSequence convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE);
                        CharSequence t = convTitle != null ? convTitle : extras.getCharSequence(Notification.EXTRA_TITLE);
                        CharSequence b = extras.getCharSequence(Notification.EXTRA_TEXT);
                        if (t != null) title = t.toString().trim();
                        if (b != null) text = b.toString().trim();
                        isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION, false);
                    }
                    if (title.isEmpty() && text.isEmpty()) continue;

                    Notification.Action replyAction = null;
                    if (n.actions != null) {
                        for (Notification.Action act : n.actions) {
                            if (act != null && act.getRemoteInputs() != null && act.getRemoteInputs().length > 0) {
                                replyAction = act;
                                break;
                            }
                        }
                    }

                    next.add(new NotifItem(sbn.getKey(), pkg, title, text, sbn.getPostTime(), isGroup, replyAction));
                }
            }
            Collections.sort(next, new java.util.Comparator<NotifItem>() {
                @Override
                public int compare(NotifItem a, NotifItem b) {
                    return Long.compare(b.postTime, a.postTime);
                }
            });
            activeItems.clear();
            activeItems.addAll(next);
            notifyListener();
        } catch (Exception ignored) {
        }
    }

    private static void notifyListener() {
        final OnNotificationsChangedListener l = listener;
        if (l != null) {
            AppExecutors.getInstance().mainThread().execute(new Runnable() {
                @Override
                public void run() {
                    l.onNotificationsChanged();
                }
            });
        }
    }
}
