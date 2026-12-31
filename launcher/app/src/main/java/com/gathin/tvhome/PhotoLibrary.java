package com.gathin.tvhome;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.widget.ImageView;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

/** Photos in shared storage: MediaStore merged with the folder itself, shuffled rotation deck, sampled bitmaps. */
final class PhotoLibrary {

    private PhotoLibrary() {
    }

    static String permission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean hasPermission(Context c) {
        return c.checkSelfPermission(permission()) == PackageManager.PERMISSION_GRANTED;
    }

    /** Relative folders (e.g. "Pictures/", "Pictures/Family/") that contain at least one image. */
    static List<String> folders(Context c) {
        TreeSet<String> set = new TreeSet<>();
        if (!hasPermission(c)) return new ArrayList<>();
        String col = Build.VERSION.SDK_INT >= 29 ? MediaStore.Images.Media.RELATIVE_PATH : null;
        if (col == null) {
            set.add(CustomizePrefs.DEFAULT_FOLDER);
            return new ArrayList<>(set);
        }
        try (Cursor cur = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                new String[]{col}, null, null, col + " ASC")) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    String path = cur.getString(0);
                    if (path != null && !path.isEmpty()) set.add(path.endsWith("/") ? path : path + "/");
                }
            }
        } catch (Exception ignored) {
            // No permission or no media provider: the settings screen shows the saved folder only.
        }
        List<String> out = new ArrayList<>(set);
        // "Pictures/" stays first when present, the rest alphabetical.
        Collections.sort(out, (a, b) -> {
            boolean pa = a.equals(CustomizePrefs.DEFAULT_FOLDER), pb = b.equals(CustomizePrefs.DEFAULT_FOLDER);
            return pa != pb ? (pa ? -1 : 1) : a.compareToIgnoreCase(b);
        });
        return out;
    }

    /** One photo of the folder: a stable deck key (normalized path) and the URI it is read from. */
    static final class Photo {
        final String key;
        final Uri uri;

        Photo(String key, Uri uri) {
            this.key = key;
            this.uri = uri;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Photo)) return false;
            Photo p = (Photo) o;
            return key.equals(p.key) && (uri == null ? p.uri == null : uri.equals(p.uri));
        }

        @Override
        public int hashCode() {
            return 31 * key.hashCode() + (uri == null ? 0 : uri.hashCode());
        }
    }

    /** Image URIs in the folder (subfolders included), ordered by their stable key. */
    static List<Uri> images(Context c, String folder) {
        List<Photo> list = photos(c, folder);
        List<Uri> out = new ArrayList<>(list.size());
        for (Photo p : list) out.add(p.uri);
        return out;
    }

    /**
     * Photos of the folder (subfolders included) as (stable key, URI) pairs sorted by key.
     *
     * <p>MediaStore only lists files the media scanner already indexed, and on Android TV that is often
     * just a small part of the copied photos. Walking the folder on shared storage finds the rest, so
     * both sources are merged and deduplicated by normalized path: an indexed photo is listed once
     * (its MediaStore URI) and an unindexed photo is never hidden.
     */
    static List<Photo> photos(Context c, String folder) {
        List<Photo> out = new ArrayList<>();
        if (!hasPermission(c)) return out;
        String dir = CustomizePrefs.normalizeFolder(folder);
        String dirKey = photoKey(dir);
        Map<String, Uri> indexed = new LinkedHashMap<>();
        if (Build.VERSION.SDK_INT >= 29) {
            String col = MediaStore.Images.Media.RELATIVE_PATH;
            try (Cursor cur = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID, col, MediaStore.Images.Media.DISPLAY_NAME},
                    null, null, null)) {
                if (cur != null) {
                    while (cur.moveToNext()) {
                        String path = cur.getString(1);
                        String name = cur.getString(2);
                        if (path == null || name == null || name.isEmpty()) continue;
                        String rel = photoKey(path.endsWith("/") ? path : path + "/");
                        if (!rel.startsWith(dirKey)) continue;
                        String key = photoKey(rel + name);
                        if (key.isEmpty()) continue;
                        indexed.put(key, ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cur.getLong(0)));
                    }
                }
            } catch (Exception ignored) {
                // Provider error: the folder scan below still gets the photos it can see.
            }
        }
        Map<String, Uri> local = new LinkedHashMap<>();
        File dirFile = new File(storageRoot(), dir);
        if (dirFile.isDirectory()) {
            List<File> files = new ArrayList<>();
            scanImages(dirFile, 0, files);
            for (File f : files) {
                String key = localKey(f);
                if (!key.isEmpty()) local.put(key, Uri.fromFile(f));
            }
        }
        for (Map.Entry<String, Uri> e : mergePhotos(indexed, local).entrySet()) {
            out.add(new Photo(e.getKey(), e.getValue()));
        }
        return out;
    }

    /**
     * Merges MediaStore's entries and the folder scan's entries into one map ordered by key: an
     * indexed photo keeps its MediaStore entry, an unindexed photo is added from the folder scan,
     * and the same file (same normalized path) is never listed twice.
     */
    static <T> TreeMap<String, T> mergePhotos(Map<String, T> indexed, Map<String, T> local) {
        TreeMap<String, T> merged = new TreeMap<>();
        if (indexed != null) {
            for (Map.Entry<String, T> e : indexed.entrySet()) {
                String k = photoKey(e.getKey());
                if (!k.isEmpty() && e.getValue() != null) merged.put(k, e.getValue());
            }
        }
        if (local != null) {
            for (Map.Entry<String, T> e : local.entrySet()) {
                String k = photoKey(e.getKey());
                if (k.isEmpty() || e.getValue() == null || merged.containsKey(k)) continue;
                merged.put(k, e.getValue());
            }
        }
        return merged;
    }

    private static final String[] STORAGE_PREFIXES = {
            "storage/emulated/0/", "storage/self/primary/", "sdcard/", "mnt/sdcard/"
    };

    /**
     * Normalized key of a photo path: lower case, forward slashes, no leading slash or shared-storage
     * prefix. A MediaStore "Pictures/Walls/IMG.jpg" and a file path "/storage/emulated/0/Pictures/Walls/IMG.jpg"
     * (or "file:///sdcard/...") give the same key, which is also what the rotation deck stores.
     */
    static String photoKey(String path) {
        if (path == null) return "";
        String s = path.trim().replace('\\', '/').toLowerCase(Locale.ROOT);
        if (s.startsWith("file:")) s = s.substring(5);
        while (s.contains("//")) s = s.replace("//", "/");
        while (s.startsWith("/")) s = s.substring(1);
        for (String prefix : STORAGE_PREFIXES) {
            if (s.startsWith(prefix)) {
                s = s.substring(prefix.length());
                break;
            }
        }
        return s;
    }

    /** Key of a file found by the folder scan: its path relative to shared storage, normalized. */
    static String localKey(File file) {
        if (file == null) return "";
        String abs = file.getAbsolutePath();
        String root = storageRoot().getAbsolutePath();
        if (abs.startsWith(root)) abs = abs.substring(root.length());
        return photoKey(abs);
    }

    private static final String[] IMAGE_EXTENSIONS = {
            ".jpg", ".jpeg", ".png", ".webp", ".bmp", ".gif", ".heic", ".heif", ".avif"
    };
    /** Bounds for walking shared storage from the settings screen: deep enough, never an endless scan. */
    private static final int MAX_SCAN_DEPTH = 4;
    private static final int MAX_SCAN_FILES = 1500;

    /** The root of shared storage on this device (normally /storage/emulated/0). */
    static File storageRoot() {
        return Environment.getExternalStorageDirectory();
    }

    /** The folder a saved value (relative name, full path or /sdcard/...) points at, under shared storage. */
    static File folderFile(String folder) {
        return new File(storageRoot(), CustomizePrefs.normalizeFolder(folder));
    }

    /** The full path of the saved folder, e.g. /storage/emulated/0/Pictures/Family (shown when editing). */
    static String absolutePath(String folder) {
        return folderFile(folder).getAbsolutePath();
    }

    /** Sub-directories of dir (hidden ones left out), alphabetical. */
    static List<File> subFolders(File dir) {
        List<File> out = new ArrayList<>();
        if (dir == null) return out;
        File[] files = dir.listFiles();
        if (files == null) return out;
        for (File f : files) if (f.isDirectory() && !f.getName().startsWith(".")) out.add(f);
        Collections.sort(out, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        return out;
    }

    /** Photos in dir and its subfolders (bounded scan); for the folder browser's photo counts. */
    static int countImages(File dir) {
        List<File> files = new ArrayList<>();
        scanImages(dir, 0, files);
        return files.size();
    }

    static boolean isImageFile(File f) {
        if (f == null || !f.isFile()) return false;
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.startsWith(".")) return false;
        for (String ext : IMAGE_EXTENSIONS) if (n.endsWith(ext)) return true;
        return false;
    }

    private static void scanImages(File dir, int depth, List<File> out) {
        if (dir == null || depth > MAX_SCAN_DEPTH || out.size() >= MAX_SCAN_FILES) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : files) {
            if (out.size() >= MAX_SCAN_FILES) return;
            if (f.isDirectory()) {
                if (!f.getName().startsWith(".")) scanImages(f, depth + 1, out);
            } else if (isImageFile(f)) {
                out.add(f);
            }
        }
    }

    private static final String ROTATION_PREFS = "photo_rotation";
    private static final String ROTATION_DECK = "deck";
    /** The index of v3.14's sequential rotation, cleared on the first deck save. */
    private static final String ROTATION_LEGACY_INDEX = "index";

    /** One shared deck per process; loaded from SharedPreferences on first use (off the UI thread). */
    private static PhotoDeck deckCache;

    private static PhotoDeck deck(Context c) {
        if (deckCache == null) {
            String json = c.getSharedPreferences(ROTATION_PREFS, Context.MODE_PRIVATE)
                    .getString(ROTATION_DECK, null);
            deckCache = PhotoDeck.parse(json, new Random());
        }
        return deckCache;
    }

    private static void saveDeck(Context c) {
        if (deckCache == null) return;
        c.getSharedPreferences(ROTATION_PREFS, Context.MODE_PRIVATE).edit()
                .putString(ROTATION_DECK, deckCache.serialize())
                .remove(ROTATION_LEGACY_INDEX)
                .apply();
    }

    /** A photo decoded and ready to show, with the deck key to commit once it is on screen. */
    static final class Pick {
        final String key;
        final Bitmap bitmap;

        Pick(String key, Bitmap bitmap) {
            this.key = key;
            this.bitmap = bitmap;
        }
    }

    /**
     * Walks the shared shuffled deck and decodes the next readable photo. Call off the UI thread.
     *
     * <p>The deck is reconciled with the folder's current photos first, so photos added or removed
     * since the last pick neither reset the cycle nor bring back photos already shown. Each photo is
     * tried once per cycle: unreadable files are dropped from this cycle without being committed,
     * and the returned photo stays uncommitted until the caller has put it on screen
     * ({@link #commitPhoto(Context, String)}), so pausing mid-load never loses a photo.
     */
    static Pick nextPhoto(Context c, String folder, List<Photo> photos) {
        if (photos == null || photos.isEmpty()) return null;
        List<String> keys = new ArrayList<>(photos.size());
        Map<String, Uri> byKey = new HashMap<>();
        for (Photo p : photos) {
            keys.add(p.key);
            byKey.put(p.key, p.uri);
        }
        synchronized (PhotoLibrary.class) {
            if (deck(c).sync(folder, keys)) saveDeck(c);
        }
        int count = keys.size();
        for (int tries = 0; tries < count; tries++) {
            String key;
            synchronized (PhotoLibrary.class) {
                key = deck(c).nextCandidate();
            }
            if (key == null) break;
            Uri uri = byKey.get(key);
            Bitmap bmp = uri == null ? null : decode(c, uri, 1280, 720);
            if (bmp != null) return new Pick(key, bmp);
            synchronized (PhotoLibrary.class) {
                deck(c).markTried(false);
                saveDeck(c);
            }
        }
        return null;
    }

    /** Commits the photo shown on screen: it won't be picked again until the whole folder has been shown. */
    static synchronized void commitPhoto(Context c, String key) {
        if (key == null) return;
        deck(c).commitShown(key);
        saveDeck(c);
    }

    /** True when the bitmap has the screen's aspect ratio and should be shown without cropping. */
    static boolean aspectMatches(int bitmapW, int bitmapH, int viewW, int viewH) {
        if (bitmapW <= 0 || bitmapH <= 0 || viewW <= 0 || viewH <= 0) return false;
        float screen = viewW / (float) viewH;
        float image = bitmapW / (float) bitmapH;
        return Math.abs(image - screen) / screen <= 0.001f;
    }

    /**
     * Photos already matching the screen keep the whole frame (no zoom); mismatched ones cover the
     * screen so no black bars remain.
     */
    static void applyPhotoScale(ImageView view, Bitmap bmp) {
        int w = view.getWidth(), h = view.getHeight();
        if (w <= 0 || h <= 0) {
            w = view.getResources().getDisplayMetrics().widthPixels;
            h = view.getResources().getDisplayMetrics().heightPixels;
        }
        view.setScaleType(aspectMatches(bmp.getWidth(), bmp.getHeight(), w, h)
                ? ImageView.ScaleType.FIT_XY : ImageView.ScaleType.CENTER_CROP);
    }

    /** Decodes a sampled bitmap no larger than maxW x maxH; null when unreadable. */
    static Bitmap decode(Context c, Uri uri, int maxW, int maxH) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxW || bounds.outHeight / (sample * 2) >= maxH) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                return BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    static String folderLabel(String folder) {
        String f = folder.endsWith("/") ? folder.substring(0, folder.length() - 1) : folder;
        return f.replace("/", " / ");
    }
}
