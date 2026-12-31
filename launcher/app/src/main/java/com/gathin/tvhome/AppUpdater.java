package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

/**
 * In-app updates from GitHub Releases: reads latest.json, asks in Persian, downloads the release
 * APK into cache/updates, checks its size and SHA-256, and installs it with the PackageInstaller
 * session API. The APK carries no token: both URLs are public.
 *
 * The pure helpers (parseLatest, parseApiLatestJsonUrl, isNewer, sha256Hex, ...) use no Android
 * state and are covered by AppUpdaterTest; the rest runs the dialogs on the launcher's UI thread.
 */
final class AppUpdater {

    static final String LATEST_JSON_URL = "https://github.com/Aras72/ATVLuncher/releases/latest/download/latest.json";
    static final String API_LATEST_URL = "https://api.github.com/repos/Aras72/ATVLuncher/releases/latest";
    private static final String TAG = "AppUpdater";
    private static final String USER_AGENT = "ATVLuncher";
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 15000;
    private static final int MAX_NOTES_CHARS = 500;

    /** One release entry, parsed from latest.json. */
    static final class Release {
        final long versionCode;
        final String versionName, tag, apkUrl, sha256, notes;

        Release(long versionCode, String versionName, String tag, String apkUrl, String sha256, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.tag = tag;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.notes = notes;
        }
    }

    /** Download progress callback: percent 0..100 and whether the server sent a content length. */
    interface ProgressSink {
        void onProgress(int percent, boolean hasTotal);
    }

    /** The bytes do not match the SHA-256 published in latest.json. */
    static final class ChecksumException extends IOException {
        ChecksumException(String message) {
            super(message);
        }
    }

    /** Loaded on first UI post only: the pure helpers must stay usable in plain JVM tests. */
    private static final class MainThread {
        static final Handler HANDLER = new Handler(Looper.getMainLooper());
    }

    /** APK already downloaded and waiting for the user to allow installing unknown apps. */
    private static String pendingApk;

    private AppUpdater() {
    }

    // ---- pure helpers (AppUpdaterTest) ---------------------------------------------------------

    /** Parses latest.json; rejects entries without versionCode, versionName, an https apkUrl or a SHA-256. */
    static Release parseLatest(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        if (!o.has("versionCode")) throw new JSONException("versionCode missing");
        long code = o.optLong("versionCode", -1);
        String versionName = o.optString("versionName", "").trim();
        String apkUrl = o.optString("apkUrl", "").trim();
        String sha = normalizeSha(o.optString("sha256", ""));
        String tag = o.optString("tag", "").trim();
        String notes = o.optString("notes", "").trim();
        if (code <= 0) throw new JSONException("versionCode invalid");
        if (versionName.isEmpty()) throw new JSONException("versionName missing");
        if (!apkUrl.startsWith("https://")) throw new JSONException("apkUrl must be https");
        if (!isSha256(sha)) throw new JSONException("sha256 invalid");
        if (tag.isEmpty()) tag = "v" + versionName;
        return new Release(code, versionName, tag, apkUrl, sha, notes);
    }

    /** The browser_download_url of the latest.json asset in a GitHub "releases/latest" response (API fallback). */
    static String parseApiLatestJsonUrl(String apiJson) throws JSONException {
        JSONObject o = new JSONObject(apiJson);
        JSONArray assets = o.optJSONArray("assets");
        if (assets == null) return null;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            if ("latest.json".equals(a.optString("name"))) {
                String url = a.optString("browser_download_url", "").trim();
                if (url.startsWith("https://")) return url;
            }
        }
        return null;
    }

    /** A release is newer only when its numeric versionCode is greater than the installed one. */
    static boolean isNewer(long latestVersionCode, long installedVersionCode) {
        return latestVersionCode > installedVersionCode;
    }

    /** Lower-case hex SHA-256 of the bytes. */
    static String sha256Hex(byte[] data) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);   // every Android/JVM runtime has SHA-256
        }
    }

    /** Lower-case hex SHA-256 of a file's contents. */
    static String sha256Hex(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16384];
            try (InputStream in = new FileInputStream(file)) {
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            return hex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** "sha256:ABC..." or " ABC... " -> lower-case 64-digit hex. */
    static String normalizeSha(String sha) {
        String s = sha == null ? "" : sha.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("sha256:")) s = s.substring("sha256:".length()).trim();
        return s;
    }

    static boolean isSha256(String sha) {
        if (sha == null || sha.length() != 64) return false;
        for (int i = 0; i < sha.length(); i++) {
            char c = sha.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) return false;
        }
        return true;
    }

    /** A file-name-safe version string: "3.9" stays "3.9", anything odd becomes '_'. */
    static String safeFileName(String name) {
        if (name == null) return "";
        StringBuilder out = new StringBuilder(name.length());
        for (int i = 0; i < name.length() && out.length() < 32; i++) {
            char c = name.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || c == '.' || c == '_' || c == '-';
            out.append(ok ? c : '_');
        }
        return out.toString();
    }

    /** 0..100 download progress; 0 when the server gave no length. */
    static int percent(long done, long total) {
        if (total <= 0) return 0;
        long p = done * 100 / total;
        if (p < 0) return 0;
        if (p > 100) return 100;
        return (int) p;
    }

    /** Latin digits to Persian digits, e.g. "3.9" -> "۳.۹", "45" -> "۴۵". */
    static String faDigits(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out.append(c >= '0' && c <= '9' ? (char) ('۰' + (c - '0')) : c);
        }
        return out.toString();
    }

    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            out.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
        }
        return out.toString();
    }

    private static void runOnUi(Runnable action) {
        MainThread.HANDLER.post(action);
    }

    // ---- network -------------------------------------------------------------------------------

    private static String fetchText(String url, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(CONNECT_TIMEOUT_MS);
        c.setReadTimeout(READ_TIMEOUT_MS);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int code = c.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            StringBuilder body = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null && body.length() < 65536) body.append(line).append('\n');
            }
            return body.toString();
        } finally {
            c.disconnect();
        }
    }

    /** Network step: latest.json from the release download URL, else the latest.json asset of the GitHub API. */
    static Release fetchLatest() throws IOException, JSONException {
        String firstFailure;
        try {
            return parseLatest(fetchText(LATEST_JSON_URL, "application/json"));
        } catch (IOException e) {
            firstFailure = e.toString();
        } catch (JSONException e) {
            firstFailure = "latest.json invalid: " + e.getMessage();
        }
        try {
            String api = fetchText(API_LATEST_URL, "application/vnd.github+json");
            String asset = parseApiLatestJsonUrl(api);
            if (asset == null) throw new IOException("latest.json asset missing from the latest release");
            return parseLatest(fetchText(asset, "application/json"));
        } catch (IOException | JSONException e) {
            throw new IOException("update check failed after " + firstFailure, e);
        }
    }

    // ---- check ---------------------------------------------------------------------------------

    /** "بررسی به‌روزرسانی" from the Settings hold-OK menu: checks on a worker, answers on the UI thread. */
    static void checkForUpdates(Activity activity) {
        final AlertDialog checking = new AlertDialog.Builder(activity)
                .setTitle(R.string.check_updates)
                .setMessage(R.string.update_checking)
                .setCancelable(true)
                .create();
        checking.show();
        new Thread(() -> {
            try {
                final Release release = fetchLatest();
                runOnUi(() -> {
                    dismissQuietly(checking);
                    if (!alive(activity)) return;
                    long installed = installedVersionCode(activity);
                    if (isNewer(release.versionCode, installed)) showAvailable(activity, release, installed);
                    else showUpToDate(activity);
                });
            } catch (Exception e) {
                Log.w(TAG, "update check failed", e);
                runOnUi(() -> {
                    dismissQuietly(checking);
                    if (!alive(activity)) return;
                    new AlertDialog.Builder(activity)
                            .setTitle(R.string.update_check_failed_title)
                            .setMessage(R.string.update_check_failed)
                            .setPositiveButton(R.string.update_ok, null)
                            .show();
                });
            }
        }, "update-check").start();
    }

    private static long installedVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return info.getLongVersionCode();
            return info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return -1;
        }
    }

    private static String installedVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    private static void showUpToDate(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_up_to_date_title)
                .setMessage(activity.getString(R.string.update_up_to_date, faDigits(installedVersionName(activity))))
                .setPositiveButton(R.string.update_ok, null)
                .show();
    }

    private static void showAvailable(Activity activity, Release release, long installed) {
        String notes = release.notes == null ? "" : release.notes.trim();
        if (notes.length() > MAX_NOTES_CHARS) notes = notes.substring(0, MAX_NOTES_CHARS).trim() + "\n…";
        if (notes.isEmpty()) notes = activity.getString(R.string.update_notes_empty);
        String installedName = installedVersionName(activity);
        if (installedName.isEmpty()) installedName = Long.toString(installed);
        String body = activity.getString(R.string.update_available_body,
                faDigits(installedName), faDigits(release.versionName), notes);
        new AlertDialog.Builder(activity)
                .setTitle(activity.getString(R.string.update_available_title, faDigits(release.versionName)))
                .setMessage(body)
                .setPositiveButton(R.string.update_download_install, (d, w) -> downloadAndInstall(activity, release))
                .setNegativeButton(R.string.update_close, null)
                .show();
    }

    // ---- download ------------------------------------------------------------------------------

    private static void downloadAndInstall(Activity activity, Release release) {
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(activity, 24);
        box.setPadding(pad, pad, pad, pad);
        TextView label = new TextView(activity);
        label.setText(R.string.update_download_started);
        ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setIndeterminate(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(activity, 16);
        box.addView(label);
        box.addView(bar, lp);
        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle(R.string.check_updates)
                .setView(box)
                .setCancelable(false)
                .create();
        progress.show();

        new Thread(() -> {
            try {
                File apk = downloadApk(activity, release, (pct, hasTotal) -> runOnUi(() -> {
                    if (!alive(activity)) return;
                    bar.setIndeterminate(!hasTotal);
                    if (hasTotal) bar.setProgress(pct);
                    if (hasTotal) {
                        label.setText(activity.getString(R.string.update_downloading, faDigits(Integer.toString(pct))));
                    }
                }));
                runOnUi(() -> {
                    dismissQuietly(progress);
                    if (!alive(activity)) return;
                    installApk(activity, apk);
                });
            } catch (ChecksumException e) {
                Log.w(TAG, "update checksum failed", e);
                runOnUi(() -> {
                    dismissQuietly(progress);
                    if (alive(activity)) showDownloadFailed(activity, R.string.update_checksum_failed);
                });
            } catch (Exception e) {
                Log.w(TAG, "update download failed", e);
                runOnUi(() -> {
                    dismissQuietly(progress);
                    if (alive(activity)) showDownloadFailed(activity, R.string.update_download_failed);
                });
            }
        }, "update-download").start();
    }

    /** Blocking download: cache/updates/ATVLuncher-v<version>.apk, checked for size and SHA-256. */
    private static File downloadApk(Context context, Release release, ProgressSink sink) throws IOException {
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File apk = new File(dir, "ATVLuncher-v" + safeFileName(release.versionName) + ".apk");
        File part = new File(dir, apk.getName() + ".part");
        if (part.exists() && !part.delete()) throw new IOException("cannot clear old download");

        HttpURLConnection c = (HttpURLConnection) new URL(release.apkUrl).openConnection();
        c.setInstanceFollowRedirects(true);
        c.setConnectTimeout(CONNECT_TIMEOUT_MS);
        c.setReadTimeout(READ_TIMEOUT_MS);
        c.setRequestProperty("Accept", "application/octet-stream");
        c.setRequestProperty("User-Agent", USER_AGENT);
        try {
            int code = c.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            long total = c.getContentLengthLong();
            if (total > 0 && dir.getUsableSpace() > 0 && total > dir.getUsableSpace()) {
                throw new IOException("not enough free space");
            }
            MessageDigest md;
            try {
                md = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
            long done = 0;
            int lastPct = -1;
            try (InputStream in = c.getInputStream();
                 OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    md.update(buf, 0, n);
                    done += n;
                    int pct = percent(done, total);
                    if (pct != lastPct) {
                        lastPct = pct;
                        sink.onProgress(pct, total > 0);
                    }
                }
            }
            if (total >= 0 && done != total) throw new IOException("size mismatch: " + done + " != " + total);
            if (done <= 0) throw new IOException("empty download");
            String sha = hex(md.digest());
            if (!sha.equals(release.sha256)) {
                //noinspection ResultOfMethodCallIgnored
                part.delete();
                throw new ChecksumException("sha256 " + sha + " != " + release.sha256);
            }
            if (apk.exists() && !apk.delete()) throw new IOException("cannot replace old apk");
            if (!part.renameTo(apk)) throw new IOException("cannot finalize apk");
            return apk;
        } finally {
            c.disconnect();
        }
    }

    private static void showDownloadFailed(Activity activity, int messageRes) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_download_failed_title)
                .setMessage(messageRes)
                .setPositiveButton(R.string.update_ok, null)
                .show();
    }

    // ---- install -------------------------------------------------------------------------------

    /** Called from MainActivity.onResume: if the user just allowed unknown apps, continue installing. */
    static void onActivityResume(Activity activity) {
        String path = pendingApk;
        if (path == null) return;
        File apk = new File(path);
        if (!apk.isFile() || apk.length() == 0) {
            pendingApk = null;
            return;
        }
        if (activity.getPackageManager().canRequestPackageInstalls()) {
            pendingApk = null;
            commitInstall(activity, apk);
        }
    }

    private static void installApk(Activity activity, File apk) {
        if (!apk.isFile() || apk.length() == 0) {
            showDownloadFailed(activity, R.string.update_download_failed);
            return;
        }
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            pendingApk = apk.getAbsolutePath();
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.update_allow_unknown_title)
                    .setMessage(R.string.update_allow_unknown_body)
                    .setPositiveButton(R.string.update_open_settings, (d, w) -> {
                        try {
                            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName())));
                        } catch (Exception e) {
                            Log.w(TAG, "cannot open unknown-app sources settings", e);
                        }
                    })
                    .setNegativeButton(R.string.update_close, (d, w) -> pendingApk = null)
                    .show();
            return;
        }
        commitInstall(activity, apk);
    }

    /** Copies the APK into a MODE_FULL_INSTALL session and commits it; UpdateInstallReceiver gets the result. */
    private static void commitInstall(Activity activity, File apk) {
        PackageInstaller installer = activity.getPackageManager().getPackageInstaller();
        int sessionId;
        try {
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setSize(apk.length());
            sessionId = installer.createSession(params);
        } catch (Exception e) {
            Log.w(TAG, "cannot create install session", e);
            showInstallFailed(activity);
            return;
        }
        try (PackageInstaller.Session session = installer.openSession(sessionId)) {
            try (InputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            }
            Intent intent = new Intent(activity, UpdateInstallReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            // PackageInstaller fills EXTRA_STATUS/EXTRA_INTENT into this intent; it must stay mutable.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent pending = PendingIntent.getBroadcast(activity, sessionId, intent, flags);
            session.commit(pending.getIntentSender());
        } catch (Exception e) {
            Log.w(TAG, "install session failed", e);
            try {
                installer.abandonSession(sessionId);
            } catch (Exception ignored) {
            }
            showInstallFailed(activity);
        }
    }

    private static void showInstallFailed(Activity activity) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.update_install_failed_title)
                .setMessage(R.string.update_install_failed)
                .setPositiveButton(R.string.update_ok, null)
                .show();
    }

    // ---- small UI helpers ----------------------------------------------------------------------

    private static boolean alive(Activity activity) {
        return !activity.isFinishing() && !activity.isDestroyed();
    }

    private static void dismissQuietly(android.app.Dialog dialog) {
        try {
            if (dialog.isShowing()) dialog.dismiss();
        } catch (Exception ignored) {
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
