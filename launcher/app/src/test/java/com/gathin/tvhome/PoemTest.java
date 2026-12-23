package com.gathin.tvhome;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class PoemTest {

    @Test
    public void allThreePoetsArePresentWithCompleteCouplets() {
        HashSet<String> poets = new HashSet<>();
        for (Poem.Entry e : Poem.ALL) {
            poets.add(e.poet);
            assertFalse(e.verse.isEmpty());
            assertTrue(e.verse.contains("\n"));
        }
        assertTrue(poets.contains("مولوی"));
        assertTrue(poets.contains("حافظ"));
        assertTrue(poets.contains("سعدی"));
        assertTrue(Poem.ALL.length >= 45);
    }

    @Test
    public void shuffledDeckNeverRepeatsUntilExhausted() {
        Random random = new Random(7);
        List<Integer> deck = new ArrayList<>();
        int last = -1;
        HashSet<Integer> perCycle = new HashSet<>();
        for (int i = 0; i < Poem.ALL.length * 2; i++) {
            int next = Poem.takeNext(deck, last, random);
            assertNotEquals("consecutive days must differ", last, next);
            if (i == Poem.ALL.length) {
                assertEquals("a full cycle uses every poem once", Poem.ALL.length, perCycle.size());
                perCycle.clear();
            }
            assertTrue("no repeat inside one cycle", perCycle.add(next));
            last = next;
        }
        assertEquals(Poem.ALL.length, perCycle.size());
    }
}
