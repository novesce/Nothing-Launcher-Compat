// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotlock;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;

/** Resolve the OS's own settings screens without assuming a Settings package name. */
final class Destinations {
    private Destinations() {}

    // Not every Settings implementation offers a direct link to tethering.
    private static final String TETHER = "android.settings.TETHER_SETTINGS";
    // The permission screen action is public on newer Health Connect versions.
    // Use its string value to keep the toolkit buildable with the API 35 SDK.
    static final String HEALTH_PERMISSIONS = "android.health.connect.action.SHOW_HEALTH_PERMISSIONS";
    static final String HEALTH_HOME = "android.health.connect.action.HEALTH_HOME_SETTINGS";

    static Intent shortcut(Context context, int view) {
        if (view == R.id.walk) return new Intent(context, StepSettings.class);
        if (view == R.id.blue) return settings(context, Settings.ACTION_BLUETOOTH_SETTINGS);
        if (view == R.id.sound) return settings(context, Settings.ACTION_SOUND_SETTINGS);
        if (view == R.id.quiet)
            return settings(context, Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS,
                            Settings.ACTION_SOUND_SETTINGS);
        if (view == R.id.net) return settings(context, TETHER, Settings.ACTION_WIRELESS_SETTINGS);
        throw new IllegalArgumentException("Unknown shortcut");
    }

    static Intent settings(Context context, String... actions) {
        var pm = context.getPackageManager();
        for (String action : actions) {
            Intent target = new Intent(action);
            var match = pm.resolveActivity(target,
                    PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
            if (match == null || match.activityInfo == null) continue;
            var activity = match.activityInfo;
            if (activity.exported && (activity.permission == null ||
                    context.checkSelfPermission(activity.permission) == PackageManager.PERMISSION_GRANTED))
                return target.setClassName(activity.packageName, activity.name);
        }
        return new Intent(Settings.ACTION_SETTINGS);
    }

    static Intent fitness(Context context) {
        var pm = context.getPackageManager();
        Intent fitness = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_FITNESS);
        if (fitness.resolveActivity(pm) != null) return fitness;
        // The previous shortcut's app doesn't register the fitness category.
        // Use its ordinary launcher entry only when there is no category handler.
        Intent existing = pm.getLaunchIntentForPackage("com.sec.android.app.shealth");
        return existing != null ? existing : settings(context, HEALTH_HOME);
    }
}
