package app.rangerbt.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.net.ssl.SSLHandshakeException;

/** Finds a cover: first among those saved on the unit, then on the net. A found one is kept for next time. */
final class Covers {
    private static final String TAG = "RangerPlayer";
    private static final int MAX_SAVED = 500;
    private static final int SAMPLE = 48;
    /** The wait before asking again doubles from the first to the second, but stays short for a busy server. */
    private static final long FIRST_RETRY_MS = 2_000, LAST_RETRY_MS = 60_000, BUSY_RETRY_MS = 2_000;

    /** Told on the main thread, and only about the song that plays. */
    interface Listener {
        void found(Cover cover);

        /** Why there is no cover so far, as a string resource. */
        void notYet(int why);
    }

    private final File folder;
    private final ConnectivityManager connectivity;
    private final Listener listener;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable retry = this::next;
    /** Songs the net does not know. Forgotten when the app restarts. Worker thread only, like the next two. */
    private final Set<String> missing = new HashSet<>();
    private final Later later;
    /** The song whose cover was last settled, one way or the other. */
    private Song settled;
    /** The song that plays now. It always goes before those left for later. */
    private volatile Song wanted;
    private long retryDelay = FIRST_RETRY_MS;

    Covers(Context context, Listener listener) {
        this.listener = listener;
        folder = new File(context.getFilesDir(), "covers");
        later = new Later(new File(context.getFilesDir(), "later.txt"));
        connectivity = context.getSystemService(ConnectivityManager.class);
        connectivity.registerDefaultNetworkCallback(
                new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        main.post(Covers.this::startOver);
                    }
                });
    }

    void want(Song song) {
        wanted = song;
        startOver();
    }

    private void startOver() {
        retryDelay = FIRST_RETRY_MS;
        next();
    }

    private void next() {
        main.removeCallbacks(retry);
        worker.execute(this::work);
    }

    /** Settles one song: the one that plays, or else one that was left for later. */
    private void work() {
        Song playing = wanted;
        boolean now = playing != null && playing != settled && name(playing) != null;
        Song song = now ? playing : later.next();
        // Those left for later wait for onAvailable().
        if (song == null || !now && connectivity.getActiveNetwork() == null) return;
        try {
            try {
                if (now) {
                    Cover cover = find(song);
                    tell(song, () -> {
                        if (cover != null) listener.found(cover);
                        else listener.notYet(R.string.cover_none);
                    });
                    settled = song;
                } else if (!image(name(song)).exists()) {
                    find(song);
                }
                later.remove(song);
                main.post(retry);
            } catch (IOException e) {
                Log.i(TAG, "no cover yet: " + e);
                int why = why(e);
                tell(song, () -> listener.notYet(why));
                if (now) later.add(song);
                else later.toTheBack(song);
                main.post(() -> waitAndRetry(e instanceof CoverServer.Busy ? BUSY_RETRY_MS : LAST_RETRY_MS));
            }
        } catch (IOException e) {
            Log.w(TAG, "list not saved", e);
            main.post(() -> waitAndRetry(LAST_RETRY_MS));
        }
    }

    private void waitAndRetry(long longest) {
        main.removeCallbacks(retry);
        retryDelay = Math.min(longest, retryDelay);
        main.postDelayed(retry, retryDelay);
        retryDelay *= 2;
    }

    /** Null when there is none. Throws when asking again later may help. */
    private Cover find(Song song) throws IOException {
        String name = name(song);
        Cover saved = load(name);
        if (saved != null || missing.contains(name)) return saved;
        CoverServer.Found found = CoverServer.find(song);
        if (found == null) {
            missing.add(name);
            return null;
        }
        save(name, found, Song.isCut(song.title));
        return load(name);
    }

    private void tell(Song song, Runnable news) {
        main.post(() -> {
            if (song == wanted) news.run();
        });
    }

    private int why(IOException e) {
        if (connectivity.getActiveNetwork() == null) return R.string.cover_offline;
        if (e instanceof CoverServer.Busy) return R.string.cover_busy;
        // Certificates are only valid at the right date.
        return e instanceof SSLHandshakeException ? R.string.cover_clock : R.string.cover_no_answer;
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
            if (title(name).exists()) {
                full = new String(Files.readAllBytes(title(name).toPath()), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            Log.w(TAG, "title not read", e);
        }
        Bitmap backdrop = Bitmap.createBitmap(Backdrop.of(pixels, SAMPLE), Backdrop.WIDTH, Backdrop.HEIGHT,
                Bitmap.Config.ARGB_8888);
        return new Cover(b, backdrop, full);
    }

    private void save(String name, CoverServer.Found found, boolean cut) throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("no folder");
        makeRoom();
        if (cut) Later.write(title(name), found.title.getBytes(StandardCharsets.UTF_8));
        Later.write(image(name), found.image);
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
