package app.rangerbt.player;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** Looks a song up in the iTunes Search API. Sends only the title and artist. */
final class CoverServer {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final int TIMEOUT_MS = 8000;

    static final class Found {
        final byte[] image;
        final String title;

        Found(byte[] image, String title) {
            this.image = image;
            this.title = title;
        }
    }

    private CoverServer() {}

    /** Returns null when no song matches. Throws when asking again later may help. */
    static Found find(String server, Song song) throws IOException {
        String term = URLEncoder.encode(song.title + " " + song.artist, "UTF-8");
        byte[] answer = get(server + "/search?media=music&entity=song&limit=25&country=TH&term=" + term);
        try {
            JSONObject best = pick(song, new JSONObject(new String(answer, StandardCharsets.UTF_8)).getJSONArray("results"));
            if (best == null) return null;
            String url = best.getString("artworkUrl100").replace("100x100bb", "600x600bb");
            return new Found(get(url), best.getString("trackName"));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /**
     * A title that is the same wins. For a cut title, songs that only start alike count when they
     * all agree on the rest; otherwise there is no telling which one is playing.
     */
    private static JSONObject pick(Song song, JSONArray songs) throws JSONException {
        JSONObject alike = null;
        boolean agree = true;
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s = songs.getJSONObject(i);
            if (s.optString("artworkUrl100").isEmpty()) continue;
            int match = CoverMatcher.compare(song, s.optString("trackName"), s.optString("artistName"));
            if (match == CoverMatcher.SAME) return s;
            if (match == CoverMatcher.NO) continue;
            if (alike == null) alike = s;
            else agree &= CoverMatcher.key(alike.optString("trackName")).equals(CoverMatcher.key(s.optString("trackName")));
        }
        return agree ? alike : null;
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        try {
            if (c.getResponseCode() != 200) throw new IOException("HTTP " + c.getResponseCode());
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
