package com.gathin.tvhome;

/**
 * Pure arithmetic behind the floating glass highlight: where the slab sits around the focused view and how
 * big it is. Kept free of Android types so the JVM unit tests can prove the geometry.
 *
 * <p>The glass wraps the focused view's <b>rendered</b> perimeter: a grid or dock tile is drawn zoomed to
 * {@code focusScale} about its centre while focused, a shelf card is not zoomed at all, so both sides and the
 * corner radius follow that same {@code scale}.
 */
final class GlassFit {

    private GlassFit() {
    }

    /**
     * The view's layout centre X in its glass parent's coordinates, undoing the view's own zoom and translation.
     * {@code viewLocX} is {@code View.getLocationInWindow()[0]}: a view zoomed about its centre
     * ({@code scaleX}) and translated ({@code translationX}) reports
     * {@code layoutLeft + translationX + width/2 * (1 - scaleX)}, so adding {@code width/2 * scaleX} back gives
     * the layout centre, whether the zoom is mid-animation or settled.
     */
    static float centerX(int viewLocX, int parentLocX, int viewWidth, float translationX, float scaleX) {
        return (viewLocX - parentLocX) + viewWidth / 2f * scaleX - translationX;
    }

    /** The view's layout centre Y in its glass parent's coordinates, undoing the view's own zoom and translation. */
    static float centerY(int viewLocY, int parentLocY, int viewHeight, float translationY, float scaleY) {
        return (viewLocY - parentLocY) + viewHeight / 2f * scaleY - translationY;
    }

    /** Slab width: the view at its focused scale plus the glow inset ({@code pad}) on both sides. */
    static float width(int viewWidth, float scale, float pad) {
        return viewWidth * scale + 2f * pad;
    }

    /** Slab height: the view at its focused scale plus the glow inset ({@code pad}) on top and bottom. */
    static float height(int viewHeight, float scale, float pad) {
        return viewHeight * scale + 2f * pad;
    }

    /** Slab left: centred on the view, so the slab wraps the zoomed view evenly on both sides. */
    static float left(float centerX, int viewWidth, float scale, float pad) {
        return centerX - width(viewWidth, scale, pad) / 2f;
    }

    /**
     * Slab top: centred on the view, raised by {@code lift} (negative px) when advanced effects move the
     * focused view up, and sized like {@link #left}.
     */
    static float top(float centerY, int viewHeight, float scale, float lift, float pad) {
        return centerY + lift - height(viewHeight, scale, pad) / 2f;
    }
}
