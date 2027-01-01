package android.tw.john;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.nio.charset.StandardCharsets;

/** Plays the next song, or the one named in the extras "title" and "artist". */
public class SkipOnPhone extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String title = i.getStringExtra("title");
        if (title == null) TWUtil.skipOnPhone();
        else TWUtil.announce(cut(title), cut(i.getStringExtra("artist")));
    }

    /** Like the unit: 49 bytes, and question marks for a letter that is cut in two. */
    private static String cut(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        return b.length <= 49 ? s : new String(b, 0, 49, StandardCharsets.UTF_8).replace('\ufffd', '?');
    }
}
