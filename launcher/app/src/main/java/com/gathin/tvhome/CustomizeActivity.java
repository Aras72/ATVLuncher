package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** TV settings: photo wallpaper, photo screensaver, and order/visibility of the Home sections. */
public class CustomizeActivity extends Activity {
    private static final int[] INTERVALS = {15, 30, 60, 120, 300};
    private static final int[] DIMS = {0, 25, 35, 50, 65};
    private static final int[] SAVER_MINUTES = {1, 3, 5, 10, 15, 30};

    private LinearLayout list;
    private final Map<String, View> rowViews = new LinkedHashMap<>();
    private final List<String> folders = new ArrayList<>();
    private int folderIndex;
    private String lastKey;
    private float density;
    private final ExecutorService searchBg = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF0A0E14));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(0xFF0A0E14);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(56), dp(24), dp(56), dp(26));
        scroll.addView(list);
        setContentView(scroll);
        if (!PhotoLibrary.hasPermission(this)) {
            requestPermissions(new String[]{PhotoLibrary.permission()}, 1);
        }
        loadFolders();
        build();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // Home was built without any photo; tell it to rebuild so PhotoWallpaper loads the folder right away.
        if (grantResults.length > 0 && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            CustomizePrefs.touch(this);
        }
        loadFolders();
        build();
    }

    @Override
    protected void onDestroy() {
        searchBg.shutdownNow();
        super.onDestroy();
    }

    private int dp(int v) {
        return Math.round(v * density);
    }

    private void loadFolders() {
        folders.clear();
        folders.addAll(PhotoLibrary.folders(this));
        String saved = CustomizePrefs.folder(this);
        if (folders.isEmpty()) folders.add(saved);
        if (!folders.contains(saved)) folders.add(0, saved);
        folderIndex = Math.max(0, folders.indexOf(saved));
    }

    private void build() {
        list.removeAllViews();
        rowViews.clear();

        addTitle("Wallpaper & Rows");
        addHint(PhotoLibrary.hasPermission(this)
                ? "OK changes a value. Changes save immediately."
                : "Photo access is off, so only the saved folder is listed.");

        addSection("WEATHER");
        addHint("Weather under the date on Home (MET Norway).");
        addRow("weather_city", "City", CustomizePrefs.weatherPlace(this), v -> showCitySearchDialog(), null);

        addSection("WALLPAPER");
        addRow("wallpaper", "Photo wallpaper", CustomizePrefs.wallpaperOn(this) ? "On" : "Off",
                v -> {
                    CustomizePrefs.setWallpaperOn(this, !CustomizePrefs.wallpaperOn(this));
                    build();
                }, null);
        String folder = CustomizePrefs.folder(this);
        int count = PhotoLibrary.images(this, folder).size();
        addRow("folder", "Folder", folderLabel(folder) + " (" + count + ")", v -> showFolderDialog(),
                (v, code, event) -> {
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { cycleFolder(1); return true; }
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT) { cycleFolder(-1); return true; }
                    return false;
                });
        addHint("Folder: OK edits the path · Left/Right picks a folder with photos.");
        addRow("interval", "Change every", durationLabel(CustomizePrefs.intervalSec(this)),
                v -> {
                    CustomizePrefs.setIntervalSec(this, nextIn(INTERVALS, CustomizePrefs.intervalSec(this)));
                    build();
                }, null);
        addRow("dim", "Darken photo", dimLabel(CustomizePrefs.dimPercent(this)),
                v -> {
                    CustomizePrefs.setDimPercent(this, nextIn(DIMS, CustomizePrefs.dimPercent(this)));
                    build();
                }, null);

        addSection("SCREENSAVER");
        addRow("saver", "Photo screensaver", CustomizePrefs.saverOn(this) ? "On" : "Off",
                v -> {
                    CustomizePrefs.setSaverOn(this, !CustomizePrefs.saverOn(this));
                    build();
                }, null);
        addRow("savermin", "Start after", CustomizePrefs.saverMinutes(this) + " min idle",
                v -> {
                    CustomizePrefs.setSaverMinutes(this, nextIn(SAVER_MINUTES, CustomizePrefs.saverMinutes(this)));
                    build();
                }, null);

        addSection("ROWS");
        addHint("OK: show / hide  ·  Left / Right: move");
        List<String> order = CustomizePrefs.rowOrder(this);
        for (int i = 0; i < order.size(); i++) {
            final String id = order.get(i);
            boolean on = CustomizePrefs.rowVisible(this, id);
            addRow("row_" + id, (i + 1) + ". " + CustomizePrefs.rowName(id), on ? "Shown" : "Hidden",
                    v -> {
                        CustomizePrefs.setVisible(this, id, !CustomizePrefs.rowVisible(this, id));
                        build();
                    }, (v, code, event) -> {
                        int dir = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0;
                        if (dir == 0) return false;
                        List<String> now = CustomizePrefs.rowOrder(this);
                        int from = now.indexOf(id), to = from + dir;
                        if (from < 0 || to < 0 || to >= now.size()) return true;
                        Collections.swap(now, from, to);
                        CustomizePrefs.setOrder(this, now);
                        build();
                        return true;
                    });
        }

        addSection("YOUTUBE CHANNELS");
        addHint("New videos from these channels appear in the YouTube row.");
        List<String> channels = CustomizePrefs.youtubeChannels(this);
        for (String ch : channels) {
            addRow("yt_" + ch, ch.startsWith("UC") ? ch : "@" + ch, "Remove", v -> {
                CustomizePrefs.removeYoutubeChannel(this, ch);
                build();
            }, null);
        }
        addRow("yt_add", "+ Add channel", "", v -> showAddChannelDialog(), null);

        addHint("Changes apply on Home after you go back.");
        focusLast();
    }

    private void showAddChannelDialog() {
        final EditText edit = new EditText(this);
        edit.setHint("https://youtube.com/@channel or channel ID");
        edit.setSingleLine(true);
        edit.setTextSize(16f);
        edit.setTextColor(Color.WHITE);
        edit.setHintTextColor(0x80FFFFFF);
        int pad = dp(18);
        edit.setPadding(pad, pad, pad, pad);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Add YouTube channel")
                .setView(edit)
                .setPositiveButton("Add", (d, w) -> {
                    CustomizePrefs.addYoutubeChannel(this, edit.getText().toString());
                    lastKey = "yt_add";
                    build();
                })
                .setNegativeButton("Cancel", (d, w) -> lastKey = "yt_add")
                .create();
        dialog.setOnShowListener(d -> {
            edit.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
        });
        dialog.show();
    }

    private void showCitySearchDialog() {
        String current = CustomizePrefs.weatherPlace(this);
        final EditText edit = dialogInput(current);
        edit.setHint("City name, e.g. Tehran or Mashhad");
        edit.setSelectAllOnFocus(true);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Weather city")
                .setMessage("Search by city name, then pick one of the results.")
                .setView(edit)
                .setPositiveButton("Search", (d, w) -> searchCity(edit.getText().toString()))
                .setNegativeButton("Cancel", (d, w) -> lastKey = "weather_city")
                .create();
        showInputDialog(dialog, edit);
    }

    private void searchCity(final String query) {
        lastKey = "weather_city";
        final String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            Toast.makeText(this, "Type a city name first.", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Searching…", Toast.LENGTH_SHORT).show();
        if (searchBg.isShutdown()) return;
        searchBg.execute(() -> {
            List<Weather.Place> found = null;
            try {
                found = Weather.search(q);
            } catch (Exception ignored) {
                // Toast below tells the user to check the connection.
            }
            final List<Weather.Place> results = found;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (results == null) {
                    Toast.makeText(this, "City search failed. Check the connection.", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (results.isEmpty()) {
                    Toast.makeText(this, "City not found.", Toast.LENGTH_SHORT).show();
                    return;
                }
                String[] labels = new String[results.size()];
                for (int i = 0; i < labels.length; i++) labels[i] = results.get(i).label;
                new AlertDialog.Builder(this)
                        .setTitle("Choose city")
                        .setItems(labels, (d, which) -> {
                            Weather.Place p = results.get(which);
                            CustomizePrefs.setWeatherCity(this, p.name, p.lat, p.lon);
                            lastKey = "weather_city";
                            build();
                        })
                        .setNegativeButton("Cancel", (d, w) -> lastKey = "weather_city")
                        .show();
            });
        });
    }

    private void showFolderDialog() {
        String current = CustomizePrefs.folder(this);
        final EditText edit = dialogInput(current.substring(0, current.length() - 1));
        edit.setHint("Pictures/Wallpapers");
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Wallpaper folder")
                .setMessage("Shared-storage folder, e.g. Pictures/Wallpapers")
                .setView(edit)
                .setPositiveButton("Save", (d, w) -> {
                    CustomizePrefs.setFolder(this, edit.getText().toString());
                    lastKey = "folder";
                    loadFolders();
                    build();
                })
                .setNegativeButton("Cancel", (d, w) -> lastKey = "folder")
                .create();
        showInputDialog(dialog, edit);
    }

    private EditText dialogInput(String value) {
        EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setInputType(InputType.TYPE_CLASS_TEXT);
        edit.setText(value);
        edit.setTextSize(16f);
        edit.setTextColor(Color.WHITE);
        edit.setHintTextColor(0x80FFFFFF);
        int pad = dp(18);
        edit.setPadding(pad, pad, pad, pad);
        return edit;
    }

    private void showInputDialog(AlertDialog dialog, EditText edit) {
        dialog.setOnShowListener(d -> {
            edit.requestFocus();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            }
        });
        dialog.show();
    }

    private static String folderLabel(String folder) {
        String f = folder.endsWith("/") ? folder.substring(0, folder.length() - 1) : folder;
        return f.replace("/", " / ");
    }

    private void cycleFolder(int dir) {
        if (folders.size() <= 1) return;
        folderIndex = (folderIndex + dir + folders.size()) % folders.size();
        CustomizePrefs.setFolder(this, folders.get(folderIndex));
        build();
    }

    private void focusLast() {
        View target = lastKey != null ? rowViews.get(lastKey) : null;
        if (target == null && !rowViews.isEmpty()) target = rowViews.values().iterator().next();
        if (target != null) {
            final View f = target;
            f.post(f::requestFocus);
        }
    }

    private static int nextIn(int[] values, int current) {
        for (int i = 0; i < values.length; i++) if (values[i] == current) return values[(i + 1) % values.length];
        return values[0];
    }

    private static String durationLabel(int sec) {
        if (sec >= 60 && sec % 60 == 0) return (sec / 60) + " min";
        return sec + " sec";
    }

    private static String dimLabel(int dim) {
        return dim == 0 ? "None" : dim + "%";
    }

    private void addTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(24f);
        t.setTextColor(Color.WHITE);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_bold));
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(10), 0, dp(10), dp(4));
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addSection(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12f);
        t.setTextColor(0xCC9FE0B9);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        t.setLetterSpacing(0.12f);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(10), dp(12), dp(10), dp(4));
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addHint(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12f);
        t.setTextColor(0x99FFFFFF);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(10), dp(1), dp(10), dp(4));
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addRow(String key, String title, String value, View.OnClickListener click, View.OnKeyListener keys) {
        TextView row = new TextView(this);
        row.setText(title + "   ·   " + value);
        row.setTextSize(15f);
        row.setTextColor(Color.WHITE);
        row.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        row.setPadding(dp(16), 0, dp(16), 0);
        row.setMinHeight(dp(44));
        row.setBackgroundResource(R.drawable.settings_choice_bg);
        row.setFocusable(true);
        row.setClickable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setOnClickListener(v -> {
            lastKey = key;
            click.onClick(v);
        });
        if (keys != null) {
            row.setOnKeyListener((v, code, event) -> {
                if (event.getAction() != KeyEvent.ACTION_DOWN) return false;
                lastKey = key;
                return keys.onKey(v, code, event);
            });
        }
        rowViews.put(key, row);
        list.addView(row, lp);
    }
}
