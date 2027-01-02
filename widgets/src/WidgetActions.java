// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.provider.MediaStore;
import android.widget.Toast;

/** Platform intents shared by both widget variants. No broad package or photo access. */
final class WidgetActions {
    private WidgetActions() {}

    static Intent weather(Context context) {
        var pm = context.getPackageManager();
        Intent generic = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_WEATHER);
        if (generic.resolveActivity(pm) != null) return generic;
        // Nothing Weather has only a launcher entry on some devices.
        // The caller opens the widget's own city picker if neither is installed.
        return pm.getLaunchIntentForPackage("com.nothing.weather");
    }

    static void pickImage(Activity activity) {
        // Keep the document picker (including Downloads) first. Android Go and
        // other small builds may only provide a photo or content picker.
        if (pick(activity, Intent.ACTION_OPEN_DOCUMENT, true)) return;
        if (pick(activity, MediaStore.ACTION_PICK_IMAGES, false)) return;
        if (pick(activity, Intent.ACTION_GET_CONTENT, true)) return;
        Toast.makeText(activity, "No image picker available", Toast.LENGTH_SHORT).show();
        activity.finish();
    }

    private static boolean pick(Activity activity, String action, boolean openable) {
        Intent intent = new Intent(action).setType("image/*");
        if (openable) intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            activity.startActivityForResult(intent, 1);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }
}
