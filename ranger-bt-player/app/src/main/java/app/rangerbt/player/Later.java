package app.rangerbt.player;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * Songs that played without the net. Their covers are fetched when the net is back, so the phone's
 * hotspot need not stay on. Kept in a file, because the unit is off between two drives.
 */
final class Later {
    private static final int MAX = 200;

    private final File file;
    /** The next one to look for is last. */
    private final List<Song> songs = new ArrayList<>();

    Later(File file) {
        this.file = file;
        try {
            if (!file.exists()) return;
            for (String line : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).split("\n")) {
                String[] parts = line.split("\t");
                if (parts.length == 2) songs.add(new Song(parts[0], parts[1], null));
            }
        } catch (IOException e) {
            // Only covers are lost, and those songs will play again.
        }
    }

    /** Null when nothing is left. */
    Song next() {
        return songs.isEmpty() ? null : songs.get(songs.size() - 1);
    }

    void add(Song song) throws IOException {
        // Asked for again and again while the net is away: no need to write each time.
        if (next() != null && sameNames(next(), song)) return;
        songs.removeIf(s -> sameNames(s, song));
        songs.add(song);
        if (songs.size() > MAX) songs.remove(0);
        save();
    }

    /** Lets all others go first, so that one song that keeps failing does not hold them up. */
    void toTheBack(Song song) throws IOException {
        songs.removeIf(s -> sameNames(s, song));
        songs.add(0, song);
        save();
    }

    void remove(Song song) throws IOException {
        if (songs.removeIf(s -> sameNames(s, song))) save();
    }

    private static boolean sameNames(Song a, Song b) {
        return a.title.equals(b.title) && a.artist.equals(b.artist);
    }

    private void save() throws IOException {
        StringBuilder all = new StringBuilder();
        for (Song s : songs) all.append(line(s.title)).append('\t').append(line(s.artist)).append('\n');
        write(file, all.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static String line(String s) {
        return s.replaceAll("[\t\n\r]", " ");
    }

    /** The car can cut the power at any moment, so a file is either whole or not there. */
    static void write(File file, byte[] data) throws IOException {
        File part = new File(file.getPath() + ".part");
        try (FileOutputStream out = new FileOutputStream(part)) {
            out.write(data);
            out.getFD().sync();
        }
        if (!part.renameTo(file)) throw new IOException("not saved: " + file.getName());
    }
}
