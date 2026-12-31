package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Time-of-day greeting hours: Good night from 21:00, Good evening 17-20, Good morning 05-11, afternoon 12-16. */
public class GreetingTest {

    private static int en(int hour) {
        return Greeting.dayPart(hour, "en", "US");
    }

    @Test
    public void defaultHours() {
        assertEquals(Greeting.NIGHT, en(0));
        assertEquals(Greeting.NIGHT, en(4));
        assertEquals(Greeting.MORNING, en(5));
        assertEquals(Greeting.MORNING, en(11));
        assertEquals(Greeting.AFTERNOON, en(12));
        assertEquals(Greeting.AFTERNOON, en(16));
        assertEquals(Greeting.EVENING, en(17));
        assertEquals(Greeting.EVENING, en(20));
        // 21:20 used to say "Good evening"; Good night starts at 21:00.
        assertEquals(Greeting.NIGHT, en(21));
        assertEquals(Greeting.NIGHT, en(23));
    }

    @Test
    public void everyHourHasADayPart() {
        for (int h = 0; h < 24; h++) {
            int part = en(h);
            assertEquals(h + ":00", h >= 5 && h < 12 ? Greeting.MORNING
                    : h >= 12 && h < 17 ? Greeting.AFTERNOON
                    : h >= 17 && h < 21 ? Greeting.EVENING : Greeting.NIGHT, part);
        }
    }

    @Test
    public void persianUsesTheDefaultHours() {
        assertEquals(Greeting.NIGHT, Greeting.dayPart(21, "fa", "IR"));
        assertEquals(Greeting.EVENING, Greeting.dayPart(20, "fa", "IR"));
    }

    @Test
    public void localeSpecificHoursAreKept() {
        // Spanish (Spain) and Catalan: "Buenas noches" from 21, afternoons into the evening.
        assertEquals(Greeting.AFTERNOON, Greeting.dayPart(20, "es", "ES"));
        assertEquals(Greeting.NIGHT, Greeting.dayPart(21, "es", "ES"));
        assertEquals(Greeting.NIGHT, Greeting.dayPart(21, "ca", "ES"));
        // Latin American Spanish keeps the default hours.
        assertEquals(Greeting.EVENING, Greeting.dayPart(20, "es", "MX"));
        assertEquals(Greeting.NIGHT, Greeting.dayPart(21, "es", "MX"));
        // Indonesian: Pagi 00-10, Siang 10-15, Sore 15-18, Malam 18-24.
        assertEquals(Greeting.MORNING, Greeting.dayPart(9, "id", "ID"));
        assertEquals(Greeting.AFTERNOON, Greeting.dayPart(10, "in", "ID"));
        assertEquals(Greeting.EVENING, Greeting.dayPart(15, "id", "ID"));
        assertEquals(Greeting.NIGHT, Greeting.dayPart(18, "id", "ID"));
        // Danish: God formiddag 11-11, God aften until 22.
        assertEquals(Greeting.FORENOON, Greeting.dayPart(11, "da", "DK"));
        assertEquals(Greeting.EVENING, Greeting.dayPart(21, "da", "DK"));
        assertEquals(Greeting.NIGHT, Greeting.dayPart(22, "da", "DK"));
    }
}
