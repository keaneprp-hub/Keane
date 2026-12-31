package app.rangerbt.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class PlayerTest {
    /** Exactly what the unit sent in the car: 48 bytes, the closing bracket lost. */
    private static final String CUT = "เทศกาลลำพัง ( outside mode";

    private static List<String> one(String artist) {
        return Collections.singletonList(artist);
    }

    private static Song heard(String... texts) {
        Announcement a = new Announcement();
        for (String t : texts) a.add(t);
        return a.take();
    }

    @Test
    public void artistComesBeforeTitle() {
        Song s = heard("Paper Planes", "เก็บฉันไว้ทำไม");
        assertEquals("เก็บฉันไว้ทำไม", s.title);
        assertEquals("Paper Planes", s.artist);
        assertNull(s.album);
    }

    @Test
    public void repeatsAreTheSameSong() {
        assertEquals(heard("A", "B"), heard("A", "B", "A", "B"));
    }

    @Test
    public void quickSkipShowsTheLastSong() {
        assertEquals("new", heard("old artist", "old", "new artist", "new").title);
    }

    @Test
    public void onlyUnknownMeansUnnamed() {
        assertNull(heard("ไม่รู้จัก").title);
        assertNull(heard("Unknown", "Unknown").title);
    }

    @Test
    public void unknownBeforeTheRealNamesIsIgnored() {
        assertEquals("B", heard("ไม่รู้จัก", "A", "B").title);
    }

    @Test
    public void nothingOrHalfASongIsNoSong() {
        assertNull(heard());
        assertNull(heard("A"));
    }

    @Test
    public void nextAnnouncementStartsOver() {
        Announcement a = new Announcement();
        a.add("A");
        a.add("B");
        a.take();
        assertNull(a.take());
    }

    @Test
    public void albumIsSplitFromArtist() {
        Song s = heard("Tattoo Colour-#Fitness Pop", "1-100");
        assertEquals("Tattoo Colour", s.artist);
        assertEquals("Fitness Pop", s.album);
    }

    @Test
    public void brokenLastLetterIsDropped() {
        assertEquals("ก", heard("A", "ก\ufffd\ufffd").title);
    }

    @Test
    public void knowsWhatTheUnitHasCut() {
        assertTrue(Song.isCut(CUT));
        assertFalse(Song.isCut("เก็บฉันไว้ทำไม"));
        assertFalse(Song.isCut(null));
    }

    @Test
    public void sameSongMatches() {
        Song s = Song.of("เก็บฉันไว้ทำไม", "Paper Planes");
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(s, "เก็บฉันไว้ทำไม", one("Paper Planes")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, "เก็บฉันไว้ทำไม (New)", one("Paper Planes")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, "เก็บฉันไว้ทำไม", one("Other")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, "Paper Planes", one("M.I.A.")));
    }

    @Test
    public void thaiToneMarksMatter() {
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(Song.of("ไม่", "A"), "ไม้", one("A")));
    }

    @Test
    public void cutTitleMatchesTheWholeOne() {
        Song s = Song.of(CUT, "vavava");
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(s, CUT + " )", one("vavava")));
        assertEquals(CoverMatcher.STARTS_ALIKE, CoverMatcher.compare(s, CUT + " ) live", one("vavava")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, CUT + " ) live", one("someone")));
    }

    @Test
    public void featuredArtistsDoNotMatter() {
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(Song.of("Song (feat. X)", "A"), "Song", one("A & X")));
        assertEquals("song", CoverMatcher.key("Song (feat. Somebody wi"));
    }

    @Test
    public void anyNameOfTheArtistWillDo() {
        Song s = Song.of("ก", "Bodyslam");
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(s, "ก", Arrays.asList("บอดี้สแลม", "Bodyslam")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, "ก", Collections.emptyList()));
    }

    @Test
    public void videoWordsDoNotMatter() {
        assertEquals("song", CoverMatcher.key("Song [Official MV]"));
        assertEquals("song", CoverMatcher.key("Song (Official Music Vid"));
        assertEquals("song", CoverMatcher.key("Song (MV)"));
        assertEquals("songliveversion", CoverMatcher.key("Song (Live Version)"));
    }

    @Test
    public void searchCarriesNoCommands() {
        assertEquals("recording:(1\\-100) AND artist:(tattoo colour)",
                CoverMatcher.query(Song.of("1-100", "Tattoo Colour")));
        assertEquals("recording:(this or that) AND artist:(a b\\*c)",
                CoverMatcher.query(Song.of("This OR That?", "A) \"B*C* -")));
    }

    @Test
    public void greyCoverKeepsTheDefaultLight() {
        int[] grey = new int[100];
        Arrays.fill(grey, 0xff808080);
        assertEquals(Accent.DEFAULT, Accent.of(grey));
    }

    @Test
    public void lightTakesTheCoversColourAndIsBright() {
        int[] red = new int[100];
        Arrays.fill(red, 0xff901010);
        red[0] = 0xff0000ff;
        int c = Accent.of(red);
        assertEquals(255, c >> 16 & 255);
        assertTrue((c >> 8 & 255) < 140 && (c & 255) < 140);
        assertEquals(255, c >>> 24);
    }
}
