package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class CustomizePrefsTest {

    @Test
    public void oldFourRowOrderGetsMoviesAboveFootball() {
        assertEquals(Arrays.asList("tv", "phone", "movies", "matches", "youtube"),
                CustomizePrefs.fixRowOrder(Arrays.asList("tv", "phone", "matches", "youtube")));
    }

    @Test
    public void chosenOrderWithMoviesIsNotChanged() {
        assertEquals(Arrays.asList("matches", "movies", "tv", "phone", "youtube"),
                CustomizePrefs.fixRowOrder(Arrays.asList("matches", "movies", "tv", "phone", "youtube")));
    }

    @Test
    public void folderPathsNormalizeToMediaStoreForm() {
        assertEquals("Pictures/", CustomizePrefs.normalizeFolder(null));
        assertEquals("Pictures/", CustomizePrefs.normalizeFolder("   "));
        assertEquals("Pictures/", CustomizePrefs.normalizeFolder("Pictures"));
        assertEquals("Pictures/Family/", CustomizePrefs.normalizeFolder(" Pictures\\Family "));
        assertEquals("Pictures/Wallpapers/", CustomizePrefs.normalizeFolder("/sdcard/Pictures/Wallpapers"));
        assertEquals("Download/walls/", CustomizePrefs.normalizeFolder("/storage/emulated/0/Download/walls/"));
        assertEquals("Pictures/", CustomizePrefs.normalizeFolder("/"));
    }
}
