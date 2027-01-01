package app.rangerbt.player;

import android.app.Application;

/** Knows what is playing for as long as the process lives. Everything here runs on the main thread. */
public final class PlayerApp extends Application {
    UnitLink link;
    CoverWifi wifi;
    /** Null until the unit has announced one. */
    Song song;
    /** Of the current song, or null. */
    Cover cover;
    /** Why songs cannot be heard, or null. */
    String problem;
    /** Told about every change while the screen is in front. */
    Runnable screen;
    private Covers covers;

    @Override
    public void onCreate() {
        super.onCreate();
        wifi = new CoverWifi(this, this::changed);
        covers = new Covers(this, this::coverFound, wifi::settled);
        link = new UnitLink(this::songAnnounced, this::linkChanged);
        link.listen();
    }

    private void songAnnounced(Song s) {
        if (s.equals(song)) return;
        song = s;
        cover = null;
        covers.want(s);
        changed();
    }

    private void coverFound(Song s, Cover c) {
        if (s != song) return;
        cover = c;
        changed();
    }

    private void linkChanged(String why) {
        problem = why;
        changed();
    }

    private void changed() {
        if (screen != null) screen.run();
    }
}
