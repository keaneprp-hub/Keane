package android.tw.john;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Stand-in for the head unit maker's class, only in the "mock" build that runs on an emulator.
 * It plays the phone, the Bluetooth module and com.tw.bt at once, following what com.tw.bt's code
 * expects. It cannot prove that the real unit lets another app in.
 * Behaviour: adb shell setprop debug.rangerbt.mock refuse|crash|silent (anything else: works)
 */
public class TWUtil {
    public static class TWObject {
        public Object obj3, obj4;

        TWObject(Object a, Object b) {
            obj3 = a;
            obj4 = b;
        }
    }

    private static final String[][] SONGS = {
            {"เก็บฉันไว้ทำไม", "Paper Planes"},
            {"วาดไว้ (recall)", "BOWKYLION"},
            // As the car sent it: cut at 48 bytes.
            {"เทศกาลลำพัง ( outside mode", "vavava"},
            {"ขอให้เราทั้งคู่โ?", "Tattoo Colour"},
            {"1-100", "Tattoo Colour-#Fitness Pop"},
            {"แค่เธอ (Why Don't You Stay) [From Kin", "Jeff Satur"},
            {"A very long song title that has to be cut before i", "Somebody feat. Somebody Else"},
            {"ที่นี่ผู้ใหญ่ปี่ตื้น", "กี่ปีที่รู้จักฉัน"},
            // The phone sent no names: com.tw.bt then shares only its own word.
            {null, "ไม่รู้จัก"},
    };
    private static final Set<TWUtil> LIVE = new HashSet<>();
    private static final Handler CLOCK = new Handler(Looper.getMainLooper());
    private static int song;
    private static boolean playing = true;

    private final int channel;
    private final Map<String, Handler> handlers = new HashMap<>();
    private final Set<Integer> ids = new HashSet<>();
    private boolean started;

    public TWUtil() {
        this(0);
    }

    public TWUtil(int channel) {
        this.channel = channel;
    }

    public int open(short[] wanted) {
        return open(wanted, 0);
    }

    public int open(short[] wanted, int baud) {
        String mode = mode();
        Log.i("MockTW", "open channel " + channel + " baud " + baud + " ids " + java.util.Arrays.toString(wanted));
        if (mode.equals("refuse")) return -1;
        if (mode.equals("crash")) throw new UnsatisfiedLinkError("No implementation found for int open");
        for (short s : wanted) ids.add(s & 0xffff);
        LIVE.add(this);
        return 0;
    }

    public void start() {
        Log.i("MockTW", "start channel " + channel);
        started = true;
        CLOCK.postDelayed(() -> {
            tell(769, 8, 0, null);
            // Private messages the real module also sends.
            tell(4, 1, 0, new TWObject("001122AABBCC", "Somebody's iPhone"));
            tell(11, 0, 0, "0812345678");
            tell(71, 35000, 215000, null);
        }, 300);
    }

    public void stop() {
        Log.i("MockTW", "stop channel " + channel);
        started = false;
    }

    public void close() {
        Log.i("MockTW", "close channel " + channel);
        LIVE.remove(this);
    }

    public void addHandler(String tag, Handler h) {
        handlers.put(tag, h);
    }

    public void removeHandler(String tag) {
        handlers.remove(tag);
    }

    public int write(int what, int arg1) {
        Log.i("MockTW", "write channel " + channel + ": " + what + "," + arg1);
        if (channel != 8 || what != 20) return -1;
        if (arg1 == 0) playing = !playing;
        else change(arg1 == 2 ? 1 : -1);
        for (TWUtil t : new HashSet<>(LIVE)) t.tell(21, playing ? 1 : 0, 0, null);
        return 0;
    }

    /** The song also changes without us, as when the owner skips on the phone. */
    public static void skipOnPhone() {
        change(1);
    }

    private static void change(int by) {
        song = (song + by + SONGS.length) % SONGS.length;
        if (mode().equals("silent")) return;
        announce(SONGS[song][0], SONGS[song][1]);
    }

    static void announce(String title, String artist) {
        CLOCK.postDelayed(() -> {
            for (TWUtil t : new HashSet<>(LIVE)) {
                if (t.channel == 8) t.tell(55, 0, 0, new TWObject(title, artist));
                t.tell(40704, 8, 0, artist);
                if (title != null) t.tell(40704, 8, 0, title);
            }
        }, 500);
    }

    private void tell(int what, int arg1, int arg2, Object obj) {
        boolean wanted = channel == 8 && what < 256 || ids.contains(what);
        if (!started || !wanted) return;
        for (Handler h : new HashMap<>(handlers).values()) h.obtainMessage(what, arg1, arg2, obj).sendToTarget();
    }

    private static String mode() {
        try {
            return String.valueOf(Class.forName("android.os.SystemProperties")
                    .getMethod("get", String.class).invoke(null, "debug.rangerbt.mock"));
        } catch (ReflectiveOperationException e) {
            return "";
        }
    }
}
