// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotlock;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.Locale;

public final class StepSettings extends Activity {
    private LinearLayout body;
    private TextView total, goal, permissions;
    private int generation;
    private Button grant;
    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private TextView line(String label, int sp, int color) {
        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(6));
        body.addView(t);
        return t;
    }

    private Button button(String label, View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xff303031);
        bg.setCornerRadius(dp(26));
        b.setBackground(bg);
        b.setOnClickListener(listener);
        b.setMinHeight(dp(52));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        body.addView(b, lp);
        return b;
    }

    @Override
    public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ScrollView sc = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(24), dp(56), dp(24), dp(54));
        sc.addView(body);
        setContentView(sc);
        line("DOT LOCK     /     WALKING", 13, 0xffff615b);
        line("Today’s steps", 34, Color.WHITE);
        total = line("Waiting for Health Connect", 18, 0xffd0d0d0);
        goal = line("", 16, 0xffb0b0b0);
        permissions = line("", 15, 0xffbdbdbd);
        line("Dot Lock reads today’s steps from Health Connect. The lock screen shows progress "
             + "toward your goal. Android refreshes about every 30 minutes and tapping the tile "
             + "refreshes it now. No step history is saved or uploaded.",
            15, 0xffbdbdbd);
        grant = button("Allow step access", v -> {
            String permission = Panel.has(this, Panel.STEPS) ? Panel.BG : Panel.STEPS;
            requestPermissions(new String[] {permission}, 77);
        });
        button("Refresh steps", v -> refresh());
        button("Change step goal", v -> {
            NumberPicker p = new NumberPicker(this);
            p.setMinValue(1);
            p.setMaxValue(100);
            p.setWrapSelectorWheel(false);
            p.setValue(Panel.goal(this) / 500);
            p.setFormatter(n -> Integer.toString(n * 500));
            new android.app.AlertDialog.Builder(this)
                .setTitle("Daily steps")
                .setView(p)
                .setPositiveButton("Save",
                    (d, b) -> {
                        p.clearFocus();
                        getSharedPreferences("dot", 0)
                            .edit()
                            .putInt("goal", 500 * p.getValue())
                            .apply();
                        refresh();
                    })
                .setNegativeButton("Cancel", null)
                .show();
        });
        Intent fitness = Destinations.fitness(this);
        String label = "Open fitness app";
        if (Destinations.HEALTH_HOME.equals(fitness.getAction())) label = "Open Health Connect";
        else if (Settings.ACTION_SETTINGS.equals(fitness.getAction())) label = "Open Settings";
        else if (fitness.getSelector() == null) {
            var info = getPackageManager().resolveActivity(fitness, 0);
            if (info != null) label = "Open " + info.activityInfo.applicationInfo.loadLabel(getPackageManager());
        }
        button(label, v -> {
            if (!open(Destinations.fitness(this))) openHealthConnect();
        });
        button("Health Connect permissions", v -> {
            if (!open(new Intent(Destinations.HEALTH_PERMISSIONS)
                    .putExtra(Intent.EXTRA_PACKAGE_NAME, getPackageName()))) openHealthConnect();
        });
        button("Done", v -> finish());
    }

    private boolean open(Intent intent) {
        try {
            startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            return false;
        }
    }

    private void openHealthConnect() {
        if (!open(new Intent(Destinations.HEALTH_HOME)))
            Toast.makeText(this, "Open Health Connect in Settings", Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        Clock.publish(this);
        boolean read = Panel.has(this, Panel.STEPS);
        grant.setVisibility(read && Panel.has(this, Panel.BG) ? View.GONE : View.VISIBLE);
        grant.setText(read ? "Allow background refresh" : "Allow step access");
        goal.setText(String.format(Locale.getDefault(), "Daily goal   %,d", Panel.goal(this)));
        permissions.setText(!read           ? "Step permission required"
                : Panel.has(this, Panel.BG) ? "Steps and background refresh allowed"
                                            : "Steps allowed · Background refresh off");
        int seq = ++generation;
        Panel.read(this, (value, status) -> {
            if (isFinishing() || isDestroyed() || seq != generation)
                return;
            total.setText(
                status != null ? status : String.format(Locale.getDefault(), "%,d steps", value));
            Panel.render(this, value);
        });
    }
}
