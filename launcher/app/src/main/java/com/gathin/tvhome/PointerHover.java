package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Matrix;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;

/**
 * Air-mouse and mouse support for the focus-driven screens: moving the pointer moves the focus to the tile or
 * button under it, so the highlight follows the pointer and a click opens it like OK. Android draws the pointer
 * arrow itself; this only makes the launcher react to it the way it reacts to the remote's arrows.
 */
final class PointerHover {
    /** A held air mouse drifts a few pixels: below this the focus stays where it was. */
    private static final float DRIFT_DP = 6f;
    private final float drift;
    private float lastX, lastY;
    private boolean seen;

    PointerHover(Context context) {
        drift = DRIFT_DP * context.getResources().getDisplayMetrics().density;
    }

    /** Call from dispatchGenericMotionEvent before super. Returns true when it moved the focus. */
    boolean handle(View root, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_HOVER_EXIT) {
            seen = false;
            return false;
        }
        if (action != MotionEvent.ACTION_HOVER_ENTER && action != MotionEvent.ACTION_HOVER_MOVE) return false;
        if (!event.isFromSource(InputDevice.SOURCE_MOUSE)) return false;
        AccessibilityManager am = (AccessibilityManager) root.getContext()
                .getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am != null && am.isTouchExplorationEnabled()) return false;   // TalkBack explore-by-touch
        float x = event.getX(), y = event.getY();
        if (seen && Math.hypot(x - lastX, y - lastY) < drift) return false;
        seen = true;
        lastX = x;
        lastY = y;
        View target = focusableUnder(root, x, y);
        if (target == null || target.isFocused()) return false;
        return target.requestFocusFromTouch();   // leaves touch mode, so the focus ring shows after a mouse click
    }

    /**
     * Deepest visible, enabled, clickable focusable view under a point in root coordinates. Clickable leaves out
     * the scrolling containers (ScrollView, RecyclerView), which are focusable too but only hold the tiles.
     */
    private static View focusableUnder(View v, float x, float y) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f) return null;
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            Matrix inverse = new Matrix();
            float[] point = new float[2];
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) continue;
                // Children sit in scrolled content: add the parent's scroll before taking the child's offset.
                float lx = x + group.getScrollX() - child.getLeft();
                float ly = y + group.getScrollY() - child.getTop();
                Matrix m = child.getMatrix();
                if (m != null && !m.isIdentity() && m.invert(inverse)) {
                    point[0] = lx;
                    point[1] = ly;
                    inverse.mapPoints(point);
                    lx = point[0];
                    ly = point[1];
                }
                if (lx < 0 || ly < 0 || lx >= child.getWidth() || ly >= child.getHeight()) continue;
                View hit = focusableUnder(child, lx, ly);
                if (hit != null) return hit;
            }
        }
        return v.isFocusable() && v.isClickable() && v.isEnabled() ? v : null;
    }
}
