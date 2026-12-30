package app.rangerbt.probe;

import android.media.session.PlaybackState;

import java.util.Locale;

final class Format {
    private Format() {}

    static String state(int s) {
        switch (s) {
            case -1: return "ไม่ได้รับ";
            case PlaybackState.STATE_NONE: return "ไม่มี (0)";
            case PlaybackState.STATE_STOPPED: return "หยุด (1)";
            case PlaybackState.STATE_PAUSED: return "พัก (2)";
            case PlaybackState.STATE_PLAYING: return "กำลังเล่น (3)";
            case PlaybackState.STATE_ERROR: return "error (7)";
            default: return "รหัส " + s;
        }
    }

    static String time(long ms) {
        return ms < 0 ? "ไม่ได้รับ" : String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    static String orNone(String s) {
        return s == null ? "ไม่ได้รับ" : s;
    }
}
