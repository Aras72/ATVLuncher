package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PhotoLibraryTest {

    @Test
    public void rotationWalksEveryPhotoBeforeWrapping() {
        int previous = -1;
        for (int i = 0; i < 88; i++) {
            int next = PhotoLibrary.advanceIndex(previous, 88);
            assertEquals(i, next);
            previous = next;
        }
        assertEquals(0, PhotoLibrary.advanceIndex(87, 88));
        assertEquals(-1, PhotoLibrary.advanceIndex(3, 0));
    }

    @Test
    public void matchingAspectKeepsWholePhotoAndMismatchedCoversScreen() {
        assertTrue(PhotoLibrary.aspectMatches(3840, 2160, 1920, 1080));
        assertTrue(PhotoLibrary.aspectMatches(1920, 1080, 1920, 1080));
        assertTrue(PhotoLibrary.aspectMatches(3000, 1688, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(3000, 2000, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(1920, 1200, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(3008, 1960, 1920, 1080));
    }
}
