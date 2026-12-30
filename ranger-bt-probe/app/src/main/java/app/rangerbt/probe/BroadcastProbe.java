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
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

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
    };
    private static final int MAX_EVENTS = 12;

    static final class Event {
        final String text;
        String time;
        int count = 1;

        Event(String text) {
            this.text = text;
        }
    }

    final Deque<Event> events = new ArrayDeque<>();
    final Track avrcp = new Track("TRACK_EVENT", "com.android.bluetooth");
    final Track music = new Track("com.android.music.*", null);
    private final Context context;

    BroadcastProbe(Context context) {
        this.context = context;
    }

    void start() {
        IntentFilter f = new IntentFilter();
        for (String a : ACTIONS) f.addAction(a);
        context.registerReceiver(this, f);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;
        String detail;
        try {
            if (TRACK_EVENT.equals(action)) detail = readAvrcp(intent);
            else if (action.startsWith(MUSIC)) detail = readMusic(intent);
            else detail = describe(intent.getExtras());
        } catch (RuntimeException e) {
            // A vendor build may put other types in these extras. That is itself a finding.
            detail = "อ่านข้อมูลไม่ได้: " + e.getClass().getSimpleName();
        }
        log(shorten(action) + (detail.isEmpty() ? "" : "\n   " + detail));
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

    /** Lists extras, but never device names or addresses: the owner sends photos of this screen. */
    @SuppressWarnings("deprecation")
    private static String describe(Bundle extras) {
        if (extras == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String key : extras.keySet()) {
            Object v = extras.get(key);
            String shown = v instanceof BluetoothDevice || key.toLowerCase(Locale.ROOT).contains("device")
                    ? "(ซ่อน)" : String.valueOf(v);
            if (shown.length() > 60) shown = shown.substring(0, 60) + "…";
            if (sb.length() > 0) sb.append(", ");
            sb.append(key.substring(key.lastIndexOf('.') + 1)).append('=').append(shown);
        }
        return sb.toString();
    }

    private static String shorten(String action) {
        return action.replace("android.bluetooth.", "").replace(".profile.action.", " ");
    }

    private void log(String text) {
        Event e = events.peekFirst();
        if (e != null && e.text.equals(text)) {
            e.count++;
        } else {
            e = new Event(text);
            events.addFirst(e);
            if (events.size() > MAX_EVENTS) events.removeLast();
        }
        e.time = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
    }
}
