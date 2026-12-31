package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PhotoDeckTest {

    private static List<String> keys(int n) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(String.format("pictures/walls/img_%03d.jpg", i));
        return out;
    }

    /** What both the wallpaper and the screensaver do when a photo has been put on screen. */
    private static String take(PhotoDeck d) {
        String k = d.nextCandidate();
        assertNotNull(k);
        d.commitShown(k);
        return k;
    }

    /** One full cycle: the first pick starts a new shuffled cycle when the previous one is exhausted. */
    private static List<String> cycleOf(PhotoDeck d) {
        List<String> shown = new ArrayList<>();
        shown.add(take(d));
        while (!d.cycleComplete()) shown.add(take(d));
        return shown;
    }

    @Test
    public void everyPhotoAppearsExactlyOncePerCycleOf85() {
        List<String> all = keys(85);
        PhotoDeck d = new PhotoDeck(new Random(42));
        d.sync("Pictures/Walls/", all);
        for (int cycle = 0; cycle < 6; cycle++) {
            List<String> shown = cycleOf(d);
            assertEquals("cycle " + cycle + " must show every photo once", 85, shown.size());
            assertEquals("cycle " + cycle + " must not repeat a photo", 85, new HashSet<>(shown).size());
            assertEquals("cycle " + cycle + " must not miss a photo", new HashSet<>(all), new HashSet<>(shown));
        }
    }

    @Test
    public void cycleBoundaryNeverRepeatsTheLastPhoto() {
        List<String> pair = keys(2);
        PhotoDeck d = new PhotoDeck(new Random(7));
        d.sync("Pictures/Walls/", pair);
        String prev = null;
        for (int i = 0; i < 60; i++) {
            String k = take(d);
            if (prev != null) assertNotEquals("back-to-back repeat with 2 photos", prev, k);
            prev = k;
        }

        List<String> many = keys(85);
        PhotoDeck m = new PhotoDeck(new Random(11));
        m.sync("Pictures/Walls/", many);
        String last = null;
        for (int cycle = 0; cycle < 25; cycle++) {
            for (int i = 0; i < many.size(); i++) {
                String k = take(m);
                if (last != null) assertNotEquals("back-to-back repeat across cycle " + cycle, last, k);
                last = k;
            }
        }
    }

    @Test
    public void singlePhotoRepeatsWithoutFailing() {
        PhotoDeck d = new PhotoDeck(new Random(3));
        d.sync("Pictures/Walls/", Collections.singletonList("pictures/only.jpg"));
        for (int i = 0; i < 5; i++) assertEquals("pictures/only.jpg", take(d));
    }

    @Test
    public void shuffleVisitsTheWholeFolderInOneCycle() {
        List<String> all = keys(85);
        PhotoDeck d = new PhotoDeck(new Random(42));
        d.sync("Pictures/Walls/", all);
        List<String> shown = cycleOf(d);
        // A shuffled deck, not the alphabetical order of the folder.
        assertNotEquals(new ArrayList<>(all), shown);
    }

    @Test
    public void addingPhotosMidCycleKeepsSeenPhotosSeen() {
        List<String> all = keys(85);
        PhotoDeck d = new PhotoDeck(new Random(5));
        d.sync("Pictures/Walls/", all);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 30; i++) assertTrue(seen.add(take(d)));
        // The first cycle is not complete yet: a new photo would join its unseen part.

        // 8 new photos appear while the cycle still has unseen photos left.
        List<String> expanded = new ArrayList<>(all);
        List<String> fresh = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            String k = "pictures/walls/new_" + i + ".jpg";
            fresh.add(k);
            expanded.add(k);
        }
        assertTrue(d.sync("Pictures/Walls/", expanded));

        List<String> rest = new ArrayList<>();
        while (!d.cycleComplete()) rest.add(take(d));
        Set<String> restSet = new HashSet<>(rest);
        assertEquals("remaining unseen photos plus the new ones", 85 - 30 + 8, rest.size());
        assertEquals("no repeats inside the cycle", rest.size(), restSet.size());
        for (String k : seen) assertFalse("already shown photo came back: " + k, restSet.contains(k));
        for (String k : all) assertTrue("photo went missing: " + k, seen.contains(k) || restSet.contains(k));
        for (String k : fresh) assertTrue("new photo skipped: " + k, restSet.contains(k));
    }

    @Test
    public void removingPhotosMidCycleDropsOnlyThosePhotos() {
        List<String> all = keys(85);
        PhotoDeck d = new PhotoDeck(new Random(9));
        d.sync("Pictures/Walls/", all);
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < 20; i++) seen.add(take(d));

        // The last 25 photos leave the folder mid-cycle.
        List<String> kept = new ArrayList<>(all.subList(0, 60));
        assertTrue(d.sync("Pictures/Walls/", kept));

        List<String> rest = new ArrayList<>();
        while (!d.cycleComplete()) rest.add(take(d));
        Set<String> restSet = new HashSet<>(rest);
        int keptSeen = 0;
        for (String k : seen) if (kept.contains(k)) keptSeen++;
        assertEquals("only the remaining unseen photos of the kept ones", 60 - keptSeen, rest.size());
        for (String k : rest) assertTrue("removed photo came back: " + k, kept.contains(k));
        for (String k : seen) assertFalse("shown photo came back: " + k, restSet.contains(k));
        for (String k : kept) assertTrue("kept photo missing: " + k, seen.contains(k) || restSet.contains(k));
    }

    @Test
    public void addingPhotosAfterExhaustingStartsCleanCycleWithoutRepeat() {
        List<String> all = keys(5);
        PhotoDeck d = new PhotoDeck(new Random(23));
        d.sync("Pictures/Walls/", all);
        List<String> firstCycle = cycleOf(d);
        String last = d.lastShown();
        assertEquals(firstCycle.get(firstCycle.size() - 1), last);
        assertTrue(d.cycleComplete());

        List<String> expanded = new ArrayList<>(all);
        expanded.add("pictures/walls/extra.jpg");
        d.sync("Pictures/Walls/", expanded);
        // The first cycle was exhausted, so the new photo is its last unseen one: it is shown once now,
        // and then the next full cycle does not open with it.
        assertEquals("pictures/walls/extra.jpg", take(d));
        assertEquals("pictures/walls/extra.jpg", d.lastShown());
        List<String> second = cycleOf(d);
        assertEquals(6, second.size());
        assertNotEquals("new cycle must not open with the photo shown last", last, second.get(0));
        assertNotEquals("new cycle must not open with the photo shown last", "pictures/walls/extra.jpg", second.get(0));
        assertEquals(new HashSet<>(expanded), new HashSet<>(second));
    }

    @Test
    public void folderChangeResetsTheDeck() {
        PhotoDeck d = new PhotoDeck(new Random(13));
        d.sync("Pictures/A/", Arrays.asList("pictures/a/1.jpg", "pictures/a/2.jpg", "pictures/a/3.jpg"));
        take(d);
        take(d);
        assertEquals("Pictures/A/", d.folder());

        List<String> bKeys = Arrays.asList("pictures/b/x.jpg", "pictures/b/y.jpg");
        assertTrue(d.sync("Pictures/B/", bKeys));
        assertEquals("Pictures/B/", d.folder());
        assertEquals(0, d.position());
        assertEquals(new HashSet<>(bKeys), new HashSet<>(d.order()));
        assertEquals(2, d.order().size());
        assertNull(d.lastShown());
        assertTrue(bKeys.contains(take(d)));
    }

    @Test
    public void unreadablePhotoIsSkippedWithoutBecomingLastShown() {
        List<String> all = keys(10);
        PhotoDeck d = new PhotoDeck(new Random(17));
        d.sync("Pictures/Walls/", all);
        String first = d.nextCandidate();
        d.markTried(false); // corrupt file: dropped from this cycle, never committed as displayed
        assertNull(d.lastShown());

        String second = d.nextCandidate();
        assertNotEquals(first, second);
        d.commitShown(second);
        assertEquals(second, d.lastShown());

        Set<String> rest = new HashSet<>();
        while (!d.cycleComplete()) rest.add(take(d));
        assertFalse("the unreadable photo must not come back in this cycle", rest.contains(first));
        assertEquals(8, rest.size());

        String nextCycleFirst = take(d);
        assertNotEquals("the next cycle must not open with the photo shown last", second, nextCycleFirst);
    }

    @Test
    public void persistedDeckResumesTheSameCycleAndBoundary() {
        List<String> all = keys(12);
        PhotoDeck d = new PhotoDeck(new Random(21));
        d.sync("Pictures/Walls/", all);
        List<String> shown = new ArrayList<>();
        for (int i = 0; i < 5; i++) shown.add(take(d));

        PhotoDeck restored = PhotoDeck.parse(d.serialize(), new Random(99));
        assertEquals(d.folder(), restored.folder());
        assertEquals(d.position(), restored.position());
        assertEquals(d.order(), restored.order());
        assertEquals(d.lastShown(), restored.lastShown());

        List<String> after = new ArrayList<>();
        while (!restored.cycleComplete()) after.add(take(restored));
        assertEquals(7, after.size());
        for (String k : shown) assertFalse("photo already shown before restart came back: " + k, after.contains(k));
        Set<String> union = new HashSet<>(shown);
        union.addAll(after);
        assertEquals(new HashSet<>(all), union);

        // The boundary survives a restart too: the last photo of this cycle is not the first of the next.
        String last = restored.lastShown();
        assertEquals(after.get(after.size() - 1), last);
        assertNotEquals(last, take(restored));
    }

    @Test
    public void parseRepairsMissingOrDamagedState() {
        PhotoDeck empty = PhotoDeck.parse(null, new Random(1));
        assertNull(empty.nextCandidate());
        assertTrue(empty.isEmpty());

        PhotoDeck garbage = PhotoDeck.parse("{not json", new Random(1));
        assertNull(garbage.nextCandidate());
        assertTrue(garbage.sync("Pictures/", keys(3)));
        assertNotNull(garbage.nextCandidate());

        PhotoDeck repaired = PhotoDeck.parse(
                "{\"folder\":\"Pictures/\",\"pos\":50,\"order\":[\"a\",\"a\",\"b\"]}", new Random(1));
        assertEquals(2, repaired.order().size());
        assertEquals(2, repaired.position());
        assertEquals("Pictures/", repaired.folder());
    }

    @Test
    public void syncIsQuietWhenNothingChanged() {
        PhotoDeck d = new PhotoDeck(new Random(1));
        List<String> all = keys(5);
        assertTrue(d.sync("Pictures/", all));
        assertFalse("same folder and same photos must not reset the deck", d.sync("Pictures/", all));
        take(d);
        assertFalse(d.sync("Pictures/", new ArrayList<>(all)));
    }

    @Test
    public void orderIsStableForTheSamePhotoSet() {
        List<String> all = keys(20);
        PhotoDeck a = new PhotoDeck(new Random(77));
        a.sync("Pictures/", all);
        List<String> reversed = new ArrayList<>(all);
        Collections.reverse(reversed);
        PhotoDeck b = new PhotoDeck(new Random(77));
        b.sync("Pictures/", reversed);
        assertEquals("the deck does not depend on how the caller ordered the keys", a.order(), b.order());
    }
}
