package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Rotates the chosen folder's photos as Home's background every N seconds. */
final class PhotoWallpaper {
    private static final String TAG = "TvHome.Wallpaper";
    private final Activity activity;
    private final FrameLayout root;
    private final ImageView[] views = new ImageView[2];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Runnable next = this::loadNext;
    private final long intervalMs;
    private final float photoAlpha;
    private List<Uri> uris = new ArrayList<>();
    private int showIndex;
    private boolean active;
    private boolean closed;
    private boolean loading;
    private boolean refreshing;
    /** The folder changed while a photo was loading: take the new list as soon as that load returns. */
    private boolean reloadPending;

    PhotoWallpaper(Activity activity, FrameLayout root) {
        this.activity = activity;
        this.root = root;
        intervalMs = CustomizePrefs.intervalSec(activity) * 1000L;
        photoAlpha = Math.max(0.25f, 1f - CustomizePrefs.dimPercent(activity) / 100f);
        uris = queryUris();
        if (uris.isEmpty()) {
            logEmpty();
            return;
        }
        ensureViews();
    }

    private List<Uri> queryUris() {
        return CustomizePrefs.wallpaperOn(activity)
                ? PhotoLibrary.images(activity, CustomizePrefs.folder(activity)) : new ArrayList<>();
    }

    /** Says in logcat why the photo wallpaper has nothing to show: without it the Home screen just stays plain. */
    private void logEmpty() {
        if (!CustomizePrefs.wallpaperOn(activity)) return;
        if (!PhotoLibrary.hasPermission(activity)) {
            Log.w(TAG, "Photo permission not granted; photo wallpaper is off until it is allowed ("
                    + PhotoLibrary.permission() + ")");
        } else {
            Log.w(TAG, "No photos in folder \"" + CustomizePrefs.folder(activity) + "\"; photo wallpaper is off");
        }
    }

    /** The two switching ImageViews, added over the wallpaper the first time there is a photo to show. */
    private void ensureViews() {
        if (views[0] != null) return;
        for (int i = 0; i < 2; i++) {
            ImageView v = new ImageView(activity);
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            v.setAlpha(0f);
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            root.addView(v, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            views[i] = v;
        }
    }

    boolean hasPhotos() {
        return !uris.isEmpty();
    }

    void start() {
        if (closed || uris.isEmpty() || active) return;
        active = true;
        handler.post(next);
    }

    void stop() {
        active = false;
        handler.removeCallbacks(next);
    }

    void close() {
        closed = true;
        stop();
        decoder.shutdownNow();
    }

    /**
     * Re-reads the folder off the UI thread. Newly indexed photos (copied to the folder after the wallpaper was
     * built, or the first photo after the permission was granted) are picked up without restarting the launcher.
     */
    void refresh() {
        if (closed || refreshing) return;
        refreshing = true;
        decoder.execute(() -> {
            final List<Uri> now = queryUris();
            handler.post(() -> {
                refreshing = false;
                if (closed || activity.isDestroyed()) return;
                applyUris(now);
            });
        });
    }

    private void applyUris(List<Uri> now) {
        if (now.equals(uris)) return;
        uris = now;
        if (uris.isEmpty()) {
            logEmpty();
            return;
        }
        ensureViews();
        handler.removeCallbacks(next);
        if (!active) return;
        if (loading) {
            reloadPending = true;
        } else {
            handler.post(next);
        }
    }

    private void loadNext() {
        if (!active || closed || loading || uris.isEmpty()) return;
        loading = true;
        final int slot = showIndex;
        // Hold the list this load walks, so a refresh that replaces the folder mid-load cannot shift its indexes.
        final List<Uri> list = uris;
        final int count = list.size();
        decoder.execute(() -> {
            // Walk forward from the last committed photo, skipping unreadable files. The index is only
            // committed when the bitmap is actually shown, so pausing mid-load never skips a photo.
            int cursor = PhotoLibrary.currentPhotoIndex(activity);
            Bitmap bmp = null;
            int shown = -1;
            for (int tries = 0; tries < count && bmp == null; tries++) {
                int i = PhotoLibrary.advanceIndex(cursor, count);
                if (i < 0) break;
                cursor = i;
                bmp = PhotoLibrary.decode(activity, list.get(i), 1280, 720);
                if (bmp != null) shown = i;
            }
            final Bitmap result = bmp;
            final int resultIndex = shown;
            handler.post(() -> {
                loading = false;
                if (closed || !active) {
                    if (result != null) result.recycle();
                    reloadPending = false;
                    return;
                }
                if (result != null && views[slot] != null) {
                    PhotoLibrary.setPhotoIndex(activity, resultIndex);
                    show(result, slot);
                }
                handler.removeCallbacks(next);
                if (reloadPending) {
                    reloadPending = false;
                    handler.post(next);
                } else if (active && !closed) {
                    handler.postDelayed(next, intervalMs);
                }
            });
        });
    }

    private void show(Bitmap bmp, int slot) {
        ImageView v = views[slot];
        ImageView old = views[1 - slot];
        PhotoLibrary.applyPhotoScale(v, bmp);
        v.setImageBitmap(bmp);
        v.setAlpha(0f);
        v.animate().alpha(photoAlpha).setDuration(500).start();
        if (old != null) {
            old.animate().alpha(0f).setDuration(500).withEndAction(() -> old.setImageDrawable(null)).start();
        }
        showIndex = 1 - slot;
    }
}
