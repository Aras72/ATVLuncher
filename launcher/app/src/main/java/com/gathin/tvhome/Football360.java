package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Football 360's live/upcoming TV listings (the same public endpoint its Android TV app uses), shown on Home. */
final class Football360 {
    static final ZoneId IRAN = ZoneId.of("Asia/Tehran");
    private static final String API =
            "https://football360.ir/api/cms/v2/sections/live_streamgame/posts/?offset=0&limit=50";

    static final class Match {
        final String title;
        final String deepLink;
        final long startMs;
        final boolean live;

        Match(String title, String deepLink, long startMs, boolean live) {
            this.title = title;
            this.deepLink = deepLink;
            this.startMs = startMs;
            this.live = live;
        }
    }

    private Football360() {
    }

    /** Live matches plus today's (Tehran) scheduled ones, live first and then by start time. Blocking: call off UI. */
    static List<Match> fetchToday() throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("Accept", "application/json; version=1.0");
        c.setRequestProperty("User-Agent", "Football360-Launcher/1.0");
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + c.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n, total = 0;
                while ((n = in.read(buf)) > 0 && total < 262144) {
                    out.write(buf, 0, n);
                    total += n;
                }
            }
            JSONObject root = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            return parse(root, LocalDate.now(IRAN));
        } catch (JSONException e) {
            throw new IOException(e);
        } finally {
            c.disconnect();
        }
    }

    static List<Match> parse(JSONObject root, LocalDate today) {
        List<Match> out = new ArrayList<>();
        JSONArray data = root.optJSONArray("data");
        if (data == null) return out;
        for (int i = 0; i < data.length(); i++) {
            JSONObject o = data.optJSONObject(i);
            if (o == null) continue;
            JSONObject ld = o.optJSONObject("live_detail");
            boolean live = ld != null && ld.optBoolean("is_live_now", false);
            long startMs = ld != null ? ld.optLong("start_time", 0L) * 1000L : 0L;
            LocalDate day = startMs > 0 ? Instant.ofEpochMilli(startMs).atZone(IRAN).toLocalDate() : null;
            if (!live && (day == null || !day.equals(today))) continue;
            String deep = o.optString("deep_link", "");
            if (deep.isEmpty()) {
                String id = o.optString("id", "");
                if (id.isEmpty()) continue;
                deep = "football360://videoplayer?videoId=" + id + "&isVideoStream=true";
            }
            String title = "";
            if (ld != null) {
                JSONObject match = ld.optJSONObject("match");
                if (match != null) {
                    JSONObject home = match.optJSONObject("home_team"), away = match.optJSONObject("away_team");
                    String ht = home != null ? home.optString("title", "") : "";
                    String at = away != null ? away.optString("title", "") : "";
                    if (!ht.isEmpty() && !at.isEmpty()) title = ht + " - " + at;
                }
                if (title.isEmpty()) title = ld.optString("title", "");
            }
            if (title.isEmpty()) title = o.optString("title", "");
            out.add(new Match(title, deep, startMs, live));
        }
        out.sort((a, b) -> {
            if (a.live != b.live) return a.live ? -1 : 1;
            return Long.compare(a.startMs, b.startMs);
        });
        return out;
    }

    /** Iranian local time as Persian digits, e.g. "۱۶:۲۰". */
    static String timeText(Match m) {
        if (m.startMs <= 0) return "";
        LocalTime t = Instant.ofEpochMilli(m.startMs).atZone(IRAN).toLocalTime();
        return fa2(t.getHour()) + ":" + fa2(t.getMinute());
    }

    private static String fa2(int n) {
        return (n < 10 ? "۰" : "") + Shamsi.fa(n);
    }
}
