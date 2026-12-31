package app.rangerbt.probe;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.Bundle;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/** Listens for music and Bluetooth broadcasts and keeps a short in-memory log. */
final class BroadcastProbe extends BroadcastReceiver {
    // Hidden API. Names checked against AvrcpControllerService.java, tag android-8.1.0_r1.
    private static final String AVRCP = "android.bluetooth.avrcp-controller.profile.";
    static final String TRACK_EVENT = AVRCP + "action.TRACK_EVENT";
    private static final String EXTRA_METADATA = AVRCP + "extra.METADATA";
    private static final String EXTRA_PLAYBACK = AVRCP + "extra.PLAYBACK";
    private static final String MUSIC = "com.android.music.";
    private static final String SINK = "android.bluetooth.a2dp-sink.profile.action.";

    private static final String[] ACTIONS = {
            TRACK_EVENT,
            AVRCP + "action.CONNECTION_STATE_CHANGED",
            AVRCP + "action.BROWSE_CONNECTION_STATE_CHANGED",
            SINK + "CONNECTION_STATE_CHANGED",
            SINK + "PLAYING_STATE_CHANGED",
            BluetoothDevice.ACTION_ACL_CONNECTED,
            BluetoothDevice.ACTION_ACL_DISCONNECTED,
            MUSIC + "metachanged",
            MUSIC + "playstatechanged",
            MUSIC + "playbackcomplete",
            MUSIC + "queuechanged",
            // Reported by other developers of apps for TopWay units. The extras are not documented.
            "com.tw.btmusic.info",
            "com.android.getelementattrrsp",
    };
    private static final int MAX_EVENTS = 12;

    static final class Event {
        final String action;
        String text;
        String time;
        int count;

        Event(String action) {
            this.action = action;
        }
    }

    final Deque<Event> events = new ArrayDeque<>();
    final Track avrcp = new Track("TRACK_EVENT", "com.android.bluetooth");
    final Track music = new Track("com.android.music.*", null);
    /** Filled from broadcasts of the head unit's maker, by the names of their extras. */
    final Track vendor = new Track("broadcast ของผู้ผลิต", null);
    private final Set<String> watched = new TreeSet<>(Arrays.asList(ACTIONS));
    private final Context context;

    BroadcastProbe(Context context) {
        this.context = context;
    }

    void start() {
        IntentFilter f = new IntentFilter();
        for (String a : ACTIONS) f.addAction(a);
        context.registerReceiver(this, f);
    }

    /** Also listens for action names found inside the maker's Bluetooth app. */
    void watch(Set<String> actions) {
        IntentFilter f = new IntentFilter();
        for (String a : actions) if (watched.add(a)) f.addAction(a);
        if (f.countActions() > 0) context.registerReceiver(this, f);
    }

    int watchedCount() {
        return watched.size();
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        String detail;
        try {
            if (TRACK_EVENT.equals(action)) detail = readAvrcp(intent);
            else if (action.startsWith(MUSIC)) detail = readMusic(intent);
            else {
                if (!action.startsWith("android.")) readVendor(intent.getExtras());
                detail = describe(intent.getExtras());
            }
        } catch (RuntimeException e) {
            // A vendor build may put other types in these extras. That is itself a finding.
            detail = "อ่านข้อมูลไม่ได้: " + e.getClass().getSimpleName();
        }
        log(action, shorten(action) + (detail.isEmpty() ? "" : "\n   " + detail));
    }

    @SuppressWarnings("deprecation")
    private void readVendor(Bundle extras) {
        if (extras == null) return;
        Track t = new Track(null, null);
        for (String key : extras.keySet()) Extras.read(t, key, extras.get(key));
        if (!t.hasTitle()) return;
        vendor.title = t.title;
        vendor.artist = t.artist;
        vendor.album = t.album;
    }

    private String readAvrcp(Intent i) {
        MediaMetadata m = i.getParcelableExtra(EXTRA_METADATA);
        PlaybackState p = i.getParcelableExtra(EXTRA_PLAYBACK);
        avrcp.apply(m);
        avrcp.apply(p);
        String out = m == null ? "" : avrcp.title + " / " + avrcp.artist + " / " + avrcp.album;
        if (p != null) out += (out.isEmpty() ? "" : " ") + "สถานะ " + Format.state(avrcp.state);
        return out.isEmpty() ? describe(i.getExtras()) : out;
    }

    private String readMusic(Intent i) {
        String title = Track.clean(i.getStringExtra("track"));
        if (title != null) {
            music.title = title;
            music.artist = Track.clean(i.getStringExtra("artist"));
            music.album = Track.clean(i.getStringExtra("album"));
        }
        if (i.hasExtra("playing")) {
            music.state = i.getBooleanExtra("playing", false)
                    ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
        }
        return describe(i.getExtras());
    }

    /** Lists extras without phone names, numbers or addresses: the owner sends photos of this screen. */
    @SuppressWarnings("deprecation")
    private static String describe(Bundle extras) {
        if (extras == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String key : extras.keySet()) {
            Object v = extras.get(key);
            if (sb.length() > 0) sb.append(", ");
            sb.append(key.substring(key.lastIndexOf('.') + 1)).append('=')
                    .append(v instanceof BluetoothDevice ? "(ซ่อน)" : Extras.shown(key, v));
        }
        return sb.toString();
    }

    private static String shorten(String action) {
        return action.replace("android.bluetooth.", "").replace(".profile.action.", " ");
    }

    /** One line per action, newest on top, so a broadcast that repeats every second cannot hide the rest. */
    private void log(String action, String text) {
        Event e = null;
        for (Event old : events) if (old.action.equals(action)) e = old;
        if (e == null) e = new Event(action);
        else events.remove(e);
        e.text = text;
        e.count++;
        e.time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        events.addFirst(e);
        if (events.size() > MAX_EVENTS) events.removeLast();
    }
}
