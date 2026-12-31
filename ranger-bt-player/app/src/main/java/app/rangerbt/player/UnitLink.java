package app.rangerbt.player;

import android.os.Handler;
import android.os.Looper;
import android.os.Message;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The head unit maker's channel, android.tw.john.TWUtil, used the way this unit's own com.tw.bt does.
 * The numbers were read from that app and tested in the car on 31 Dec 2026.
 * Songs are heard on the message com.tw.bt repeats for other apps, so hearing never touches
 * Bluetooth. The Bluetooth channel is opened only to send, and only the three commands below.
 */
final class UnitLink {
    static final int PREVIOUS = 3, PLAY_PAUSE = 0, NEXT = 2;

    private static final String CLASS = "android.tw.john.TWUtil";
    private static final String TAG = "RangerPlayer";
    private static final int BLUETOOTH = 8;
    private static final int BAUD = 115200;
    private static final int SHARED_SONG = 40704, AUDIO_SOURCE = 769, MUSIC = 20;
    private static final long QUIET_MS = 250;

    private final Consumer<Song> onSong;
    /** Told null when songs can be heard, otherwise why not. */
    private final Consumer<String> onProblem;
    private final Handler main = new Handler(Looper.getMainLooper(), this::receive);
    /** The maker's calls may block, so they stay off the main thread, one at a time. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Announcement announcement = new Announcement();
    private final Runnable announced = this::finish;
    // Used only on the worker.
    private Object listener, sender;

    UnitLink(Consumer<Song> onSong, Consumer<String> onProblem) {
        this.onSong = onSong;
        this.onProblem = onProblem;
    }

    /** Starts hearing songs. Does nothing when it already works, so it is also the way to retry. */
    void listen() {
        worker.execute(() -> {
            if (listener != null) return;
            String problem = null;
            Object tw = null;
            try {
                Class<?> c = Class.forName(CLASS);
                tw = c.getConstructor().newInstance();
                // The same two numbers that worked in the car. AUDIO_SOURCE has never been heard there.
                check(call(tw, "open", new Class<?>[]{short[].class}, (Object) new short[]{(short) SHARED_SONG, AUDIO_SOURCE}));
                call(tw, "addHandler", new Class<?>[]{String.class, Handler.class}, TAG, main);
                call(tw, "start", new Class<?>[0]);
                listener = tw;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                problem = reason(e);
            }
            String result = problem;
            main.post(() -> onProblem.accept(result));
        });
    }

    /** Sends one music command. {@code done} gets null, or why it was not sent. */
    void send(int command, Consumer<String> done) {
        worker.execute(() -> {
            String problem = null;
            try {
                if (sender == null) {
                    Object tw = Class.forName(CLASS).getConstructor(int.class).newInstance(BLUETOOTH);
                    check(call(tw, "open", new Class<?>[]{short[].class, int.class}, new short[]{AUDIO_SOURCE}, BAUD));
                    sender = tw;
                }
                call(sender, "write", new Class<?>[]{int.class, int.class}, MUSIC, command);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                problem = reason(e);
            }
            String result = problem;
            main.post(() -> done.accept(result));
        });
    }

    /** Gives the Bluetooth channel back to com.tw.bt. Called whenever the screen is left. */
    void releaseBluetooth() {
        worker.execute(() -> {
            if (sender == null) return;
            try {
                call(sender, "close", new Class<?>[0]);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
                // Nothing more to give back.
            }
            sender = null;
        });
    }

    private boolean receive(Message m) {
        if (m.what == SHARED_SONG && m.arg1 == BLUETOOTH) {
            announcement.add(m.obj instanceof byte[] ? new String((byte[]) m.obj, StandardCharsets.UTF_8)
                    : m.obj instanceof CharSequence ? m.obj.toString() : null);
            main.removeCallbacks(announced);
            main.postDelayed(announced, QUIET_MS);
        }
        return true;
    }

    private void finish() {
        Song song = announcement.take();
        if (song != null) onSong.accept(song);
    }

    // ---- The maker's class, through reflection ----

    private static Object call(Object target, String name, Class<?>[] types, Object... args)
            throws ReflectiveOperationException {
        Method m = target.getClass().getMethod(name, types);
        return m.invoke(target, args);
    }

    /** com.tw.bt gives up on anything but zero. */
    private static void check(Object opened) {
        if (!Integer.valueOf(0).equals(opened)) throw new IllegalStateException("จอไม่ให้เปิดช่อง (รหัส " + opened + ")");
    }

    private static String reason(Throwable e) {
        Throwable t = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
        if (t instanceof ClassNotFoundException) return "จอนี้ไม่มีช่องของผู้ผลิต";
        return t instanceof IllegalStateException ? t.getMessage() : t.getClass().getSimpleName();
    }
}
