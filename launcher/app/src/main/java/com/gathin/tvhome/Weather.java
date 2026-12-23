package com.gathin.tvhome;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** MET Norway (api.met.no) forecast and Open-Meteo city lookup: no API key needed. */
final class Weather {

    private static final String UA = "CleanYourTV/3.8 (personal launcher)";

    static final class Place {
        final String name, label;
        final double lat, lon;

        Place(String name, String label, double lat, double lon) {
            this.name = name;
            this.label = label;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private Weather() {
    }

    static String endpoint(double lat, double lon) {
        return String.format(Locale.US,
                "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=%.4f&lon=%.4f", lat, lon);
    }

    /** Blocking fetch: call off the main thread. */
    static String fetch(String place, double lat, double lon) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(endpoint(lat, lon)).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", UA);
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null && body.length() < 16384) body.append(line).append('\n');
            }
            JSONObject data = new JSONObject(body.toString())
                    .getJSONObject("properties")
                    .getJSONArray("timeseries")
                    .getJSONObject(0)
                    .getJSONObject("data");
            double temp = data.getJSONObject("instant").getJSONObject("details").getDouble("air_temperature");
            JSONObject period = data.optJSONObject("next_1_hours");
            if (period == null) period = data.optJSONObject("next_6_hours");
            if (period == null) period = data.optJSONObject("next_12_hours");
            JSONObject summary = period != null ? period.optJSONObject("summary") : null;
            String symbol = summary != null ? summary.optString("symbol_code", "") : "";
            return line(place, temp, symbol);
        } catch (JSONException e) {
            throw new IOException(e);
        } finally {
            c.disconnect();
        }
    }

    /** Blocking city lookup for the wallpaper/weather settings screen: call off the main thread. */
    static List<Place> search(String query) throws IOException {
        List<Place> out = new ArrayList<>();
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return out;
        String url = "https://geocoding-api.open-meteo.com/v1/search?name="
                + URLEncoder.encode(q, "UTF-8") + "&count=8&language=fa&format=json";
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", UA);
        try {
            if (c.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new IOException("HTTP " + c.getResponseCode());
            }
            StringBuilder body = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null && body.length() < 65536) body.append(line).append('\n');
            }
            String json = body.toString();
            List<Place> found = parsePlaces(json);
            // The default city is not in Open-Meteo's list for its own name; keep it selectable.
            if (isDefaultCityQuery(q)) {
                Place fallback = new Place(CustomizePrefs.DEFAULT_WEATHER_PLACE,
                        placeLabel(CustomizePrefs.DEFAULT_WEATHER_PLACE, "استان تهران", "ایران"),
                        CustomizePrefs.DEFAULT_WEATHER_LAT, CustomizePrefs.DEFAULT_WEATHER_LON);
                boolean present = false;
                for (Place p : found) {
                    if (p.name.equals(fallback.name)) { present = true; break; }
                }
                if (!present) found.add(0, fallback);
            }
            return found;
        } finally {
            c.disconnect();
        }
    }

    static boolean isDefaultCityQuery(String query) {
        String q = query == null ? "" : query.trim().replace('ي', 'ی').replace('ك', 'ک');
        return q.equalsIgnoreCase("Pardis") || q.equals("پردیس");
    }

    static List<Place> parsePlaces(String json) {
        List<Place> out = new ArrayList<>();
        try {
            org.json.JSONArray results = new JSONObject(json).optJSONArray("results");
            if (results == null) return out;
            for (int i = 0; i < results.length(); i++) {
                JSONObject o = results.optJSONObject(i);
                if (o == null) continue;
                String name = o.optString("name", "").trim();
                double lat = o.optDouble("latitude", Double.NaN);
                double lon = o.optDouble("longitude", Double.NaN);
                if (name.isEmpty() || Double.isNaN(lat) || Double.isNaN(lon)) continue;
                String admin = o.optString("admin1", "");
                String country = o.optString("country", "");
                out.add(new Place(name, placeLabel(name, admin, country), lat, lon));
            }
        } catch (Exception ignored) {
            // Unreadable response: the settings screen says the city was not found.
        }
        return out;
    }

    /** e.g. "تهران، استان تهران، ایران". */
    static String placeLabel(String name, String admin1, String country) {
        StringBuilder sb = new StringBuilder(name == null ? "" : name.trim());
        appendPart(sb, admin1, name);
        appendPart(sb, country, name);
        return sb.toString();
    }

    private static void appendPart(StringBuilder sb, String part, String first) {
        String p = part == null ? "" : part.trim();
        if (p.isEmpty() || p.equals(first) || sb.toString().endsWith("، " + p)) return;
        if (sb.length() > 0) sb.append("، ");
        sb.append(p);
    }

    /** e.g. "پردیس ۸° · نیمه‌ابری". */
    static String line(String place, double tempC, String symbol) {
        return place + " " + Shamsi.fa(Math.round(tempC)) + "° · " + describe(symbol);
    }

    /** MET Norway symbol_code (e.g. "clearsky_night", "lightrainshowers_day") as Persian. */
    static String describe(String symbol) {
        if (symbol == null) return "نامعلوم";
        String s = symbol.toLowerCase(Locale.ROOT);
        if (s.contains("thunder")) return "رعدوبرق";
        if (s.contains("sleet")) return "باران و برف";
        if (s.contains("snow")) {
            if (s.contains("heavy")) return "برف سنگین";
            if (s.contains("light")) return "برف ملایم";
            if (s.contains("showers")) return "رگبار برف";
            return "برفی";
        }
        if (s.contains("rain")) {
            if (s.contains("heavy")) return "باران شدید";
            if (s.contains("showers")) return "رگبار باران";
            if (s.contains("light")) return "باران ملایم";
            return "بارانی";
        }
        if (s.startsWith("clearsky")) return "صاف";
        if (s.startsWith("fair")) return "عمدتاً صاف";
        if (s.startsWith("partlycloudy")) return "نیمه‌ابری";
        if (s.equals("cloudy")) return "ابری";
        if (s.contains("fog")) return "مه‌آلود";
        return "نامعلوم";
    }
}
