// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.AlarmClock;
import android.view.KeyEvent;
import android.widget.RemoteViews;
import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

/** No launcher data or Nothing OS bindings. Each card owns only its Android widget ID. */
public abstract class Widget extends AppWidgetProvider {
    public static final class Dial extends Widget {}
    public static final class Digits extends Widget {}
    public static final class Date extends Widget {}
    public static final class Wide extends Widget {}
    public static final class Mini extends Widget {}
    public static final class Pill extends Widget {}
    public static final class Today extends Widget {}
    public static final class Look extends Widget {}
    public static final class World extends Widget {}
    public static final class Calm extends Widget {}
    public static final class Focus extends Widget {}
    public static final class Relax extends Widget {}
    public static final class Weather extends Forecast {}
    public static final class Battery extends Widget {}
    public static final class Media extends Widget {}
    public static final class Transport extends Widget {}
    public static class Photo extends Widget {}
    public static final class Panorama extends Photo {}
    public static final class Compass extends Widget {}
    public static final class Pocket extends Widget {}
    public static final class Countdown extends Widget {}
    static final String ID = AppWidgetManager.EXTRA_APPWIDGET_ID;
    private static final String PRESS = "local.port.dotwidgets.PRESS";
    private static final int FLAGS = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cards", Context.MODE_PRIVATE);
    }

    static File picture(Context c, int id) {
        return new File(c.getFilesDir(), "photo-" + id + ".png");
    }

    static void refresh(Context c, int id) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        var info = m.getAppWidgetInfo(id);
        if (info != null && info.provider.getPackageName().equals(c.getPackageName()))
            c.sendBroadcast(new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                            .setComponent(info.provider)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {id}));
    }

    private PendingIntent action(Context c, int key) {
        Intent i = new Intent(c, getClass()).setAction(PRESS).putExtra("key", key);
        return PendingIntent.getBroadcast(c, key, i, FLAGS);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (PRESS.equals(a) && (this instanceof Media || this instanceof Transport)) {
            int key = i.getIntExtra("key", -1);
            if (key != KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE && key != KeyEvent.KEYCODE_MEDIA_NEXT
                    && key != KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                return;
            AudioManager audio = c.getSystemService(AudioManager.class);
            if (audio == null) return;
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, key));
            audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, key));
            return;
        }
        if ((this instanceof Battery || this instanceof Countdown)
                && (PRESS.equals(a) || (a != null && a.startsWith("android.intent.action.")))) {
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            onUpdate(c, m, m.getAppWidgetIds(new ComponentName(c, getClass())));
            return;
        }
        super.onReceive(c, i);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        var edit = prefs(c).edit();
        for (int id : ids) {
            edit.remove("city" + id).remove("event" + id);
            if (this instanceof Photo)
                picture(c, id).delete();
        }
        edit.apply();
    }

    private void battery(Context c, RemoteViews v) {
        BatteryManager bm = c.getSystemService(BatteryManager.class);
        // Match the level reported by Android's status bar, including rescaled gauges.
        Intent state = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int value = state == null ? -1 : state.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = state == null ? 0 : state.getIntExtra(BatteryManager.EXTRA_SCALE, 0);
        int p = value >= 0 && scale > 0 ? Math.round(value * 100f / scale)
                                        : bm == null ? -1 : bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        boolean valid = p >= 0 && p <= 100;
        String caption = valid ? p + "%" : "—";
        v.setProgressBar(R.id.level, 100, valid ? p : 0, false);
        v.setTextViewText(R.id.percent, caption);
        v.setContentDescription(R.id.panel,
                "Battery " + caption + (bm != null && bm.isCharging() ? ", charging" : "") + ". Tap to refresh");
        v.setOnClickPendingIntent(R.id.panel, action(c, 0));
    }

    private void media(Context c, RemoteViews v) {
        PendingIntent toggle = action(c, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        if (this instanceof Media)
            v.setOnClickPendingIntent(R.id.music, toggle);
        v.setOnClickPendingIntent(R.id.toggle, toggle);
        v.setOnClickPendingIntent(R.id.previous, action(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS));
        v.setOnClickPendingIntent(R.id.next, action(c, KeyEvent.KEYCODE_MEDIA_NEXT));
    }

    private void days(Context c, RemoteViews v, int id) {
        LocalDate now = LocalDate.now();
        String saved = prefs(c).getString("event" + id, null);
        LocalDate end = saved == null ? LocalDate.of(now.getYear() + 1, 1, 1) : LocalDate.parse(saved);
        long left = ChronoUnit.DAYS.between(now, end);
        v.setTextViewText(R.id.event,
                saved == null ? "New Year" : end.format(DateTimeFormatter.ofPattern("d MMM uuuu")));
        v.setTextViewText(R.id.number, String.valueOf(Math.abs(left)));
        v.setTextViewText(R.id.unit,
                left == 0 ? "Today"
                          : (Math.abs(left) == 1 ? "Day" : "Days") + (left < 0 ? " since" : " left"));
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        for (int id : ids) {
            var info = manager.getAppWidgetInfo(id);
            if (info == null || !info.provider.equals(new ComponentName(c, getClass())))
                continue;
            int city = prefs(c).getInt("city" + id, 0);
            int layout = info.initialLayout;
            if (this instanceof World && city >= 0 && city < Zones.LAYOUTS.length)
                layout = Zones.LAYOUTS[city];
            RemoteViews v = new RemoteViews(c.getPackageName(), layout);
            Intent target = null;
            if (this instanceof Battery)
                battery(c, v);
            else if (this instanceof Media || this instanceof Transport)
                media(c, v);
            else if (this instanceof Look || this instanceof Today || this instanceof Date)
                target = Intent.makeMainSelectorActivity(
                        Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR);
            else if (this instanceof Dial || this instanceof Mini || this instanceof Digits
                    || this instanceof Wide || this instanceof Pill)
                target = new Intent(AlarmClock.ACTION_SHOW_ALARMS);
            else {
                if (this instanceof Countdown)
                    days(c, v, id);
                if (this instanceof Photo && picture(c, id).exists()) {
                    Bitmap b = BitmapFactory.decodeFile(picture(c, id).getPath());
                    if (b != null)
                        v.setImageViewBitmap(R.id.photo, b);
                }
                // NEW_TASK alone can bring back a different widget's detail screen.
                // Recreate this standard-mode activity with the tapped instance's ID.
                target = new Intent(c, Detail.class).putExtra(ID, id)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
            }
            if (target != null && target.resolveActivity(c.getPackageManager()) != null)
                v.setOnClickPendingIntent(R.id.panel,
                        PendingIntent.getActivity(
                                c, id, target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), FLAGS));
            manager.updateAppWidget(id, v);
        }
    }
}
