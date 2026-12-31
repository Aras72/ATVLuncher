package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The sources behind the Movies row and the Football 360 row. Each row has a built-in default (IMDb's public
 * GraphQL endpoint, Football 360's public TV listings API) and, when the owner sets a custom source in
 * CustomizeActivity -> Rows, is fed by that URL instead:
 * <ul>
 *   <li>a JSON feed (an array of objects, or an object holding one: items, results, data, movies, ...),</li>
 *   <li>an RSS or Atom feed (any site's feed: title, link, image, date),</li>
 *   <li>or any website: the row then shows one card that opens the link (a plain web page cannot be scraped
 *       reliably, so this is open-link only).</li>
 * </ul>
 * Blocking calls run on the shelves' background executor, never on the UI thread.
 */
final class RowFeed {
    /** Built-in IMDb GraphQL movies. */
    static final int MODE_IMDB = 0;
    /** Football 360 live/today matches (the default endpoint or a mirror with the same JSON shape). */
    static final int MODE_MATCHES = 1;
    /** A custom RSS/Atom or JSON feed: cards with a poster/thumbnail and a link. */
    static final int MODE_FEED = 2;
    /** A plain website: one card that opens the link in the browser (open-link only). */
    static final int MODE_LINK = 3;

    static final int IMAGE_POSTER = 0;
    static final int IMAGE_WIDE = 1;
    static final int IMAGE_NONE = 2;

    static final int LIMIT = 18;
    private static final int MAX_BODY = 524288;
    static final String IMDB_DEFAULT_SOURCE = "https://www.imdb.com/";
    static final String FOOTBALL_DEFAULT_SOURCE = "https://football360.ir/";
    static final String IMDB_HOST = "imdb.com";
    static final String FOOTBALL_HOST = "football360.ir";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";

    static final class Item {
        final String title, subtitle, imageUrl, link;
        final int imageShape;
        final boolean live;

        Item(String title, String subtitle, String imageUrl, String link, int imageShape, boolean live) {
            this.title = title == null ? "" : title;
            this.subtitle = subtitle == null ? "" : subtitle;
            this.imageUrl = imageUrl == null ? "" : imageUrl;
            this.link = link == null ? "" : link;
            this.imageShape = imageShape;
            this.live = live;
        }
    }

    static final class Result {
        final int mode;
        final List<Item> items;
        /** Display name of the source: the host (e.g. "example.com") or "imdb.com" / "football360.ir". */
        final String host;

        Result(int mode, List<Item> items, String host) {
            this.mode = mode;
            this.items = items;
            this.host = host == null ? "" : host;
        }
    }

    private RowFeed() {
    }

    // ---- source URLs -------------------------------------------------------------------------------

    /**
     * Trims and checks a source link: empty stays empty (the row's built-in default); a link without a scheme
     * gets https://. Returns null when the text is not a usable http(s) address.
     */
    static String normalizeUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (s.length() > 1 && (s.startsWith("\"") || s.startsWith("'"))) s = s.substring(1);
        if (s.length() > 1 && (s.endsWith("\"") || s.endsWith("'"))) s = s.substring(0, s.length() - 1);
        s = s.trim();
        if (s.isEmpty()) return "";
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) <= ' ') return null;
        if (!s.matches("(?i)^[a-z][a-z0-9+.-]*://.*")) s = "https://" + s;
        try {
            URI uri = new URI(s);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) return null;
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return null;
            if (!host.contains(".") && !host.equals("localhost")) return null;
            return uri.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** Lower-case host without a leading "www.", or "" when the text is not a URL. */
    static String hostOf(String url) {
        if (url == null) return "";
        try {
            String s = url.trim();
            if (s.isEmpty()) return "";
            if (!s.contains("://")) s = "https://" + s;
            String host = new URI(s).getHost();
            if (host == null) return "";
            host = host.toLowerCase(Locale.ROOT);
            return host.startsWith("www.") ? host.substring(4) : host;
        } catch (Exception e) {
            return "";
        }
    }

    static boolean hostMatches(String url, String domain) {
        String h = hostOf(url);
        return h.equals(domain) || h.endsWith("." + domain);
    }

    /** True when the Movies row uses its built-in IMDb source (no custom link, or an imdb.com link). */
    static boolean isImdbSource(String source) {
        if (source == null || source.trim().isEmpty()) return true;
        String n = normalizeUrl(source);
        return n != null && (n.isEmpty() || hostMatches(n, IMDB_HOST));
    }

    /** True when the Football 360 row uses its built-in Football 360 source (no link, or a football360.ir link). */
    static boolean isFootballSource(String source) {
        if (source == null || source.trim().isEmpty()) return true;
        String n = normalizeUrl(source);
        return n != null && (n.isEmpty() || hostMatches(n, FOOTBALL_HOST));
    }

    // ---- fetching ----------------------------------------------------------------------------------

    /** Blocking: call off the main thread. The Movies row for a custom link (RSS/JSON feed or website). */
    static Result fetchMovies(String source) throws IOException {
        if (isImdbSource(source)) return imdbMovies();
        String url = normalizeUrl(source);
        if (url == null || url.isEmpty()) return imdbMovies();
        return fetchCustom(url, false);
    }

    private static Result imdbMovies() throws IOException {
        List<ImdbNewMovies.Movie> movies = ImdbNewMovies.fetch();
        List<Item> items = new ArrayList<>(movies.size());
        for (ImdbNewMovies.Movie m : movies) {
            items.add(new Item(m.title, ImdbNewMovies.metaText(m), m.posterUrl,
                    "https://www.imdb.com/title/" + m.id + "/", IMAGE_POSTER, false));
        }
        return new Result(MODE_IMDB, items, IMDB_HOST);
    }

    /** Blocking: call off the main thread. The Football 360 row for a custom link, or the default endpoint. */
    static Result fetchMatches(String source) throws IOException {
        if (isFootballSource(source)) return footballMatches();
        String url = normalizeUrl(source);
        if (url == null || url.isEmpty()) return footballMatches();
        return fetchCustom(url, true);
    }

    private static Result footballMatches() throws IOException {
        List<Football360.Match> list = Football360.fetchToday();
        return new Result(MODE_MATCHES, matchItems(list), FOOTBALL_HOST);
    }

    private static List<Item> matchItems(List<Football360.Match> list) {
        List<Item> items = new ArrayList<>(list.size());
        for (Football360.Match m : list) {
            String sub = m.live ? "الان زنده" : "امروز " + Football360.timeText(m);
            items.add(new Item(m.title, sub, "", m.deepLink, IMAGE_NONE, m.live));
        }
        return items;
    }

    private static Result fetchCustom(String url, boolean football) throws IOException {
        String host = hostOf(url);
        String body = get(url);
        if (looksLikeJson(body)) {
            if (football) {
                // A mirror of Football 360's own API (data[].live_detail...) still drives the match cards.
                try {
                    JSONObject root = new JSONObject(body.trim());
                    if (root.optJSONArray("data") != null) {
                        List<Football360.Match> list = Football360.parse(root, LocalDate.now(Football360.IRAN));
                        if (!list.isEmpty()) return new Result(MODE_MATCHES, matchItems(list), host);
                    }
                } catch (Exception ignored) {
                    // Not an object: try it as a generic JSON feed below.
                }
            }
            List<Item> items = parseJson(body, url, LIMIT);
            if (!items.isEmpty()) return new Result(MODE_FEED, items, host);
        } else if (looksLikeXml(body)) {
            List<Item> items = parseRss(body, url, LIMIT);
            if (!items.isEmpty()) return new Result(MODE_FEED, items, host);
        }
        // A plain web page (or a feed we could not read): the honest open-link card.
        return linkOnly(url, host);
    }

    private static Result linkOnly(String url, String host) {
        String path = "";
        try {
            URI uri = new URI(url);
            path = uri.getPath() == null ? "" : uri.getPath();
            if ("/".equals(path)) path = "";
            if (uri.getQuery() != null && !uri.getQuery().isEmpty()) path = (path.isEmpty() ? "?" : path + "?") + uri.getQuery();
        } catch (Exception ignored) {
            // keep the host title alone
        }
        if (path.length() > 60) path = path.substring(0, 57) + "…";
        List<Item> items = new ArrayList<>(1);
        items.add(new Item(host.isEmpty() ? url : host, path, "", url, IMAGE_NONE, false));
        return new Result(MODE_LINK, items, host);
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept", "application/json, application/rss+xml, application/atom+xml, "
                + "application/xml, text/xml, text/html;q=0.9, */*;q=0.8");
        try {
            int code = c.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < MAX_BODY) {
                    out.write(buf, 0, n);
                    total += n;
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    static String contentTypeOf(String body) {
        if (body == null) return "";
        String s = body.trim();
        if (s.isEmpty()) return "";
        if (s.charAt(0) == '{' || s.charAt(0) == '[') return "json";
        String lower = s.length() > 512 ? s.substring(0, 512).toLowerCase(Locale.ROOT) : s.toLowerCase(Locale.ROOT);
        if (lower.contains("<rss") || lower.contains("<feed") || lower.contains("<rdf:rdf")
                || lower.contains("<rdf")) return "xml";
        return "other";
    }

    private static boolean looksLikeJson(String body) {
        return "json".equals(contentTypeOf(body));
    }

    private static boolean looksLikeXml(String body) {
        return "xml".equals(contentTypeOf(body));
    }

    // ---- RSS / Atom --------------------------------------------------------------------------------

    private static final Pattern RSS_ITEM = Pattern.compile("<item\\b[^>]*>(.*?)</item>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern ATOM_ENTRY = Pattern.compile("<entry\\b[^>]*>(.*?)</entry>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)]]>", Pattern.DOTALL);
    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);");

    /** Parses the items (RSS) or entries (Atom) of a feed. Package-visible for tests. */
    static List<Item> parseRss(String xml, String baseUrl, int limit) {
        List<Item> out = new ArrayList<>();
        if (xml == null || xml.isEmpty()) return out;
        Set<String> seen = new HashSet<>();
        Matcher m = RSS_ITEM.matcher(xml);
        boolean any = false;
        while (m.find() && out.size() < limit) {
            any = true;
            addItem(out, seen, rssItem(m.group(1), baseUrl));
        }
        if (!any) {
            m = ATOM_ENTRY.matcher(xml);
            while (m.find() && out.size() < limit) addItem(out, seen, atomEntry(m.group(1), baseUrl));
        }
        return out;
    }

    private static void addItem(List<Item> out, Set<String> seen, Item item) {
        if (item == null) return;
        if (!item.link.isEmpty() && !seen.add(item.link)) return;
        out.add(item);
    }

    private static Item rssItem(String block, String baseUrl) {
        String title = firstTag(block, "title");
        String link = firstTag(block, "link");
        if (link.isEmpty() || !looksAbsolute(link)) {
            // Atom-style <link href="..."/> or a guid holding the permalink.
            String href = firstAttr(block, "link", "href");
            if (!href.isEmpty()) link = href;
        }
        if (link.isEmpty() || !looksAbsolute(link)) {
            String guid = firstTag(block, "guid");
            if (guid.startsWith("http://") || guid.startsWith("https://")) link = guid;
        }
        link = resolve(baseUrl, link);
        String image = feedImage(block, baseUrl);
        String date = firstTag(block, "pubDate", "published", "updated", "dc:date", "date");
        String sub = meta(0, yearFromDate(date), hostOf(link).isEmpty() ? hostOf(baseUrl) : hostOf(link));
        if (title.isEmpty()) title = link.isEmpty() ? "" : hostOf(link);
        if (title.isEmpty()) return null;
        if (link.isEmpty()) link = baseUrl;
        return new Item(title, sub, image, link, image.isEmpty() ? IMAGE_NONE : IMAGE_WIDE, false);
    }

    private static Item atomEntry(String block, String baseUrl) {
        String title = firstTag(block, "title");
        String link = firstAttr(block, "link", "href");
        if (link.isEmpty()) link = firstTag(block, "link");
        link = resolve(baseUrl, link);
        String image = feedImage(block, baseUrl);
        String date = firstTag(block, "published", "updated", "dc:date", "date");
        String sub = meta(0, yearFromDate(date), hostOf(link).isEmpty() ? hostOf(baseUrl) : hostOf(link));
        if (title.isEmpty()) title = link.isEmpty() ? "" : hostOf(link);
        if (title.isEmpty()) return null;
        if (link.isEmpty()) link = baseUrl;
        return new Item(title, sub, image, link, image.isEmpty() ? IMAGE_NONE : IMAGE_WIDE, false);
    }

    private static String feedImage(String block, String baseUrl) {
        String[] patterns = {
                "<enclosure\\b[^>]*\\burl\\s*=\\s*[\"']([^\"']+)[\"']",
                "<media:content\\b[^>]*\\burl\\s*=\\s*[\"']([^\"']+)[\"']",
                "<media:thumbnail\\b[^>]*\\burl\\s*=\\s*[\"']([^\"']+)[\"']",
                "<itunes:image\\b[^>]*\\bhref\\s*=\\s*[\"']([^\"']+)[\"']",
                "<img\\b[^>]*\\bsrc\\s*=\\s*[\"']([^\"']+)[\"']",
                "<image>\\s*<url>([^<]+)</url>"
        };
        for (String p : patterns) {
            try {
                Matcher m = Pattern.compile(p, Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(block);
                if (m.find()) {
                    String url = unescape(m.group(1)).trim();
                    if (!url.isEmpty()) return resolve(baseUrl, url);
                }
            } catch (Exception ignored) {
                // try the next pattern
            }
        }
        return "";
    }

    /** Inner text of the first matching tag in a block, CDATA and inline HTML removed. */
    private static String firstTag(String block, String... names) {
        for (String name : names) {
            Matcher m = Pattern.compile("<" + name + "\\b[^>]*>(.*?)</" + name + ">",
                    Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(block);
            if (m.find()) {
                String v = cleanText(m.group(1));
                if (!v.isEmpty()) return v;
            }
        }
        return "";
    }

    /** Value of an attribute (e.g. href on Atom's self-closing link) on the first matching tag. */
    private static String firstAttr(String block, String tag, String attr) {
        Matcher m = Pattern.compile("<" + tag + "\\b[^>]*\\b" + attr + "\\s*=\\s*[\"']([^\"']+)[\"']",
                Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(block);
        if (m.find()) return unescape(m.group(1)).trim();
        return "";
    }

    private static String cleanText(String raw) {
        if (raw == null) return "";
        String s = raw;
        Matcher cdata = CDATA.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (cdata.find()) {
            cdata.appendReplacement(sb, Matcher.quoteReplacement(cdata.group(1)));
        }
        cdata.appendTail(sb);
        s = HTML_TAG.matcher(sb.toString()).replaceAll("");
        // Entities may spell a tag (&lt;b&gt;): unescape, then strip whatever markup they spelled.
        s = unescape(s);
        s = HTML_TAG.matcher(s).replaceAll("");
        return s.trim();
    }

    static String unescape(String s) {
        if (s == null) return "";
        String out = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&");
        Matcher m = NUMERIC_ENTITY.matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String n = m.group(1);
            try {
                int cp = n.startsWith("x") || n.startsWith("X") ? Integer.parseInt(n.substring(1), 16) : Integer.parseInt(n);
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            } catch (Exception ignored) {
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    // ---- JSON feed ---------------------------------------------------------------------------------

    /** Parses a JSON feed: a top-level array, or an object wrapping one (items/results/data/movies/...). */
    static List<Item> parseJson(String json, String baseUrl, int limit) {
        List<Item> out = new ArrayList<>();
        if (json == null) return out;
        try {
            String s = json.trim();
            JSONArray arr = null;
            if (s.startsWith("[")) {
                arr = new JSONArray(s);
            } else if (s.startsWith("{")) {
                JSONObject root = new JSONObject(s);
                arr = findArray(root, 0);
                if (arr == null) {
                    Item single = jsonItem(root, baseUrl);
                    if (single != null) out.add(single);
                    return out;
                }
            }
            if (arr == null) return out;
            Set<String> seen = new HashSet<>();
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Item item = jsonItem(o, baseUrl);
                if (item == null) continue;
                if (!item.link.isEmpty() && !seen.add(item.link)) continue;
                out.add(item);
            }
        } catch (Exception ignored) {
            // A malformed response: the row shows its empty or link card instead.
        }
        return out;
    }

    private static JSONArray findArray(JSONObject obj, int depth) {
        if (obj == null || depth > 2) return null;
        for (String key : new String[]{"items", "results", "movies", "videos", "posts", "entries", "list",
                "content", "records", "data"}) {
            JSONArray a = obj.optJSONArray(key);
            if (a != null && a.length() > 0) return a;
        }
        for (String key : new String[]{"data", "feed", "response", "result", "payload"}) {
            JSONObject inner = obj.optJSONObject(key);
            if (inner != null) {
                JSONArray a = findArray(inner, depth + 1);
                if (a != null) return a;
            }
        }
        // Unknown wrapper: take the first non-empty array value.
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            Object v = obj.opt(keys.next());
            if (v instanceof JSONArray && ((JSONArray) v).length() > 0) return (JSONArray) v;
        }
        return null;
    }

    private static Item jsonItem(JSONObject o, String baseUrl) {
        String title = firstString(o, "title", "name", "original_title", "originalTitle", "movie_name", "movieName",
                "headline", "label", "full_name");
        String link = firstString(o, "link", "url", "href", "permalink", "web_url", "webUrl", "watch_url",
                "watchUrl", "deep_link", "deepLink", "player_url", "playerUrl", "page_url", "page");
        String image = firstString(o, "image", "imageUrl", "image_url", "poster", "posterUrl", "poster_url",
                "posterPath", "poster_path", "thumbnail", "thumbnailUrl", "thumbnail_url", "thumb", "thumbUrl",
                "cover", "cover_url", "coverUrl", "backdrop_path", "backdrop");
        if (!link.isEmpty()) link = resolve(baseUrl, link);
        if (!image.isEmpty()) image = resolve(baseUrl, image);
        if (title.isEmpty()) title = link.isEmpty() ? "" : hostOf(link);
        if (title.isEmpty()) return null;
        if (link.isEmpty()) link = baseUrl;
        int year = intValue(o, "year", "release_year", "releaseYear", "year_released");
        if (year <= 0) year = yearFromDate(firstString(o, "release_date", "releaseDate", "date", "published",
                "published_at", "created_at", "pubDate"));
        double rating = doubleValue(o, "rating", "vote_average", "voteAverage", "imdb_rating", "score");
        String sub = meta(rating, year, hostOf(link));
        return new Item(title, sub, image, link, image.isEmpty() ? IMAGE_NONE : IMAGE_WIDE, false);
    }

    private static String firstString(JSONObject o, String... keys) {
        for (String key : keys) {
            if (!o.has(key) || o.isNull(key)) continue;
            String s = str(o.opt(key));
            if (!s.isEmpty()) return s;
        }
        return "";
    }

    private static String str(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof String) return ((String) v).trim();
        if (v instanceof Number) return v.toString();
        if (v instanceof JSONObject) {
            JSONObject jo = (JSONObject) v;
            for (String k : new String[]{"rendered", "text", "url", "src", "href", "name"}) {
                String s = str(jo.opt(k));
                if (!s.isEmpty()) return s;
            }
        }
        return "";
    }

    private static int intValue(JSONObject o, String... keys) {
        for (String key : keys) {
            if (!o.has(key) || o.isNull(key)) continue;
            Object v = o.opt(key);
            if (v instanceof Number) return ((Number) v).intValue();
            if (v instanceof String) {
                Matcher m = Pattern.compile("\\d{4}").matcher((String) v);
                if (m.find()) {
                    try {
                        return Integer.parseInt(m.group());
                    } catch (Exception ignored) {
                        // keep looking
                    }
                }
            }
        }
        return 0;
    }

    private static double doubleValue(JSONObject o, String... keys) {
        for (String key : keys) {
            if (!o.has(key) || o.isNull(key)) continue;
            Object v = o.opt(key);
            if (v instanceof Number) return ((Number) v).doubleValue();
            if (v instanceof String) {
                try {
                    return Double.parseDouble(((String) v).trim());
                } catch (Exception ignored) {
                    // keep looking
                }
            }
        }
        return 0;
    }

    // ---- small helpers -----------------------------------------------------------------------------

    private static boolean looksAbsolute(String s) {
        return s != null && s.matches("(?i)^https?://.*");
    }

    /** Resolves a relative link or image path against the feed's URL. */
    static String resolve(String baseUrl, String ref) {
        if (ref == null) return "";
        String r = ref.trim();
        if (r.isEmpty()) return "";
        if (r.startsWith("//")) {
            String scheme = "https";
            try {
                String s = new URI(baseUrl).getScheme();
                if (s != null && !s.isEmpty()) scheme = s;
            } catch (Exception ignored) {
                // https
            }
            return scheme + ":" + r;
        }
        if (r.matches("(?i)^[a-z][a-z0-9+.-]*:.*")) return r;
        try {
            return new URI(baseUrl).resolve(r).toString();
        } catch (Exception e) {
            return r;
        }
    }

    /** The line under a feed card: "★ ۷٫۸ · ۲۰۲۶" when rated, the year, else the site's host. */
    static String meta(double rating, int year, String fallback) {
        String y = year > 0 ? faDigits(Integer.toString(year)) : "";
        if (rating > 0) {
            String r = faDigits(String.format(Locale.US, "%.1f", rating).replace('.', '٫'));
            return "★ " + r + (y.isEmpty() ? "" : " · " + y);
        }
        return y.isEmpty() ? (fallback == null ? "" : fallback) : y;
    }

    /** The year of a feed date (RFC 1123, ISO 8601 or any text carrying a 19xx/20xx year). */
    static int yearFromDate(String s) {
        if (s == null) return 0;
        String t = s.trim();
        if (t.isEmpty()) return 0;
        try {
            return ZonedDateTime.parse(t, DateTimeFormatter.RFC_1123_DATE_TIME).getYear();
        } catch (Exception ignored) {
            // try the next format
        }
        try {
            return OffsetDateTime.parse(t).getYear();
        } catch (Exception ignored) {
            // try the next format
        }
        try {
            return Instant.parse(t).atZone(ZoneOffset.UTC).getYear();
        } catch (Exception ignored) {
            // try the next format
        }
        try {
            return LocalDate.parse(t.length() > 10 ? t.substring(0, 10) : t).getYear();
        } catch (Exception ignored) {
            // try the next format
        }
        Matcher m = Pattern.compile("\\b(19|20)\\d{2}\\b").matcher(t);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group());
            } catch (Exception ignored) {
                // no year
            }
        }
        return 0;
    }

    private static String faDigits(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            out.append(ch >= '0' && ch <= '9' ? (char) ('۰' + (ch - '0')) : ch);
        }
        return out.toString();
    }
}
