package com.gathin.tvhome;

import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class AppUpdaterTest {

    private static final String SHA = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";

    private static String releaseJson(long code, String name, String apkUrl, String sha) {
        return "{\"versionCode\":" + code + ",\"versionName\":\"" + name + "\",\"tag\":\"v" + name
                + "\",\"apkUrl\":\"" + apkUrl + "\",\"sha256\":\"" + sha + "\",\"notes\":\"رفع باگ‌ها\"}";
    }

    @Test
    public void parseLatestReadsEveryField() throws Exception {
        AppUpdater.Release r = AppUpdater.parseLatest(releaseJson(18, "3.9",
                "https://github.com/Aras72/ATVLuncher/releases/download/v3.9/ATVLuncher-v3.9.apk", SHA));
        assertEquals(18, r.versionCode);
        assertEquals("3.9", r.versionName);
        assertEquals("v3.9", r.tag);
        assertEquals("https://github.com/Aras72/ATVLuncher/releases/download/v3.9/ATVLuncher-v3.9.apk", r.apkUrl);
        assertEquals(SHA, r.sha256);
        assertEquals("رفع باگ‌ها", r.notes);
    }

    @Test
    public void parseLatestAcceptsUpperCaseOrPrefixedShaAndDefaultsTheTag() throws Exception {
        JSONObject o = new JSONObject(releaseJson(18, "3.9",
                "https://example.com/a.apk", "sha256:" + SHA.toUpperCase()));
        o.remove("tag");
        AppUpdater.Release r = AppUpdater.parseLatest(o.toString());
        assertEquals(SHA, r.sha256);
        assertEquals("v3.9", r.tag);
    }

    @Test
    public void parseLatestRejectsIncompleteOrUnsafeEntries() {
        String[] bad = {
                releaseJson(0, "3.9", "https://example.com/a.apk", SHA),
                releaseJson(18, "", "https://example.com/a.apk", SHA),
                releaseJson(18, "3.9", "http://example.com/a.apk", SHA),
                releaseJson(18, "3.9", "https://example.com/a.apk", "not-a-sha"),
                "{\"versionName\":\"3.9\",\"apkUrl\":\"https://example.com/a.apk\",\"sha256\":\"" + SHA + "\"}",
                "not json at all"
        };
        for (String json : bad) {
            try {
                AppUpdater.parseLatest(json);
                fail("accepted: " + json);
            } catch (JSONException expected) {
                // expected
            }
        }
    }

    @Test
    public void parseApiLatestJsonUrlFindsTheAsset() throws Exception {
        String api = "{\"tag_name\":\"v3.9\",\"assets\":["
                + "{\"name\":\"ATVLuncher-v3.9.apk\",\"browser_download_url\":\"https://github.com/x/a.apk\"},"
                + "{\"name\":\"latest.json\",\"browser_download_url\":\"https://github.com/x/latest.json\"}]}";
        assertEquals("https://github.com/x/latest.json", AppUpdater.parseApiLatestJsonUrl(api));
        assertNull(AppUpdater.parseApiLatestJsonUrl("{\"assets\":[{\"name\":\"other\"}]}"));
        assertNull(AppUpdater.parseApiLatestJsonUrl("{}"));
    }

    @Test
    public void isNewerComparesNumericVersionCodeOnly() {
        assertTrue(AppUpdater.isNewer(18, 17));
        assertFalse(AppUpdater.isNewer(17, 18));
        assertFalse(AppUpdater.isNewer(18, 18));
        assertTrue(AppUpdater.isNewer(18, -1));
    }

    @Test
    public void sha256MatchesTheKnownVectorForBytesAndFiles() throws Exception {
        byte[] abc = "abc".getBytes(StandardCharsets.UTF_8);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", AppUpdater.sha256Hex(abc));
        File file = File.createTempFile("app-updater-test", ".bin");
        try {
            try (FileOutputStream out = new FileOutputStream(file)) {
                out.write(abc);
            }
            assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                    AppUpdater.sha256Hex(file));
        } finally {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    @Test
    public void normalizeShaAndValidation() {
        assertEquals(SHA, AppUpdater.normalizeSha(" sha256:" + SHA.toUpperCase() + " "));
        assertTrue(AppUpdater.isSha256(SHA));
        assertFalse(AppUpdater.isSha256(SHA.substring(1)));
        assertFalse(AppUpdater.isSha256("z" + SHA.substring(1)));
        assertFalse(AppUpdater.isSha256(null));
    }

    @Test
    public void percentHandlesMissingLengthAndBounds() {
        assertEquals(0, AppUpdater.percent(0, 0));
        assertEquals(0, AppUpdater.percent(50, -1));
        assertEquals(50, AppUpdater.percent(5, 10));
        assertEquals(100, AppUpdater.percent(11, 10));
        assertEquals(33, AppUpdater.percent(1, 3));
    }

    @Test
    public void safeFileNameAndPersianDigits() {
        assertEquals("3.9", AppUpdater.safeFileName("3.9"));
        assertEquals("3.9_beta_", AppUpdater.safeFileName("3.9 beta/"));
        assertEquals("", AppUpdater.safeFileName(null));
        assertEquals("۳.۹", AppUpdater.faDigits("3.9"));
        assertEquals("۴۵٪", AppUpdater.faDigits("45") + "٪");
        assertEquals("سلام", AppUpdater.faDigits("سلام"));
    }
}
