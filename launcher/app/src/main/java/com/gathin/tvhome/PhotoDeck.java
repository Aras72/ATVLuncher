package com.gathin.tvhome;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Persisted smart-shuffle deck shared by the Home wallpaper and the screensaver.
 *
 * <p>Every photo of the folder gets one place in a shuffled order (the deck). A photo is consumed
 * when it is shown (or when it turns out unreadable), so each photo appears exactly once per cycle
 * before any photo repeats. When the cycle is exhausted a fresh shuffle keeps the photo shown last
 * out of the first place, so two consecutive photos are never the same. Adding or removing photos
 * mid-cycle keeps the state of the cycle: removed photos leave the deck, new photos join the unseen
 * part at random places, and photos already shown in this cycle do not come back. Changing the
 * folder starts a fresh shuffled deck.
 *
 * <p>Plain JVM (no Android types), so the whole rule is covered by unit tests.
 */
final class PhotoDeck {
    private final Random rng;
    private String folder = "";
    private final List<String> order = new ArrayList<>();
    /** Entries [0, pos) were consumed in this cycle (shown, or tried and unreadable). */
    private int pos;
    /** Key of the last photo actually shown, across cycles. */
    private String lastShown;

    PhotoDeck(Random rng) {
        this.rng = rng == null ? new Random() : rng;
    }

    String folder() {
        return folder;
    }

    String lastShown() {
        return lastShown;
    }

    int position() {
        return pos;
    }

    /** Copy of the current cycle's order (all photos of the folder, shuffled). */
    List<String> order() {
        return new ArrayList<>(order);
    }

    boolean isEmpty() {
        return order.isEmpty();
    }

    /** True once every photo of this cycle has been consumed; the next pick reshuffles a new cycle. */
    boolean cycleComplete() {
        return order.isEmpty() || pos >= order.size();
    }

    /**
     * Reconciles the deck with the folder and the photo keys it currently holds. Returns true when
     * the deck changed and should be persisted.
     */
    boolean sync(String folder, List<String> keys) {
        String f = folder == null ? "" : folder;
        List<String> sorted = new ArrayList<>();
        if (keys != null) {
            for (String k : keys) {
                if (k != null && !k.isEmpty()) sorted.add(k);
            }
        }
        Collections.sort(sorted);
        List<String> unique = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String k : sorted) {
            if (seen.add(k)) unique.add(k);
        }

        if (!f.equals(this.folder)) {
            this.folder = f;
            order.clear();
            order.addAll(shuffled(unique));
            pos = 0;
            lastShown = null;
            return true;
        }

        boolean changed = false;
        Set<String> current = new HashSet<>(unique);
        for (int i = order.size() - 1; i >= 0; i--) {
            if (!current.contains(order.get(i))) {
                order.remove(i);
                if (i < pos) pos--;
                changed = true;
            }
        }

        Set<String> present = new HashSet<>(order);
        List<String> added = new ArrayList<>();
        for (String k : unique) {
            if (present.add(k)) added.add(k);
        }
        if (!added.isEmpty()) {
            Collections.shuffle(added, rng);
            for (String k : added) {
                // Anywhere in the unseen part, so the next pick can be a new photo without
                // disturbing the photos this cycle still has left.
                int at = pos + rng.nextInt(order.size() - pos + 1);
                order.add(at, k);
            }
            changed = true;
        }

        if (order.isEmpty()) {
            if (pos != 0) {
                pos = 0;
                changed = true;
            }
            if (lastShown != null) {
                lastShown = null;
                changed = true;
            }
        } else if (pos > order.size()) {
            pos = order.size();
            changed = true;
        }
        return changed;
    }

    /** The key of the next photo to try, or null when the folder has no photos. */
    String nextCandidate() {
        if (order.isEmpty()) return null;
        if (pos >= order.size()) startNewCycle();
        return order.get(pos);
    }

    /** Reshuffles a full new cycle; with two or more photos it never opens with the photo shown last. */
    private void startNewCycle() {
        if (order.size() >= 2 && lastShown != null && order.contains(lastShown)) {
            List<String> rest = new ArrayList<>(order);
            rest.remove(lastShown);
            Collections.shuffle(rest, rng);
            order.clear();
            order.addAll(rest);
            // Any place but the first one keeps the boundary free of a back-to-back repeat.
            order.add(1 + rng.nextInt(order.size()), lastShown);
        } else {
            Collections.shuffle(order, rng);
        }
        pos = 0;
    }

    /**
     * Marks the current candidate as tried. shown=false drops it from this cycle without committing
     * it as displayed (an unreadable photo), so {@link #lastShown()} does not move.
     */
    void markTried(boolean shown) {
        if (pos >= order.size()) return;
        String k = order.get(pos);
        pos++;
        if (shown) lastShown = k;
    }

    /**
     * Commits the photo that has actually been put on screen: it moves the cycle past it and becomes
     * the photo the next cycle must not open with. A photo no longer in the folder is only recorded
     * as the last shown one.
     */
    void commitShown(String key) {
        if (key == null) return;
        int i = order.indexOf(key);
        if (i >= pos) pos = i + 1;
        lastShown = key;
    }

    /** Tiny JSON snapshot kept in SharedPreferences. */
    String serialize() {
        try {
            JSONObject o = new JSONObject();
            o.put("v", 1);
            o.put("folder", folder);
            o.put("pos", pos);
            if (lastShown != null) o.put("last", lastShown);
            JSONArray a = new JSONArray();
            for (String k : order) a.put(k);
            o.put("order", a);
            return o.toString();
        } catch (Exception e) {
            return "";
        }
    }

    /** Restores a snapshot; missing or damaged text yields an empty deck (which sync fills in). */
    static PhotoDeck parse(String json, Random rng) {
        PhotoDeck d = new PhotoDeck(rng);
        if (json == null || json.isEmpty()) return d;
        try {
            JSONObject o = new JSONObject(json);
            d.folder = o.optString("folder", "");
            d.lastShown = o.has("last") && !o.isNull("last") ? o.optString("last", null) : null;
            JSONArray a = o.optJSONArray("order");
            Set<String> seen = new HashSet<>();
            if (a != null) {
                for (int i = 0; i < a.length(); i++) {
                    String k = a.optString(i, null);
                    if (k != null && !k.isEmpty() && seen.add(k)) d.order.add(k);
                }
            }
            int p = o.optInt("pos", 0);
            d.pos = Math.max(0, Math.min(p, d.order.size()));
            if (d.lastShown != null && d.lastShown.isEmpty()) d.lastShown = null;
        } catch (Exception e) {
            return new PhotoDeck(rng);
        }
        return d;
    }

    private List<String> shuffled(List<String> keys) {
        List<String> out = new ArrayList<>(keys);
        Collections.shuffle(out, rng);
        return out;
    }
}
