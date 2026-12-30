package app.rangerbt.probe;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Looks a song up in the iTunes Search API. Sends only the title and artist. */
final class CoverSearch {
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    static final class Result {
        boolean found;
        Bitmap image;
        String message;
    }

    interface Callback {
        void onResult(Result r);
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    void search(String title, String artist, Callback cb) {
        worker.execute(() -> {
            Result r = new Result();
            try {
                run(title, artist, r);
            } catch (IOException e) {
                r.message = "ต่อเน็ตไม่สำเร็จ: " + e.getClass().getSimpleName() + " " + e.getMessage()
                        + "\nเช็ก hotspot และนาฬิกาของจอ";
            } catch (JSONException e) {
                r.message = "เซิร์ฟเวอร์ตอบข้อมูลที่อ่านไม่ได้";
            }
            main.post(() -> cb.onResult(r));
        });
    }

    private static void run(String title, String artist, Result r) throws IOException, JSONException {
        String term = URLEncoder.encode(title + " " + artist, "UTF-8");
        HttpURLConnection c = open("https://itunes.apple.com/search?media=music&entity=song&limit=10&country=TH&term=" + term);
        JSONArray songs;
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                r.message = "ต่อเน็ตได้ แต่เซิร์ฟเวอร์ตอบ HTTP " + code + " ลองกดใหม่";
                return;
            }
            songs = new JSONObject(new String(readAll(c), "UTF-8")).getJSONArray("results");
        } finally {
            c.disconnect();
        }
        for (int i = 0; i < songs.length(); i++) {
            JSONObject s = songs.getJSONObject(i);
            if (!CoverMatcher.matches(title, artist, s.optString("trackName"), s.optString("artistName"))) continue;
            String url = s.optString("artworkUrl100");
            if (url.isEmpty()) continue;
            r.image = image(url.replace("100x100bb", "600x600bb"));
            r.found = r.image != null;
            r.message = r.found
                    ? "พบปก " + r.image.getWidth() + "×" + r.image.getHeight() + ": "
                            + s.optString("trackName") + " / " + s.optString("artistName")
                    : "พบเพลง แต่เปิดรูปปกไม่ได้";
            return;
        }
        r.message = songs.length() == 0 ? "ต่อเน็ตได้ แต่ไม่พบเพลงนี้"
                : "ต่อเน็ตได้ แต่ไม่มีผลที่ตรงทั้งชื่อและศิลปิน\nใกล้ที่สุด (ไม่ใช้): "
                        + songs.getJSONObject(0).optString("trackName") + " / "
                        + songs.getJSONObject(0).optString("artistName");
    }

    private static Bitmap image(String url) throws IOException {
        HttpURLConnection c = open(url);
        try {
            if (c.getResponseCode() != 200) return null;
            byte[] b = readAll(c);
            return BitmapFactory.decodeByteArray(b, 0, b.length);
        } finally {
            c.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        return c;
    }

    private static byte[] readAll(HttpURLConnection c) throws IOException {
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) {
                out.write(buf, 0, n);
                if (out.size() > MAX_BYTES) throw new IOException("ข้อมูลใหญ่เกินไป");
            }
            return out.toByteArray();
        }
    }
}
