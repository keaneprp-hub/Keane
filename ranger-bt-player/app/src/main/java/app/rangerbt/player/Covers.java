package app.rangerbt.player;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
import java.util.function.BiConsumer;

/**
 * Finds a cover: first among those saved on the unit, then in the pack, then on the net. A found one is
 * kept for next time. Until there is one, and for good when there is none, the song gets a drawn picture.
 */
final class Covers {
    private static final String TAG = "RangerPlayer";
    private static final int MAX_SAVED = 500;
    private static final int SAMPLE = 48;
    /** The wait before asking again doubles from the first to the second, but stays short for a busy server. */
    private static final long FIRST_RETRY_MS = 2_000, LAST_RETRY_MS = 60_000, BUSY_RETRY_MS = 2_000;

    private final File folder;
    private final CoverPack pack;
    private final ConnectivityManager connectivity;
    /** Told on the main thread, and only about the song that plays. */
    private final BiConsumer<Song, Cover> onCover;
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
    /** The song that last got a drawn picture. Worker thread only. */
    private Song drawn;
    private long retryDelay = FIRST_RETRY_MS;

    Covers(Context context, BiConsumer<Song, Cover> onCover) {
        this.onCover = onCover;
        folder = new File(context.getFilesDir(), "covers");
        pack = new CoverPack(context.getAssets());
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
        boolean searchable = playing != null && name(playing) != null;
        if (playing != null && playing.title != null && !searchable) draw(playing);
        boolean now = searchable && playing != settled;
        Song song = now ? playing : later.next();
        // Those left for later wait for onAvailable().
        if (song == null || !now && connectivity.getActiveNetwork() == null) return;
        try {
            try {
                if (now) {
                    Cover cover = find(song);
                    if (cover != null) deliver(song, cover);
                    settled = song;
                } else if (!image(name(song)).exists()) {
                    find(song);
                }
                later.remove(song);
                main.post(retry);
            } catch (IOException e) {
                Log.i(TAG, "no cover yet: " + e);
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
        if (saved != null) return saved;
        if (missing.contains(name)) {
            draw(song);
            return null;
        }
        long start = SystemClock.elapsedRealtime();
        CoverServer.Found found = pack.find(song);
        Log.i(TAG, "pack: " + (found != null) + " in " + (SystemClock.elapsedRealtime() - start) + " ms");
        if (found == null) {
            draw(song);
            if (connectivity.getActiveNetwork() == null) throw new IOException("no net");
            found = CoverServer.find(song);
        }
        if (found == null) {
            missing.add(name);
            return null;
        }
        save(name, found, Song.isCut(song.title));
        return load(name);
    }

    private void draw(Song song) {
        if (song != wanted || song == drawn) return;
        drawn = song;
        deliver(song, cover(new DrawnCover(song).draw(), null));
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
        String full = null;
        try {
            if (title(name).exists()) {
                full = new String(Files.readAllBytes(title(name).toPath()), StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            Log.w(TAG, "title not read", e);
        }
        return cover(b, full);
    }

    private static Cover cover(Bitmap b, String fullTitle) {
        Bitmap small = Bitmap.createScaledBitmap(b, SAMPLE, SAMPLE, true);
        int[] pixels = new int[SAMPLE * SAMPLE];
        small.getPixels(pixels, 0, SAMPLE, 0, 0, SAMPLE, SAMPLE);
        Bitmap backdrop = Bitmap.createBitmap(Backdrop.of(pixels, SAMPLE), Backdrop.WIDTH, Backdrop.HEIGHT,
                Bitmap.Config.ARGB_8888);
        return new Cover(b, backdrop, fullTitle);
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
        return new BigInteger(1, hash(t + "\n" + a)).toString(36);
    }

    /** 20 bytes. */
    static byte[] hash(String s) {
        try {
            return MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
