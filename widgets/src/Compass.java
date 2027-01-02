// SPDX-License-Identifier: GPL-3.0-only
package local.port.dotwidgets;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Surface;
import android.view.View;
import android.widget.TextView;

/** True to magnetic north even on devices without a fused rotation sensor. */
final class Compass implements SensorEventListener {
    private final SensorManager sensors;
    private final View dial;
    private final TextView caption;
    private final float[] matrix = new float[9], rotation = new float[9], orientation = new float[3];
    private final float[] gravity = new float[3], magnetic = new float[3];
    private boolean haveGravity, haveMagnetic, active;
    private int lastHeading = -1;

    Compass(View dial, TextView caption) {
        this.dial = dial;
        this.caption = caption;
        sensors = dial.getContext().getSystemService(SensorManager.class);
    }

    private boolean listen(int type) {
        Sensor sensor = sensors.getDefaultSensor(type);
        return sensor != null && sensors.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI);
    }

    void start() {
        if (active) return;
        if (sensors != null) {
            // Game rotation has no north reference and cannot serve as a compass.
            active = listen(Sensor.TYPE_ROTATION_VECTOR)
                    || listen(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
                    || (listen(Sensor.TYPE_ACCELEROMETER) && listen(Sensor.TYPE_MAGNETIC_FIELD));
            if (!active) sensors.unregisterListener(this);
        }
        caption.setText(active ? "Hold flat" : "No compass sensor");
    }

    void stop() {
        if (active) sensors.unregisterListener(this);
        active = haveGravity = haveMagnetic = false;
        lastHeading = -1;
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override public void onSensorChanged(SensorEvent e) {
        if (!active || dial.getDisplay() == null) return;
        int type = e.sensor.getType();
        if (type == Sensor.TYPE_ROTATION_VECTOR || type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(matrix, e.values);
        } else {
            if (type == Sensor.TYPE_ACCELEROMETER) {
                System.arraycopy(e.values, 0, gravity, 0, 3);
                haveGravity = true;
            } else if (type == Sensor.TYPE_MAGNETIC_FIELD) {
                System.arraycopy(e.values, 0, magnetic, 0, 3);
                haveMagnetic = true;
            }
            if (!haveGravity || !haveMagnetic ||
                    !SensorManager.getRotationMatrix(matrix, null, gravity, magnetic)) return;
        }
        int x = SensorManager.AXIS_X, y = SensorManager.AXIS_Y;
        switch (dial.getDisplay().getRotation()) {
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
        if (!SensorManager.remapCoordinateSystem(matrix, x, y, rotation)) return;
        SensorManager.getOrientation(rotation, orientation);
        int deg = ((int) Math.round(Math.toDegrees(orientation[0])) + 360) % 360;
        if (lastHeading != deg) {
            dial.setRotation(-deg);
            caption.setText(deg + "°");
            lastHeading = deg;
        }
    }
}
