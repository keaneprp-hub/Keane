package app.rangerbt.probe;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class MatcherTest {
    private static boolean cover(String t, String a, String ft, String fa) {
        return CoverMatcher.matches(t, a, ft, fa);
    }

    @Test public void acceptsSameSongWrittenDifferently() {
        assertTrue(cover("1-100", "Tattoo Colour", "1-100", "TATTOO COLOUR"));
        assertTrue(cover("ดีเกินไป", "Smile Buffalo", "ดีเกินไป ", "Smile Buffalo"));
        assertTrue(cover("Song (feat. B)", "A", "Song", "A & B"));
        assertTrue(cover("Song feat. B", "A", "Song [ft. B]", "A"));
        assertTrue(cover("น้ำ", "A", "น้ํา", "A")); // composed and decomposed sara am
    }

    @Test public void rejectsWrongTitleOrArtist() {
        assertFalse(cover("ดีเกินไป", "Smile Buffalo", "แค่คิดก็บาปแล้ว", "Smile Buffalo"));
        assertFalse(cover("Di Koenpai", "Smile Buffalo", "ดีเกินไป", "Smile Buffalo"));
        assertFalse(cover("Home", "A", "Home", "B"));
        assertFalse(cover("Home", "A", "Home (Live)", "A"));
        assertFalse(cover("ไม", "A", "ไม่", "A")); // tone mark matters
    }

    @Test public void rejectsMissingData() {
        assertFalse(cover(null, "A", "Home", "A"));
        assertFalse(cover("Home", null, "Home", "A"));
        assertFalse(cover("???", "A", "!!!", "A"));
    }

    @Test public void findsBluetoothAndLinkApps() {
        assertTrue(AppMatcher.matches("com.android.bluetooth", "Bluetooth"));
        assertTrue(AppMatcher.matches("com.vendor.bt", "โทรศัพท์"));
        assertTrue(AppMatcher.matches("com.vendor.btmusic", null));
        assertTrue(AppMatcher.matches("com.vendor.app", "ZLINK"));
        assertTrue(AppMatcher.matches("com.vendor.app", "TLink5"));
        assertFalse(AppMatcher.matches("com.android.settings", "Settings"));
        assertFalse(AppMatcher.matches("com.vendor.subtitle", "Debt"));
    }
}
