// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Outline;
import android.os.Process;
import android.view.ViewOutlineProvider;
import android.view.View;
import android.view.ViewGroup;

/** Select the browser's own widget in the current user profile. The existing
 * dock host still owns consent, IDs, RemoteViews and widget clicks. */
public final class DockSearch {
    private DockSearch() {}

    // Glance can request 56dp in a 52dp dock. Reflow the root instead of
    // clipping both rounded edges or scaling the widget's touch targets.
    public static boolean fit(AppWidgetHostView host, View child) {
        AppWidgetProviderInfo info = host.getAppWidgetInfo();
        if (child == null || info == null || info.provider == null) return false;
        String pkg = info.provider.getPackageName();
        if (!pkg.equals("org.mozilla.firefox") && !pkg.equals("org.mozilla.firefox_beta")
                && !pkg.equals("org.mozilla.fenix")) return false;
        ViewGroup.LayoutParams params = child.getLayoutParams();
        if (params == null || params.height <= 0) return false;
        reflow(child, params.height, 3);
        host.setOutlineProvider(DOCK_OUTLINE);
        host.setClipToOutline(true);
        return true;
    }

    // Glance duplicates the requested height on its surface, background
    // and controls row. Leave individual buttons and glyph sizes untouched.
    private static void reflow(View view, int requested, int depth) {
        ViewGroup.LayoutParams p = view.getLayoutParams();
        if (p == null) return;
        if (p.height == requested) p.height = ViewGroup.LayoutParams.MATCH_PARENT;
        if (p.height != ViewGroup.LayoutParams.MATCH_PARENT || depth == 0
                || !(view instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++)
            reflow(group.getChildAt(i), requested, depth - 1);
    }

    private static final ViewOutlineProvider DOCK_OUTLINE = new ViewOutlineProvider() {
        @Override public void getOutline(View v, Outline result) {
            result.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getHeight() * .5f);
        }
    };

    public static AppWidgetProviderInfo firefox(Context context) {
        AppWidgetManager manager = context.getSystemService(AppWidgetManager.class);
        if (manager == null) return null;
        for (String pkg : new String[] {"org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix"}) {
            AppWidgetProviderInfo compact = null, legacy = null;
            try {
                for (AppWidgetProviderInfo info : manager.getInstalledProvidersForPackage(
                        pkg, Process.myUserHandle())) {
                    if (info.provider == null || !pkg.equals(info.provider.getPackageName())
                            || (info.widgetCategory & AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN) == 0)
                        continue;
                    String receiver = info.provider.getClassName();
                    if (receiver.endsWith(".widget.glance.SearchBarWidgetReceiver")) return info;
                    if (receiver.endsWith(".widget.glance.CompactSearchBarWidgetReceiver")) compact = info;
                    if (receiver.equals("org.mozilla.gecko.search.SearchWidgetProvider")) legacy = info;
                }
            } catch (IllegalArgumentException | IllegalStateException | SecurityException unavailable) {
                // Package removed, user profile locked or visibility restricted.
                continue;
            }
            if (compact != null) return compact;
            if (legacy != null) return legacy;
        }
        return null;
    }
}
