// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

/** Pixel geometry in the launcher's own window. Reused on every vsync. */
final class LaunchFrame {
    float cx, cy, width, height, alpha, recession;

    private static float at(float[] curve, float fraction) {
        float offset = Math.max(0f, Math.min(1f, fraction)) * (curve.length - 1);
        int i = Math.min((int) offset, curve.length - 2);
        return curve[i] + (curve[i+1] - curve[i]) * (offset - i);
    }

    void update(float fraction, float x, float y, float w, float h, float endW, float endH) {
        float move = at(Springs.POSITION, fraction);
        float growth = at(Springs.SIZE, fraction);
        float scale = growth < .9f ? growth : Math.min(1f, growth * 1.002f);
        cx = x + (endW * .5f - x) * move;
        cy = y + (endH * .5f - y) * move;
        width = w + (endW - w) * scale;
        float aspect = h/w + (endH/endW - h/w) * scale;
        height = Math.min(width * aspect, h + (endH - h) * scale);
        // The incoming window takes over early. Only the icon is ours to fade.
        alpha = Math.min(1f, Math.max(0f, (.52f - growth) / .37f));
        recession = 1f - .03f * move;
    }
}
