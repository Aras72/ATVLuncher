package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Recent feature films from IMDb's public web GraphQL endpoint, shown on Home above Football 360. */
final class ImdbNewMovies {
    private static final String ENDPOINT = "https://caching.graphql.imdb.com/";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final int DAYS_BACK = 120;
    private static final int LIMIT = 18;
    private static final int MIN_VOTES = 20;

    static final class Movie {
        final String id, title, posterUrl;
        final int year, votes;
        final double rating;

        Movie(String id, String title, int year, double rating, int votes, String posterUrl) {
            this.id = id;
            this.title = title;
            this.year = year;
            this.rating = rating;
            this.votes = votes;
            this.posterUrl = posterUrl;
        }
    }

    private ImdbNewMovies() {
    }

    /** Blocking: call off the main thread. Most popular feature films released in the last 120 days. */
    static List<Movie> fetch() throws IOException {
        String body;
        try {
            body = new JSONObject().put("query", query(LocalDate.now())).toString();
        } catch (JSONException e) {
            throw new IOException(e);
        }
        HttpURLConnection c = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Origin", "https://www.imdb.com");
        c.setRequestProperty("Referer", "https://www.imdb.com/");
        c.setRequestProperty("x-imdb-client-name", "imdb-web-next");
        c.setRequestProperty("User-Agent", UA);
        try {
            try (OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < 524288) {
                    out.write(buf, 0, n);
                    total += n;
                }
            }
            return parse(new String(out.toByteArray(), StandardCharsets.UTF_8), LIMIT);
        } finally {
            c.disconnect();
        }
    }

    static String query(LocalDate today) {
        String start = today.minusDays(DAYS_BACK).toString();
        String end = today.toString();
        return "query { advancedTitleSearch(first: " + (LIMIT + 6)
                + ", constraints: { titleTypeConstraint: { anyTitleTypeIds: [\"movie\"] }, "
                + "releaseDateConstraint: { releaseDateRange: { start: \"" + start + "\", end: \"" + end + "\" } } }, "
                + "sort: { sortBy: RANKING, sortOrder: ASC }) { edges { node { title { "
                + "id titleText { text } releaseYear { year } "
                + "ratingsSummary { aggregateRating voteCount } primaryImage { url } } } } } }";
    }

    static List<Movie> parse(String json, int limit) {
        List<Movie> out = new ArrayList<>();
        try {
            JSONArray edges = new JSONObject(json).getJSONObject("data")
                    .getJSONObject("advancedTitleSearch").getJSONArray("edges");
            for (int i = 0; i < edges.length() && out.size() < limit; i++) {
                JSONObject node = edges.optJSONObject(i);
                JSONObject wrapper = node == null ? null : node.optJSONObject("node");
                JSONObject title = wrapper == null ? null : wrapper.optJSONObject("title");
                if (title == null) continue;
                String id = title.optString("id", "");
                JSONObject text = title.optJSONObject("titleText");
                String name = text == null ? "" : text.optString("text", "").trim();
                if (id.isEmpty() || name.isEmpty()) continue;
                JSONObject yearObj = title.optJSONObject("releaseYear");
                int year = yearObj == null ? 0 : yearObj.optInt("year", 0);
                JSONObject ratings = title.optJSONObject("ratingsSummary");
                double rating = 0;
                int votes = 0;
                if (ratings != null) {
                    votes = ratings.optInt("voteCount", 0);
                    if (!ratings.isNull("aggregateRating")) rating = ratings.optDouble("aggregateRating", 0);
                }
                if (votes < MIN_VOTES) continue;
                JSONObject image = title.optJSONObject("primaryImage");
                String poster = image == null ? "" : posterUrl(image.optString("url", ""));
                out.add(new Movie(id, name, year, rating, votes, poster));
            }
        } catch (Exception ignored) {
            // A malformed or changed response shows the row's empty message instead.
        }
        return out;
    }

    /** Requests a 300px-wide poster from IMDb's image CDN instead of downloading the full-size artwork. */
    static String posterUrl(String url) {
        if (url == null || url.isEmpty()) return "";
        int v1 = url.indexOf("._V1_");
        if (v1 < 0) return url;
        return url.substring(0, v1) + "._V1_QL75_UX300_.jpg";
    }

    /** e.g. "IMDb ۷٫۸ · ۲۰۲۶" or just the year when IMDb has no rating yet. */
    static String metaText(Movie m) {
        String year = m.year > 0 ? Shamsi.fa(m.year) : "";
        if (m.rating <= 0) return year;
        String rating = faDigits(String.format(Locale.US, "%.1f", m.rating).replace('.', '٫'));
        return "IMDb " + rating + (year.isEmpty() ? "" : " · " + year);
    }

    private static String faDigits(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            out.append(ch >= '0' && ch <= '9' ? (char) ('۰' + (ch - '0')) : ch);
        }
        return out.toString();
    }
}
