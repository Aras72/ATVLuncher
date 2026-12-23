package com.gathin.tvhome;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** MET Norway (api.met.no) forecast for Pardis: no API key, and reachable from Iran without a proxy. */
final class Weather {

    /** Pardis, Tehran: 35.744 N, 51.874 E. */
    private static final String ENDPOINT =
            "https://api.met.no/weatherapi/locationforecast/2.0/compact?lat=35.744&lon=51.874";

    private Weather() {
    }

    /** Blocking fetch: call off the main thread. */
    static String fetch(String place) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(ENDPOINT).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(6000);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "CleanYourTV/3.8 (personal launcher)");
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
