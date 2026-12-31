package com.gathin.tvhome;

import org.junit.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PhotoLibraryTest {

    @Test
    public void matchingAspectKeepsWholePhotoAndMismatchedCoversScreen() {
        assertTrue(PhotoLibrary.aspectMatches(3840, 2160, 1920, 1080));
        assertTrue(PhotoLibrary.aspectMatches(1920, 1080, 1920, 1080));
        assertTrue(PhotoLibrary.aspectMatches(3000, 1688, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(3000, 2000, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(1920, 1200, 1920, 1080));
        assertFalse(PhotoLibrary.aspectMatches(3008, 1960, 1920, 1080));
    }

    @Test
    public void photoKeysMatchAcrossMediaStoreAndFilePaths() {
        assertEquals("pictures/walls/", PhotoLibrary.photoKey("Pictures/Walls/"));
        assertEquals("pictures/walls/", PhotoLibrary.photoKey("/storage/emulated/0/Pictures/Walls/"));
        assertEquals("pictures/walls/img_1.jpg", PhotoLibrary.photoKey("Pictures/Walls/IMG_1.JPG"));
        assertEquals("pictures/walls/img_1.jpg",
                PhotoLibrary.photoKey("/storage/emulated/0/Pictures/Walls/IMG_1.JPG"));
        assertEquals("pictures/walls/img_1.jpg",
                PhotoLibrary.photoKey("file:///sdcard/Pictures/Walls/IMG_1.JPG"));
        assertEquals("pictures/walls/img_1.jpg",
                PhotoLibrary.photoKey("Pictures\\Walls\\\\IMG_1.jpg"));
        assertEquals("", PhotoLibrary.photoKey(null));
    }

    @Test
    public void mediaStoreAndLocalScanDeduplicateByNormalizedPath() {
        // MediaStore indexed only one photo of the folder; the folder scan sees all three.
        Map<String, String> indexed = new LinkedHashMap<>();
        indexed.put("pictures/walls/img_001.jpg", "content://media/external/images/media/1");
        indexed.put("Pictures/Walls/family/IMG_002.JPG", "content://media/external/images/media/2");

        Map<String, String> local = new LinkedHashMap<>();
        local.put("/storage/emulated/0/Pictures/Walls/IMG_001.JPG", "file:///storage/emulated/0/Pictures/Walls/IMG_001.JPG");
        local.put("Pictures/Walls/IMG_003.png", "file:///storage/emulated/0/Pictures/Walls/IMG_003.png");
        local.put("/storage/emulated/0/Pictures/Walls/family/IMG_002.JPG",
                "file:///storage/emulated/0/Pictures/Walls/family/IMG_002.JPG");

        TreeMap<String, String> merged = PhotoLibrary.mergePhotos(indexed, local);
        assertEquals(3, merged.size());
        assertEquals("MediaStore's URI is kept for an indexed photo",
                "content://media/external/images/media/1", merged.get("pictures/walls/img_001.jpg"));
        assertEquals("MediaStore's URI is kept for an indexed subfolder photo",
                "content://media/external/images/media/2", merged.get("pictures/walls/family/img_002.jpg"));
        assertEquals("an unindexed photo is added from the folder scan instead of being hidden",
                "file:///storage/emulated/0/Pictures/Walls/IMG_003.png", merged.get("pictures/walls/img_003.png"));
        assertEquals("the folder scan does not add an indexed photo twice", 3, merged.size());
    }

    @Test
    public void mergeIsSortedByKeyAndHandlesEmptySources() {
        Map<String, String> local = new LinkedHashMap<>();
        local.put("Pictures/b.jpg", "file-b");
        local.put("Pictures/a.jpg", "file-a");
        local.put("Pictures/a.jpg", "file-a");
        TreeMap<String, String> merged = PhotoLibrary.mergePhotos(null, local);
        assertEquals("[pictures/a.jpg, pictures/b.jpg]", merged.keySet().toString());

        Map<String, String> indexed = new LinkedHashMap<>();
        indexed.put("Pictures/c.jpg", "content-c");
        TreeMap<String, String> both = PhotoLibrary.mergePhotos(indexed, local);
        assertEquals("[pictures/a.jpg, pictures/b.jpg, pictures/c.jpg]", both.keySet().toString());
        assertTrue(PhotoLibrary.mergePhotos(null, null).isEmpty());
    }
}
