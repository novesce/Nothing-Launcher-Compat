// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotlock;

import android.appwidget.*;
import android.content.*;
import android.text.format.DateFormat;
import android.widget.RemoteViews;
import java.io.InputStream;
import java.util.Collections;

public final class Clock extends AppWidgetProvider {
    static RemoteViews make(Context c) {
        int id = DateFormat.is24HourFormat(c) ? R.raw.time24 : R.raw.time12;
        try (InputStream in = c.getResources().openRawResource(id)) {
            byte[] data = in.readAllBytes();
            return new RemoteViews(
                new RemoteViews.DrawInstructions.Builder(Collections.singletonList(data)).build());
        } catch (Exception e) {
            android.util.Log.w("DotLock", "Unable to load dots", e);
            return new RemoteViews(c.getPackageName(), R.layout.live);
        }
    }

    static void publish(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        ComponentName target = new ComponentName(c, Clock.class);
        if (m.getAppWidgetIds(target).length == 0)
            return;
        try {
            m.updateAppWidget(target, make(c));
        } catch (RuntimeException e) {
            android.util.Log.w("DotLock", "Could not update clock", e);
            m.updateAppWidget(target, new RemoteViews(c.getPackageName(), R.layout.live));
        }
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String a = intent.getAction();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a) || Intent.ACTION_TIME_CHANGED.equals(a)
            || Intent.ACTION_TIMEZONE_CHANGED.equals(a)) {
            publish(c);
            return;
        }
        super.onReceive(c, intent);
    }

    @Override
    public void onAppWidgetOptionsChanged(
        Context c, AppWidgetManager m, int id, android.os.Bundle options) {
        publish(c);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        publish(c);
    }
}
