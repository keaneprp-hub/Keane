package app.rangerbt.player;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** A song as the unit announced it. The unit sends no time, no play state and no cover. */
final class Song {
    /**
     * The unit cuts long texts: two titles seen in the car stopped at exactly 49 bytes, which is only
     * 16 Thai letters. A letter split by the cut and a space before it are dropped, up to three bytes.
     */
    private static final int LIMIT = 49;

    /** Null when the phone's app sent no usable name. */
    final String title;
    final String artist;
    final String album;

    Song(String title, String artist, String album) {
        this.title = title;
        this.artist = artist;
        this.album = album;
    }

    /** Some versions of the firmware put the album behind the artist: "artist-#album". */
    static Song of(String title, String artist) {
        int at = artist.indexOf("-#");
        String album = at < 0 ? "" : artist.substring(at + 2).trim();
        return new Song(clean(title), clean(at < 0 ? artist : artist.substring(0, at)), album.isEmpty() ? null : album);
    }

    static Song unnamed() {
        return new Song(null, null, null);
    }

    static boolean isCut(String s) {
        int bytes = s == null ? 0 : s.getBytes(StandardCharsets.UTF_8).length;
        return bytes >= LIMIT - 3 && bytes <= LIMIT;
    }

    /** Drops the broken letter that a cut can leave at the end. This unit turns it into question marks. */
    private static String clean(String s) {
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '\ufffd') end--;
        int letters = end;
        while (letters > 0 && s.charAt(letters - 1) == '?') letters--;
        if (isCut(s) && letters > 0 && s.charAt(letters - 1) > 127) end = letters;
        return s.substring(0, end).trim();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Song)) return false;
        Song s = (Song) o;
        return Objects.equals(title, s.title) && Objects.equals(artist, s.artist) && Objects.equals(album, s.album);
    }

    @Override
    public int hashCode() {
        return Objects.hash(title, artist, album);
    }
}
