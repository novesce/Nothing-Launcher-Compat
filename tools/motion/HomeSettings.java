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

    /** Keep the launcher’s existing system route when the companion is absent. */
    public static boolean wallpapers(Context context, Intent system) {
        String picker = "local.port.dotwalls";
        Intent browse = new Intent("local.port.dotwalls.PICK_DOWNLOADS").setPackage(picker);
        if (browse.resolveActivity(context.getPackageManager()) == null) return false;
        Intent bundled = new Intent(Intent.ACTION_SET_WALLPAPER).setPackage(picker);
        String[] choices = {"Choose from Downloads", "Dot Wallpapers", "System wallpaper settings"};
        try {
            new android.app.AlertDialog.Builder(context, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Wallpaper & style")
                .setItems(choices, (dialog, index) -> {
                    Intent route = index == 0 ? browse : index == 1 ? bundled : system;
                    try {
                        context.startActivity(route);
                    } catch (ActivityNotFoundException | SecurityException unavailable) {
                        if (!launch(context, Intent.ACTION_SET_WALLPAPER)) {
                            android.widget.Toast.makeText(context, "Wallpaper picker unavailable",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
            return true;
        } catch (android.view.WindowManager.BadTokenException noWindow) {
            return false;
        }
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
