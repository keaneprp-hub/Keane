package app.rangerbt.player;

import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Looks a song up in MusicBrainz and takes its front cover from the Cover Art Archive.
 * Sends only the title and artist. Both are free for non-commercial use and need no key.
 */
final class CoverServer {
    /** MusicBrainz asks for a real name here, and may slow down callers without one. */
    private static final String USER_AGENT = "BtCoverLookup/" + BuildConfig.VERSION_NAME;
    /** MusicBrainz blocks callers that ask more than once a second. */
    private static final long SPACING_MS = 1100;
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int TIMEOUT_MS = 8000;
    /** Releases to try, since not every one has a picture. */
    private static final int MAX_TRIES = 4;

    private static long nextSearch;

    static final class Found {
        final byte[] image;
        final String title;

        Found(byte[] image, String title) {
            this.image = image;
            this.title = title;
        }
    }

    /** The net works, but the server has too many callers at the moment. It then asks for a pause of one second. */
    static final class Busy extends IOException {}

    private CoverServer() {}

    /** Returns null when there is no cover for this song. Throws when asking again later may help. */
    static Found find(Song song) throws IOException {
        SystemClock.sleep(Math.max(0, nextSearch - SystemClock.elapsedRealtime()));
        nextSearch = SystemClock.elapsedRealtime() + SPACING_MS;
        byte[] answer = get(BuildConfig.SONG_SERVER + "/ws/2/recording?fmt=json&limit=50&query="
                + URLEncoder.encode(CoverMatcher.query(song), "UTF-8"));
        try {
            List<Release> releases = releases(song, Collections.singletonList(
                    new JSONObject(new String(answer, StandardCharsets.UTF_8)).getJSONArray("recordings")));
            for (Release r : releases) {
                try {
                    return new Found(get(BuildConfig.COVER_SERVER + "/release-group/" + r.group + "/front-500"),
                            r.songTitle);
                } catch (FileNotFoundException e) {
                    // This release has no picture. The next one may.
                }
            }
            return null;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    static final class Release {
        /** Best first: rank, then date. */
        final String order;
        final String group;
        final String songTitle;

        Release(int rank, String date, String group, String songTitle) {
            order = rank + (date.isEmpty() ? "9999" : date);
            this.group = group;
            this.songTitle = songTitle;
        }
    }

    /**
     * Where to look for the picture. Songs with the same title win. Those with a title that is only
     * alike count when they all agree on the rest; otherwise there is no telling which plays, and that
     * only matters when they have different pictures.
     */
    static List<Release> releases(Song song, List<JSONArray> answers) throws JSONException {
        List<Release> same = new ArrayList<>(), alike = new ArrayList<>();
        boolean agree = true;
        List<JSONObject> songs = new ArrayList<>();
        for (JSONArray a : answers) for (int i = 0; i < a.length(); i++) songs.add(a.getJSONObject(i));
        for (JSONObject s : songs) {
            JSONArray releases = s.optJSONArray("releases");
            List<String> artists = artists(s);
            String title = s.optString("title");
            for (int j = 0; releases != null && j < releases.length(); j++) {
                JSONObject r = releases.getJSONObject(j), group = r.optJSONObject("release-group");
                if (group == null) continue;
                // A single carries the name of its song, sometimes better than the song's own entry does.
                boolean single = group.optString("primary-type").equals("Single");
                String named = single && CoverMatcher.compare(song, r.optString("title"), artists) != CoverMatcher.NO
                        ? r.optString("title") : title;
                int match = CoverMatcher.compare(song, named, artists);
                if (match == CoverMatcher.NO) continue;
                Release found = new Release(rank(group, !named.equals(title)), r.optString("date"),
                        group.getString("id"), named);
                (match == CoverMatcher.SAME ? same : alike).add(found);
                if (match == CoverMatcher.ALIKE) {
                    agree &= CoverMatcher.sameTitle(alike.get(0).songTitle, named);
                }
            }
        }
        if (same.isEmpty() && !agree && alike.stream().allMatch(r -> r.group.equals(alike.get(0).group))) {
            return Collections.singletonList(new Release(0, "", alike.get(0).group, song.title));
        }
        List<Release> best = !same.isEmpty() || !agree ? same : alike;
        best.sort(Comparator.comparing(r -> r.order));
        List<Release> firsts = new ArrayList<>();
        Set<String> groups = new HashSet<>();
        for (Release r : best) if (firsts.size() < MAX_TRIES && groups.add(r.group)) firsts.add(r);
        return firsts;
    }

    /** The song's own single, then albums, then soundtracks and the like, then collections. */
    private static int rank(JSONObject group, boolean namedLikeSong) {
        JSONArray kinds = group.optJSONArray("secondary-types");
        if (namedLikeSong) return 0;
        return kinds == null || kinds.length() == 0 ? 1 : kinds.toString().contains("Compilation") ? 3 : 2;
    }

    /** Every name the song's artist goes by: as credited, one by one, and in other languages. */
    private static List<String> artists(JSONObject song) throws JSONException {
        List<String> names = new ArrayList<>();
        StringBuilder credit = new StringBuilder();
        JSONArray credits = song.optJSONArray("artist-credit");
        for (int i = 0; credits != null && i < credits.length(); i++) {
            JSONObject c = credits.getJSONObject(i), artist = c.optJSONObject("artist");
            credit.append(c.optString("name")).append(c.optString("joinphrase"));
            names.add(c.optString("name"));
            if (artist == null) continue;
            names.add(artist.optString("name"));
            JSONArray aliases = artist.optJSONArray("aliases");
            for (int j = 0; aliases != null && j < aliases.length(); j++) {
                names.add(aliases.getJSONObject(j).optString("name"));
            }
        }
        names.add(credit.toString());
        return names;
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        int code = c.getResponseCode();
        // Every answer is read to its end, so that the next question can use the same connection. Opening
        // a new one moves far more data than the question, over the radio band that carries the music.
        byte[] body = read(code < 400 ? c.getInputStream() : c.getErrorStream());
        if (code == 404) throw new FileNotFoundException(url);
        if (code == 503) throw new Busy();
        if (code != 200) throw new IOException("HTTP " + code);
        return body;
    }

    static byte[] read(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (stream == null) return out.toByteArray();
        try (InputStream in = stream) {
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("too large");
            }
        }
        return out.toByteArray();
    }
}
