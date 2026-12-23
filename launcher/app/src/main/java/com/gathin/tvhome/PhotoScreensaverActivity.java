package com.gathin.tvhome;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Idle screensaver: the chosen folder's photos rotating full screen with clock, date and today's poem. */
public class PhotoScreensaverActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ImageView[] views = new ImageView[2];
    private final ExecutorService decoder = Executors.newSingleThreadExecutor();
    private final Runnable next = this::loadNext;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateClock();
            handler.postDelayed(this, 1000);
        }
    };
    private List<Uri> uris;
    private TextView clock, dateText, poemText;
    private String dayKey = "";
    private int showIndex;
    private long intervalMs = 30000;
    private boolean active;
    private boolean loading;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        for (int i = 0; i < 2; i++) {
            ImageView v = new ImageView(this);
            v.setScaleType(ImageView.ScaleType.FIT_CENTER);
            v.setAlpha(0f);
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            root.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            views[i] = v;
        }

        float d = getResources().getDisplayMetrics().density;
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundResource(R.drawable.screensaver_glass);
        int pad = (int) (16 * d);
        panel.setPadding(pad, pad, pad, pad);
        panel.setGravity(Gravity.BOTTOM | Gravity.START);

        clock = new TextView(this);
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(42f);
        clock.setShadowLayer(10 * d, 0, 2 * d, 0xB3000000);
        clock.setTypeface(getResources().getFont(R.font.vazirmatn_medium));
        clock.setIncludeFontPadding(false);
        panel.addView(clock);

        dateText = new TextView(this);
        dateText.setTextColor(0xE6FFFFFF);
        dateText.setTextSize(18f);
        dateText.setShadowLayer(8 * d, 0, 2 * d, 0xCC000000);
        dateText.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        dateText.setPadding(0, (int) (5 * d), 0, 0);
        panel.addView(dateText);

        poemText = new TextView(this);
        poemText.setTextColor(0xF2FFFFFF);
        poemText.setTextSize(14f);
        poemText.setLineSpacing(1 * d, 1.05f);
        poemText.setShadowLayer(8 * d, 0, 2 * d, 0xCC000000);
        poemText.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        poemText.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        poemText.setGravity(Gravity.RIGHT);
        poemText.setPadding(0, (int) (8 * d), 0, 0);
        panel.addView(poemText);

        TextView hint = new TextView(this);
        hint.setText("برای خروج، دکمه‌ای از ریموت را بزنید");
        hint.setTextColor(0xB3FFFFFF);
        hint.setTextSize(11f);
        hint.setTypeface(getResources().getFont(R.font.vazirmatn_regular));
        hint.setPadding(0, (int) (9 * d), 0, 0);
        panel.addView(hint);

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.BOTTOM | Gravity.START;
        int margin = (int) (30 * d);
        lp.leftMargin = margin;
        lp.rightMargin = margin;
        lp.bottomMargin = margin;
        root.addView(panel, lp);

        root.setOnClickListener(v -> finish());
        setContentView(root);
        uris = PhotoLibrary.images(this, CustomizePrefs.folder(this));
        intervalMs = CustomizePrefs.intervalSec(this) * 1000L;
        updateClock();
    }

    @Override
    protected void onResume() {
        super.onResume();
        active = true;
        handler.post(tick);
        if (uris != null && !uris.isEmpty()) handler.post(next);
    }

    @Override
    protected void onPause() {
        active = false;
        handler.removeCallbacks(tick);
        handler.removeCallbacks(next);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        decoder.shutdownNow();
        super.onDestroy();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            finish();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        finish();
    }

    private void updateClock() {
        LocalTime t = LocalTime.now();
        clock.setText(Shamsi.fa(t.getHour()) + ":" + (t.getMinute() < 10 ? "۰" : "") + Shamsi.fa(t.getMinute()));
        updateDay();
    }

    /** Date and poem follow the calendar day, including while the screensaver stays open past midnight. */
    private void updateDay() {
        LocalDate today = LocalDate.now();
        String key = today.toString();
        if (key.equals(dayKey)) return;
        dayKey = key;
        dateText.setText(Shamsi.todayFa());
        Poem.Entry p = Poem.forDay(this, today);
        SpannableStringBuilder sb = new SpannableStringBuilder(p.verse);
        int poetStart = sb.length();
        sb.append("\n").append(p.poet);
        sb.setSpan(new RelativeSizeSpan(0.82f), poetStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(0xB3FFFFFF), poetStart, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        poemText.setText(sb);
    }

    private void loadNext() {
        if (!active || loading || uris == null || uris.isEmpty()) return;
        loading = true;
        final int slot = showIndex;
        final int count = uris.size();
        decoder.execute(() -> {
            // Same committed rotation index as Home's wallpaper; skip unreadable files and only commit
            // once the photo is shown, so leaving the screensaver mid-load does not lose a photo.
            int cursor = PhotoLibrary.currentPhotoIndex(this);
            Bitmap bmp = null;
            int shown = -1;
            for (int tries = 0; tries < count && bmp == null; tries++) {
                int i = PhotoLibrary.advanceIndex(cursor, count);
                if (i < 0) break;
                cursor = i;
                bmp = PhotoLibrary.decode(this, uris.get(i), 1280, 720);
                if (bmp != null) shown = i;
            }
            final Bitmap result = bmp;
            final int resultIndex = shown;
            handler.post(() -> {
                loading = false;
                if (!active) {
                    if (result != null) result.recycle();
                    return;
                }
                if (result != null && views[slot] != null) {
                    PhotoLibrary.setPhotoIndex(this, resultIndex);
                    ImageView v = views[slot];
                    ImageView old = views[1 - slot];
                    PhotoLibrary.applyPhotoScale(v, result);
                    v.setImageBitmap(result);
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setDuration(700).start();
                    if (old != null) old.animate().alpha(0f).setDuration(700)
                            .withEndAction(() -> old.setImageDrawable(null)).start();
                    showIndex = 1 - slot;
                }
                handler.removeCallbacks(next);
                if (active) handler.postDelayed(next, intervalMs);
            });
        });
    }
}
