package com.gathin.tvhome;

import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The vertically scrolling shelves under the six-app dock: TV apps grid, phone apps grid (square
 * original icons), Football 360's live/upcoming matches row, and the YouTube channels row.
 */
final class Shelves {
    private static final String TAG = "TvHomeShelves";
    private static final int TV_COLUMNS = 6;
    private static final int PHONE_COLUMNS = 8;

    private static final class AppItem {
        final String label, pkg;
        final ComponentName component;
        final Drawable icon;
        final Drawable banner;
        final boolean phone;

        AppItem(String label, String pkg, ComponentName component, Drawable icon, Drawable banner, boolean phone) {
            this.label = label;
            this.pkg = pkg;
            this.component = component;
            this.icon = icon;
            this.banner = banner;
            this.phone = phone;
        }
    }

    /** One row of focusable cards for D-pad Up/Down/Left/Right movement. */
    private static final class RowCards {
        final List<View> cards = new ArrayList<>();
        /** View scrolled to the top of the feed when this row gains focus (section title for a first row). */
        View anchor;
        int last;
    }

    private final MainActivity activity;
    private final LinearLayout container;
    /** config.xml hidden_apps, handed in by Home so the shelves never load the config a second time. */
    private final Set<String> hiddenApps;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService bg = Executors.newFixedThreadPool(3);
    /** App discovery builds its own queue, so a slow network fetch on bg never holds the shelves back. */
    private final ExecutorService appBg = Executors.newSingleThreadExecutor();
    private final ExecutorService imgBg = Executors.newFixedThreadPool(2);
    private final List<RowCards> visualRows = new ArrayList<>();
    private final Map<String, View> tagViews = new HashMap<>();
    private final Map<String, View> currentTags = new HashMap<>();
    private final Map<String, Bitmap> thumbCache = new HashMap<>();
    private final float density;
    private List<AppItem> tvApps = new ArrayList<>();
    private List<AppItem> phoneApps = new ArrayList<>();
    private List<RowFeed.Item> matches;
    private int matchesMode = RowFeed.MODE_MATCHES;
    private boolean matchesLoaded;
    private boolean matchesFailed;
    private List<RowFeed.Item> movies;
    private boolean moviesLoaded;
    private boolean moviesFailed;
    private List<YouTubeFeed.Video> youtubeVideos;
    private boolean youtubeLoaded;
    private boolean youtubeFailed;
    private boolean loaded;
    private boolean loadingApps;
    /** Counts reloadApps() requests: a build that finishes after a newer request is dropped. */
    private int buildGeneration;
    private boolean active;
    private boolean closed;
    private boolean fetching;
    private boolean fetchingMovies;
    private boolean fetchingYoutube;
    /** Move mode: the app being reordered with the arrows, and its section and list index. */
    private boolean moving;
    private String movingSection;
    private int movingIndex;
    private int movingColumns;
    private final Runnable pollMatches = new Runnable() {
        @Override
        public void run() {
            if (!active || closed) return;
            fetchMatches();
            handler.postDelayed(this, 5 * 60_000L);
        }
    };
    private final Runnable pollMovies = new Runnable() {
        @Override
        public void run() {
            if (!active || closed) return;
            fetchMovies();
            handler.postDelayed(this, 60 * 60_000L);
        }
    };
    private final Runnable pollYoutube = new Runnable() {
        @Override
        public void run() {
            if (!active || closed) return;
            fetchYoutube();
            handler.postDelayed(this, 15 * 60_000L);
        }
    };

    Shelves(MainActivity activity, LinearLayout container, List<String> hiddenApps) {
        this.activity = activity;
        this.container = container;
        this.hiddenApps = new HashSet<>(hiddenApps);
        this.density = activity.getResources().getDisplayMetrics().density;
        // Let the subtle focus zoom draw into the row padding instead of being cut off by a parent bounds.
        container.setClipChildren(false);
        container.setClipToPadding(false);
    }

    void start() {
        if (closed) return;
        active = true;
        handler.removeCallbacks(pollMatches);
        handler.removeCallbacks(pollMovies);
        handler.removeCallbacks(pollYoutube);
        handler.post(pollMatches);
        handler.post(pollMovies);
        handler.post(pollYoutube);
    }

    void stop() {
        active = false;
        handler.removeCallbacks(pollMatches);
        handler.removeCallbacks(pollMovies);
        handler.removeCallbacks(pollYoutube);
    }

    void close() {
        closed = true;
        stop();
        appBg.shutdownNow();
        bg.shutdownNow();
        imgBg.shutdownNow();
    }

    private int dp(float dp) {
        return Math.round(dp * density);
    }

    boolean isLoaded() {
        return loaded;
    }

    /** A reloadApps() build is running in the background; the rows are rebuilt when it finishes. */
    boolean isLoading() {
        return loadingApps;
    }

    /**
     * Rebuilds the app lists and the rows. The PackageManager queries, labels, icons and banners run on the
     * background executor (the expensive part of a cold start), and only the finished lists are posted back to
     * the UI thread to build the views.
     */
    void reloadApps() {
        if (closed) return;
        final int generation = ++buildGeneration;
        loadingApps = true;
        // Snapshot on the UI thread what the background build must not read from live views or the adapter.
        final Set<String> dock = new HashSet<>(activity.dockPackages());
        final Set<String> hidden = new HashSet<>(hiddenApps);
        appBg.execute(() -> {
            final List<AppItem>[] built = buildApps(dock, hidden);
            handler.post(() -> {
                if (closed || generation != buildGeneration) return;
                loadingApps = false;
                if (activity.isDestroyed() || activity.isFinishing()) return;
                tvApps = built[0];
                phoneApps = built[1];
                rebuildRows();
                loaded = true;
            });
        });    }

    boolean containsApp(String pkg) {
        for (AppItem a : tvApps) if (a.pkg.equals(pkg)) return true;
        for (AppItem a : phoneApps) if (a.pkg.equals(pkg)) return true;
        return false;
    }

    /** D-pad Down from the dock: focus the first card in the content below. */
    boolean focusFirstRow() {
        for (RowCards r : visualRows) {
            if (!r.cards.isEmpty()) {
                int at = Math.max(0, Math.min(r.last, r.cards.size() - 1));
                View card = r.cards.get(at);
                card.requestFocus();
                scrollRowIntoView(r.anchor != null ? r.anchor : card);
                return true;
            }
        }
        return false;
    }

    // ---- move mode ------------------------------------------------------------------------------

    /** Starts the launcher's Move mode on one TV or phone app; arrows then reorder it inside its section. */
    private void startMove(String section, int index) {
        moving = true;
        movingSection = section;
        movingIndex = index;
        movingColumns = CustomizePrefs.ROW_TV.equals(section) ? TV_COLUMNS : PHONE_COLUMNS;
        Toast.makeText(activity, R.string.reorder_hint, Toast.LENGTH_SHORT).show();
    }

    private void finishMove() {
        moving = false;
        movingSection = null;
    }

    private boolean isMovingCard(View v) {
        return moving && v.getTag() != null && String.valueOf(v.getTag()).equals(movingSection + ":" + movingIndex);
    }

    /** Swaps the moving app with its neighbor in the section list and rebuilds the shelves. */
    private void moveBy(int delta) {
        if (!moving) return;
        List<AppItem> apps = CustomizePrefs.ROW_TV.equals(movingSection) ? tvApps : phoneApps;
        int to = movingIndex + delta;
        if (to < 0 || to >= apps.size()) return;
        Collections.swap(apps, movingIndex, to);
        movingIndex = to;
        saveOrder(movingSection);
        rebuildRows();
        focusMoved();
    }

    /** Keeps focus on the app that just moved; the ScrollView follows the focused card itself. */
    private void focusMoved() {
        final String tag = movingSection + ":" + movingIndex;
        container.post(() -> {
            View v = tagViews.get(tag);
            if (v == null) return;
            v.requestFocus();
        });
    }

    /** Saves the current section order so Move survives a restart. */
    private void saveOrder(String section) {
        List<AppItem> apps = CustomizePrefs.ROW_TV.equals(section) ? tvApps : phoneApps;
        List<String> order = new ArrayList<>();
        for (AppItem a : apps) order.add(a.component.flattenToShortString());
        if (CustomizePrefs.ROW_TV.equals(section)) CustomizePrefs.setTvAppOrder(activity, order);
        else CustomizePrefs.setPhoneAppOrder(activity, order);
    }

    // ---- apps ---------------------------------------------------------------------------------

    /** App discovery for the shelves; runs on the background executor and touches no views. */
    @SuppressWarnings("unchecked")
    private List<AppItem>[] buildApps(Set<String> dock, Set<String> hiddenApps) {
        PackageManager pm = activity.getPackageManager();
        Set<String> leanbackPkgs = new HashSet<>();
        for (ResolveInfo ri : pm.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            if (ri.activityInfo != null) leanbackPkgs.add(ri.activityInfo.packageName);
        }
        Map<String, ResolveInfo> byPkg = new LinkedHashMap<>();
        for (String cat : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo ri : pm.queryIntentActivities(
                    new Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                if (ri.activityInfo == null || !ri.activityInfo.exported) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(activity.getPackageName()) || byPkg.containsKey(pkg)) continue;
                byPkg.put(pkg, ri);
            }
        }
        Set<String> skip = new HashSet<>(dock);
        Set<String> added = LibraryApps.load(activity);
        for (String hidden : hiddenApps) if (!added.contains(hidden)) skip.add(hidden);
        skip.addAll(LibraryApps.loadRemoved(activity));

        List<AppItem> tv = new ArrayList<>();
        List<AppItem> phone = new ArrayList<>();
        for (Map.Entry<String, ResolveInfo> e : byPkg.entrySet()) {
            String pkg = e.getKey();
            if (skip.contains(pkg)) continue;
            ResolveInfo ri = e.getValue();
            String label = Cards.cleanLabel(String.valueOf(ri.loadLabel(pm)), pkg);
            boolean isPhone = !leanbackPkgs.contains(pkg);
            Drawable icon = null;
            try {
                icon = ri.loadIcon(pm);
            } catch (Exception ignored) {
                // keep null
            }
            Drawable banner = isPhone ? null : loadAppBanner(pm, ri);
            AppItem item = new AppItem(label, pkg, new ComponentName(pkg, ri.activityInfo.name), icon, banner, isPhone);
            if (isPhone) phone.add(item); else tv.add(item);
        }
        final Collator collator = Collator.getInstance();
        java.util.Comparator<AppItem> byLabel = (a, b) -> {
            int c = collator.compare(a.label, b.label);
            return c != 0 ? c : a.pkg.compareTo(b.pkg);
        };
        Collections.sort(tv, byLabel);
        Collections.sort(phone, byLabel);
        sortBySavedOrder(tv, CustomizePrefs.tvAppOrder(activity));
        sortBySavedOrder(phone, CustomizePrefs.phoneAppOrder(activity));
        return new List[]{tv, phone};
    }

    /** Saved order first (Move mode), then the rest alphabetically. */
    private static void sortBySavedOrder(List<AppItem> apps, List<String> order) {
        if (order.isEmpty()) return;
        Map<String, Integer> ranks = new HashMap<>();
        for (int i = 0; i < order.size(); i++) ranks.put(order.get(i), i);
        final Collator collator = Collator.getInstance();
        Collections.sort(apps, (a, b) -> {
            Integer ra = ranks.get(a.component.flattenToShortString());
            Integer rb = ranks.get(b.component.flattenToShortString());
            if (ra != null && rb != null) return Integer.compare(ra, rb);
            if (ra != null) return -1;
            if (rb != null) return 1;
            return collator.compare(a.label, b.label);
        });
    }

    private Drawable loadAppBanner(PackageManager pm, ResolveInfo ri) {
        Drawable banner = null;
        try {
            banner = ri.activityInfo.loadBanner(pm);
            if (banner == null && ri.activityInfo.applicationInfo != null) {
                banner = ri.activityInfo.applicationInfo.loadBanner(pm);
            }
        } catch (Exception ignored) {
            // fall through to the icon
        }
        if (banner != null) {
            int w = banner.getIntrinsicWidth(), h = banner.getIntrinsicHeight();
            if (!AppAdapter.isBannerShaped(w, h)) banner = null;
        }
        if (banner == null) {
            try {
                Drawable icon = ri.loadIcon(pm);
                if (icon != null) banner = AppAdapter.iconBanner(activity, icon);
            } catch (Exception ignored) {
                // fall through to plain fill
            }
        }
        if (banner == null) {
            GradientDrawable g = new GradientDrawable();
            g.setColor(0xFF15202B);
            banner = g;
        }
        return banner;
    }

    // ---- Football 360 + YouTube feeds -----------------------------------------------------------

    private void fetchMatches() {
        if (fetching || closed) return;
        fetching = true;
        // The built-in Football 360 source, or the custom link the owner set in CustomizeActivity -> Rows.
        final String source = CustomizePrefs.matchesSource(activity);
        bg.execute(() -> {
            RowFeed.Result got = null;
            try {
                got = RowFeed.fetchMatches(source);
            } catch (Exception e) {
                Log.w(TAG, "Matches fetch failed", e);
            }
            final RowFeed.Result result = got;
            handler.post(() -> {
                fetching = false;
                if (closed) return;
                if (result != null) {
                    matches = result.items;
                    matchesMode = result.mode;
                    matchesLoaded = true;
                    matchesFailed = false;
                } else {
                    matchesFailed = true;
                }
                rebuildRows();
            });
        });
    }

    private void fetchMovies() {
        if (fetchingMovies || closed) return;
        fetchingMovies = true;
        // The built-in IMDb source, or the custom link the owner set in CustomizeActivity -> Rows.
        final String source = CustomizePrefs.moviesSource(activity);
        bg.execute(() -> {
            RowFeed.Result got = null;
            try {
                got = RowFeed.fetchMovies(source);
            } catch (Exception e) {
                Log.w(TAG, "Movies fetch failed", e);
            }
            final RowFeed.Result result = got;
            handler.post(() -> {
                fetchingMovies = false;
                if (closed) return;
                if (result != null) {
                    movies = result.items;
                    moviesLoaded = true;
                    moviesFailed = false;
                } else {
                    moviesFailed = true;
                }
                rebuildRows();
            });
        });
    }

    /** Display name of the Movies row's source for its loading / error line. */
    private String moviesSourceName() {
        String source = CustomizePrefs.moviesSource(activity);
        if (RowFeed.isImdbSource(source)) return "IMDb";
        String h = RowFeed.hostOf(RowFeed.normalizeUrl(source));
        return h.isEmpty() ? "IMDb" : h;
    }

    /** Display name of the Football 360 row's source for its loading / error line. */
    private String matchesSourceName() {
        String source = CustomizePrefs.matchesSource(activity);
        if (RowFeed.isFootballSource(source)) return "Football 360";
        String h = RowFeed.hostOf(RowFeed.normalizeUrl(source));
        return h.isEmpty() ? "Football 360" : h;
    }

    private void fetchYoutube() {
        if (fetchingYoutube || closed) return;
        fetchingYoutube = true;
        final List<String> channels = CustomizePrefs.youtubeChannels(activity);
        if (channels.isEmpty()) {
            youtubeVideos = new ArrayList<>();
            youtubeLoaded = true;
            youtubeFailed = false;
            fetchingYoutube = false;
            rebuildRows();
            return;
        }
        bg.execute(() -> {
            List<YouTubeFeed.Video> got = null;
            try {
                got = YouTubeFeed.fetch(channels);
            } catch (Exception e) {
                Log.w(TAG, "YouTube fetch failed", e);
            }
            final List<YouTubeFeed.Video> result = got;
            handler.post(() -> {
                fetchingYoutube = false;
                if (closed) return;
                if (result != null) {
                    youtubeVideos = result;
                    youtubeLoaded = true;
                    youtubeFailed = false;
                } else {
                    youtubeFailed = true;
                }
                rebuildRows();
            });
        });
    }

    // ---- building the scrollable content --------------------------------------------------------

    private void rebuildRows() {
        // Moving apps must not jump the feed: keep the scroll offset across the rebuild. While Home is editing the
        // tiles (reorder mode, dock editing) the feed belongs to them: clearing the container must not pull the
        // scroll back down to where the shelf was or hand focus back to a shelf card.
        View scroll = activity.findViewById(R.id.homeScroll);
        final boolean editing = activity.editingTiles();
        int scrollY = scroll instanceof ScrollView && !editing ? ((ScrollView) scroll).getScrollY() : -1;
        String keepFocus = editing ? null : focusedKey();
        visualRows.clear();
        tagViews.clear();
        container.removeAllViews();
        for (String id : CustomizePrefs.rowOrder(activity)) {
            if (!CustomizePrefs.rowVisible(activity, id)) continue;
            if (CustomizePrefs.ROW_TV.equals(id)) buildTvSection();
            else if (CustomizePrefs.ROW_PHONE.equals(id)) buildPhoneSection();
            else if (CustomizePrefs.ROW_MOVIES.equals(id)) buildMoviesSection();
            else if (CustomizePrefs.ROW_MATCHES.equals(id)) buildMatchesSection();
            else if (CustomizePrefs.ROW_YOUTUBE.equals(id)) buildYoutubeSection();
        }
        container.addView(spacer(dp(22)));
        if (scrollY >= 0) {
            final int restoreY = scrollY;
            scroll.post(() -> ((ScrollView) scroll).scrollTo(0, restoreY));
        }
        if (!moving && keepFocus != null) {
            final String key = keepFocus;
            container.post(() -> {
                View v = tagViews.get(key);
                if (v == null) return;
                v.requestFocus();
                for (RowCards r : visualRows) {
                    if (r.cards.contains(v)) {
                        scrollRowIntoView(r.anchor != null ? r.anchor : v);
                        break;
                    }
                }
            });
        }
    }

    private String focusedKey() {
        for (RowCards r : visualRows) {
            for (View v : r.cards) if (v.isFocused()) return String.valueOf(v.getTag());
        }
        return null;
    }

    private View spacer(int px) {
        View v = new View(activity);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px));
        v.setFocusable(false);
        return v;
    }

    private View sectionTitle(String text) {
        TextView t = new TextView(activity);
        t.setText(text);
        t.setTextSize(12f);
        t.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
        t.setTextColor(0xCCFFFFFF);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(18), dp(4), dp(18), dp(4));
        t.setSingleLine(true);
        t.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return t;
    }

    private View placeholder(String text) {
        TextView t = new TextView(activity);
        t.setText(text);
        t.setTextSize(12f);
        t.setTypeface(activity.getResources().getFont(R.font.vazirmatn_regular));
        t.setTextColor(0x80FFFFFF);
        t.setPadding(dp(26), dp(8), dp(10), dp(10));
        return t;
    }

    /** Outline-clipped rounded card with the focus border (matches and YouTube cards). */
    private void styleFramedCard(View card, final int radiusDp) {
        card.setBackgroundResource(R.drawable.shelf_card_bg);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(radiusDp));
            }
        });
    }

    /** Tile look: a dark rounded card exactly clipped to its radius, no zoom, no ring (the glass highlight glides). */
    private void styleOriginalTile(View card, final int radiusPx) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF1C1C1E);
        bg.setCornerRadius(radiusPx);
        card.setBackground(bg);
        card.setFocusable(true);
        card.setClickable(true);
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
    }

    /** App name fades in under the focused TV or phone icon; focus itself is just the white ring. */
    private void focusLabel(TextView label, boolean focused) {
        if (label == null) return;
        label.animate().alpha(focused ? 1f : 0f)
                .translationY(focused ? 0f : -density * 2f)
                .setDuration(130).start();
    }

    private int gridContentWidthPx() {
        DisplayMetrics dm = activity.getResources().getDisplayMetrics();
        // Outer launcher padding is 56dp each side; the app grid adds 10dp on each side, like the dock grid.
        return Math.max(dp(320), dm.widthPixels - dp(112) - dp(20));
    }

    private void buildTvSection() {
        if (tvApps.isEmpty()) return;
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setClipChildren(false);
        section.setClipToPadding(false);
        View title = sectionTitle("برنامه‌های تلویزیون");
        section.addView(title);
        int contentW = gridContentWidthPx();
        int cell = contentW / TV_COLUMNS;
        int tileW = AppAdapter.tileWidthPx(contentW, TV_COLUMNS, density);
        int tileH = AppAdapter.tileHeightPx(tileW);
        // Match the clipping outline, the tile background and the rounder banner shapes (e.g. ADM).
        int radiusPx = Math.max(dp(4), Math.round(AppAdapter.cornerRadius(tileW, density)));
        for (int start = 0; start < tvApps.size(); start += TV_COLUMNS) {
            LinearLayout rowView = new LinearLayout(activity);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setClipChildren(false);
            rowView.setClipToPadding(false);
            rowView.setPadding(dp(10), dp(4), dp(10), dp(2));
            RowCards rc = new RowCards();
            rc.anchor = start == 0 ? title : rowView;
            for (int i = start; i < Math.min(start + TV_COLUMNS, tvApps.size()); i++) {
                int within = i - start;
                final int appIndex = i;
                AppItem a = tvApps.get(i);
                LinearLayout item = new LinearLayout(activity);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setClipChildren(false);
                item.setClipToPadding(false);
                item.setPadding(0, dp(4), 0, dp(2));
                item.setLayoutParams(new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT));

                FrameLayout card = new FrameLayout(activity);
                card.setLayoutParams(new LinearLayout.LayoutParams(tileW, tileH));
                styleOriginalTile(card, radiusPx);
                String tag = "tv:" + i;
                card.setTag(tag);
                card.setTag(R.id.shelf_card, Boolean.TRUE);
                currentTags.put(tag, card);
                ImageView img = new ImageView(activity);
                img.setScaleType(ImageView.ScaleType.CENTER_CROP);
                img.setImageDrawable(a.banner);
                card.addView(img, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                item.addView(card);

                TextView label = new TextView(activity);
                label.setText(a.label);
                label.setTextSize(12f);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                label.setTextColor(0xE6FFFFFF);
                label.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
                label.setIncludeFontPadding(false);
                label.setAlpha(0f);
                label.setTranslationY(-density * 4f);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(tileW, dp(18));
                llp.topMargin = dp(3);
                item.addView(label, llp);

                card.setOnClickListener(v -> {
                    if (moving) {
                        finishMove();
                        return;
                    }
                    if (activity.editingTiles()) return;   // reorder/dock edit owns OK: a shelf card must not open its app
                    launchApp(a);
                });
                card.setOnLongClickListener(v -> {
                    if (moving) {
                        finishMove();
                        return true;
                    }
                    activity.onShelfLongPress(a.pkg, a.component.flattenToShortString(), card,
                            () -> startMove(CustomizePrefs.ROW_TV, appIndex));
                    return true;
                });
                wireCard(card, rc, within);
                card.setOnFocusChangeListener((v, focused) -> {
                    focusLabel(label, focused);
                    if (focused) {
                        rc.last = within;
                        activity.onShelfCardFocused(card, radiusPx);
                    }
                });
                rc.cards.add(card);
                rowView.addView(item);
            }
            section.addView(rowView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            visualRows.add(rc);
            tagViews.putAll(currentTags);
            currentTags.clear();
        }
        container.addView(section);
    }

    private void buildPhoneSection() {
        if (phoneApps.isEmpty()) return;
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setClipChildren(false);
        section.setClipToPadding(false);
        View title = sectionTitle("برنامه‌های موبایل");
        section.addView(title);
        int contentW = gridContentWidthPx();
        int cell = contentW / PHONE_COLUMNS;
        int iconSize = Math.min(dp(68), cell - dp(6));
        for (int start = 0; start < phoneApps.size(); start += PHONE_COLUMNS) {
            LinearLayout rowView = new LinearLayout(activity);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setClipChildren(false);
            rowView.setClipToPadding(false);
            rowView.setPadding(dp(10), dp(4), dp(10), dp(2));
            RowCards rc = new RowCards();
            rc.anchor = start == 0 ? title : rowView;
            for (int i = start; i < Math.min(start + PHONE_COLUMNS, phoneApps.size()); i++) {
                int within = i - start;
                final int appIndex = i;
                AppItem a = phoneApps.get(i);
                LinearLayout item = new LinearLayout(activity);
                item.setOrientation(LinearLayout.VERTICAL);
                item.setGravity(Gravity.CENTER_HORIZONTAL);
                item.setClipChildren(false);
                item.setClipToPadding(false);
                item.setPadding(0, dp(4), 0, dp(1));
                item.setLayoutParams(new LinearLayout.LayoutParams(cell, ViewGroup.LayoutParams.WRAP_CONTENT));

                // The app's own square icon, kept square: its corners are clipped to the same rounded square the
                // glass highlight draws, so no icon corner can poke out of the highlight on focus.
                final int iconRadius = Math.max(dp(6), Math.round(iconSize * 0.22f));
                FrameLayout box = new FrameLayout(activity);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(iconSize + dp(4), iconSize + dp(4));
                box.setLayoutParams(blp);
                box.setFocusable(true);
                box.setClickable(true);
                box.setClipChildren(false);
                box.setClipToPadding(false);
                String tag = "phone:" + i;
                box.setTag(tag);
                box.setTag(R.id.shelf_card, Boolean.TRUE);
                currentTags.put(tag, box);

                ImageView icon = new ImageView(activity);
                FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconSize, iconSize, Gravity.CENTER);
                icon.setLayoutParams(ilp);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setImageDrawable(a.icon);
                icon.setContentDescription(a.label);
                icon.setClipToOutline(true);
                icon.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), iconRadius);
                    }
                });
                box.addView(icon);
                item.addView(box);

                TextView label = new TextView(activity);
                label.setText(a.label);
                label.setTextSize(11f);
                label.setSingleLine(true);
                label.setEllipsize(TextUtils.TruncateAt.END);
                label.setGravity(Gravity.CENTER);
                label.setTextColor(0xE6FFFFFF);
                label.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
                label.setIncludeFontPadding(false);
                label.setAlpha(0f);
                label.setTranslationY(-density * 4f);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(cell, dp(16));
                llp.topMargin = dp(2);
                item.addView(label, llp);

                box.setOnClickListener(v -> {
                    if (moving) {
                        finishMove();
                        return;
                    }
                    if (activity.editingTiles()) return;   // reorder/dock edit owns OK: a shelf card must not open its app
                    launchApp(a);
                });
                box.setOnLongClickListener(v -> {
                    if (moving) {
                        finishMove();
                        return true;
                    }
                    activity.onShelfLongPress(a.pkg, a.component.flattenToShortString(), box,
                            () -> startMove(CustomizePrefs.ROW_PHONE, appIndex));
                    return true;
                });
                wireCard(box, rc, within);
                box.setOnFocusChangeListener((v, focused) -> {
                    focusLabel(label, focused);
                    if (focused) {
                        rc.last = within;
                        // The highlight hugs the icon itself (the same rounded square), not the padded box.
                        activity.onShelfCardFocused(icon, iconRadius);
                    }
                });
                rc.cards.add(box);
                rowView.addView(item);
            }
            section.addView(rowView, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            visualRows.add(rc);
            tagViews.putAll(currentTags);
            currentTags.clear();
        }
        container.addView(section);
    }

    private void buildMoviesSection() {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        View title = sectionTitle("فیلم‌های جدید");
        section.addView(title);
        if (movies == null || movies.isEmpty()) {
            section.addView(placeholder(movies == null
                    ? (moviesFailed ? "ارتباط با " + moviesSourceName() + " برقرار نشد"
                    : "در حال دریافت فیلم‌ها از " + moviesSourceName() + "…")
                    : "فیلم تازه‌ای برای نمایش نیست"));
            container.addView(section);
            return;
        }
        HorizontalScrollView scroller = horizontalScroller();
        LinearLayout box = (LinearLayout) scroller.getChildAt(0);
        RowCards rc = new RowCards();
        rc.anchor = title;
        for (int i = 0; i < movies.size(); i++) {
            String tag = "movies:" + i;
            View card = makeFeedCard(movies.get(i), rc, i, tag);
            box.addView(card);
        }
        section.addView(scroller);
        container.addView(section);
        visualRows.add(rc);
        tagViews.putAll(currentTags);
        currentTags.clear();
    }

    /**
     * One card of the Movies / Football 360 row when it is fed by a custom feed: a poster card for IMDb titles
     * (3:4 poster) or a wide 16:9 thumbnail card for RSS/JSON items; no image means a text-only link card.
     */
    private View makeFeedCard(RowFeed.Item m, RowCards rc, int index, String tag) {
        final int radiusPx = dp(11);
        boolean posterShape = m.imageShape == RowFeed.IMAGE_POSTER;
        boolean hasImage = m.imageUrl != null && !m.imageUrl.isEmpty();
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(posterShape ? 116 : 154), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(9));
        card.setLayoutParams(lp);
        card.setPadding(dp(5), dp(5), dp(5), dp(6));
        styleFramedCard(card, 11);
        card.setTag(tag);
        card.setTag(R.id.shelf_card, Boolean.TRUE);
        currentTags.put(tag, card);

        if (hasImage) {
            ImageView poster = new ImageView(activity);
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            GradientDrawable ph = new GradientDrawable();
            ph.setColor(0xFF15202B);
            ph.setCornerRadius(dp(7));
            poster.setBackground(ph);
            poster.setClipToOutline(true);
            poster.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(7));
                }
            });
            int imageH = posterShape ? dp(156) : dp(84);
            card.addView(poster, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, imageH));
            loadThumb(poster, m.imageUrl);
        }

        TextView title = new TextView(activity);
        title.setText(m.title);
        title.setTextSize(posterShape ? 11f : 12f);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(Color.WHITE);
        title.setTypeface(activity.getResources().getFont(R.font.vazirmatn_regular));
        title.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        title.setPadding(0, hasImage ? dp(4) : dp(2), 0, 0);
        card.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (m.subtitle != null && !m.subtitle.isEmpty()) {
            TextView meta = new TextView(activity);
            meta.setText(m.subtitle);
            meta.setTextSize(10f);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            meta.setTextColor(0x99FFFFFF);
            meta.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
            meta.setPadding(0, dp(2), 0, 0);
            card.addView(meta, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        card.setOnClickListener(v -> openLink(m.link));
        wireCard(card, rc, index);
        card.setOnFocusChangeListener((v, focused) -> {
            if (focused) {
                rc.last = index;
                activity.onShelfCardFocused(card, radiusPx);
            }
        });
        rc.cards.add(card);
        return card;
    }

    private void buildMatchesSection() {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        boolean matchShape = matchesMode == RowFeed.MODE_MATCHES;
        // A custom feed on this row names the section after its site; Football 360 keeps today's matches title.
        View title = sectionTitle(matchShape ? "بازی‌های امروز" : matchesSourceName());
        section.addView(title);
        if (matches == null || matches.isEmpty()) {
            section.addView(placeholder(matches == null
                    ? (matchesFailed ? "ارتباط با " + matchesSourceName() + " برقرار نشد" : "در حال دریافت بازی‌ها…")
                    : (matchShape ? "بازی‌ای برای امروز ثبت نشده" : "آیتم تازه‌ای برای نمایش نیست")));
            container.addView(section);
            return;
        }
        HorizontalScrollView scroller = horizontalScroller();
        LinearLayout box = (LinearLayout) scroller.getChildAt(0);
        RowCards rc = new RowCards();
        rc.anchor = title;
        for (int i = 0; i < matches.size(); i++) {
            String tag = "matches:" + i;
            View card = matchShape ? makeMatchCard(matches.get(i), rc, i, tag)
                    : makeFeedCard(matches.get(i), rc, i, tag);
            box.addView(card);
        }
        section.addView(scroller);
        container.addView(section);
        visualRows.add(rc);
        tagViews.putAll(currentTags);
        currentTags.clear();
    }

    private HorizontalScrollView horizontalScroller() {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(18), dp(3), dp(18), dp(3));
        HorizontalScrollView scroller = new HorizontalScrollView(activity);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFocusable(false);
        scroller.setClipChildren(false);
        scroller.setClipToPadding(false);
        scroller.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        // A focus move scrolls the row sideways; the floating glass highlight follows its card (see Home).
        scroller.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (scrollX != oldScrollX) activity.onShelfRowScrolled();
        });
        scroller.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroller;
    }

    private View makeMatchCard(RowFeed.Item m, RowCards rc, int index, String tag) {
        final int radiusPx = dp(11);
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(196), dp(46));
        lp.setMarginEnd(dp(9));
        card.setLayoutParams(lp);
        card.setPadding(dp(12), dp(4), dp(12), dp(4));
        styleFramedCard(card, 11);
        card.setTag(tag);
        card.setTag(R.id.shelf_card, Boolean.TRUE);
        currentTags.put(tag, card);

        TextView title = new TextView(activity);
        title.setText(m.title);
        title.setTextSize(12.5f);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(Color.WHITE);
        title.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
        title.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        title.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        card.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView status = new TextView(activity);
        status.setText(m.subtitle);
        status.setTextSize(11f);
        status.setTextColor(m.live ? 0xFFFF5A5F : 0xB3FFFFFF);
        status.setTypeface(activity.getResources().getFont(R.font.vazirmatn_regular));
        status.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        status.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(1);
        card.addView(status, slp);

        card.setOnClickListener(v -> openLink(m.link));
        // No focus zoom on match cards: the glass highlight sits exactly on the card.
        wireCard(card, rc, index);
        card.setOnFocusChangeListener((v, focused) -> {
            if (focused) {
                rc.last = index;
                activity.onShelfCardFocused(card, radiusPx);
            }
        });
        rc.cards.add(card);
        return card;
    }

    private void buildYoutubeSection() {
        LinearLayout section = new LinearLayout(activity);
        section.setOrientation(LinearLayout.VERTICAL);
        View title = sectionTitle("ویدیوهای یوتیوب");
        section.addView(title);
        if (youtubeVideos == null || youtubeVideos.isEmpty()) {
            section.addView(placeholder(youtubeVideos == null
                    ? (youtubeFailed ? "دریافت ویدیوهای یوتیوب ممکن نشد" : "در حال دریافت ویدیوها…")
                    : "ویدیوی تازه‌ای نیست؛ کانال‌ها را در تنظیمات اضافه کن"));
            container.addView(section);
            return;
        }
        HorizontalScrollView scroller = horizontalScroller();
        LinearLayout box = (LinearLayout) scroller.getChildAt(0);
        RowCards rc = new RowCards();
        rc.anchor = title;
        for (int i = 0; i < youtubeVideos.size(); i++) {
            String tag = "youtube:" + i;
            View card = makeYoutubeCard(youtubeVideos.get(i), rc, i, tag);
            box.addView(card);
        }
        section.addView(scroller);
        container.addView(section);
        visualRows.add(rc);
        tagViews.putAll(currentTags);
        currentTags.clear();
    }

    private View makeYoutubeCard(YouTubeFeed.Video v, RowCards rc, int index, String tag) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(154), ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(9));
        card.setLayoutParams(lp);
        card.setPadding(dp(5), dp(5), dp(5), dp(6));
        styleFramedCard(card, 11);
        card.setTag(tag);
        card.setTag(R.id.shelf_card, Boolean.TRUE);
        currentTags.put(tag, card);

        ImageView thumb = new ImageView(activity);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable ph = new GradientDrawable();
        ph.setColor(0xFF15202B);
        ph.setCornerRadius(dp(7));
        thumb.setBackground(ph);
        thumb.setClipToOutline(true);
        thumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(7));
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(80));
        card.addView(thumb, tlp);
        loadThumb(thumb, v.thumbUrl);

        TextView title = new TextView(activity);
        title.setText(v.title);
        title.setTextSize(11f);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setTextColor(Color.WHITE);
        title.setTypeface(activity.getResources().getFont(R.font.vazirmatn_regular));
        title.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        title.setPadding(0, dp(4), 0, 0);
        card.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView channel = new TextView(activity);
        channel.setText("@" + v.channel);
        channel.setTextSize(10f);
        channel.setSingleLine(true);
        channel.setTextColor(0x99FFFFFF);
        channel.setTypeface(activity.getResources().getFont(R.font.vazirmatn_medium));
        channel.setPadding(0, dp(2), 0, 0);
        card.addView(channel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        card.setOnClickListener(view -> openYoutube(v));
        wireCard(card, rc, index);
        card.setOnFocusChangeListener((view, focused) -> {
            if (focused) {
                rc.last = index;
                activity.onShelfCardFocused(card, dp(11));
            }
        });
        rc.cards.add(card);
        return card;
    }

    private void loadThumb(ImageView view, String url) {
        if (url == null || url.isEmpty()) return;
        Bitmap cached = thumbCache.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setTag(url);
        imgBg.execute(() -> {
            Bitmap bmp = YouTubeFeed.fetchBitmap(url);
            if (bmp == null) return;
            handler.post(() -> {
                if (closed) return;
                thumbCache.put(url, bmp);
                if (url.equals(view.getTag())) view.setImageBitmap(bmp);
            });
        });
    }

    private void wireCard(View card, RowCards row, int index) {
        card.setOnKeyListener((v, code, event) -> {
            if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
            if (moving && isMovingCard(v)) {
                if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    moveBy(-1);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    moveBy(1);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP) {
                    moveBy(-movingColumns);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                    moveBy(movingColumns);
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                        || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                    finishMove();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                    finishMove();
                    return true;
                }
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (index > 0) row.cards.get(index - 1).requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (index + 1 < row.cards.size()) row.cards.get(index + 1).requestFocus();
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_UP) {
                moveVisualRow(row, index, -1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                moveVisualRow(row, index, 1);
                return true;
            }
            return false;
        });
    }

    private void moveVisualRow(RowCards from, int fromIndex, int dir) {
        int i = visualRows.indexOf(from) + dir;
        while (i >= 0 && i < visualRows.size()) {
            RowCards r = visualRows.get(i);
            if (!r.cards.isEmpty()) {
                int at = Math.min(fromIndex, r.cards.size() - 1);
                r.last = at;
                View card = r.cards.get(at);
                card.requestFocus();
                scrollRowIntoView(r.anchor != null ? r.anchor : card);
                return;
            }
            i += dir;
        }
        if (dir < 0) activity.focusDockFromShelves();
    }

    /** Brings the newly focused row (or its section title) to the top of the feed, so previous rows scroll away. */
    private void scrollRowIntoView(final View anchor) {
        if (anchor == null) return;
        final View scroll = activity.findViewById(R.id.homeScroll);
        if (!(scroll instanceof ScrollView)) return;
        final ScrollView sv = (ScrollView) scroll;
        sv.post(() -> {
            if (closed || anchor.getHeight() == 0) return;
            int y = 0;
            View v = anchor;
            while (v != null && v.getParent() != sv) {
                y += v.getTop();
                android.view.ViewParent p = v.getParent();
                v = p instanceof View ? (View) p : null;
            }
            if (v == null) return;
            int target = Math.max(0, y - dp(6));
            if (Math.abs(sv.getScrollY() - target) > dp(4)) sv.smoothScrollTo(0, target);
        });
    }

    private void launchApp(AppItem a) {
        Intent i = new Intent(Intent.ACTION_MAIN).setComponent(a.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    /** Opens a card's link: IMDb titles try the IMDb app first, then the browser (or the app that handles the link). */
    private void openLink(String link) {
        if (link == null || link.isEmpty()) return;
        try {
            if (link.contains("imdb.com/title/")) {
                try {
                    activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                            .setPackage("com.imdb.mobile").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (Exception ignored) {
                    // IMDb app is not installed: open the same title page in the browser.
                }
            }
            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(link))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private void openYoutube(YouTubeFeed.Video v) {
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/watch?v=" + v.id))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception e) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }
}
