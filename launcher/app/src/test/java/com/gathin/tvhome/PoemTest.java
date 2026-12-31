package com.gathin.tvhome;

import org.junit.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class PoemTest {

    private static Poem.State freshState() {
        return new Poem.State("", -1, "");
    }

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

    @Test
    public void sameDayStaysOnTheSamePoem() {
        Random random = new Random(1);
        LocalDate day = LocalDate.of(2026, 12, 31);
        Poem.State first = Poem.step(freshState(), day, random);
        assertEquals("2026-12-31", first.day);
        // Opening Home again (onResume, minuteTick, the screensaver) on the same day must not advance the deck.
        for (int i = 0; i < 10; i++) {
            Poem.State again = Poem.step(first, day, random);
            assertSame("same day keeps the very same state", first, again);
            assertEquals(first.index, again.index);
        }
    }

    @Test
    public void reopenSameDayFromPersistedStateKeepsThePoem() {
        Random random = new Random(2);
        LocalDate day = LocalDate.of(2027, 1, 1);
        Poem.State picked = Poem.step(freshState(), day, random);
        // A fresh process reads only day/index/deck from SharedPreferences and rebuilds the state.
        Poem.State reopened = new Poem.State(picked.day, picked.index, picked.deck);
        Poem.State afterReopen = Poem.step(reopened, day, random);
        assertEquals(picked.index, afterReopen.index);
        assertEquals(picked.day, afterReopen.day);
    }

    @Test
    public void midnightRollsOverToANewPoemOnce() {
        Random random = new Random(3);
        LocalDate before = LocalDate.of(2026, 12, 31);
        LocalDate after = LocalDate.of(2027, 1, 1);
        Poem.State day1 = Poem.step(freshState(), before, random);
        Poem.State day2 = Poem.step(day1, after, random);
        assertEquals("2027-01-01", day2.day);
        assertNotEquals("a new calendar day must show a different poem", day1.index, day2.index);
        assertEquals("the deck loses exactly the poem that was picked", day1.deck.split(",").length - 1, day2.deck.split(",").length);
        // Every later look on the new day keeps it.
        assertSame(day2, Poem.step(day2, after, random));
    }

    @Test
    public void staleBootClockDoesNotAdvanceThePoem() {
        Random random = new Random(4);
        LocalDate yesterday = LocalDate.of(2026, 12, 30);
        LocalDate today = LocalDate.of(2026, 12, 31);
        LocalDate bootBuildDate = LocalDate.of(2025, 6, 1);   // what an unset Android TV clock reports before NTP
        Poem.State stored = Poem.step(freshState(), yesterday, random);

        // Cold boot at midnight: the clock first answers the firmware's build date, then network time arrives.
        Poem.State duringBoot = Poem.step(stored, bootBuildDate, random);
        assertSame("a backward clock jump must not pick a new poem or change the stored day", stored, duringBoot);
        Poem.State afterNtp = Poem.step(duringBoot, today, random);
        assertEquals("the real new day picks the next poem", today.toString(), afterNtp.day);
        assertNotEquals(stored.index, afterNtp.index);

        // The same morning, a later reboot shows the stale build date again: the poem must not change a second time.
        Poem.State morningBoot = Poem.step(afterNtp, bootBuildDate, random);
        assertSame(afterNtp, morningBoot);
        Poem.State morningSynced = Poem.step(morningBoot, today, random);
        assertSame("after NTP the same day keeps the poem picked at midnight", afterNtp, morningSynced);
    }

    @Test
    public void clockJumpingBackAndForthNeverPicksTwiceInOneDay() {
        Random random = new Random(5);
        LocalDate today = LocalDate.of(2027, 1, 1);
        Poem.State first = Poem.step(freshState(), today, random);
        Poem.State s = first;
        // Various wrong dates (year 2000, yesterday, a future build date) followed by the right one.
        LocalDate[] jumps = {
                LocalDate.of(2000, 1, 1), LocalDate.of(2026, 12, 31), LocalDate.of(2030, 5, 5),
                LocalDate.of(2025, 6, 1), today, today
        };
        for (LocalDate jump : jumps) {
            s = Poem.step(s, jump, random);
            if (jump.equals(today)) assertEquals("the poem for today never changes", first.index, s.index);
        }
    }

    @Test
    public void farFutureClockJumpIsIgnoredUntilTheRealDayComes() {
        Random random = new Random(9);
        Poem.State stored = Poem.step(freshState(), LocalDate.of(2026, 12, 31), random);
        // A clock months or years ahead (a wrong RTC) must not consume a poem or move the stored day.
        assertSame(stored, Poem.step(stored, LocalDate.of(2030, 5, 5), random));
        // Once the real next day arrives it is a normal one-day step and picks exactly one new poem.
        Poem.State nextDay = Poem.step(stored, LocalDate.of(2027, 1, 1), random);
        assertEquals("2027-01-01", nextDay.day);
        assertNotEquals(stored.index, nextDay.index);
        assertSame(nextDay, Poem.step(nextDay, LocalDate.of(2027, 1, 1), random));
    }

    @Test
    public void severalDaysAwayPicksOnceThenStaysStable() {
        Random random = new Random(6);
        Poem.State before = Poem.step(freshState(), LocalDate.of(2026, 12, 20), random);
        Poem.State back = Poem.step(before, LocalDate.of(2027, 1, 3), random);
        assertEquals("2027-01-03", back.day);
        assertNotEquals(before.index, back.index);
        assertSame(back, Poem.step(back, LocalDate.of(2027, 1, 3), random));
    }

    @Test
    public void damagedStoredIndexIsReplaced() {
        Random random = new Random(8);
        LocalDate day = LocalDate.of(2027, 1, 1);
        Poem.State damaged = new Poem.State(day.toString(), -1, "");
        Poem.State fixed = Poem.step(damaged, day, random);
        assertEquals(day.toString(), fixed.day);
        assertTrue(fixed.hasPoem());
    }
}
