package app.rangerbt.probe;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The maker's own channel to the Bluetooth module, android.tw.john.TWUtil, used the way this unit's
 * com.tw.bt does. Every number below was read from that app's code. Two ways to hear the song:
 * SHARED: com.tw.bt repeats each song on a message meant for other apps. We never touch Bluetooth.
 * DIRECT: open the Bluetooth channel itself, beside com.tw.bt.
 * Only the three music commands are ever sent. Nothing stays open once the screen is left.
 */
final class TwModule {
    static final String CLASS = "android.tw.john.TWUtil";
    static final int OFF = 0, SHARED = 1, DIRECT = 2;

    private static final int BLUETOOTH = 8;
    private static final int BAUD = 115200;
    private static final int SONG = 55, SHARED_SONG = 40704, AUDIO_SOURCE = 769;
    private static final int MUSIC = 20;
    /** Arguments of MUSIC, in the order of MediaProbe.PREVIOUS, PLAY_PAUSE, NEXT. */
    private static final int[] MUSIC_ARGS = {3, 0, 2};
    private static final String TAG = "RangerProbe";

    /** Filled only from messages that carry a song. */
    final Track song = new Track("ช่องของจอ", VendorApp.PKG);
    int mode = OFF;
    String status = "ยังไม่ได้ฟัง";
    /** The last command and the maker's answer to it, kept on screen for the owner's photo. */
    String lastSent = "";
    private final Map<Integer, String> log = new TreeMap<>();
    private final Map<Integer, Integer> counts = new TreeMap<>();
    private final SharedSong shared = new SharedSong();
    private final Handler main = new Handler(Looper.getMainLooper(), this::receive);
    /** The maker's calls may block, so they stay off the main thread, one at a time. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    // Used only on the worker.
    private Object listener, sender;

    static boolean present() {
        return find() != null;
    }

    /** Only looks the class up; never creates or opens it. */
    static Class<?> find() {
        try {
            return Class.forName(CLASS, false, TwModule.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    void listen(int wanted) {
        clear();
        mode = wanted;
        status = "กำลังเปิดทางที่ " + wanted;
        worker.execute(() -> {
            closeAll();
            String result;
            try {
                listener = wanted == SHARED ? open(false, SHARED_SONG, AUDIO_SOURCE) : open(true, AUDIO_SOURCE);
                call(listener, "addHandler", new Class<?>[]{String.class, Handler.class}, TAG, main);
                call(listener, "start", new Class<?>[0]);
                // One object can do both, so the Bluetooth channel is never opened twice from here.
                if (wanted == DIRECT) sender = listener;
                result = "กำลังฟังทางที่ " + wanted;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                closeAll();
                result = "เปิดทางที่ " + wanted + " ไม่ได้: " + reason(e);
            }
            report(wanted, result);
        });
    }

    /** Sends one music command. The channel is opened for sending only, unless it is already heard. */
    void send(int command, Consumer<String> done) {
        worker.execute(() -> {
            String result;
            try {
                if (sender == null) sender = open(true, AUDIO_SOURCE);
                Object r = call(sender, "write", new Class<?>[]{int.class, int.class}, MUSIC, MUSIC_ARGS[command]);
                result = "ส่งแล้ว (จอตอบ " + r + ")";
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                result = "ส่งไม่ได้: " + reason(e);
            }
            String message = result;
            main.post(() -> {
                lastSent = "\nคำสั่งล่าสุด " + MUSIC + ", " + MUSIC_ARGS[command] + ": " + message;
                done.accept(message);
            });
        });
    }

    /** Gives the channel back. Called whenever the screen is left. */
    void stop() {
        if (mode != OFF) status = "หยุดฟังแล้ว กดฟังใหม่ได้";
        mode = OFF;
        worker.execute(this::closeAll);
    }

    /** What has arrived: numbers only, since other messages can carry a phone's name or a number. */
    String heard() {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, String> e : log.entrySet()) {
            sb.append(sb.length() == 0 ? "" : "\n").append("รหัส ").append(e.getKey())
                    .append(" ×").append(counts.get(e.getKey())).append(": ").append(e.getValue());
        }
        return sb.length() == 0 ? "ยังไม่มีข้อความเข้ามา" : sb.toString();
    }

    private void clear() {
        song.title = song.artist = song.album = null;
        log.clear();
        counts.clear();
    }

    private void report(int wanted, String result) {
        main.post(() -> {
            if (mode == wanted) status = result;
        });
    }

    private boolean receive(Message m) {
        if (mode == OFF) return true;
        String text = TwText.of(m.obj, "obj3"), more = TwText.of(m.obj, "obj4");
        boolean isSong = m.what == SONG || m.what == SHARED_SONG && m.arg1 == BLUETOOTH;
        Integer n = counts.get(m.what);
        counts.put(m.what, n == null ? 1 : n + 1);
        log.put(m.what, m.arg1 + ", " + m.arg2 + (text == null && more == null ? ""
                : isSong ? ", " + text + (more == null ? "" : " | " + more) : ", มีข้อความ (ซ่อน)"));
        if (m.what == SONG) {
            setSong(text, more);
        } else if (isSong && shared.add(text, SystemClock.elapsedRealtime())) {
            setSong(shared.title, shared.artist);
        }
        return true;
    }

    private void setSong(String title, String artist) {
        song.title = Track.clean(title);
        String[] parts = TwText.artistAndAlbum(artist);
        song.artist = parts[0];
        song.album = parts[1];
    }

    // ---- The maker's class, through reflection ----

    private static Object open(boolean bluetooth, int... ids) throws ReflectiveOperationException {
        short[] list = new short[ids.length];
        for (int i = 0; i < ids.length; i++) list[i] = (short) ids[i];
        Class<?> c = Class.forName(CLASS);
        Object tw = bluetooth ? c.getConstructor(int.class).newInstance(BLUETOOTH) : c.getConstructor().newInstance();
        Object r = bluetooth ? call(tw, "open", new Class<?>[]{short[].class, int.class}, list, BAUD)
                : call(tw, "open", new Class<?>[]{short[].class}, (Object) list);
        // com.tw.bt gives up on anything but zero, and does not call close() then.
        if (!Integer.valueOf(0).equals(r)) throw new IllegalStateException("จอไม่ให้เปิด (รหัส " + r + ")");
        return tw;
    }

    private void closeAll() {
        if (listener != null) {
            quietly(listener, "removeHandler", new Class<?>[]{String.class}, TAG);
            quietly(listener, "stop", new Class<?>[0]);
            quietly(listener, "close", new Class<?>[0]);
        }
        if (sender != null && sender != listener) quietly(sender, "close", new Class<?>[0]);
        listener = sender = null;
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args)
            throws ReflectiveOperationException {
        Method m = target.getClass().getMethod(name, types);
        return m.invoke(target, args);
    }

    private static void quietly(Object target, String name, Class<?>[] types, Object... args) {
        try {
            call(target, name, types, args);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            // Nothing more to give back.
        }
    }

    private static String reason(Throwable e) {
        Throwable t = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
        return t instanceof IllegalStateException && t.getMessage() != null ? t.getMessage()
                : t.getClass().getSimpleName() + (t.getMessage() == null ? "" : " " + t.getMessage());
    }
}
