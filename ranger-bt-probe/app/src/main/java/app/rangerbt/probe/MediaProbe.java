package app.rangerbt.probe;

import android.content.Context;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

/** Reads media sessions and sends previous / play-pause / next. */
final class MediaProbe {
    static final int PREVIOUS = 0;
    static final int PLAY_PAUSE = 1;
    static final int NEXT = 2;

    /** A session together with what it currently reports. */
    static final class Reading {
        final MediaController controller;
        final Track track;

        Reading(MediaController controller, Track track) {
            this.controller = controller;
            this.track = track;
        }
    }

    private final Context context;
    private final MediaSessionManager sessions;
    private final AudioManager audio;
    /** Why the last getActiveSessions() call failed, or null if it worked. */
    String sessionError;

    MediaProbe(Context context) {
        this.context = context;
        sessions = context.getSystemService(MediaSessionManager.class);
        audio = context.getSystemService(AudioManager.class);
    }

    List<Reading> read() {
        List<Reading> out = new ArrayList<>();
        try {
            for (MediaController c : sessions.getActiveSessions(ProbeNotificationService.component(context))) {
                out.add(reading("MediaSession", c));
            }
            sessionError = null;
        } catch (SecurityException e) {
            sessionError = "ยังไม่ได้รับอนุญาต";
        }
        return out;
    }

    private static Reading reading(String source, MediaController c) {
        Track t = new Track(source, c.getPackageName());
        t.apply(c.getMetadata());
        t.apply(c.getPlaybackState());
        return new Reading(c, t);
    }

    /** Sends a command and returns the route it was sent through. */
    String send(int command, Reading target) {
        if (target == null) {
            sendKey(command);
            return "ปุ่มสื่อ (media key)";
        }
        MediaController.TransportControls t = target.controller.getTransportControls();
        if (command == PREVIOUS) t.skipToPrevious();
        else if (command == NEXT) t.skipToNext();
        else if (target.track.isPlaying()) t.pause();
        else t.play();
        return target.track.source + " " + target.track.pkg;
    }

    private void sendKey(int command) {
        int code = command == PREVIOUS ? KeyEvent.KEYCODE_MEDIA_PREVIOUS
                : command == NEXT ? KeyEvent.KEYCODE_MEDIA_NEXT
                : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        long now = SystemClock.uptimeMillis();
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0));
        audio.dispatchMediaKeyEvent(new KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0));
    }
}
