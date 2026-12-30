// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/** Some OEMs only expose the full list of default apps. Leave the choice to the user. */
public final class HomeSettings {
    private HomeSettings() {}

    public static void show(Context context) {
        if (launch(context, Settings.ACTION_HOME_SETTINGS)) return;
        if (launch(context, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) return;
        launch(context, Settings.ACTION_SETTINGS);
    }

    private static boolean launch(Context context, String action) {
        try {
            context.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }
}
