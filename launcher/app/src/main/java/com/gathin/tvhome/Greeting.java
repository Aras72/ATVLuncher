package com.gathin.tvhome;

/**
 * Time-of-day greeting (the line above the clock): which day part an hour falls in, per language.
 * The launcher's default hours (5 parts): 00-04 Late night, 05-11 Good morning, 12-16 Good afternoon,
 * 17-20 Good evening, 21-23 Good night.
 */
final class Greeting {
    static final int NIGHT = 0, MORNING = 1, FORENOON = 2, AFTERNOON = 3, EVENING = 4, LATE_NIGHT = 5;

    private Greeting() {
    }

    /**
     * The day part for {@code hour} (0-23) in the launcher language {@code lang} (and {@code country}).
     * Keep the locale notes with their hours:
     * Indonesian: Pagi 00-10, Siang 10-15, Sore 15-18, Malam 18-24.
     * Spain (es-ES) and Catalan: "Buenas tardes" into the evening; "Buenas noches" from 21, and through
     * the small hours (00-05) as before, so the late-night slot is their Good night.
     * Latin American Spanish (es-MX, es-AR, …) keeps the default five parts: evening strings are also
     * «Buenas noches» from 17, and «Buenas noches» from 21 matches local use better than Spain's.
     * Danish: "Godmorgen" until 11, then "God formiddag" to noon, "God aften" until 22; "Godnat" 22-04.
     */
    static int dayPart(int hour, String lang, String country) {
        hour = ((hour % 24) + 24) % 24;
        if ("in".equals(lang) || "id".equals(lang)) {
            if (hour < 10) return MORNING;
            if (hour < 15) return AFTERNOON;
            if (hour < 18) return EVENING;
            return NIGHT;
        }
        if (("es".equals(lang) && "ES".equals(country)) || "ca".equals(lang)) {
            if (hour < 6) return NIGHT;
            if (hour < 12) return MORNING;
            if (hour < 21) return AFTERNOON;
            return NIGHT;
        }
        if ("da".equals(lang)) {
            if (hour < 5) return NIGHT;
            if (hour < 11) return MORNING;
            if (hour < 12) return FORENOON;
            if (hour < 18) return AFTERNOON;
            if (hour < 22) return EVENING;
            return NIGHT;
        }
        if (hour < 5) return LATE_NIGHT;
        if (hour < 12) return MORNING;
        if (hour < 17) return AFTERNOON;
        if (hour < 21) return EVENING;
        return NIGHT;
    }
}
