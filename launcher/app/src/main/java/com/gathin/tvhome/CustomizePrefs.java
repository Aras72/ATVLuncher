package com.gathin.tvhome;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Settings of the photo wallpaper/screensaver and the shelf rows, edited in CustomizeActivity. */
final class CustomizePrefs {
    static final String NAME = "home_customize";
    static final String ROW_TV = "tv";
    static final String ROW_PHONE = "phone";
    static final String ROW_MOVIES = "movies";
    static final String ROW_MATCHES = "matches";
    static final String ROW_YOUTUBE = "youtube";
    static final String[] ALL_ROWS = {ROW_TV, ROW_PHONE, ROW_MOVIES, ROW_MATCHES, ROW_YOUTUBE};
    static final String[] DEFAULT_CHANNELS = {"kouman", "filmbaz", "ehsanmansoori", "ofartdellarte", "vigiatonet"};
    static final String DEFAULT_FOLDER = "Pictures/";
    static final String DEFAULT_WEATHER_PLACE = "پردیس";
    static final float DEFAULT_WEATHER_LAT = 35.744f;
    static final float DEFAULT_WEATHER_LON = 51.874f;

    private static final String REVISION = "revision";
    private static final String WALLPAPER_ON = "wallpaper_on";
    private static final String FOLDER = "folder";
    private static final String INTERVAL = "interval_sec";
    private static final String DIM = "dim_percent";
    private static final String SAVER_ON = "saver_on";
    private static final String SAVER_MIN = "saver_min";
    private static final String ORDER = "row_order";
    private static final String VISIBLE = "row_visible3";
    private static final String YT_CHANNELS = "youtube_channels";
    private static final String TV_ORDER = "tv_app_order";
    private static final String PHONE_ORDER = "phone_app_order";
    private static final String WEATHER_PLACE = "weather_place";
    private static final String WEATHER_LAT = "weather_lat";
    private static final String WEATHER_LON = "weather_lon";
    private static final String MOVIES_SOURCE = "movies_source";
    private static final String MATCHES_SOURCE = "matches_source";

    private CustomizePrefs() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static int revision(Context c) {
        return prefs(c).getInt(REVISION, 0);
    }

    static void bump(SharedPreferences.Editor e, Context c) {
        e.putInt(REVISION, revision(c) + 1);
    }

    /**
     * Marks the settings as changed without touching a value, so Home rebuilds (recreate()) on its next resume.
     * Used when the photo permission is granted: PhotoWallpaper could not see any photo before that.
     */
    static void touch(Context c) {
        prefs(c).edit().putInt(REVISION, revision(c) + 1).apply();
    }

    static boolean wallpaperOn(Context c) {
        return prefs(c).getBoolean(WALLPAPER_ON, true);
    }

    static String folder(Context c) {
        return normalizeFolder(prefs(c).getString(FOLDER, DEFAULT_FOLDER));
    }

    /** Shared-storage folder for wallpaper photos, normalized like MediaStore's "Pictures/Walls/". */
    static String normalizeFolder(String raw) {
        if (raw == null) return DEFAULT_FOLDER;
        String s = raw.trim().replace('\\', '/');
        while (s.length() > 1 && (s.startsWith("\"") || s.startsWith("'"))) s = s.substring(1);
        while (s.length() > 1 && (s.endsWith("\"") || s.endsWith("'"))) s = s.substring(0, s.length() - 1);
        while (s.contains("//")) s = s.replace("//", "/");
        String lower = s.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("file:")) {
            // A file:// link pasted from a file manager, e.g. file:///storage/emulated/0/MyPhotos.
            s = s.substring(5).replaceFirst("^/+", "/");
            lower = s.toLowerCase(java.util.Locale.ROOT);
        }
        for (String prefix : new String[]{"/storage/emulated/0/", "storage/emulated/0/", "/sdcard/", "sdcard/"}) {
            if (lower.startsWith(prefix)) {
                s = s.substring(prefix.length());
                break;
            }
        }
        // Relative segments only: drop empty pieces and "." / ".." so the folder stays inside shared storage.
        StringBuilder sb = new StringBuilder();
        for (String part : s.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) continue;
            if (sb.length() > 0) sb.append('/');
            sb.append(part);
        }
        s = sb.toString();
        if (s.isEmpty()) return DEFAULT_FOLDER;
        return s + "/";
    }

    static int intervalSec(Context c) {
        return Math.max(5, prefs(c).getInt(INTERVAL, 30));
    }

    /** 0 (bright) to 65 (dark); the photo is drawn at 1 - dim/100 opacity over black. */
    static int dimPercent(Context c) {
        return prefs(c).getInt(DIM, 35);
    }

    static boolean saverOn(Context c) {
        return prefs(c).getBoolean(SAVER_ON, true);
    }

    static int saverMinutes(Context c) {
        return Math.max(1, prefs(c).getInt(SAVER_MIN, 5));
    }

    static List<String> rowOrder(Context c) {
        return fixRowOrder(parse(prefs(c).getString(ORDER, ""), true));
    }

    /** Adds rows missing from an old saved order; IMDb movies joins above Football 360. */
    static List<String> fixRowOrder(List<String> order) {
        List<String> out = new ArrayList<>(order);
        boolean hadMovies = out.contains(ROW_MOVIES);
        for (String id : ALL_ROWS) if (!out.contains(id)) out.add(id);
        if (!hadMovies) {
            out.remove(ROW_MOVIES);
            int at = out.indexOf(ROW_MATCHES);
            out.add(at >= 0 ? at : out.size(), ROW_MOVIES);
        }
        return out;
    }

    static boolean rowVisible(Context c, String id) {
        if (!prefs(c).contains(VISIBLE)) return true;
        List<String> visible = parse(prefs(c).getString(VISIBLE, ""), false);
        return visible.contains(id);
    }

    static String rowName(String id) {
        if (ROW_PHONE.equals(id)) return "Phone Apps";
        if (ROW_MOVIES.equals(id)) return "IMDb Movies";
        if (ROW_MATCHES.equals(id)) return "Football 360";
        if (ROW_YOUTUBE.equals(id)) return "YouTube";
        return "TV Apps";
    }

    /** Configured YouTube handles or channel IDs ("kouman", "UC..."). */
    static List<String> youtubeChannels(Context c) {
        String csv = prefs(c).getString(YT_CHANNELS, null);
        if (csv == null) {
            List<String> out = new ArrayList<>();
            for (String s : DEFAULT_CHANNELS) out.add(s);
            return out;
        }
        List<String> out = new ArrayList<>();
        for (String s : csv.split(",")) {
            String n = normalizeChannel(s);
            if (!n.isEmpty() && !containsIgnoreCase(out, n)) out.add(n);
        }
        return out;
    }

    /** Accepts "@handle", a channel URL, or a UC... channel id; returns what to store. */
    static String normalizeChannel(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        int q = s.indexOf('?');
        if (q >= 0) s = s.substring(0, q);
        int hash = s.indexOf('#');
        if (hash >= 0) s = s.substring(0, hash);
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        java.util.regex.Matcher id = java.util.regex.Pattern.compile("channel/(UC[A-Za-z0-9_-]{22})").matcher(s);
        if (id.find()) return id.group(1);
        if (s.matches("UC[A-Za-z0-9_-]{22}")) return s;
        java.util.regex.Matcher at = java.util.regex.Pattern.compile("@([A-Za-z0-9._-]+)").matcher(s);
        if (at.find()) return at.group(1);
        int slash = s.lastIndexOf('/');
        if (slash >= 0) s = s.substring(slash + 1);
        return s.startsWith("@") ? s.substring(1) : s;
    }

    private static boolean containsIgnoreCase(List<String> list, String value) {
        for (String s : list) if (s.equalsIgnoreCase(value)) return true;
        return false;
    }

    static void addYoutubeChannel(Context c, String raw) {
        String n = normalizeChannel(raw);
        if (n.isEmpty()) return;
        List<String> list = youtubeChannels(c);
        if (containsIgnoreCase(list, n)) return;
        list.add(n);
        setYoutubeChannels(c, list);
    }

    static void removeYoutubeChannel(Context c, String channel) {
        List<String> list = youtubeChannels(c);
        List<String> out = new ArrayList<>();
        for (String s : list) if (!s.equalsIgnoreCase(channel)) out.add(s);
        if (out.size() != list.size()) setYoutubeChannels(c, out);
    }

    static void setYoutubeChannels(Context c, List<String> list) {
        SharedPreferences.Editor e = prefs(c).edit().putString(YT_CHANNELS, join(list));
        bump(e, c);
        e.apply();
    }

    /** Parses a saved comma list; the old "apps" row becomes the separate TV and phone app grids. */
    private static List<String> parse(String csv, boolean useDefault) {
        List<String> out = new ArrayList<>();
        if (csv != null && !csv.isEmpty()) {
            for (String s : csv.split(",")) {
                if (s.equals("apps")) {
                    if (!out.contains(ROW_TV)) out.add(ROW_TV);
                    if (!out.contains(ROW_PHONE)) out.add(ROW_PHONE);
                } else if (!s.isEmpty() && !out.contains(s)) {
                    out.add(s);
                }
            }
        } else if (useDefault) {
            for (String s : ALL_ROWS) out.add(s);
        }
        return out;
    }

    static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String s : list) {
            if (sb.length() > 0) sb.append(',');
            sb.append(s);
        }
        return sb.toString();
    }

    static void setOrder(Context c, List<String> order) {
        SharedPreferences.Editor e = prefs(c).edit().putString(ORDER, join(order));
        bump(e, c);
        e.apply();
    }

    /** Saved TV app order (component keys); empty means alphabetical. */
    static List<String> tvAppOrder(Context c) {
        return parse(prefs(c).getString(TV_ORDER, ""), false);
    }

    static void setTvAppOrder(Context c, List<String> order) {
        SharedPreferences.Editor e = prefs(c).edit().putString(TV_ORDER, join(order));
        e.apply();
    }

    /** Saved phone app order (component keys); empty means alphabetical. */
    static List<String> phoneAppOrder(Context c) {
        return parse(prefs(c).getString(PHONE_ORDER, ""), false);
    }

    static void setPhoneAppOrder(Context c, List<String> order) {
        SharedPreferences.Editor e = prefs(c).edit().putString(PHONE_ORDER, join(order));
        e.apply();
    }

    static void setWallpaperOn(Context c, boolean on) {
        SharedPreferences.Editor e = prefs(c).edit().putBoolean(WALLPAPER_ON, on);
        bump(e, c);
        e.apply();
    }

    static void setFolder(Context c, String folder) {
        SharedPreferences.Editor e = prefs(c).edit().putString(FOLDER, normalizeFolder(folder));
        bump(e, c);
        e.apply();
    }

    static String weatherPlace(Context c) {
        String s = prefs(c).getString(WEATHER_PLACE, "");
        return s.isEmpty() ? DEFAULT_WEATHER_PLACE : s;
    }

    static float weatherLat(Context c) {
        return prefs(c).getFloat(WEATHER_LAT, DEFAULT_WEATHER_LAT);
    }

    static float weatherLon(Context c) {
        return prefs(c).getFloat(WEATHER_LON, DEFAULT_WEATHER_LON);
    }

    static void setWeatherCity(Context c, String place, double lat, double lon) {
        SharedPreferences.Editor e = prefs(c).edit()
                .putString(WEATHER_PLACE, place == null ? "" : place)
                .putFloat(WEATHER_LAT, (float) lat)
                .putFloat(WEATHER_LON, (float) lon);
        bump(e, c);
        e.apply();
    }

    static void setIntervalSec(Context c, int sec) {
        SharedPreferences.Editor e = prefs(c).edit().putInt(INTERVAL, sec);
        bump(e, c);
        e.apply();
    }

    static void setDimPercent(Context c, int dim) {
        SharedPreferences.Editor e = prefs(c).edit().putInt(DIM, dim);
        bump(e, c);
        e.apply();
    }

    static void setSaverOn(Context c, boolean on) {
        SharedPreferences.Editor e = prefs(c).edit().putBoolean(SAVER_ON, on);
        bump(e, c);
        e.apply();
    }

    static void setSaverMinutes(Context c, int min) {
        SharedPreferences.Editor e = prefs(c).edit().putInt(SAVER_MIN, min);
        bump(e, c);
        e.apply();
    }

    static void setVisible(Context c, String id, boolean on) {
        List<String> visible = new ArrayList<>();
        for (String s : ALL_ROWS) if ((s.equals(id) ? on : rowVisible(c, s))) visible.add(s);
        SharedPreferences.Editor e = prefs(c).edit().putString(VISIBLE, join(visible));
        bump(e, c);
        e.apply();
    }

    /**
     * Custom source link of the Movies row (RSS/Atom feed, JSON feed or a website); empty means the built-in
     * IMDb source. Read by Shelves on every fetch, so a change takes effect at the next Home rebuild.
     */
    static String moviesSource(Context c) {
        return prefs(c).getString(MOVIES_SOURCE, "");
    }

    /** Saves the Movies source link; empty (or null) restores the built-in IMDb default. */
    static void setMoviesSource(Context c, String url) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (url == null || url.trim().isEmpty()) e.remove(MOVIES_SOURCE);
        else e.putString(MOVIES_SOURCE, url.trim());
        bump(e, c);
        e.apply();
    }

    /** Custom source link of the Football 360 row; empty means the built-in Football 360 source. */
    static String matchesSource(Context c) {
        return prefs(c).getString(MATCHES_SOURCE, "");
    }

    /** Saves the Football 360 source link; empty (or null) restores the built-in Football 360 default. */
    static void setMatchesSource(Context c, String url) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (url == null || url.trim().isEmpty()) e.remove(MATCHES_SOURCE);
        else e.putString(MATCHES_SOURCE, url.trim());
        bump(e, c);
        e.apply();
    }

    /** The display name under a source row: "IMDb (default)" / "Football 360 (default)", else the link itself. */
    static String sourceValue(String saved, String defaultLabel) {
        if (saved == null || saved.trim().isEmpty()) return defaultLabel + " (default)";
        String s = saved.trim();
        s = s.replaceFirst("(?i)^https?://", "");
        if (s.length() > 34) s = s.substring(0, 31) + "…";
        return s;
    }
}
