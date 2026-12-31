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
import java.util.List;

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

    private CoverServer() {}

    /** Returns null when there is no cover for this song. Throws when asking again later may help. */
    static Found find(Song song) throws IOException {
        SystemClock.sleep(Math.max(0, nextSearch - SystemClock.elapsedRealtime()));
        nextSearch = SystemClock.elapsedRealtime() + SPACING_MS;
        byte[] answer = get(BuildConfig.SONG_SERVER + "/ws/2/recording?fmt=json&limit=50&query="
                + URLEncoder.encode(CoverMatcher.query(song), "UTF-8"));
        try {
            List<JSONObject> matches = matches(song,
                    new JSONObject(new String(answer, StandardCharsets.UTF_8)).getJSONArray("recordings"));
            for (String group : releaseGroups(matches)) {
                try {
                    return new Found(get(BuildConfig.COVER_SERVER + "/release-group/" + group + "/front-500"),
                            matches.get(0).getString("title"));
                } catch (FileNotFoundException e) {
                    // This release has no picture. The next one may.
                }
            }
            return null;
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /**
     * Songs with the same title win. For a cut title, songs that only start alike count when they
     * all agree on the rest; otherwise there is no telling which one is playing.
     */
    private static List<JSONObject> matches(Song song, JSONArray songs) throws JSONException {
        List<JSONObject> same = new ArrayList<>(), alike = new ArrayList<>();
        boolean agree = true;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s = songs.getJSONObject(i);
            int match = CoverMatcher.compare(song, s.optString("title"), artists(s));
            if (match == CoverMatcher.SAME) same.add(s);
            if (match != CoverMatcher.STARTS_ALIKE) continue;
            alike.add(s);
            agree &= CoverMatcher.key(alike.get(0).optString("title")).equals(CoverMatcher.key(s.optString("title")));
        }
        return !same.isEmpty() || !agree ? same : alike;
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

    /** Where to look for the picture: the song's own releases before collections, oldest first. */
    private static List<String> releaseGroups(List<JSONObject> songs) throws JSONException {
        List<String> order = new ArrayList<>();
        for (JSONObject song : songs) {
            JSONArray releases = song.optJSONArray("releases");
            for (int i = 0; releases != null && i < releases.length(); i++) {
                JSONObject r = releases.getJSONObject(i), group = r.optJSONObject("release-group");
                if (group == null) continue;
                String date = r.optString("date");
                order.add((group.has("secondary-types") ? "2" : "1") + (date.isEmpty() ? "9999" : date)
                        + " " + group.getString("id"));
            }
        }
        order.sort(null);
        List<String> ids = new ArrayList<>();
        for (String s : order) {
            String id = s.substring(s.indexOf(' ') + 1);
            if (ids.size() < MAX_TRIES && !ids.contains(id)) ids.add(id);
        }
        return ids;
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestProperty("User-Agent", USER_AGENT);
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        try {
            int code = c.getResponseCode();
            if (code == 404) throw new FileNotFoundException(url);
            if (code != 200) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    out.write(buffer, 0, n);
                    if (out.size() > MAX_BYTES) throw new IOException("too large");
                }
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
