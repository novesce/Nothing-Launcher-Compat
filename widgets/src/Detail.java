// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.util.AtomicFile;
import android.view.Gravity;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Private widget interactions. No sensor listener, timer or service on Home. */
public final class Detail extends Activity implements SensorEventListener {
    private int id;
    private SensorManager sensors;
    private Sensor sensor;
    private final float[] matrix = new float[9], rotation = new float[9], orientation = new float[3];
    private ImageView motif;
    private TextView caption;
    private int[] seconds;
    private String[] phases;
    private int phase;
    private int lastHeading = -1;
    private final Runnable advance = this::step;
    private static final ExecutorService images = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        id = getIntent().getIntExtra(Widget.ID, -1);
        var info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id);
        if (info == null || !getPackageName().equals(info.provider.getPackageName())) {
            finish();
            return;
        }
        String kind = info.provider.getClassName();
        kind = kind.substring(kind.lastIndexOf('$') + 1);
        switch (kind) {
            case "World":
                new AlertDialog.Builder(this)
                        .setTitle("World clock")
                        .setSingleChoiceItems(Zones.NAMES, Widget.prefs(this).getInt("city" + id, 0),
                                (d, which) -> save("city", which))
                        .setOnCancelListener(d -> finish())
                        .show();
                break;
            case "Countdown":
                LocalDate now = LocalDate.now();
                LocalDate date = LocalDate.parse(Widget.prefs(this).getString(
                        "event" + id, LocalDate.of(now.getYear() + 1, 1, 1).toString()));
                var picker = new DatePickerDialog(this,
                        (v, y, m, d)
                                -> save("event", LocalDate.of(y, m + 1, d).toString()),
                        date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
                picker.setOnCancelListener(d -> finish());
                picker.show();
                break;
            case "Photo":
            case "Panorama":
                if (state == null) {
                    Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                          .addCategory(Intent.CATEGORY_OPENABLE)
                                          .setType("image/*");
                    try {
                        startActivityForResult(pick, 1);
                    } catch (ActivityNotFoundException ex) {
                        Toast.makeText(this, "No document picker available", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                }
                break;
            case "Compass":
            case "Pocket":
                panel("Compass", R.drawable.scale_ticks, true);
                sensors = getSystemService(SensorManager.class);
                sensor = sensors.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
                caption.setText(sensor == null ? "No compass sensor" : "Hold flat");
                break;
            case "Focus":
            case "Relax":
            case "Calm":
                boolean focus = kind.equals("Focus"), relax = kind.equals("Relax");
                panel(kind,
                        focus ? R.drawable.breath_focus
                                : relax ? R.drawable.breath_relax
                                        : R.drawable.breath_calm,
                        false);
                phases = focus  ? new String[] {"Inhale", "Hold", "Exhale", "Hold"}
                        : relax ? new String[] {"Inhale", "Hold", "Exhale"}
                                : new String[] {"Inhale", "Exhale"};
                seconds = focus ? new int[] {4, 4, 4, 4}
                        : relax ? new int[] {4, 7, 8}
                                : new int[] {4, 6};
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                break;
            default:
                finish();
        }
    }

    private void save(String field, Object value) {
        var e = Widget.prefs(this).edit();
        if (value instanceof Integer)
            e.putInt(field + id, (int) value);
        else
            e.putString(field + id, (String) value);
        e.apply();
        Widget.refresh(this, id);
        finish();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || request != 1 || data == null || data.getData() == null) {
            finish();
            return;
        }
        // Copy just the selected thumbnail. No persistent photo or storage permission.
        images.execute(() -> {
            AtomicFile file = new AtomicFile(Widget.picture(this, id));
            FileOutputStream out = null;
            try {
                Bitmap b = ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(getContentResolver(), data.getData()),
                        (decoder, info, source) -> {
                            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                            float scale = Math.min(1f, 600f / Math.max(w, h));
                            decoder.setTargetSize(Math.max(1, Math.round(w * scale)),
                                    Math.max(1, Math.round(h * scale)));
                            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        });
                out = file.startWrite();
                if (!b.compress(Bitmap.CompressFormat.PNG, 100, out))
                    throw new IOException("Thumbnail");
                file.finishWrite(out);
                out = null;
                Widget.refresh(this, id);
            } catch (IOException | RuntimeException ex) {
                if (out != null)
                    file.failWrite(out);
                runOnUiThread(
                        () -> Toast.makeText(this, "Could not open photo", Toast.LENGTH_SHORT).show());
            }
            runOnUiThread(this::finish);
        });
    }

    private int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }

    private TextView title(String name) {
        TextView t = new TextView(this);
        t.setText(name);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(getColor(R.color.ink));
        t.setTextSize(28);
        t.setTypeface(getResources().getFont(R.font.dots));
        return t;
    }

    private void panel(String name, int art, boolean compass) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(getColor(R.color.paper));
        root.setPadding(dp(20), dp(52), dp(20), dp(54));
        root.addView(title(name.toUpperCase(Locale.ROOT)));
        FrameLayout dial = new FrameLayout(this);
        root.addView(dial, new LinearLayout.LayoutParams(-1, 0, 1));
        motif = new ImageView(this);
        motif.setImageResource(art);
        motif.setScaleType(ImageView.ScaleType.FIT_CENTER);
        dial.addView(motif, new FrameLayout.LayoutParams(-1, -1));
        if (compass) {
            var pointer = new ImageView(this);
            pointer.setImageResource(R.drawable.compass_arrow);
            pointer.setScaleType(ImageView.ScaleType.FIT_CENTER);
            dial.addView(pointer, new FrameLayout.LayoutParams(dp(60), dp(75), Gravity.CENTER));
        }
        caption = title("");
        caption.setAccessibilityLiveRegion(
                compass ? View.ACCESSIBILITY_LIVE_REGION_NONE : View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(caption);
        Button close = new Button(this);
        close.setText("Done");
        close.setTextColor(0xffffffff);
        close.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xffb90f1b));
        close.setOnClickListener(v -> finish());
        root.addView(close, new LinearLayout.LayoutParams(dp(142), dp(60)));
        setContentView(root);
    }

    private void step() {
        if (phase >= phases.length * 4) {
            caption.setText("Complete");
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return;
        }
        int i = phase++ % phases.length;
        caption.setText(phases[i]);
        int duration = seconds[i] * 1000;
        if (!phases[i].equals("Hold")) {
            float size = i == 0 ? .94f : .48f;
            motif.animate().scaleX(size).scaleY(size).setDuration(duration).start();
        }
        motif.postDelayed(advance, duration);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (sensor != null)
            sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
        if (phases != null) {
            phase = 0;
            motif.setScaleX(.48f);
            motif.setScaleY(.48f);
            step();
        }
    }

    @Override
    protected void onPause() {
        if (sensors != null)
            sensors.unregisterListener(this);
        if (motif != null) {
            motif.animate().cancel();
            motif.removeCallbacks(advance);
        }
        super.onPause();
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}
    @Override
    public void onSensorChanged(SensorEvent e) {
        SensorManager.getRotationMatrixFromVector(matrix, e.values);
        int x = SensorManager.AXIS_X, y = SensorManager.AXIS_Y;
        switch (getDisplay().getRotation()) {
            case Surface.ROTATION_90:
                x = SensorManager.AXIS_Y;
                y = SensorManager.AXIS_MINUS_X;
                break;
            case Surface.ROTATION_180:
                x = SensorManager.AXIS_MINUS_X;
                y = SensorManager.AXIS_MINUS_Y;
                break;
            case Surface.ROTATION_270:
                x = SensorManager.AXIS_MINUS_Y;
                y = SensorManager.AXIS_X;
                break;
        }
        SensorManager.remapCoordinateSystem(matrix, x, y, rotation);
        SensorManager.getOrientation(rotation, orientation);
        int deg = ((int) Math.round(Math.toDegrees(orientation[0])) + 360) % 360;
        if (lastHeading != deg) {
            motif.setRotation(-deg);
            caption.setText(deg + "°");
            lastHeading = deg;
        }
    }
}
