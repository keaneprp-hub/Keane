package app.rangerbt.player;

import android.content.res.AssetManager;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Songs and covers that came inside the app, so that the unit needs no net. tools/make_pack.py collects
 * them from the same sources as CoverServer asks. A build without a pack simply finds nothing here.
 */
final class CoverPack {
    private static final String FOLDER = "pack/";

    private final AssetManager assets;
    /** One line per artist: the name of the file with the songs, then every name the artist goes by. */
    private List<String[]> artists;
    /** CoverMatcher.key() of those names, since a pack can hold a thousand artists. */
    private final Map<String, String> keys = new HashMap<>();

    CoverPack(AssetManager assets) {
        this.assets = assets;
    }

    /** Null when the song is not in the pack. */
    CoverServer.Found find(Song song) throws IOException {
        try {
            for (CoverServer.Release r : CoverServer.releases(song, songsOf(song.artist))) {
                try {
                    return new CoverServer.Found(read(r.group + ".jpg"), r.songTitle);
                } catch (FileNotFoundException e) {
                    // The next release may have one.
                }
            }
            return null;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    private List<JSONArray> songsOf(String artist) throws IOException, JSONException {
        if (artists == null) readArtists();
        String wanted = CoverMatcher.key(artist);
        List<JSONArray> songs = new ArrayList<>();
        for (String[] names : artists) {
            for (int i = 1; i < names.length; i++) {
                String key = keys.get(names[i]);
                // Quick to tell, and enough for nearly all of them.
                if (!wanted.contains(key) && !key.contains(wanted)) continue;
                if (!CoverMatcher.sameArtist(artist, names[i])) continue;
                songs.add(new JSONArray(text(names[0] + ".json")));
                break;
            }
        }
        return songs;
    }

    private void readArtists() throws IOException {
        List<String[]> all = new ArrayList<>();
        try {
            for (String line : text("artists.txt").split("\n")) all.add(line.split("\t"));
        } catch (FileNotFoundException e) {
            // Built without a pack.
        }
        for (String[] names : all) for (int i = 1; i < names.length; i++) keys.put(names[i], CoverMatcher.key(names[i]));
        artists = all;
    }

    private String text(String file) throws IOException {
        return new String(read(file), StandardCharsets.UTF_8);
    }

    private byte[] read(String file) throws IOException {
        return CoverServer.read(assets.open(FOLDER + file));
    }
}
