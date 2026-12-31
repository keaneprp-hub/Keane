package app.rangerbt.probe;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;

public class VendorTest {
    /** A string as a dex file stores it: length, characters, zero. */
    private static String dex(String s) {
        return (char) s.length() + s + "\0";
    }

    private static Set<String> scan(String data) {
        Set<String> out = new TreeSet<>();
        ActionScanner.scan(data.getBytes(StandardCharsets.ISO_8859_1), out);
        return out;
    }

    @Test public void findsActionsInDexStrings() {
        Set<String> found = scan(dex("hello") + dex("com.tw.btmusic.info") + dex("com.android.getelementattrrsp")
                + dex("android.view.View") + dex("Lcom/tw/bt/Main;") + "com.tw.last.action");
        assertEquals(new TreeSet<>(java.util.Arrays.asList(
                "com.tw.btmusic.info", "com.android.getelementattrrsp", "com.tw.last.action")), found);
    }

    @Test public void dropsLengthByteThatLooksLikeAnotherCharacter() {
        String s = "com.tw.bt.action.music.metadata.title.artist.album"; // 50 long, and 50 is the digit 2
        assertEquals(50, s.length());
        assertTrue(scan(dex(s)).contains(s));
        String t = s + ".position.duration"; // 68 long, and 68 is the letter D
        assertEquals(68, t.length());
        assertTrue(scan(dex(t)).contains(t));
    }

    @Test public void ignoresNamesThatAreNotActions() {
        assertFalse(ActionScanner.looksUseful("android.support.v4.media.session"));
        assertFalse(ActionScanner.looksUseful("com.vendor.radio.TUNE"));
        assertFalse(ActionScanner.looksUseful("android.permission.BLUETOOTH.x"));
        assertFalse(ActionScanner.looksUseful("btmusic"));
    }

    @Test public void hidesPrivateExtras() {
        assertEquals("(ซ่อน)", Extras.shown("a.b.deviceName", "Somebody"));
        assertEquals("(ซ่อน)", Extras.shown("callState", "x"));
        assertEquals("(ซ่อน)", Extras.shown("text", "+66 81-234-5678"));
        assertEquals("(ซ่อน)", Extras.shown("text", "00:11:22:AA:BB:CC"));
        assertEquals("(ซ่อน)", Extras.shown("text", "0812345678"));
        assertEquals("1-100", Extras.shown("title", "1-100"));
        assertEquals("215000", Extras.shown("duration", 215000));
    }

    @Test public void readsSongByExtraName() {
        Track t = new Track(null, null);
        Extras.read(t, "com.x.TITLE", "ลมหายใจของเมื่อวาน".getBytes(StandardCharsets.UTF_8));
        Extras.read(t, "singer", " Lipta ");
        Extras.read(t, "albumName", "");
        Extras.read(t, "state", "playing");
        assertEquals("ลมหายใจของเมื่อวาน", t.title);
        assertEquals("Lipta", t.artist);
        assertNull(t.album);
    }
}
