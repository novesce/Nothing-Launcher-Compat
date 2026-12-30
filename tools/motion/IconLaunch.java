// SPDX-License-Identifier: GPL-3.0-only
package local.port.motion;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityOptions;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

/** A local icon animation. No service, task interception, overlay permission or delayed start. */
public final class IconLaunch extends View implements ValueAnimator.AnimatorUpdateListener {
    private static IconLaunch active;
    private final ViewGroup root;
    private final View content;
    private final RenderNode image = new RenderNode("Launch icon");
    private final LaunchFrame frame = new LaunchFrame();
    private final float x, y, w, h;
    private float lastScale = 1;
    private final ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);

    public static ActivityOptions open(View source, Drawable icon, Rect bounds) {
        if (active != null) active.finish();
        if (!ValueAnimator.areAnimatorsEnabled()) return ActivityOptions.makeBasic();
        View decor = source.getRootView();
        if (!(decor instanceof ViewGroup) || !source.isAttachedToWindow() || !source.isShown()
                || bounds.isEmpty() || icon.getBounds().isEmpty() || !source.isHardwareAccelerated()
                || decor.getWidth() <= 0 || decor.getHeight() <= 0
                || source.getResources().getConfiguration().isScreenRound()) return null;
        try {
            ActivityOptions options = ActivityOptions.makeScaleUpAnimation(source,
                    bounds.left, bounds.top, bounds.width(), bounds.height());
            IconLaunch animation = new IconLaunch((ViewGroup)decor, source, icon, bounds);
            active = animation;
            animation.root.getOverlay().add(animation);
            animation.animator.start();
            return options;
        } catch (RuntimeException unavailable) {
            // A disappearing view or a vendor drawable must never block opening the app.
            if (active != null) active.finish();
            return null;
        }
    }

    public static void clear(Activity activity) {
        if (active != null && active.root == activity.getWindow().peekDecorView()) active.finish();
    }

    private IconLaunch(ViewGroup root, View source, Drawable icon, Rect bounds) {
        super(source.getContext());
        this.root = root;
        View body = root.findViewById(android.R.id.content);
        content = body != null && body.getScaleX() == 1 && body.getScaleY() == 1 ? body : null;
        int[] location = new int[2];
        source.getLocationInWindow(location);
        int dx = location[0], dy = location[1];
        root.getLocationInWindow(location);
        x = dx - location[0] + bounds.exactCenterX();
        y = dy - location[1] + bounds.exactCenterY();
        w = bounds.width();
        h = bounds.height();
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        layout(0, 0, root.getWidth(), root.getHeight());
        Rect art = icon.getBounds();
        image.setPosition(0, 0, art.width(), art.height());
        Canvas recording = image.beginRecording();
        try {
            recording.translate(-art.left, -art.top);
            icon.draw(recording);
        } finally {
            image.endRecording();
        }
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(Springs.DURATION);
        animator.addUpdateListener(this);
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) { finish(); }
        });
    }

    @Override public void onAnimationUpdate(ValueAnimator a) {
        if (active != this) return;
        if (root.getWidth() != getWidth() || root.getHeight() != getHeight()) {
            finish();
            return;
        }
        frame.update(a.getAnimatedFraction(), x, y, w, h, getWidth(), getHeight());
        if (content != null && content.getScaleX() == lastScale && content.getScaleY() == lastScale) {
            lastScale = frame.recession;
            content.setScaleX(lastScale);
            content.setScaleY(lastScale);
        }
        if (image.hasDisplayList()) {
            if (frame.alpha <= 0) image.discardDisplayList();
            invalidate();
        }
    }

    @Override protected void onDraw(Canvas canvas) {
        if (!canvas.isHardwareAccelerated() || !image.hasDisplayList() || frame.alpha <= 0) return;
        int save = canvas.save();
        float side = Math.min(frame.width, frame.height);
        canvas.translate(frame.cx - side * .5f, frame.cy - side * .5f);
        canvas.scale(side / image.getWidth(), side / image.getHeight());
        image.setAlpha(frame.alpha);
        canvas.drawRenderNode(image);
        canvas.restoreToCount(save);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        finish();
    }

    private void finish() {
        if (active != this) return;
        active = null;
        animator.cancel();
        if (content != null && content.getScaleX() == lastScale && content.getScaleY() == lastScale) {
            content.setScaleX(1);
            content.setScaleY(1);
        }
        if (isAttachedToWindow()) root.getOverlay().remove(this);
        image.discardDisplayList();
    }
}
