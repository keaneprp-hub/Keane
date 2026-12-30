package app.rangerbt.probe;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.os.Bundle;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * Being an enabled listener is what lets this app call getActiveSessions(). It also reads the
 * text of media and Bluetooth notifications; every other notification is ignored.
 */
public final class ProbeNotificationService extends NotificationListenerService {
    private static ProbeNotificationService connected;

    static ComponentName component(Context c) {
        return new ComponentName(c, ProbeNotificationService.class);
    }

    static boolean isGranted(Context c) {
        String on = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (on == null) return false;
        for (String s : on.split(":")) {
            if (component(c).equals(ComponentName.unflattenFromString(s))) return true;
        }
        return false;
    }

    static boolean isConnected() {
        return connected != null;
    }

    static List<Track> readTracks() {
        List<Track> out = new ArrayList<>();
        ProbeNotificationService s = connected;
        if (s == null) return out;
        StatusBarNotification[] active;
        try {
            active = s.getActiveNotifications();
        } catch (RuntimeException e) {
            return out; // The system can unbind between the check and the call.
        }
        if (active == null) return out;
        for (StatusBarNotification n : active) {
            Bundle x = n.getNotification().extras;
            boolean media = x.containsKey(Notification.EXTRA_MEDIA_SESSION)
                    || Notification.CATEGORY_TRANSPORT.equals(n.getNotification().category);
            if (n.getPackageName().equals(s.getPackageName())
                    || !(media || AppMatcher.matches(n.getPackageName(), null))) {
                continue;
            }
            Track t = new Track("notification", n.getPackageName());
            t.title = Track.clean(x.getCharSequence(Notification.EXTRA_TITLE));
            t.artist = Track.clean(x.getCharSequence(Notification.EXTRA_TEXT));
            if (t.hasTitle()) out.add(t);
        }
        return out;
    }

    @Override
    public void onListenerConnected() {
        connected = this;
    }

    @Override
    public void onListenerDisconnected() {
        connected = null;
    }

    @Override
    public void onDestroy() {
        connected = null;
        super.onDestroy();
    }
}
