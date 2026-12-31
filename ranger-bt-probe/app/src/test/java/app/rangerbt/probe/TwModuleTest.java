package app.rangerbt.probe;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class TwModuleTest {
    public static class TwObject {
        public Object obj3 = "  1-100 ";
        public Object obj4 = "เพลงไทย".getBytes(StandardCharsets.UTF_8);
    }

    @Test public void readsBothTextsOfAMessage() {
        assertEquals("1-100", TwText.of(new TwObject(), "obj3"));
        assertEquals("เพลงไทย", TwText.of(new TwObject(), "obj4"));
        assertEquals("one", TwText.of("one", "obj3"));
        assertNull(TwText.of("one", "obj4"));
        assertNull(TwText.of(null, "obj3"));
        assertNull(TwText.of(new Object(), "obj3"));
    }

    @Test public void splitsAlbumOnlyWhenItIsThere() {
        assertArrayEquals(new String[]{"A", "B"}, TwText.artistAndAlbum("A-#B"));
        assertArrayEquals(new String[]{"A", null}, TwText.artistAndAlbum("A-#"));
        assertArrayEquals(new String[]{"A-B", null}, TwText.artistAndAlbum("A-B"));
        assertArrayEquals(new String[]{null, null}, TwText.artistAndAlbum(null));
    }

    @Test public void sharedSongComesAsArtistThenTitle() {
        SharedSong s = new SharedSong();
        assertFalse(s.add("Tattoo Colour", 1000));
        assertTrue(s.add("1-100", 1005));
        assertEquals("1-100", s.title);
        assertEquals("Tattoo Colour", s.artist);
        assertFalse(s.add("Next artist", 1010));
        assertTrue(s.add("Next title", 1012));
        assertEquals("Next title", s.title);
    }

    @Test public void aSingleSharedTextIsNotATitle() {
        SharedSong s = new SharedSong();
        assertFalse(s.add("unknown", 1000));
        assertFalse(s.add("Artist", 9000));
        assertTrue(s.add("Title", 9003));
        assertEquals("Title", s.title);
        assertEquals("Artist", s.artist);
        assertFalse(s.add(null, 9004));
        assertFalse(s.add("Later", 9005));
    }
}
