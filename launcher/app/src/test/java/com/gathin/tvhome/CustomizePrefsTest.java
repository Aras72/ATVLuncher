package com.gathin.tvhome;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CustomizePrefsTest {

    @Test
    public void rowNamesCallTheRowsMoviesAndFootball() {
        assertEquals("TV Apps", CustomizePrefs.rowName(CustomizePrefs.ROW_TV));
        assertEquals("Phone Apps", CustomizePrefs.rowName(CustomizePrefs.ROW_PHONE));
        assertEquals("Movies", CustomizePrefs.rowName(CustomizePrefs.ROW_MOVIES));
        assertEquals("Football", CustomizePrefs.rowName(CustomizePrefs.ROW_MATCHES));
        assertEquals("YouTube", CustomizePrefs.rowName(CustomizePrefs.ROW_YOUTUBE));
    }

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

    @Test
    public void fullPathsFromTheFolderBrowserOrAFileManagerAlsoWork() {
        assertEquals("MyPhotos/", CustomizePrefs.normalizeFolder("/storage/emulated/0/MyPhotos"));
        assertEquals("Pictures/Family/", CustomizePrefs.normalizeFolder("/storage/emulated/0/Pictures/Family"));
        assertEquals("DCIM/Camera/", CustomizePrefs.normalizeFolder("file:///storage/emulated/0/DCIM/Camera"));
        assertEquals("Download/walls/", CustomizePrefs.normalizeFolder("/sdcard/Download/walls"));
        // Relative segments never climb out of shared storage.
        assertEquals("etc/", CustomizePrefs.normalizeFolder("/storage/emulated/0/../../etc"));
        assertEquals("Pictures/", CustomizePrefs.normalizeFolder("."));
    }

    @Test
    public void sourceValueShowsTheDefaultOrTheTrimmedLink() {
        assertEquals("IMDb (default)", CustomizePrefs.sourceValue("", "IMDb"));
        assertEquals("Football 360 (default)", CustomizePrefs.sourceValue(null, "Football 360"));
        assertEquals("example.com/feed", CustomizePrefs.sourceValue("https://example.com/feed", "IMDb"));
        String shortened = CustomizePrefs.sourceValue("https://example.com/a-very-long-feed-link/that-goes-on-and-on", "IMDb");
        assertEquals(32, shortened.length());
        assertTrue(shortened.endsWith("…"));
    }
}
