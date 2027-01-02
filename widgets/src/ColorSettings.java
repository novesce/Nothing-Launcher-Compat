// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Process;
import android.widget.RemoteViews;

/** Standalone widget configuration and an optional update from the launcher. */
public final class ColorSettings extends Activity {
    private static final String KEY = "extra_dark";
    private AlertDialog dialog;

    static boolean extra(Context c) {
        return Widget.prefs(c).getBoolean(KEY, false);
    }

    static boolean dark(Context c) {
        return extra(c) && night(c);
    }

    private static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    static void tintDialog(Context c, AlertDialog dialog, int color) {
        if (dark(c) && dialog.getWindow() != null) {
            dialog.getWindow().getDecorView().setBackgroundTintList(
                    android.content.res.ColorStateList.valueOf(c.getColor(color)));
        }
    }

    static RemoteViews views(Context c, int layout) {
        return new RemoteViews(c.getPackageName(), extra(c) ? ColorLayouts.extra(layout) : layout);
    }

    private static void apply(Context c, boolean enabled) {
        if (extra(c) == enabled) return;
        Widget.prefs(c).edit().putBoolean(KEY, enabled).apply();
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        for (var info : m.getInstalledProvidersForPackage(c.getPackageName(), Process.myUserHandle())) {
            int[] ids = m.getAppWidgetIds(info.provider);
            if (ids.length == 0) continue;
            if (info.provider.getClassName().equals(Widget.Weather.class.getName())) {
                Forecast.draw(c, false); // Use cached data. Recoloring needs no network.
            } else {
                c.sendBroadcast(new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                        .setComponent(info.provider).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
            }
        }
    }

    public static final class Sync extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            // The launcher requires API 35. Older standalone hosts configure locally.
            if (Build.VERSION.SDK_INT >= 34 && "com.nothing.launcher".equals(getSentFromPackage())
                    && "local.port.dotwidgets.COLORS".equals(intent.getAction()) && intent.hasExtra(KEY))
                apply(c, intent.getBooleanExtra(KEY, false));
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        int id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID);
        Intent result = new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id);
        setResult(RESULT_CANCELED, result);
        dialog = new AlertDialog.Builder(this, night(this) ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
                .setTitle("Dot Widgets · Dynamic Color")
                .setSingleChoiceItems(new String[]{"Standard", "Extra Dark"}, extra(this) ? 1 : 0, null)
                .setNegativeButton(android.R.string.cancel, (d, i) -> finish())
                .setOnCancelListener(d -> finish())
                .setPositiveButton("Apply to all widgets", (d, i) -> {
                    apply(this, dialog.getListView().getCheckedItemPosition() == 1);
                    setResult(RESULT_OK, result);
                    finish();
                }).show();
        tintDialog(this, dialog, R.color.intelligence_panel_background_color);
    }

    @Override protected void onDestroy() {
        if (dialog != null) dialog.dismiss();
        super.onDestroy();
    }
}
