package app.rangerbt.player;

import android.app.Application;

/** Knows what is playing for as long as the process lives. Everything here runs on the main thread. */
public final class PlayerApp extends Application {
    UnitLink link;
    /** Null until the unit has announced one. */
    Song song;
    /** Of the current song, or null. */
    Cover cover;
    /** Why the current song has no cover so far, as a string resource, or 0. */
    int noCover;
    /** Why songs cannot be heard, or null. */
    String problem;
    /** Told about every change while the screen is in front. */
    Runnable screen;
    private Covers covers;

    @Override
    public void onCreate() {
        super.onCreate();
        covers = new Covers(this, new Covers.Listener() {
            @Override
            public void found(Cover c) {
                cover = c;
                changed();
            }

            @Override
            public void notYet(int why) {
                if (why == noCover) return;
                noCover = why;
                changed();
            }
        });
        link = new UnitLink(this::songAnnounced, this::linkChanged);
        link.listen();
    }

    private void songAnnounced(Song s) {
        if (s.equals(song)) return;
        song = s;
        cover = null;
        noCover = s.title == null ? 0 : R.string.cover_searching;
        covers.want(s);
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
