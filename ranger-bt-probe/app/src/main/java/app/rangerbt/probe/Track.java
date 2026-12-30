package app.rangerbt.probe;

import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.SystemClock;

/** One reading of "what is playing", from one source. Null or negative means "not received". */
final class Track {
    final String source;
    final String pkg;
    String title;
    String artist;
    String album;
    int state = -1;
    long positionMs = -1;
    long durationMs = -1;
    Bitmap art;
    String artUri;

    Track(String source, String pkg) {
        this.source = source;
        this.pkg = pkg;
    }

    boolean hasTitle() {
        return title != null;
    }

    boolean isPlaying() {
        return state == PlaybackState.STATE_PLAYING;
    }

    /** Identity of the song, used to notice that a control press changed something. */
    String songKey() {
        return title + "\n" + artist + "\n" + album;
    }

    void apply(MediaMetadata m) {
        if (m == null) return;
        title = firstText(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        artist = firstText(m, MediaMetadata.METADATA_KEY_ARTIST,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        album = firstText(m, MediaMetadata.METADATA_KEY_ALBUM);
        long d = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        durationMs = d > 0 ? d : -1;
        art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        artUri = firstText(m, MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                MediaMetadata.METADATA_KEY_ART_URI, MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
    }

    void apply(PlaybackState s) {
        if (s == null) return;
        state = s.getState();
        long p = s.getPosition();
        if (p >= 0 && isPlaying() && s.getLastPositionUpdateTime() > 0) {
            p += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime())
                    * s.getPlaybackSpeed());
        }
        positionMs = p >= 0 ? p : -1;
    }

    static String clean(CharSequence s) {
        if (s == null) return null;
        String t = s.toString().trim();
        return t.isEmpty() ? null : t;
    }

    private static String firstText(MediaMetadata m, String... keys) {
        for (String k : keys) {
            String v = clean(m.getText(k));
            if (v != null) return v;
        }
        return null;
    }
}
