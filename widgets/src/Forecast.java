// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;

/** One public city shared by all weather strips. Never consult device location. */
public class Forecast extends AppWidgetProvider {
    static final ExecutorService IO = Executors.newFixedThreadPool(2);
    // Both the receiver and the completion callback run on the main thread.
    private static boolean loading;
    private static final int FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("forecast", 0);
    }

    static String city(Context c) {
        return prefs(c).getString("city", "");
    }

    @Override
    public void onDisabled(Context c) {
        prefs(c).edit().clear().apply();
    }

    static JSONObject request(String url) throws IOException, JSONException {
        HttpsURLConnection conn = (HttpsURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(3200);
        conn.setReadTimeout(3200);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestProperty("Accept", "application/json");
        conn.setRequestProperty("User-Agent", "DotWidgets/2.3 (Android)");
        try {
            if (conn.getResponseCode() != 200)
                throw new IOException("Weather service unavailable");
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] bytes = new byte[2048];
                for (int n; (n = in.read(bytes)) != -1;) {
                    if (out.size() + n > 65536)
                        throw new IOException("Response size");
                    out.write(bytes, 0, n);
                }
                return new JSONObject(out.toString("UTF-8"));
            }
        } finally {
            conn.disconnect();
        }
    }

    static void change(Context c, String name, String coords) {
        prefs(c).edit().clear().putString("coords", coords).putString("city", name).apply();
        reload(c);
    }

    static void clearCity(Context c) {
        prefs(c).edit().clear().apply();
        reload(c);
    }

    static void reload(Context c) {
        var m = AppWidgetManager.getInstance(c);
        var provider = new ComponentName(c, Widget.Weather.class);
        int[] ids = m.getAppWidgetIds(provider);
        if (ids.length > 0)
            c.sendBroadcast(new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                            .setComponent(provider)
                            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids));
    }

    @Override
    public void onReceive(Context context, Intent i) {
        if (!AppWidgetManager.ACTION_APPWIDGET_UPDATE.equals(i.getAction())) {
            super.onReceive(context, i);
            return;
        }
        Context c = context.getApplicationContext();
        SharedPreferences s = prefs(c);
        draw(c, false);
        String position = s.getString("coords", "");
        // No location inference, including on first placement or after clearing.
        if (position.isEmpty() || city(c).isEmpty())
            return;
        long age = System.currentTimeMillis() - s.getLong("saved", 0);
        boolean fresh = age >= 0 && age < 900000L && s.contains("temp");
        if (loading || (fresh && !s.getBoolean("force", false)))
            return;
        loading = true;
        PendingResult pending = goAsync();
        s.edit().remove("force").apply();

        IO.execute(() -> {
            SharedPreferences.Editor result = null;
            try {
                String[] xy = position.split(",");
                JSONObject json = request("https://api.open-meteo.com/v1/forecast?latitude=" + xy[0]
                        + "&longitude=" + xy[1] + "&current=temperature_2m,weather_code,is_day"
                        + "&daily=temperature_2m_max,temperature_2m_min&timezone=auto&forecast_days=1");
                JSONObject now = json.getJSONObject("current"), daily = json.getJSONObject("daily");
                result = s.edit().putInt("temp", (int) Math.round(now.getDouble("temperature_2m")))
                                 .putInt("max",
                                         (int) Math.round(
                                                 daily.getJSONArray("temperature_2m_max").getDouble(0)))
                                 .putInt("min",
                                         (int) Math.round(
                                                 daily.getJSONArray("temperature_2m_min").getDouble(0)))
                                 .putInt("code", now.getInt("weather_code"))
                                 .putBoolean("day", now.getInt("is_day") == 1)
                                 .putString("time", now.getString("time").substring(11, 16))
                                 .putLong("saved", System.currentTimeMillis());
            } catch (IOException | JSONException | RuntimeException ex) {
                // Keep the last successful result when offline or on malformed data.
            } finally {
                // Serialize writes with changing or clearing the city on the UI thread.
                var update = result;
                new Handler(Looper.getMainLooper()).post(() -> {
                    loading = false;
                    try {
                        if (position.equals(s.getString("coords", ""))) {
                            if (update != null)
                                update.apply();
                            draw(c, update == null);
                        } else if (s.contains("coords"))
                            reload(c);
                    } finally {
                        pending.finish();
                    }
                });
            }
        });
    }

    private static void draw(Context c, boolean failed) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.weather);
        var s = prefs(c);
        String desc = failed ? "Offline" : "Updating…";
        int icon = R.drawable.ic_partly_sunny;
        String range = "Tap city to edit";
        String temp = "—";
        String selected = city(c);
        boolean configured = !selected.isEmpty() && !s.getString("coords", "").isEmpty();
        if (!configured) {
            desc = "Weather";
            range = "Tap to set up";
        } else if (s.contains("temp")) {
            boolean day = s.getBoolean("day", true);
            int code = s.getInt("code", -1);
            if (code == 0) {
                icon = day ? R.drawable.ic_sunny : R.drawable.ic_clear_night;
                desc = day ? "Sunny" : "Clear";
            } else if (code == 1 || code == 2) {
                icon = day ? R.drawable.ic_partly_sunny : R.drawable.ic_cloudy_night;
                desc = "Partly cloudy";
            } else if (code == 3) {
                icon = R.drawable.ic_cloudy;
                desc = "Overcast";
            } else if (code == 45 || code == 48) {
                icon = R.drawable.ic_fog;
                desc = "Fog";
            } else if (code == 56 || code == 57 || code == 66 || code == 67) {
                icon = R.drawable.ic_sleet;
                desc = "Freezing rain";
            } else if (code >= 95) {
                icon = R.drawable.ic_thunderstorms;
                desc = "Storms";
            } else if ((code >= 71 && code <= 77) || code == 85 || code == 86) {
                icon = R.drawable.ic_snow;
                desc = "Snow";
            } else if (code >= 51) {
                icon = R.drawable.ic_rainy;
                desc = code < 60 ? "Drizzle" : "Rain";
            } else
                desc = "Weather";
            temp = s.getInt("temp", 0) + "°";
            range = "↑ " + s.getInt("max", 0) + "°   ↓ " + s.getInt("min", 0) + "°";
            long age = System.currentTimeMillis() - s.getLong("saved", 0L);
            if (failed || age > 7200000L)
                range = "Saved " + s.getString("time", "");
            if (age > 86400000L) {
                temp = "—";
                desc = "Offline";
                range = "Tap city to retry";
            }
        }
        v.setImageViewResource(R.id.condition, icon);
        v.setTextViewText(R.id.temp, temp);
        v.setTextViewText(R.id.sky, desc);
        v.setTextViewText(R.id.range, range);
        v.setTextViewText(R.id.place, configured ? selected + " ⌄" : "Set city");
        v.setContentDescription(R.id.location,
                (configured ? "Change city, " + selected : "Set city") + ". Weather from Open-Meteo");
        var settings = PendingIntent.getActivity(c, 0, new Intent(c, WeatherCity.class), FLAGS);
        Intent launch = configured
                ? c.getPackageManager().getLaunchIntentForPackage("com.nothing.weather")
                : null;
        v.setContentDescription(R.id.temp,
                (temp.equals("—") ? "" : temp + " Celsius. ")
                        + (launch == null ? "Weather settings" : "Open Nothing Weather"));
        v.setOnClickPendingIntent(
                R.id.panel, launch == null ? settings : PendingIntent.getActivity(c, 1, launch, FLAGS));
        v.setOnClickPendingIntent(R.id.location, settings);
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, Widget.Weather.class), v);
    }
}
