package app.rangerbt.probe;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.media.AudioManager;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
    private final Map<ComponentName, MediaBrowser> browsers = new LinkedHashMap<>();
    private final Map<ComponentName, String> browserStatus = new LinkedHashMap<>();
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
        for (MediaBrowser b : browsers.values()) {
            if (b.isConnected()) {
                out.add(reading("MediaBrowser", new MediaController(context, b.getSessionToken())));
            }
        }
        return out;
    }

    private static Reading reading(String source, MediaController c) {
        Track t = new Track(source, c.getPackageName());
        t.apply(c.getMetadata());
        t.apply(c.getPlaybackState());
        return new Reading(c, t);
    }

    /**
     * Second route found in the Android 8.1 source: com.android.bluetooth exports a
     * MediaBrowserService (A2dpMediaBrowserService) that accepts any client and hands out its
     * session token, so notification access is not needed. Only started by the user's tap,
     * because connecting starts that service.
     */
    int connectBrowsers() {
        for (ComponentName name : findBrowserServices()) {
            MediaBrowser old = browsers.remove(name);
            if (old != null) old.disconnect();
            browserStatus.put(name, "กำลังต่อ");
            MediaBrowser b = new MediaBrowser(context, name, new MediaBrowser.ConnectionCallback() {
                @Override
                public void onConnected() {
                    browserStatus.put(name, "ต่อได้");
                }

                @Override
                public void onConnectionSuspended() {
                    browserStatus.put(name, "หลุด");
                }

                @Override
                public void onConnectionFailed() {
                    browserStatus.put(name, "ต่อไม่ได้");
                }
            }, null);
            browsers.put(name, b);
            b.connect();
        }
        return browsers.size();
    }

    List<ComponentName> findBrowserServices() {
        List<ComponentName> out = new ArrayList<>();
        Intent i = new Intent("android.media.browse.MediaBrowserService");
        for (ResolveInfo r : context.getPackageManager().queryIntentServices(i, 0)) {
            if (r.serviceInfo.exported && AppMatcher.matches(r.serviceInfo.packageName, null)) {
                out.add(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name));
            }
        }
        return out;
    }

    String browserStatus(ComponentName name) {
        String s = browserStatus.get(name);
        return s == null ? "ยังไม่ได้ลอง" : s;
    }

    /** Sends a command and returns the route it was sent through. */
    String send(int command, Reading target, boolean forceKey) {
        if (target == null || forceKey) {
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
