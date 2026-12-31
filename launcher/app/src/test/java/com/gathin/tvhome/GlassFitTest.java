package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The glass slab's geometry: it wraps the focused view at its rendered (zoomed) size, never the unzoomed layout
 * size, and its centre comes from the view's window location with the view's own zoom / lift undone.
 */
public class GlassFitTest {

    private static final float PAD = 9f;          // 6dp at density 1.5 (the glow inset)

    @Test
    public void dockTileSlabWrapsTheZoomedTile() {
        // A 6-column dock tile on a 1080p TV (density 1.5): 244 x 137 px, zoomed by focusScale 1.10 about its centre.
        int w = 244, h = 137;
        float layoutLeft = 120f, layoutTop = 700f, scale = 1.10f;
        // getLocationInWindow of a tile zoomed about its centre reports local (0,0) after the zoom.
        float locX = layoutLeft + w / 2f * (1f - scale);
        float locY = layoutTop + h / 2f * (1f - scale);
        float cx = GlassFit.centerX(Math.round(locX), 0, w, 0f, scale);
        float cy = GlassFit.centerY(Math.round(locY), 0, h, 0f, scale);
        float slabW = GlassFit.width(w, scale, PAD);
        float slabH = GlassFit.height(h, scale, PAD);
        float left = GlassFit.left(cx, w, scale, PAD);
        float top = GlassFit.top(cy, h, scale, 0f, PAD);

        // The slab is the zoomed tile, not the 244px layout tile (what v3.11 fitted, leaving it inside the tile).
        assertEquals(w * scale + 2 * PAD, slabW, 0.01f);
        assertEquals(h * scale + 2 * PAD, slabH, 0.01f);
        assertEquals(layoutLeft + w / 2f, cx, 0.5f);          // the tile's layout centre (rounded window loc)
        float zoomedLeft = layoutLeft - (w * scale - w) / 2f; // outer edge of the zoomed tile
        assertEquals(zoomedLeft - PAD, left, 0.5f);
        float zoomedTop = layoutTop - (h * scale - h) / 2f;
        assertEquals(zoomedTop - PAD, top, 0.5f);
        // And it is wider than the layout tile, so it now wraps the zoomed tile's outer edge instead of sitting inside.
        assertTrue(left < layoutLeft);
        assertTrue(left + slabW > layoutLeft + w);
    }

    @Test
    public void shelfCardSlabSitsExactlyPadAroundTheCard() {
        // Shelf cards do not zoom: scale 1, sized to the card itself.
        int w = 244, h = 137;
        float cx = GlassFit.centerX(150, 0, w, 0f, 1f);       // a view at layout left 150 reports 150 untransformed
        float cy = GlassFit.centerY(600, 0, h, 0f, 1f);
        assertEquals(150f + w / 2f, cx, 0.001f);
        assertEquals(600f + h / 2f, cy, 0.001f);
        assertEquals(150f - PAD, GlassFit.left(cx, w, 1f, PAD), 0.001f);
        assertEquals(600f - PAD, GlassFit.top(cy, h, 1f, 0f, PAD), 0.001f);
        assertEquals(w + 2 * PAD, GlassFit.width(w, 1f, PAD), 0.001f);
        assertEquals(h + 2 * PAD, GlassFit.height(h, 1f, PAD), 0.001f);
    }

    @Test
    public void phoneIconKeepsItsSquareShape() {
        int size = 136;     // 68dp at density 2
        assertEquals(GlassFit.width(size, 1f, 12f), GlassFit.height(size, 1f, 12f), 0.001f);
    }

    @Test
    public void centreIgnoresTheViewsOwnZoomAndLift() {
        // A tile at layout left 100 / top 700, mid-zoom at 1.10 about its centre, lifted 6px:
        // getLocationInWindow reports the transformed origin, not the layout origin.
        int w = 244, h = 137;
        float scale = 1.10f, tx = 0f, ty = -6f;
        float windowLeft = 100f + tx + w / 2f * (1f - scale);
        float windowTop = 700f + ty + h / 2f * (1f - scale);
        assertEquals(100f + w / 2f, GlassFit.centerX(Math.round(windowLeft), 0, w, tx, scale), 0.6f);
        assertEquals(700f + h / 2f, GlassFit.centerY(Math.round(windowTop), 0, h, ty, scale), 0.6f);
        // The slab is placed with the target lift, so it ends exactly on the lifted tile.
        assertEquals(-6f, GlassFit.top(700f, h, scale, -6f, PAD) - GlassFit.top(700f, h, scale, 0f, PAD), 0.001f);
    }

    @Test
    public void parentLocationIsSubtractedFromTheViewLocation() {
        // The view's window location minus the glass parent's window location is the view's position in the
        // parent (no zoom or translation makes the undo a no-op).
        assertEquals(300f + 50f, GlassFit.centerX(1300, 1000, 100, 0f, 1f), 0.001f);
        assertEquals(250f + 40f, GlassFit.centerY(1250, 1000, 80, 0f, 1f), 0.001f);
    }
}
