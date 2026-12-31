package com.gathin.tvhome;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * TV settings: photo wallpaper, photo screensaver, the source/visibility/order of the Home rows and the
 * YouTube channels. Built in code with the dark-glass look of the launcher: rounded cards, a warm bright
 * card under the D-pad focus, mint accents for section titles and the chosen values.
 */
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

    // Folder browser state (one dialog reused while walking the tree).
    private Dialog folderDialog;
    private File browserDir;
    private LinearLayout browserRows;
    private TextView browserPath, browserCount;
    private int browserGeneration;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        density = getResources().getDisplayMetrics().density;
        getWindow().setBackgroundDrawable(new ColorDrawable(0xFF0A0E14));
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundResource(R.drawable.settings_screen_bg);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(56), dp(26), dp(56), dp(34));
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

        addTitle("Wallpaper & Rows", PhotoLibrary.hasPermission(this)
                ? "OK changes a value. Changes save immediately."
                : "Photo access is off, so only the saved folder is listed.");

        addSection("WEATHER");
        addHint("Weather under the date on Home (MET Norway).");
        addRow("weather_city", "City", CustomizePrefs.weatherPlace(this), true, v -> showCitySearchDialog(), null);

        addSection("WALLPAPER");
        addRow("wallpaper", "Photo wallpaper", CustomizePrefs.wallpaperOn(this) ? "On" : "Off", false,
                v -> {
                    CustomizePrefs.setWallpaperOn(this, !CustomizePrefs.wallpaperOn(this));
                    build();
                }, null);
        String folder = CustomizePrefs.folder(this);
        int count = PhotoLibrary.images(this, folder).size();
        addRow("folder", "Folder", folderLabel(folder) + " (" + count + ")", true, v -> showFolderDialog(),
                (v, code, event) -> {
                    if (code == KeyEvent.KEYCODE_DPAD_RIGHT) { cycleFolder(1); return true; }
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT) { cycleFolder(-1); return true; }
                    return false;
                });
        addHint("Folder: OK edits the name or full path, or pick a folder. Left/Right picks a folder with photos.");
        addRow("interval", "Change every", durationLabel(CustomizePrefs.intervalSec(this)), false,
                v -> {
                    CustomizePrefs.setIntervalSec(this, nextIn(INTERVALS, CustomizePrefs.intervalSec(this)));
                    build();
                }, null);
        addRow("dim", "Darken photo", dimLabel(CustomizePrefs.dimPercent(this)), false,
                v -> {
                    CustomizePrefs.setDimPercent(this, nextIn(DIMS, CustomizePrefs.dimPercent(this)));
                    build();
                }, null);

        addSection("SCREENSAVER");
        addRow("saver", "Photo screensaver", CustomizePrefs.saverOn(this) ? "On" : "Off", false,
                v -> {
                    CustomizePrefs.setSaverOn(this, !CustomizePrefs.saverOn(this));
                    build();
                }, null);
        addRow("savermin", "Start after", CustomizePrefs.saverMinutes(this) + " min idle", false,
                v -> {
                    CustomizePrefs.setSaverMinutes(this, nextIn(SAVER_MINUTES, CustomizePrefs.saverMinutes(this)));
                    build();
                }, null);

        addSection("ROWS");
        addHint("OK: show / hide  ·  Left / Right: move the row  ·  Source rows edit the site link.");
        List<String> order = CustomizePrefs.rowOrder(this);
        for (int i = 0; i < order.size(); i++) {
            final String id = order.get(i);
            boolean on = CustomizePrefs.rowVisible(this, id);
            addRow("row_" + id, (i + 1) + ". " + CustomizePrefs.rowName(id), on ? "Shown" : "Hidden", false,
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
            if (CustomizePrefs.ROW_MOVIES.equals(id)) {
                addRow("row_src_movies", "Movies source",
                        CustomizePrefs.sourceValue(CustomizePrefs.moviesSource(this), "IMDb"), true,
                        v -> showSourceDialog(CustomizePrefs.ROW_MOVIES), null);
            } else if (CustomizePrefs.ROW_MATCHES.equals(id)) {
                addRow("row_src_matches", "Football 360 source",
                        CustomizePrefs.sourceValue(CustomizePrefs.matchesSource(this), "Football 360"), true,
                        v -> showSourceDialog(CustomizePrefs.ROW_MATCHES), null);
            }
        }

        addSection("YOUTUBE CHANNELS");
        addHint("New videos from these channels appear in the YouTube row. OK on a channel removes it.");
        List<String> channels = CustomizePrefs.youtubeChannels(this);
        for (String ch : channels) addChannelRow(ch);
        addAddChannelRow();

        addHint("Changes apply on Home after you go back.");
        focusLast();
    }

    // ---- building blocks -------------------------------------------------------------------------

    private void addTitle(String text, String subtitle) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(27f);
        t.setTextColor(Color.WHITE);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_bold));
        t.setLetterSpacing(-0.01f);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(6), 0, dp(6), 0);
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextSize(13f);
        s.setTextColor(0x99FFFFFF);
        s.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        s.setPadding(dp(6), dp(4), dp(6), dp(2));
        list.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addSection(String text) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(6), dp(18), dp(6), dp(8));
        View bar = new View(this);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xCC9FE0B9);
        g.setCornerRadius(dp(2));
        bar.setBackground(g);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(4), dp(14));
        blp.setMarginEnd(dp(10));
        head.addView(bar, blp);
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12.5f);
        t.setTextColor(0xCC9FE0B9);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        t.setLetterSpacing(0.16f);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        head.addView(t);
        list.addView(head, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addHint(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12.5f);
        t.setTextColor(0x8CFFFFFF);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        t.setPadding(dp(16), dp(2), dp(16), dp(8));
        list.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** One focusable glass row: title on the left, value (and a chevron when it opens a dialog) on the right. */
    private void addRow(String key, String title, String value, boolean chevron, View.OnClickListener click, View.OnKeyListener keys) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(11), dp(16), dp(11));
        row.setMinimumHeight(dp(54));
        row.setBackgroundResource(R.drawable.settings_choice_bg);
        row.setFocusable(true);
        row.setClickable(true);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15.5f);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        t.setTextColor(getColorStateList(R.color.settings_row_text));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setDuplicateParentStateEnabled(true);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextSize(13.5f);
            v.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
            v.setTextColor(getColorStateList(R.color.settings_row_value));
            v.setSingleLine(true);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            v.setDuplicateParentStateEnabled(true);
            v.setMaxWidth(Math.round(Math.min(300 * density,
                    getResources().getDisplayMetrics().widthPixels * 0.42f)));
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.setMarginStart(dp(12));
            row.addView(v, vlp);
        }
        if (chevron) {
            TextView c = new TextView(this);
            c.setText("›");
            c.setTextSize(20f);
            c.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
            c.setTextColor(getColorStateList(R.color.settings_row_value));
            c.setDuplicateParentStateEnabled(true);
            c.setIncludeFontPadding(false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(dp(8));
            row.addView(c, clp);
        }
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        rowViews.put(key, row);
        list.addView(row, lp);
    }

    /** A YouTube channel card: round monogram badge, the handle, and a red-tinted Remove chip. */
    private void addChannelRow(final String ch) {
        final String label = ch.startsWith("UC") ? ch : "@" + ch;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(12), dp(9));
        row.setMinimumHeight(dp(58));
        row.setBackgroundResource(R.drawable.settings_choice_bg);
        row.setFocusable(true);
        row.setClickable(true);
        row.setId(View.generateViewId());

        TextView badge = new TextView(this);
        badge.setText(badgeLetter(label));
        badge.setTextSize(15f);
        badge.setTypeface(getResources().getFont(R.font.vazirmatn_bold));
        badge.setTextColor(0xFF9FE0B9);
        badge.setGravity(Gravity.CENTER);
        badge.setBackgroundResource(R.drawable.channel_badge_bg);
        row.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextSize(15f);
        name.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        name.setTextColor(getColorStateList(R.color.settings_row_text));
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.setMarginStart(dp(12));
        row.addView(name, nlp);

        final TextView remove = new TextView(this);
        remove.setText("Remove");
        remove.setTextSize(12.5f);
        remove.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        remove.setLetterSpacing(0.02f);
        remove.setTextColor(getColorStateList(R.color.channel_remove_text));
        remove.setBackgroundResource(R.drawable.settings_remove_bg);
        remove.setGravity(Gravity.CENTER);
        remove.setPadding(dp(14), dp(8), dp(14), dp(8));
        remove.setFocusable(true);
        remove.setClickable(true);
        remove.setId(View.generateViewId());
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.setMarginStart(dp(10));
        row.addView(remove, rlp);

        // Left / Right crosses between the channel card and its Remove chip; Up / Down keep the default geometry walk.
        row.setNextFocusRightId(remove.getId());
        remove.setNextFocusLeftId(row.getId());

        View.OnClickListener act = v -> {
            CustomizePrefs.removeYoutubeChannel(this, ch);
            lastKey = "yt_add";
            build();
        };
        row.setOnClickListener(act);
        remove.setOnClickListener(act);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        rowViews.put("yt_" + ch, row);
        list.addView(row, lp);
    }

    private void addAddChannelRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(9), dp(16), dp(9));
        row.setMinimumHeight(dp(54));
        row.setBackgroundResource(R.drawable.settings_choice_bg);
        row.setFocusable(true);
        row.setClickable(true);

        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextSize(20f);
        plus.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        plus.setTextColor(0xFF9FE0B9);
        plus.setGravity(Gravity.CENTER);
        plus.setBackgroundResource(R.drawable.channel_badge_bg);
        row.addView(plus, new LinearLayout.LayoutParams(dp(36), dp(36)));

        TextView title = new TextView(this);
        title.setText("Add channel");
        title.setTextSize(15.5f);
        title.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        title.setTextColor(getColorStateList(R.color.settings_row_text));
        title.setSingleLine(true);
        title.setDuplicateParentStateEnabled(true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        nlp.setMarginStart(dp(12));
        row.addView(title, nlp);

        row.setOnClickListener(v -> showAddChannelDialog());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(8);
        rowViews.put("yt_add", row);
        list.addView(row, lp);
    }

    private static String badgeLetter(String label) {
        String s = label.startsWith("@") ? label.substring(1) : label;
        if (s.isEmpty()) return "?";
        return s.substring(0, 1).toUpperCase(java.util.Locale.ROOT);
    }

    // ---- glass dialogs ---------------------------------------------------------------------------

    /** Receives the text of a glass prompt; returns false to keep the dialog open with the error shown. */
    private interface SubmitHandler {
        boolean onSubmit(String text, TextView error);
    }

    private Dialog glassDialog(View panel, int maxWidthDp) {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(panel);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = Math.min(dp(maxWidthDp), Math.round(getResources().getDisplayMetrics().widthPixels * 0.64f));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(0.62f);
        }
        return dialog;
    }

    /**
     * One-input glass prompt (city, folder, source link, new channel). The field takes focus first; Down
     * leaves the field for the Save button (a single-line EditText would otherwise keep the D-pad), and
     * Enter / the keyboard's Done key submits.
     */
    private Dialog showGlassInputDialog(String title, String message, String value, String hint,
                                        String positive, String neutral, int inputType,
                                        final SubmitHandler submit, final Runnable neutralAction) {
        View panel = getLayoutInflater().inflate(R.layout.dialog_glass_input, null);
        ((TextView) panel.findViewById(R.id.title)).setText(title);
        TextView msg = panel.findViewById(R.id.message);
        if (message == null || message.isEmpty()) {
            msg.setVisibility(View.GONE);
        } else {
            msg.setText(message);
        }
        final EditText input = panel.findViewById(R.id.input);
        if (inputType != 0) input.setInputType(inputType);
        input.setText(value == null ? "" : value);
        input.setHint(hint == null ? "" : hint);
        input.setSelection(input.getText().length());
        final TextView error = panel.findViewById(R.id.error);
        final TextView neutralBtn = panel.findViewById(R.id.btnNeutral);
        final TextView neg = panel.findViewById(R.id.btnNegative);
        final TextView pos = panel.findViewById(R.id.btnPositive);
        pos.setText(positive);
        if (neutral != null) {
            neutralBtn.setVisibility(View.VISIBLE);
            neutralBtn.setText(neutral);
        }

        final Dialog dialog = glassDialog(panel, 560);
        pos.setOnClickListener(v -> {
            error.setVisibility(View.GONE);
            if (submit != null && !submit.onSubmit(input.getText().toString(), error)) return;
            dialog.dismiss();
        });
        neg.setOnClickListener(v -> dialog.dismiss());
        if (neutralAction != null) {
            neutralBtn.setOnClickListener(v -> {
                dialog.dismiss();
                neutralAction.run();
            });
        }

        // D-pad: Down leaves the field for the buttons; Enter or the IME's action submits.
        input.setNextFocusDownId(R.id.btnPositive);
        input.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                pos.requestFocus();
                return true;
            }
            return false;
        });
        input.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_GO
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                    && event.getAction() == KeyEvent.ACTION_DOWN)) {
                pos.performClick();
                return true;
            }
            return false;
        });
        boolean neutralVisible = neutralBtn.getVisibility() == View.VISIBLE;
        TextView first = neutralVisible ? neutralBtn : neg;
        first.setNextFocusLeftId(first.getId());
        if (neutralVisible) {
            neutralBtn.setNextFocusRightId(R.id.btnNegative);
            neg.setNextFocusLeftId(R.id.btnNeutral);
        } else {
            neg.setNextFocusLeftId(R.id.btnNegative);
        }
        neg.setNextFocusRightId(R.id.btnPositive);
        pos.setNextFocusLeftId(R.id.btnNegative);
        pos.setNextFocusRightId(R.id.btnPositive);
        neutralBtn.setNextFocusUpId(R.id.input);
        neg.setNextFocusUpId(R.id.input);
        pos.setNextFocusUpId(R.id.input);

        Window w = dialog.getWindow();
        if (w != null) w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        dialog.setOnShowListener(d -> input.requestFocus());
        dialog.show();
        return dialog;
    }

    /** A plain glass row for list dialogs (city results, folder browser). */
    private LinearLayout makeListRow(String title, String value, Runnable click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(11), dp(16), dp(11));
        row.setMinimumHeight(dp(48));
        row.setBackgroundResource(R.drawable.settings_choice_bg);
        row.setFocusable(true);
        row.setClickable(true);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15f);
        t.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        t.setTextColor(getColorStateList(R.color.settings_row_text));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setDuplicateParentStateEnabled(true);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (value != null && !value.isEmpty()) {
            TextView v = new TextView(this);
            v.setText(value);
            v.setTextSize(12.5f);
            v.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
            v.setTextColor(getColorStateList(R.color.settings_row_value));
            v.setSingleLine(true);
            v.setEllipsize(TextUtils.TruncateAt.END);
            v.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            v.setDuplicateParentStateEnabled(true);
            LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            vlp.setMarginStart(dp(12));
            row.addView(v, vlp);
        }
        row.setOnClickListener(v -> click.run());
        return row;
    }

    // ---- weather ---------------------------------------------------------------------------------

    private void showCitySearchDialog() {
        String current = CustomizePrefs.weatherPlace(this);
        showGlassInputDialog("Weather city", "Search by city name, then pick one of the results.",
                current, "City name, e.g. Tehran or Mashhad",
                "Search", null, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                (text, error) -> {
                    if (text == null || text.trim().isEmpty()) {
                        error.setText("Type a city name first.");
                        error.setVisibility(View.VISIBLE);
                        return false;
                    }
                    searchCity(text.trim());
                    return true;
                }, null);
    }

    private void searchCity(final String query) {
        lastKey = "weather_city";
        Toast.makeText(this, "Searching…", Toast.LENGTH_SHORT).show();
        if (searchBg.isShutdown()) return;
        searchBg.execute(() -> {
            List<Weather.Place> found = null;
            try {
                found = Weather.search(query);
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
                showCityResults(results);
            });
        });
    }

    private void showCityResults(final List<Weather.Place> results) {
        View panel = getLayoutInflater().inflate(R.layout.dialog_glass_list, null);
        ((TextView) panel.findViewById(R.id.title)).setText("Choose city");
        LinearLayout rows = panel.findViewById(R.id.rows);
        View scroll = panel.findViewById(R.id.scroll);
        ViewGroup.LayoutParams slp = scroll.getLayoutParams();
        slp.height = Math.round(getResources().getDisplayMetrics().heightPixels * 0.44f);
        scroll.setLayoutParams(slp);
        final Dialog dialog = glassDialog(panel, 480);
        dialog.findViewById(R.id.btnNegative).setOnClickListener(v -> {
            lastKey = "weather_city";
            dialog.dismiss();
        });
        int max = Math.min(results.size(), 8);
        for (int i = 0; i < max; i++) {
            final Weather.Place p = results.get(i);
            LinearLayout row = makeListRow(p.label, "", () -> {
                CustomizePrefs.setWeatherCity(this, p.name, p.lat, p.lon);
                lastKey = "weather_city";
                dialog.dismiss();
                build();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(7);
            rows.addView(row, lp);
        }
        final View first = rows.getChildCount() > 0 ? rows.getChildAt(0) : dialog.findViewById(R.id.btnNegative);
        dialog.setOnShowListener(d -> first.requestFocus());
        dialog.show();
    }

    // ---- wallpaper folder ------------------------------------------------------------------------

    private void showFolderDialog() {
        String current = CustomizePrefs.folder(this);
        final String absolute = PhotoLibrary.absolutePath(current);
        showGlassInputDialog("Wallpaper folder",
                "Type a folder name or a full path (e.g. /storage/emulated/0/MyPhotos), or press Browse to pick a folder.",
                absolute, "Pictures/Wallpapers",
                "Save", "Browse…", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                (text, error) -> {
                    String typed = text == null ? "" : text.trim();
                    if (typed.isEmpty()) {
                        error.setText("Enter a folder name or path.");
                        error.setVisibility(View.VISIBLE);
                        return false;
                    }
                    CustomizePrefs.setFolder(this, typed);
                    lastKey = "folder";
                    loadFolders();
                    build();
                    if (PhotoLibrary.images(this, CustomizePrefs.folder(this)).isEmpty()) {
                        Toast.makeText(this, "No photos found in that folder yet.", Toast.LENGTH_LONG).show();
                    }
                    return true;
                },
                this::showFolderBrowser);
    }

    /** In-app directory browser under shared storage: works on every TV, no system file picker needed. */
    private void showFolderBrowser() {
        File start = PhotoLibrary.folderFile(CustomizePrefs.folder(this));
        if (!start.isDirectory()) start = PhotoLibrary.storageRoot();
        browserDir = start;
        View panel = getLayoutInflater().inflate(R.layout.dialog_folder_browser, null);
        browserPath = panel.findViewById(R.id.path);
        browserCount = panel.findViewById(R.id.count);
        browserRows = panel.findViewById(R.id.rows);
        View scroll = panel.findViewById(R.id.scroll);
        ViewGroup.LayoutParams slp = scroll.getLayoutParams();
        slp.height = Math.max(dp(160), Math.round(getResources().getDisplayMetrics().heightPixels * 0.40f));
        scroll.setLayoutParams(slp);

        final Dialog dialog = glassDialog(panel, 640);
        folderDialog = dialog;
        panel.findViewById(R.id.btnCancel).setOnClickListener(v -> dialog.dismiss());
        panel.findViewById(R.id.btnType).setOnClickListener(v -> {
            dialog.dismiss();
            showFolderDialog();
        });
        panel.findViewById(R.id.btnSelect).setOnClickListener(v -> {
            if (browserDir == null || browserDir.equals(PhotoLibrary.storageRoot())) {
                Toast.makeText(this, R.string.folder_root_hint, Toast.LENGTH_SHORT).show();
                return;
            }
            CustomizePrefs.setFolder(this, browserDir.getAbsolutePath());
            lastKey = "folder";
            dialog.dismiss();
            loadFolders();
            build();
        });
        dialog.setOnDismissListener(d -> {
            if (folderDialog == dialog) folderDialog = null;
        });
        dialog.show();
        fillFolderBrowser(start);
    }

    private void fillFolderBrowser(final File dir) {
        browserDir = dir;
        final int gen = ++browserGeneration;
        final File root = PhotoLibrary.storageRoot();
        browserPath.setText(dir.getAbsolutePath());
        browserCount.setText(R.string.folder_loading);
        browserRows.removeAllViews();
        if (searchBg.isShutdown()) return;
        searchBg.execute(() -> {
            final boolean readable = dir.listFiles() != null;
            final List<File> dirs = readable ? PhotoLibrary.subFolders(dir) : new ArrayList<>();
            final String[] counts = new String[dirs.size()];
            for (int i = 0; i < dirs.size(); i++) {
                int n = PhotoLibrary.countImages(dirs.get(i));
                counts[i] = n == 0 ? getString(R.string.folder_no_photos)
                        : getString(R.string.folder_photos_count, n);
            }
            final int here = readable ? PhotoLibrary.countImages(dir) : 0;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || gen != browserGeneration || folderDialog == null
                        || !dir.equals(browserDir)) return;
                browserRows.removeAllViews();
                browserPath.setText(dir.getAbsolutePath());
                if (!readable) {
                    browserCount.setText(R.string.folder_unreadable);
                } else if (dir.equals(root)) {
                    browserCount.setText(R.string.folder_root_hint);
                } else {
                    browserCount.setText(here == 0 ? getString(R.string.folder_no_photos)
                            : getString(R.string.folder_photos_count, here));
                }
                View firstSub = null;
                if (!dir.equals(root)) {
                    final File parent = dir.getParentFile();
                    LinearLayout up = makeListRow("↑  " + getString(R.string.folder_up), folderPath(parent),
                            () -> { if (parent != null) fillFolderBrowser(parent); });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = dp(6);
                    browserRows.addView(up, lp);
                }
                for (int i = 0; i < dirs.size(); i++) {
                    final File d = dirs.get(i);
                    LinearLayout row = makeListRow(d.getName() + "/", counts[i], () -> fillFolderBrowser(d));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.bottomMargin = dp(6);
                    browserRows.addView(row, lp);
                    if (firstSub == null) firstSub = row;
                }
                if (readable && dirs.isEmpty()) {
                    TextView none = new TextView(this);
                    none.setText(R.string.folder_no_subfolders);
                    none.setTextSize(13f);
                    none.setTextColor(0x8CFFFFFF);
                    none.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
                    none.setPadding(dp(18), dp(10), dp(18), dp(10));
                    browserRows.addView(none);
                }
                final View target = firstSub != null ? firstSub
                        : browserRows.getChildCount() > 0 ? browserRows.getChildAt(0)
                        : folderDialog.findViewById(R.id.btnSelect);
                if (target != null) target.post(target::requestFocus);
            });
        });
    }

    /** "/storage/emulated/0/Pictures/Family" shown as "/Pictures/Family" in the browser. */
    private String folderPath(File f) {
        if (f == null) return "";
        File root = PhotoLibrary.storageRoot();
        if (f.equals(root)) return "/";
        String rootAbs = root.getAbsolutePath();
        String abs = f.getAbsolutePath();
        if (abs.startsWith(rootAbs)) return "/" + abs.substring(rootAbs.length());
        return f.getName();
    }

    // ---- row sources -----------------------------------------------------------------------------

    private void showSourceDialog(final String rowId) {
        final boolean movies = CustomizePrefs.ROW_MOVIES.equals(rowId);
        final String current = movies ? CustomizePrefs.moviesSource(this) : CustomizePrefs.matchesSource(this);
        final String defaultLabel = movies ? "IMDb" : "Football 360";
        final String defaultUrl = movies ? RowFeed.IMDB_DEFAULT_SOURCE : RowFeed.FOOTBALL_DEFAULT_SOURCE;
        final String key = movies ? "row_src_movies" : "row_src_matches";
        showGlassInputDialog(
                movies ? "Movies source" : "Football 360 source",
                "Leave empty for the built-in " + defaultLabel + " source (" + defaultUrl + "). "
                        + "Or enter a website, an RSS/Atom feed link or a JSON feed link. A plain website opens as a link.",
                current,
                "Default: " + defaultUrl,
                "Save", "Reset to default", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                (text, error) -> {
                    String url = RowFeed.normalizeUrl(text);
                    if (url == null) {
                        error.setText("Enter a valid http(s) link, or leave empty for the default.");
                        error.setVisibility(View.VISIBLE);
                        return false;
                    }
                    if (movies) CustomizePrefs.setMoviesSource(this, url);
                    else CustomizePrefs.setMatchesSource(this, url);
                    lastKey = key;
                    build();
                    return true;
                },
                () -> {
                    if (movies) CustomizePrefs.setMoviesSource(this, "");
                    else CustomizePrefs.setMatchesSource(this, "");
                    lastKey = key;
                    build();
                });
    }

    // ---- youtube channels ------------------------------------------------------------------------

    private void showAddChannelDialog() {
        showGlassInputDialog("Add YouTube channel",
                "Paste a channel link, @handle or channel ID. Its new videos appear in the YouTube row.",
                "", "https://youtube.com/@channel or channel ID",
                "Add", null, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI,
                (text, error) -> {
                    if (CustomizePrefs.normalizeChannel(text).isEmpty()) {
                        error.setText("Enter a channel link, @handle or channel ID.");
                        error.setVisibility(View.VISIBLE);
                        return false;
                    }
                    CustomizePrefs.addYoutubeChannel(this, text);
                    lastKey = "yt_add";
                    build();
                    return true;
                }, null);
    }

    // ---- helpers ---------------------------------------------------------------------------------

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
}
