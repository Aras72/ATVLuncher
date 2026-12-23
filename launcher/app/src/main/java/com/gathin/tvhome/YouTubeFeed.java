package com.gathin.tvhome;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Recent uploads of the configured YouTube channels through their public RSS feeds (no account needed). */
final class YouTubeFeed {
    static final class Video {
        final String id, title, channel, thumbUrl;
        final long publishedMs;

        Video(String id, String title, String channel, String thumbUrl, long publishedMs) {
            this.id = id;
            this.title = title;
            this.channel = channel;
            this.thumbUrl = thumbUrl;
            this.publishedMs = publishedMs;
        }
    }

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final String COOKIE = "CONSENT=YES+cb.20210328-17-p0.en+FX+123; SOCS=CAI";
    private static final int MAX_TOTAL = 18;
    private static final int MAX_PER_CHANNEL = 4;
    private static final Map<String, String> KNOWN_IDS = new HashMap<>();
    private static final Map<String, String> ID_CACHE = new ConcurrentHashMap<>();

    static {
        KNOWN_IDS.put("kouman", "UCa-ZgzdNQYDOet7t_yrcPHw");
        KNOWN_IDS.put("filmbaz", "UC-nMGguUrzd6pYfZ37zQgPw");
        KNOWN_IDS.put("ehsanmansoori", "UC48O1qqj9F1gYGvsjGvE2DA");
        KNOWN_IDS.put("ofartdellarte", "UCJOA6haX58IfEGwdGaSQ4Kg");
        KNOWN_IDS.put("vigiatonet", "UCJE75Eeu8GM_wdVnMD9syYA");
    }

    private YouTubeFeed() {
    }

    /** Blocking: resolves channels and downloads their RSS feeds; newest videos first, capped at 18. */
    static List<Video> fetch(List<String> channels) throws IOException {
        List<Video> out = new ArrayList<>();
        int ok = 0;
        IOException last = null;
        for (String ch : channels) {
            if (ch == null || ch.isEmpty()) continue;
            try {
                String id = resolveChannelId(ch);
                if (id == null) continue;
                String xml = httpGet("https://www.youtube.com/feeds/videos.xml?channel_id=" + id);
                List<Video> got = parseFeed(xml, ch, MAX_PER_CHANNEL);
                out.addAll(got);
                ok++;
            } catch (IOException e) {
                last = e;
            }
        }
        if (ok == 0 && !channels.isEmpty() && last != null) throw last;
        Collections.sort(out, (a, b) -> Long.compare(b.publishedMs, a.publishedMs));
        if (out.size() > MAX_TOTAL) out = new ArrayList<>(out.subList(0, MAX_TOTAL));
        return out;
    }

    static String resolveChannelId(String channel) throws IOException {
        String ch = channel.trim();
        if (ch.matches("UC[A-Za-z0-9_-]{22}")) return ch;
        String key = ch.toLowerCase(Locale.ROOT);
        String known = KNOWN_IDS.get(key);
        if (known != null) return known;
        String cached = ID_CACHE.get(key);
        if (cached != null) return cached;
        String page = httpGet("https://www.youtube.com/@" + ch);
        Matcher m = Pattern.compile("\"externalId\":\"(UC[A-Za-z0-9_-]{22})\"").matcher(page);
        if (!m.find()) m = Pattern.compile("channel/(UC[A-Za-z0-9_-]{22})").matcher(page);
        if (!m.find()) return null;
        String id = m.group(1);
        ID_CACHE.put(key, id);
        return id;
    }

    private static final Pattern ENTRY = Pattern.compile("<entry>(.*?)</entry>", Pattern.DOTALL);
    private static final Pattern VIDEO_ID = Pattern.compile("<yt:videoId>([^<]+)</yt:videoId>");
    private static final Pattern TITLE = Pattern.compile("<title>(.*?)</title>", Pattern.DOTALL);
    private static final Pattern PUBLISHED = Pattern.compile("<published>([^<]+)</published>");
    private static final Pattern THUMB = Pattern.compile("<media:thumbnail[^>]*url=\"([^\"]+)\"");

    /** Parses one channel's RSS feed. Package-visible for tests. */
    static List<Video> parseFeed(String xml, String channel, int limit) {
        List<Video> out = new ArrayList<>();
        Matcher entries = ENTRY.matcher(xml);
        while (entries.find() && out.size() < limit) {
            String e = entries.group(1);
            Matcher idm = VIDEO_ID.matcher(e);
            if (!idm.find()) continue;
            String id = idm.group(1).trim();
            Matcher tm = TITLE.matcher(e);
            String title = tm.find() ? unescape(tm.group(1)).trim() : id;
            long published = 0;
            Matcher pm = PUBLISHED.matcher(e);
            if (pm.find()) {
                try {
                    published = Instant.parse(pm.group(1).trim()).toEpochMilli();
                } catch (Exception ignored) {
                    // keep 0
                }
            }
            Matcher thumb = THUMB.matcher(e);
            String thumbUrl = thumb.find() ? unescape(thumb.group(1)) : "";
            if (thumbUrl.isEmpty()) thumbUrl = "https://i.ytimg.com/vi/" + id + "/mqdefault.jpg";
            out.add(new Video(id, title, channel, thumbUrl, published));
        }
        return out;
    }

    private static String unescape(String s) {
        String out = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&#39;", "'").replace("&amp;", "&");
        Matcher m = Pattern.compile("&#(x[0-9a-fA-F]+|[0-9]+);").matcher(out);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String n = m.group(1);
            try {
                int cp = n.startsWith("x") ? Integer.parseInt(n.substring(1), 16) : Integer.parseInt(n);
                m.appendReplacement(sb, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            } catch (Exception ignored) {
                m.appendReplacement(sb, Matcher.quoteReplacement(m.group(0)));
            }
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String httpGet(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9");
        c.setRequestProperty("Cookie", COOKIE);
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < 131072) {
                    out.write(buf, 0, n);
                    total += n;
                }
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            c.disconnect();
        }
    }

    /** Small thumbnail download (blocking: call off the UI thread); null on error. */
    static Bitmap fetchBitmap(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(6000);
            c.setReadTimeout(6000);
            c.setRequestProperty("User-Agent", UA);
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) return null;
            try (InputStream in = c.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
