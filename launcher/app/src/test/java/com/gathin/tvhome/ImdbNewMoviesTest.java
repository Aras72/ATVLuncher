package com.gathin.tvhome;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ImdbNewMoviesTest {

    @Test
    public void queryAsksForRecentFeatureFilmsRankedByImdb() {
        String q = ImdbNewMovies.query(LocalDate.of(2026, 12, 23));
        assertTrue(q.contains("start: \"2026-08-25\""));
        assertTrue(q.contains("end: \"2026-12-23\""));
        assertTrue(q.contains("anyTitleTypeIds: [\"movie\"]"));
        assertTrue(q.contains("sortBy: RANKING"));
    }

    @Test
    public void posterUrlRequestsSmallCdnImage() {
        String original = "https://m.media-amazon.com/images/M/MV5Babc@._V1_.jpg";
        assertEquals("https://m.media-amazon.com/images/M/MV5Babc@._V1_QL75_UX300_.jpg",
                ImdbNewMovies.posterUrl(original));
        assertEquals("", ImdbNewMovies.posterUrl(""));
        assertEquals("https://example.com/p.jpg", ImdbNewMovies.posterUrl("https://example.com/p.jpg"));
    }

    @Test
    public void metaTextUsesPersianDigitsAndKeepsYearWithoutRating() {
        assertEquals("IMDb ۷٫۸ · ۲۰۲۶",
                ImdbNewMovies.metaText(new ImdbNewMovies.Movie("tt1", "Dune", 2026, 7.8, 88665, "")));
        assertEquals("۲۰۲۶",
                ImdbNewMovies.metaText(new ImdbNewMovies.Movie("tt2", "Werwulf", 2026, 0, 0, "")));
    }
}
