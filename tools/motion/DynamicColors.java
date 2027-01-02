// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.app.BroadcastOptions;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.loader.ResourcesLoader;
import android.content.res.loader.ResourcesProvider;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.Log;
import android.widget.Toast;

import java.io.FileDescriptor;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.WeakHashMap;

/** App-scoped Android resources. No system overlays or per-frame color lookups. */
public final class DynamicColors implements Application.ActivityLifecycleCallbacks {
    private static final String KEY = "extra_dark";
    private static final String WIDGETS = "local.port.dotwidgets";
    private static DynamicColors current;
    private final SharedPreferences prefs;
    private final ResourcesLoader loader = new ResourcesLoader();
    private final ResourcesProvider dynamic, extra;
    private final WeakHashMap<Activity, Boolean> created = new WeakHashMap<>();
    private boolean enabled;

    private static ResourcesProvider read(Context c, String name) throws IOException, ErrnoException {
        // The tables are generated at build time and only a few KiB each.
        // Give Android a seekable descriptor without writing files on startup.
        try (InputStream in = c.getAssets().open(name + ".arsc")) {
            FileDescriptor fd = Os.memfd_create(name, 0);
            try {
                byte[] data = in.readAllBytes();
                int offset = 0;
                while (offset < data.length) {
                    int written = Os.write(fd, data, offset, data.length - offset);
                    if (written <= 0) throw new IOException("Short color table write");
                    offset += written;
                }
                Os.lseek(fd, 0, OsConstants.SEEK_SET);
                try (var descriptor = ParcelFileDescriptor.dup(fd)) {
                    return ResourcesProvider.loadFromTable(descriptor, null);
                }
            } finally {
                Os.close(fd);
            }
        }
    }

    private DynamicColors(Application app) throws IOException, ErrnoException {
        prefs = app.createDeviceProtectedStorageContext().getSharedPreferences("port_colors", 0);
        dynamic = read(app, "dynamic");
        extra = read(app, "extra");
        select(prefs.getBoolean(KEY, false));
        app.getResources().addLoaders(loader);
        app.registerActivityLifecycleCallbacks(this);
    }

    public static void install(Application app) {
        if (current != null) return;
        try {
            current = new DynamicColors(app);
        } catch (IOException | ErrnoException | RuntimeException unavailable) {
            // A HOME activity must still launch on a device that rejects a table.
            Log.w("DotColors", "Using built-in launcher colors", unavailable);
        }
    }

    private void select(boolean dark) {
        loader.setProviders(dark ? List.of(dynamic, extra) : List.of(dynamic));
        enabled = dark;
    }

    public static String summary() {
        if (current == null) return "Android colors";
        return current.enabled ? "Extra Dark · Follows dark mode" : "Standard · Follows system";
    }

    public static void show(Activity activity) {
        if (current == null) {
            Toast.makeText(activity, "Dynamic Color unavailable", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean night = (activity.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        new AlertDialog.Builder(activity, night ? android.R.style.Theme_DeviceDefault_Dialog_Alert
                : android.R.style.Theme_DeviceDefault_Light_Dialog_Alert)
            .setTitle("Dynamic Color")
            .setSingleChoiceItems(new String[]{"Standard", "Extra Dark"}, current.enabled ? 1 : 0, null)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton("Apply", (d, which) -> current.apply(activity,
                ((AlertDialog) d).getListView().getCheckedItemPosition() == 1))
            .show();
    }

    private void apply(Activity activity, boolean dark) {
        if (enabled != dark) {
            try {
                select(dark);
                prefs.edit().putBoolean(KEY, dark).apply();
                activity.recreate();
            } catch (RuntimeException unavailable) {
                Log.w("DotColors", "Could not change colors", unavailable);
                Toast.makeText(activity, "Could not change colors", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        // Explicit and authenticated by Android. Apply again to sync newly added widgets.
        Intent update = new Intent(WIDGETS + ".COLORS")
                .setClassName(WIDGETS, WIDGETS + ".ColorSettings$Sync")
                .putExtra(KEY, dark);
        var options = BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
        try {
            activity.sendBroadcast(update, null, options.toBundle());
        } catch (SecurityException blocked) {
            Log.w("DotColors", "Widget sync blocked by host", blocked);
            Toast.makeText(activity, "Change Dot Widgets colors separately", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onActivityPreCreated(Activity activity, Bundle state) {
        try {
            activity.getResources().addLoaders(loader);
            created.put(activity, enabled);
        } catch (RuntimeException unavailable) {
            Log.w("DotColors", "Using built-in activity colors", unavailable);
        }
    }

    // Reinflate a cached Home page only when returning after a change.
    @Override public void onActivityPostResumed(Activity activity) {
        Boolean previous = created.get(activity);
        if (previous != null && previous != enabled && !activity.isFinishing()) {
            created.put(activity, enabled);
            activity.recreate();
        }
    }

    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityResumed(Activity a) {}
    @Override public void onActivityPaused(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) { created.remove(a); }
}
