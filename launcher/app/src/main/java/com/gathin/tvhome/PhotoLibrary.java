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
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/** Photos in shared storage through MediaStore: folder list, image URIs, sampled bitmap decoding. */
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

    /** Image URIs in the folder (subfolders included), ordered by file name. */
    static List<Uri> images(Context c, String folder) {
        List<Uri> out = new ArrayList<>();
        if (!hasPermission(c)) return out;
        String col = Build.VERSION.SDK_INT >= 29 ? MediaStore.Images.Media.RELATIVE_PATH : null;
        String dir = CustomizePrefs.normalizeFolder(folder);
        if (col != null) {
            try (Cursor cur = c.getContentResolver().query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Images.Media._ID, col}, null, null,
                    MediaStore.Images.Media.DISPLAY_NAME + " COLLATE NOCASE ASC")) {
                if (cur != null) {
                    while (cur.moveToNext()) {
                        String path = cur.getString(1);
                        if (path == null) continue;
                        String norm = path.endsWith("/") ? path : path + "/";
                        if (norm.startsWith(dir)) {
                            out.add(ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cur.getLong(0)));
                        }
                    }
                }
            } catch (Exception ignored) {
                // Empty list on any provider error; the folder scan below still gets a turn.
            }
        }
        // MediaStore only lists photos the media scanner already indexed (and has no RELATIVE_PATH before
        // Android 10): fall back to the folder itself on shared storage, so any folder picked for the
        // wallpaper works, even photos copied over from a file manager that never ran a media scan.
        if (out.isEmpty()) out = localImages(dir);
        return out;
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

    private static List<Uri> localImages(String relativeFolder) {
        List<Uri> out = new ArrayList<>();
        File dir = new File(storageRoot(), relativeFolder);
        if (!dir.isDirectory()) return out;
        List<File> files = new ArrayList<>();
        scanImages(dir, 0, files);
        for (File f : files) out.add(Uri.fromFile(f));
        return out;
    }

    private static final String ROTATION_PREFS = "photo_rotation";
    private static final String ROTATION_INDEX = "index";

    /**
     * Shared rotation between the Home wallpaper and the screensaver: the last shown photo index is
     * persisted, so every photo is reached before any repeats and restarts do not jump back to the first.
     */
    static synchronized int currentPhotoIndex(Context c) {
        return c.getSharedPreferences(ROTATION_PREFS, Context.MODE_PRIVATE).getInt(ROTATION_INDEX, -1);
    }

    static synchronized void setPhotoIndex(Context c, int index) {
        c.getSharedPreferences(ROTATION_PREFS, Context.MODE_PRIVATE)
                .edit().putInt(ROTATION_INDEX, index).apply();
    }

    /** Sequential next index with wrap-around; package-visible for a unit test. */
    static int advanceIndex(int previous, int size) {
        if (size <= 0) return -1;
        return Math.floorMod(previous + 1, size);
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
