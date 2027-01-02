// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotlock;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.health.connect.*;
import android.health.connect.datatypes.StepsRecord;
import android.os.*;
import android.widget.RemoteViews;
import java.time.*;
import java.util.function.BiConsumer;

public final class Panel extends AppWidgetProvider {
    static final String STEPS = HealthPermissions.READ_STEPS,
                        BG = HealthPermissions.READ_HEALTH_DATA_IN_BACKGROUND;
    static boolean has(Context c, String permission) {
        return c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    static int goal(Context c) {
        return c.getSharedPreferences("dot", 0).getInt("goal", 10000);
    }

    static final int[] TILES = {R.drawable.trail_00, R.drawable.trail_01, R.drawable.trail_02,
        R.drawable.trail_03, R.drawable.trail_04, R.drawable.trail_05, R.drawable.trail_06,
        R.drawable.trail_07, R.drawable.trail_08, R.drawable.trail_09, R.drawable.trail_10,
        R.drawable.trail_11, R.drawable.trail_12, R.drawable.trail_13, R.drawable.trail_14,
        R.drawable.trail_15, R.drawable.trail_16, R.drawable.trail_17};
    static void read(Context c, BiConsumer<Long, String> result) {
        if (!has(c, STEPS)) {
            result.accept(null, "Allow step access to start");
            return;
        }
        try {
            HealthConnectManager health = c.getSystemService(HealthConnectManager.class);
            if (health == null) {
                result.accept(null, "Health Connect unavailable");
                return;
            }
            ZonedDateTime now = ZonedDateTime.now();
            TimeInstantRangeFilter range =
                new TimeInstantRangeFilter.Builder()
                    .setStartTime(now.toLocalDate().atStartOfDay(now.getZone()).toInstant())
                    .setEndTime(now.toInstant())
                    .build();
            AggregateRecordsRequest<Long> request =
                new AggregateRecordsRequest.Builder<Long>(range)
                    .addAggregationType(StepsRecord.STEPS_COUNT_TOTAL)
                    .build();
            health.aggregate(request, c.getMainExecutor(),
                    new OutcomeReceiver<AggregateRecordsResponse<Long>, HealthConnectException>() {
                        public void onResult(AggregateRecordsResponse<Long> r) {
                            Long steps = r.get(StepsRecord.STEPS_COUNT_TOTAL);
                            result.accept(steps, steps == null ? "No steps recorded today" : null);
                        }
                        public void onError(HealthConnectException e) {
                            String message;
                            switch (e.getErrorCode()) {
                                case HealthConnectException.ERROR_RATE_LIMIT_EXCEEDED:
                                    message = "Too many requests. Try again later.";
                                    break;
                                case HealthConnectException.ERROR_SECURITY:
                                    message = "Health Connect blocked access";
                                    break;
                                case HealthConnectException.ERROR_DATA_SYNC_IN_PROGRESS:
                                    message = "Health Connect is syncing";
                                    break;
                                default:
                                    message =
                                        "Health Connect read failed (" + e.getErrorCode() + ")";
                            }
                            result.accept(null, message);
                        }
                    });
        } catch (RuntimeException e) {
            result.accept(null, "Read failed (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static void link(Context c, RemoteViews v, int id) {
        Intent i = Destinations.shortcut(c, id);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        v.setOnClickPendingIntent(id,
            PendingIntent.getActivity(
                c, id, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
    }

    static void render(Context c, Long steps) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.panel);
        link(c, v, R.id.quiet);
        link(c, v, R.id.net);
        link(c, v, R.id.blue);
        link(c, v, R.id.sound);
        link(c, v, R.id.walk);
        int target = goal(c);
        int level = steps == null ? 17 : (int) (Math.min(target, Math.max(0L, steps)) * 16 / target);
        v.setImageViewResource(R.id.walk, TILES[level]);
        v.setContentDescription(R.id.walk,
            (steps == null ? "Waiting for today’s steps"
                           : ("Walking goal, " + (level * 100 / 16) + " percent"))
                + ". Tap to refresh or change goal.");
        AppWidgetManager.getInstance(c).updateAppWidget(new ComponentName(c, Panel.class), v);
    }

    @Override
    public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            var manager = AppWidgetManager.getInstance(c);
            int[] ids = manager.getAppWidgetIds(new ComponentName(c, Panel.class));
            if (ids.length > 0) onUpdate(c, manager, ids);
            return;
        }
        super.onReceive(c, i);
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] ids) {
        Context app = c.getApplicationContext();
        Clock.publish(app);
        if (!has(app, STEPS) || !has(app, BG)) {
            render(app, null);
            return;
        }
        PendingResult pending = goAsync();
        read(app, (value, status) -> {
            try {
                render(app, value);
            } finally {
                if (pending != null)
                    pending.finish();
            }
        });
    }
}
