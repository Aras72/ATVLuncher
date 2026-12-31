package com.gathin.tvhome;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RowFeedTest {

    @Test
    public void normalizeUrlAcceptsPlainHostsAndRejectsGarbage() {
        assertEquals("", RowFeed.normalizeUrl(null));
        assertEquals("", RowFeed.normalizeUrl("   "));
        assertEquals("https://example.com/feed", RowFeed.normalizeUrl(" example.com/feed "));
        assertEquals("http://example.com/rss.xml", RowFeed.normalizeUrl("http://example.com/rss.xml"));
        assertEquals("https://example.com/feed", RowFeed.normalizeUrl("\"https://example.com/feed\""));
        assertEquals("https://localhost:8080/feed", RowFeed.normalizeUrl("https://localhost:8080/feed"));
        assertNull(RowFeed.normalizeUrl("not a url"));
        assertNull(RowFeed.normalizeUrl("ftp://example.com/file"));
        assertNull(RowFeed.normalizeUrl("justwords"));
        assertNull(RowFeed.normalizeUrl("https://"));
    }

    @Test
    public void hostOfStripsWwwAndScheme() {
        assertEquals("example.com", RowFeed.hostOf("https://www.Example.com/movies"));
        assertEquals("example.com", RowFeed.hostOf("example.com"));
        assertEquals("imdb.com", RowFeed.hostOf("https://www.imdb.com/title/tt1/"));
        assertEquals("", RowFeed.hostOf(""));
        assertEquals("", RowFeed.hostOf("not a link"));
    }

    @Test
    public void defaultAndCustomSourcesAreRecognised() {
        assertTrue(RowFeed.isImdbSource(""));
        assertTrue(RowFeed.isImdbSource(null));
        assertTrue(RowFeed.isImdbSource("https://www.imdb.com/chart/top"));
        assertFalse(RowFeed.isImdbSource("https://example.com/movies.json"));

        assertTrue(RowFeed.isFootballSource(""));
        assertTrue(RowFeed.isFootballSource("https://football360.ir/"));
        assertTrue(RowFeed.isFootballSource("https://www.football360.ir/live"));
        assertFalse(RowFeed.isFootballSource("https://example.com/live.json"));
    }

    @Test
    public void rssItemsBecomeCardsWithTitleLinkImageAndYear() {
        String xml = "<?xml version=\"1.0\"?><rss version=\"2.0\"><channel><title>Movies</title>"
                + "<item><title><![CDATA[Dune: Part Three]]></title>"
                + "<link>https://example.com/movies/dune-3</link>"
                + "<enclosure url=\"https://example.com/img/dune3.jpg\" type=\"image/jpeg\"/>"
                + "<pubDate>Wed, 02 Oct 2026 13:00:00 GMT</pubDate></item>"
                + "<item><title>Second &amp; Last</title>"
                + "<link>/movies/second</link>"
                + "<description><![CDATA[<p><img src=\"/img/second.jpg\"></p>]]></description>"
                + "<pubDate>2025-01-02</pubDate></item>"
                + "</channel></rss>";
        List<RowFeed.Item> items = RowFeed.parseRss(xml, "https://example.com/feed.xml", 10);
        assertEquals(2, items.size());

        RowFeed.Item first = items.get(0);
        assertEquals("Dune: Part Three", first.title);
        assertEquals("https://example.com/movies/dune-3", first.link);
        assertEquals("https://example.com/img/dune3.jpg", first.imageUrl);
        assertEquals(RowFeed.IMAGE_WIDE, first.imageShape);
        assertEquals("۲۰۲۶", first.subtitle);

        RowFeed.Item second = items.get(1);
        assertEquals("Second & Last", second.title);
        assertEquals("https://example.com/movies/second", second.link);
        assertEquals("https://example.com/img/second.jpg", second.imageUrl);
        assertEquals("۲۰۲۵", second.subtitle);
    }

    @Test
    public void atomEntriesUseHrefLinks() {
        String xml = "<feed xmlns=\"http://www.w3.org/2005/Atom\"><title>Feed</title>"
                + "<entry><title>New Film</title>"
                + "<link rel=\"alternate\" href=\"https://films.example.org/new-film\"/>"
                + "<updated>2026-05-01T10:00:00Z</updated></entry></feed>";
        List<RowFeed.Item> items = RowFeed.parseRss(xml, "https://films.example.org/atom.xml", 10);
        assertEquals(1, items.size());
        assertEquals("New Film", items.get(0).title);
        assertEquals("https://films.example.org/new-film", items.get(0).link);
        assertEquals("", items.get(0).imageUrl);
        assertEquals(RowFeed.IMAGE_NONE, items.get(0).imageShape);
        assertEquals("۲۰۲۶", items.get(0).subtitle);
    }

    @Test
    public void jsonArrayFeedReadsCommonFieldNames() {
        String json = "["
                + "{\"title\":\"Alpha\",\"link\":\"https://api.example.com/watch/alpha\","
                + "\"poster\":\"/img/alpha.jpg\",\"year\":2026,\"rating\":7.8},"
                + "{\"name\":\"Beta\",\"url\":\"https://api.example.com/watch/beta\","
                + "\"image\":{\"url\":\"https://cdn.example.com/beta.jpg\"},\"release_date\":\"2025-03-04\"}"
                + "]";
        List<RowFeed.Item> items = RowFeed.parseJson(json, "https://api.example.com/feed", 10);
        assertEquals(2, items.size());
        assertEquals("Alpha", items.get(0).title);
        assertEquals("https://api.example.com/watch/alpha", items.get(0).link);
        assertEquals("https://api.example.com/img/alpha.jpg", items.get(0).imageUrl);
        assertEquals("★ ۷٫۸ · ۲۰۲۶", items.get(0).subtitle);
        assertEquals(RowFeed.IMAGE_WIDE, items.get(0).imageShape);

        assertEquals("Beta", items.get(1).title);
        assertEquals("https://cdn.example.com/beta.jpg", items.get(1).imageUrl);
        assertEquals("۲۰۲۵", items.get(1).subtitle);
    }

    @Test
    public void jsonObjectWrapperFeedIsUnwrapped() {
        String json = "{\"ok\":true,\"data\":{\"items\":["
                + "{\"title\":\"Gamma\",\"permalink\":\"https://site.org/g\",\"thumb\":\"t.jpg\"}]}}";
        List<RowFeed.Item> items = RowFeed.parseJson(json, "https://site.org/api/list", 10);
        assertEquals(1, items.size());
        assertEquals("Gamma", items.get(0).title);
        assertEquals("https://site.org/g", items.get(0).link);
        assertEquals("https://site.org/api/t.jpg", items.get(0).imageUrl);
        assertEquals("site.org", items.get(0).subtitle);
    }

    @Test
    public void malformedFeedsGiveEmptyListsInsteadOfThrowing() {
        assertTrue(RowFeed.parseJson("{not json", "https://x.org/", 5).isEmpty());
        assertTrue(RowFeed.parseJson("[]", "https://x.org/", 5).isEmpty());
        assertTrue(RowFeed.parseRss("<rss><channel></channel></rss>", "https://x.org/", 5).isEmpty());
        assertTrue(RowFeed.parseRss("", "https://x.org/", 5).isEmpty());
    }

    @Test
    public void rssTitlesAreCleanedOfHtml() {
        String xml = "<rss><channel><item><title>Dune &lt;b&gt;3&lt;/b&gt; &#8211; trailer</title>"
                + "<link>https://example.com/1</link></item></channel></rss>";
        List<RowFeed.Item> items = RowFeed.parseRss(xml, "https://example.com/feed", 5);
        assertEquals(1, items.size());
        assertEquals("Dune 3 – trailer", items.get(0).title);
    }

    @Test
    public void resolveHandlesRelativeAbsoluteAndProtocolRelativeLinks() {
        assertEquals("https://site.com/img/a.jpg", RowFeed.resolve("https://site.com/feed.xml", "img/a.jpg"));
        assertEquals("https://site.com/img/a.jpg", RowFeed.resolve("https://site.com/feed.xml", "/img/a.jpg"));
        assertEquals("http://other.com/a.jpg", RowFeed.resolve("https://site.com/feed.xml", "http://other.com/a.jpg"));
        assertEquals("https://site.com/a.jpg", RowFeed.resolve("https://site.com/feed.xml", "//site.com/a.jpg"));
        assertEquals("", RowFeed.resolve("https://site.com/feed.xml", ""));
    }

    @Test
    public void yearFromDateReadsRfcAndIsoDates() {
        assertEquals(2026, RowFeed.yearFromDate("Wed, 02 Oct 2026 13:00:00 GMT"));
        assertEquals(2026, RowFeed.yearFromDate("2026-05-01T10:00:00Z"));
        assertEquals(2025, RowFeed.yearFromDate("2025-01-02"));
        assertEquals(2024, RowFeed.yearFromDate("released in 2024"));
        assertEquals(0, RowFeed.yearFromDate(""));
        assertEquals(0, RowFeed.yearFromDate("soon"));
    }

    @Test
    public void contentTypeOfTellsJsonXmlFromHtml() {
        assertEquals("json", RowFeed.contentTypeOf("  {\"a\":1}"));
        assertEquals("json", RowFeed.contentTypeOf("[1,2]"));
        assertEquals("xml", RowFeed.contentTypeOf("<?xml version=\"1.0\"?><rss>"));
        assertEquals("xml", RowFeed.contentTypeOf("<feed xmlns=...>"));
        assertEquals("other", RowFeed.contentTypeOf("<!DOCTYPE html><html></html>"));
        assertEquals("", RowFeed.contentTypeOf("   "));
    }
}
