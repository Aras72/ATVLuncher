package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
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
    private final Activity activity;
    private final FrameLayout root;
    private final List<Uri> uris;
    private final ImageView[] views = new ImageView[2];
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Runnable next = this::loadNext;
    private final long intervalMs;
    private final float photoAlpha;
    private int showIndex;
    private boolean active;
    private boolean closed;
    private boolean loading;

    PhotoWallpaper(Activity activity, FrameLayout root) {
        this.activity = activity;
        this.root = root;
        uris = CustomizePrefs.wallpaperOn(activity)
                ? PhotoLibrary.images(activity, CustomizePrefs.folder(activity)) : new ArrayList<>();
        intervalMs = CustomizePrefs.intervalSec(activity) * 1000L;
        photoAlpha = Math.max(0.25f, 1f - CustomizePrefs.dimPercent(activity) / 100f);
        if (uris.isEmpty()) return;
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

    private void loadNext() {
        if (!active || closed || loading || uris.isEmpty()) return;
        loading = true;
        final int slot = showIndex;
        final int count = uris.size();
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
                bmp = PhotoLibrary.decode(activity, uris.get(i), 1280, 720);
                if (bmp != null) shown = i;
            }
            final Bitmap result = bmp;
            final int resultIndex = shown;
            handler.post(() -> {
                loading = false;
                if (closed || !active) {
                    if (result != null) result.recycle();
                    return;
                }
                if (result != null && views[slot] != null) {
                    PhotoLibrary.setPhotoIndex(activity, resultIndex);
                    show(result, slot);
                }
                handler.removeCallbacks(next);
                if (active && !closed) handler.postDelayed(next, intervalMs);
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
