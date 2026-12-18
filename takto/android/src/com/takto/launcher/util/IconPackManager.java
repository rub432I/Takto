package com.takto.launcher.util;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.xmlpull.v1.XmlPullParser;

/**
 * IconPackManager: Discovers installed Android icon packs (Nova/ADW/Apex)
 * and resolves app icons from their appfilter.xml without external libraries.
 */
public final class IconPackManager {

    public static class PackInfo {
        public final String packageName;
        public final String label;

        public PackInfo(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private static String cachedPackPkg = null;
    private static final Map<String, String> componentToDrawable = new HashMap<>();
    private static Resources cachedPackRes = null;

    private IconPackManager() {}

    public static List<PackInfo> getInstalledIconPacks(Context ctx) {
        Map<String, PackInfo> found = new LinkedHashMap<>();
        PackageManager pm = ctx.getPackageManager();
        String[] actions = new String[]{
                "com.novalauncher.THEME",
                "org.adw.launcher.THEMES",
                "com.anddoes.launcher.THEME"
        };
        for (String act : actions) {
            try {
                List<ResolveInfo> list = pm.queryIntentActivities(new Intent(act), PackageManager.GET_META_DATA);
                for (ResolveInfo ri : list) {
                    String pkg = ri.activityInfo.packageName;
                    if (!found.containsKey(pkg)) {
                        found.put(pkg, new PackInfo(pkg, ri.loadLabel(pm).toString()));
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(found.values());
    }

    public static synchronized void invalidateCache() {
        cachedPackPkg = null;
        cachedPackRes = null;
        componentToDrawable.clear();
    }

    private static synchronized void ensurePackLoaded(Context ctx, String packPkg) {
        if (packPkg == null || packPkg.isEmpty()) return;
        if (packPkg.equals(cachedPackPkg) && cachedPackRes != null) return;

        cachedPackPkg = packPkg;
        componentToDrawable.clear();
        try {
            cachedPackRes = ctx.getPackageManager().getResourcesForApplication(packPkg);
            int resId = cachedPackRes.getIdentifier("appfilter", "xml", packPkg);
            if (resId == 0) return;
            try (XmlResourceParser parser = cachedPackRes.getXml(resId)) {
                int event = parser.getEventType();
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && "item".equals(parser.getName())) {
                        String comp = parser.getAttributeValue(null, "component");
                        String drawable = parser.getAttributeValue(null, "drawable");
                        if (comp != null && drawable != null) {
                            String pkgKey = extractPackageFromComponent(comp);
                            if (pkgKey != null && !componentToDrawable.containsKey(pkgKey)) {
                                componentToDrawable.put(pkgKey, drawable);
                            }
                        }
                    }
                    event = parser.next();
                }
            }
        } catch (Exception ignored) {
        }
    }

    public static String extractPackageFromComponent(String component) {
        if (component == null) return null;
        int start = component.indexOf('{');
        int slash = component.indexOf('/');
        if (start >= 0 && slash > start + 1) {
            return component.substring(start + 1, slash);
        }
        return null;
    }

    public static Drawable loadAppIcon(Context ctx, String targetPkg) {
        String packPkg = TaktoPrefs.getIconPack(ctx);
        if (packPkg != null && !packPkg.isEmpty()) {
            ensurePackLoaded(ctx, packPkg);
            if (cachedPackRes != null) {
                String drawName = componentToDrawable.get(targetPkg);
                if (drawName != null) {
                    int id = cachedPackRes.getIdentifier(drawName, "drawable", packPkg);
                    if (id != 0) {
                        try {
                            return cachedPackRes.getDrawable(id, null);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        }
        try {
            return ctx.getPackageManager().getApplicationIcon(targetPkg);
        } catch (Exception e) {
            return null;
        }
    }
}
