package com.gathin.tvhome;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class YouTubeFeedTest {

    @Test
    public void parsesEntriesNewestFirstOrderAndUnescapesTitles() {
        String xml = "<feed><entry><title>First &amp; best</title><yt:videoId>aaaaaaaaaaa</yt:videoId>"
                + "<published>2026-12-20T10:00:00+00:00</published>"
                + "<media:group><media:thumbnail url=\"https://i.ytimg.com/vi/aaaaaaaaaaa/hqdefault.jpg\"/>"
                + "</media:group></entry>"
                + "<entry><title>Second</title><yt:videoId>bbbbbbbbbbb</yt:videoId>"
                + "<published>2026-12-21T10:00:00+00:00</published></entry></feed>";
        List<YouTubeFeed.Video> list = YouTubeFeed.parseFeed(xml, "kouman", 4);
        assertEquals(2, list.size());
        assertEquals("aaaaaaaaaaa", list.get(0).id);
        assertEquals("First & best", list.get(0).title);
        assertEquals("https://i.ytimg.com/vi/aaaaaaaaaaa/hqdefault.jpg", list.get(0).thumbUrl);
        assertEquals("bbbbbbbbbbb", list.get(1).id);
        assertTrue(list.get(1).thumbUrl.contains("bbbbbbbbbbb"));
    }

    @Test
    public void normalizesChannelInput() {
        assertEquals("kouman", CustomizePrefs.normalizeChannel("https://youtube.com/@kouman?si=abc"));
        assertEquals("kouman", CustomizePrefs.normalizeChannel("@kouman"));
        assertEquals("UC-nMGguUrzd6pYfZ37zQgPw", CustomizePrefs.normalizeChannel("https://www.youtube.com/channel/UC-nMGguUrzd6pYfZ37zQgPw/videos"));
    }
}
