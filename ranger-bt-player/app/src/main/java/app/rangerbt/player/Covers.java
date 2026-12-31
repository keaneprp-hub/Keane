package app.rangerbt.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.AtomicFile;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;

/** Finds a cover: first among those saved on the unit, then on the net. A found one is kept for next time. */
final class Covers {
    private static final String TAG = "RangerPlayer";
    private static final int MAX_SAVED = 500;
    private static final int SAMPLE = 48;
    /** The wait before asking again doubles from the first to the second. MusicBrainz is often busy for a moment. */
    private static final long FIRST_RETRY_MS = 2_000, LAST_RETRY_MS = 60_000;

    private final File folder;
    private final BiConsumer<Song, Cover> onCover;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable retry = this::lookAgain;
    /** Songs the net does not know. Forgotten when the app restarts. */
    private final Set<String> missing = new HashSet<>();
    /** Only the song that plays now is worth asking for. */
    private volatile Song wanted;
    /** Main thread only: the wanted song still lacks an answer because the net failed. */
    private boolean waiting;
    private long retryDelay;

    Covers(Context context, BiConsumer<Song, Cover> onCover) {
        this.onCover = onCover;
        folder = new File(context.getFilesDir(), "covers");
        context.getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(
                new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        main.post(retry);
                    }
                });
    }

    void want(Song song) {
        wanted = song;
        retryDelay = FIRST_RETRY_MS;
        ask();
    }

    private void ask() {
        waiting = false;
        main.removeCallbacks(retry);
        Song song = wanted;
        if (song.title != null) worker.execute(() -> look(song));
    }

    private void lookAgain() {
        if (waiting) ask();
    }

    private void look(Song song) {
        if (song != wanted) return;
        String name = name(song);
        if (name == null) return;
        Cover saved = load(name);
        if (saved != null) {
            deliver(song, saved);
            return;
        }
        if (missing.contains(name)) return;
        try {
            CoverServer.Found found = CoverServer.find(song);
            if (found == null) {
                missing.add(name);
                return;
            }
            save(name, found, Song.isCut(song.title));
            Cover cover = load(name);
            if (cover != null) deliver(song, cover);
        } catch (IOException e) {
            Log.i(TAG, "no cover yet: " + e);
            main.post(() -> {
                if (song != wanted) return;
                waiting = true;
                main.postDelayed(retry, retryDelay);
                retryDelay = Math.min(LAST_RETRY_MS, retryDelay * 2);
            });
        }
    }

    private void deliver(Song song, Cover cover) {
        main.post(() -> {
            if (song == wanted) onCover.accept(song, cover);
        });
    }

    // ---- Saved covers ----

    private File image(String name) {
        return new File(folder, name + ".jpg");
    }

    private File title(String name) {
        return new File(folder, name + ".txt");
    }

    private Cover load(String name) {
        File file = image(name);
        Bitmap b = BitmapFactory.decodeFile(file.getPath());
        if (b == null) return null;
        // The oldest use goes first when room is needed.
        file.setLastModified(System.currentTimeMillis());
        Bitmap small = Bitmap.createScaledBitmap(b, SAMPLE, SAMPLE, true);
        int[] pixels = new int[SAMPLE * SAMPLE];
        small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE);
        String full = null;
        try {
            if (title(name).exists()) full = new String(new AtomicFile(title(name)).readFully(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Log.w(TAG, "title not read", e);
        }
        return new Cover(b, Accent.of(pixels), full);
    }

    private void save(String name, CoverServer.Found found, boolean cut) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder");
        makeRoom();
        if (cut) write(title(name), found.title.getBytes(StandardCharsets.UTF_8));
        write(image(name), found.image);
    }

    /** The car can lose power at any moment, so a file is either whole or not there. */
    private static void write(File file, byte[] data) throws IOException {
        AtomicFile atomic = new AtomicFile(file);
        FileOutputStream out = atomic.startWrite();
        try {
            out.write(data);
            atomic.finishWrite(out);
        } catch (IOException e) {
            atomic.failWrite(out);
            throw e;
        }
    }

    private void makeRoom() {
        File[] all = folder.listFiles((dir, n) -> n.endsWith(".jpg"));
        if (all == null || all.length < MAX_SAVED) return;
        Arrays.sort(all, Comparator.comparingLong(File::lastModified));
        for (int i = 0; i <= all.length - MAX_SAVED; i++) {
            String n = all[i].getName().replace(".jpg", "");
            image(n).delete();
            title(n).delete();
        }
    }

    /** Null when the song has too little of a name to look for. */
    private static String name(Song song) {
        String t = CoverMatcher.key(song.title), a = CoverMatcher.key(song.artist);
        if (t.isEmpty() || a.isEmpty()) return null;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-1").digest((t + "\n" + a).getBytes(StandardCharsets.UTF_8));
            return new BigInteger(1, hash).toString(36);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
