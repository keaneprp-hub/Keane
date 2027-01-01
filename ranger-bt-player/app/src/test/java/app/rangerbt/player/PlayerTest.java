package app.rangerbt.player;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class PlayerTest {
    /** Exactly as shown in the car: the unit had cut both at 49 bytes, one of them in a space. */
    private static final String CUT = "เทศกาลลำพัง ( outside mode";
    private static final String CUT_IN_SOURCE = "แค่เธอ (Why Don't You Stay) [From Kin";

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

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
        assertTrue(Song.isCut(CUT_IN_SOURCE));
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
        assertEquals(CoverMatcher.ALIKE, CoverMatcher.compare(s, CUT + " ) live", one("vavava")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s, CUT + " ) live", one("someone")));
    }

    @Test
    public void theSeriesASongIsFromDoesNotMatter() {
        Song s = Song.of(CUT_IN_SOURCE, "Jeff Satur");
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(s, "แค่เธอ (Why Don't You Stay)", one("Jeff Satur")));
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(s,
                "แค่เธอ (Why Don’t You Stay) [From KinnPorsche The Series]", one("Jeff Satur")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(s,
                "แค่เธอ (Why Don't You Stay) [World Tour Version]", one("Jeff Satur")));
        assertEquals("song", CoverMatcher.key("Song (เพลงประกอบละคร ก)"));
    }

    @Test
    public void songsLeftForLaterSurviveARestart() throws IOException {
        File file = new File(folder.getRoot(), "later.txt");
        Later later = new Later(file);
        assertNull(later.next());
        later.add(Song.of("ก", "A"));
        later.add(Song.of("ข", "B"));
        later.add(Song.of("ก", "A"));
        later = new Later(file);
        assertEquals("ก", later.next().title);
        later.toTheBack(later.next());
        assertEquals("ข", later.next().title);
        later.remove(later.next());
        assertEquals("ก", new Later(file).next().title);
        later.remove(later.next());
        assertNull(new Later(file).next());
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
    public void englishNameBehindAThaiTitleMayBeMissing() {
        Song thai = Song.of("โอกาสสุดท้าย", "A");
        assertEquals(CoverMatcher.ALIKE, CoverMatcher.compare(thai, "โอกาสสุดท้าย (Last Chance)", one("A")));
        assertEquals(CoverMatcher.ALIKE, CoverMatcher.compare(Song.of("โอกาสสุดท้าย (Last Chance)", "A"), "โอกาสสุดท้าย", one("A")));
        assertEquals(CoverMatcher.ALIKE, CoverMatcher.compare(Song.of("โอกาสสุดท้าย (Last Ch", "A"), "โอกาสสุดท้าย", one("A")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(Song.of("รัก (Love)", "A"), "รัก (Hate)", one("A")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(thai, "โอกาสสุดท้าย (Live in Bangkok)", one("A")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(thai, "โอกาสสุดท้าย (Acoustic Version)", one("A")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(thai, "โอกาสสุดท้าย (ภาค 2)", one("A")));
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(Song.of("Stay", "A"), "Stay (Away)", one("A")));
    }

    @Test
    public void drawnCoverBelongsToItsSong() {
        DrawnCover c = new DrawnCover(Song.of("เก็บฉันไว้ทำไม", "Paper Planes"));
        DrawnCover again = new DrawnCover(Song.of("เก็บฉันไว้ทำไม", "PAPER PLANES"));
        DrawnCover other = new DrawnCover(Song.of("วาดไว้", "Paper Planes"));
        assertEquals(looks(c), looks(again));
        assertEquals("the artist's colours", c.colors, other.colors);
        assertFalse(looks(c).equals(looks(other)));
    }

    @Test
    public void drawnCoversAreNeverEmptyAndSeldomAlike() {
        Set<String> all = new HashSet<>();
        Set<Integer> colors = new HashSet<>();
        for (int i = 0; i < 5000; i++) {
            DrawnCover c = new DrawnCover(Song.of("เพลง " + i, "ศิลปิน " + i % 200));
            int blank = 0, accents = 0;
            for (int k = 0; k < DrawnCover.CELLS; k++) {
                if (c.kind[k] == DrawnCover.BLANK) blank++;
                if (c.accent[k]) accents++;
            }
            assertTrue(blank <= DrawnCover.MAX_BLANK);
            assertTrue(accents > 0);
            all.add(looks(c));
            colors.add(c.colors);
        }
        assertEquals(5000, all.size());
        assertEquals(12, colors.size());
        // A title made of marks only is not searched for, but has a picture too.
        assertFalse(looks(new DrawnCover(Song.of("???", "A"))).equals(looks(new DrawnCover(Song.of("!", "A")))));
    }

    private static String looks(DrawnCover c) {
        return c.colors + Arrays.toString(c.kind) + Arrays.toString(c.turns) + Arrays.toString(c.accent);
    }

    @Test
    public void bracketCutInTheMiddleIsNoPartOfTheTitle() {
        Song film = Song.of("นักเลงเก่า (เพลงป?", "A");
        assertTrue(Song.isCut(film.title));
        assertEquals(CoverMatcher.SAME, CoverMatcher.compare(film, "นักเลงเก่า", one("A")));
        // It may have been "live" or a name: only what is known to be left out goes.
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(Song.of("รองเท้าเก่าๆ (Live Ses", "A"), "รองเท้าเก่าๆ", one("A")));
        // A whole title keeps its bracket.
        assertEquals(CoverMatcher.NO, CoverMatcher.compare(Song.of("Song (offic", "A"), "Song", one("A")));
    }

    @Test
    public void anEnglishNameMakesNoOtherTitle() {
        assertTrue(CoverMatcher.sameTitle("ชอบตัวเอง (I Like Us)", "ชอบตัวเอง"));
        assertFalse(CoverMatcher.sameTitle("ชอบตัวเอง (Live)", "ชอบตัวเอง"));
    }

    @Test
    public void cutThaiTitleIsSearchedByItsBeginning() {
        // As shown in the car: the unit turns the broken letter into a question mark.
        Song s = heard("Tattoo Colour", "ขอให้เราทั้งคู่โ?");
        assertEquals("ขอให้เราทั้งคู่โ", s.title);
        assertTrue(Song.isCut(s.title));
        assertEquals("ไหนล่ะ?", heard("A", "ไหนล่ะ?").title);
        assertEquals("recording:(ขอให้เราทั้งคู่โ*) AND artist:(tattoo colour)", CoverMatcher.query(s));
        assertEquals(CoverMatcher.ALIKE, CoverMatcher.compare(s,
                "ขอให้เราทั้งคู่โชคดี (Good Luck to The Both of Us)", one("Tattoo Colour")));
        // The cut fell behind the title itself, so nothing is missing from it.
        assertFalse(CoverMatcher.query(Song.of(CUT_IN_SOURCE, "Jeff Satur")).contains("*"));
    }

    private static int[] plain(int colour) {
        int[] cover = new int[48 * 48];
        Arrays.fill(cover, colour);
        return Backdrop.of(cover, 48);
    }

    @Test
    public void whiteTextStaysReadableOnEveryCover() {
        int[] stripes = new int[48 * 48];
        for (int i = 0; i < stripes.length; i++) stripes[i] = i % 48 < 24 ? 0xff000000 : 0xffffffff;
        for (int[] backdrop : new int[][]{plain(0xffffffff), plain(0xff000000), plain(0xffffff00), plain(0xff00ff00),
                plain(0xff00ffff), plain(0xffff0000), Backdrop.of(stripes, 48)}) {
            for (int c : backdrop) {
                assertEquals(255, c >>> 24);
                // OKLab lightness 0.48 is a contrast of about 6.7 to 1 with white.
                assertTrue(Integer.toHexString(c), Backdrop.lab(c)[0] < 0.48f);
            }
        }
    }

    @Test
    public void aGreyCoverGetsNoColour() {
        for (int c : plain(0xff808080)) {
            assertTrue(Integer.toHexString(c), Math.abs((c >> 16 & 255) - (c & 255)) <= 3);
        }
    }

    @Test
    public void backdropKeepsTheCoversColourAndGetsDarkerDownwards() {
        int[] red = plain(0xffa02010);
        int top = red[0], bottom = red[red.length - 1];
        assertTrue((top >> 16 & 255) > 2 * (top >> 8 & 255));
        assertTrue((top >> 16 & 255) > (bottom >> 16 & 255));
    }

    @Test
    public void backdropFollowsTheCoversLight() {
        int[] half = new int[48 * 48];
        for (int i = 0; i < half.length; i++) half[i] = i % 48 < 24 ? 0xff102040 : 0xff90b0ff;
        int[] out = Backdrop.of(half, 48);
        assertTrue(Backdrop.lab(out[0])[0] < Backdrop.lab(out[Backdrop.WIDTH - 1])[0]);
    }

    @Test
    public void farHuesDoNotMixToOneTheCoverDoesNotHave() {
        // Orange and blue would make purple.
        int[] cover = new int[48 * 48];
        for (int i = 0; i < cover.length; i++) cover[i] = i % 48 < 16 ? 0xffd9572b : 0xff1f3aa0;
        float[] main = Backdrop.mainHue(cover);
        for (int c : Backdrop.of(cover, 48)) {
            float[] lab = Backdrop.lab(c);
            double same = (lab[1] * main[0] + lab[2] * main[1]) / Math.hypot(lab[1], lab[2]);
            assertTrue(Integer.toHexString(c), same > Math.cos(Math.toRadians(25)));
        }
    }
}
