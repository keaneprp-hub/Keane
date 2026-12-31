package app.rangerbt.probe;

/**
 * com.tw.bt announces a song as two messages with nothing to tell them apart but their order: the
 * artist, then the title. When one of the two is unknown it sends a single message that says only
 * "unknown", so a text without a partner is never taken for a title.
 */
final class SharedSong {
    private static final long PAIR_MS = 400;

    String title, artist;
    private String first;
    private long firstAt;

    /** Returns true when this text completes a pair. */
    boolean add(String text, long now) {
        if (first != null && text != null && now - firstAt <= PAIR_MS) {
            artist = first;
            title = text;
            first = null;
            return true;
        }
        first = text;
        firstAt = now;
        return false;
    }
}
