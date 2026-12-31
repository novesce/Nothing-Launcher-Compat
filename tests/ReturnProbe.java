// SPDX-License-Identifier: GPL-3.0-only
package local.port.returnprobe;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.RectF;
import android.os.*;
import android.util.Log;
import android.view.SurfaceControl;

/** Emulates a Recents host that disappears before sending the finish callback. */
public final class ReturnProbe extends Activity {
    private static final String KEY = "gesture_nav_contract_";
    private final Handler ui = new Handler(Looper.getMainLooper(), message -> {
        Bundle data = message.getData();
        RectF bounds = data.getParcelable(KEY + "icon_position", RectF.class);
        SurfaceControl layer = data.getParcelable(KEY + "surface_control", SurfaceControl.class);
        Log.i("HomeReturnProbe", "bounds=" + bounds + " layer=" + (layer != null));
        if (layer != null) layer.release();
        // No reply. The real shortcut must still be visible in its cell.
        return true;
    });

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ComponentName app = ComponentName.unflattenFromString(getIntent().getStringExtra("app"));
        ui.postDelayed(() -> {
            Message reply = Message.obtain();
            reply.replyTo = new Messenger(ui);
            Bundle request = new Bundle();
            request.putParcelable(Intent.EXTRA_COMPONENT_NAME, app);
            request.putParcelable(Intent.EXTRA_USER, android.os.Process.myUserHandle());
            request.putParcelable("android.intent.extra.REMOTE_CALLBACK", reply);
            startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    .setClassName("com.nothing.launcher", "com.android.searchlauncher.SearchLauncher")
                    .putExtra(KEY + "v1", request));
        }, 450);
    }
}
