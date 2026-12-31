package app.rangerbt.probe;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Point;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.List;

/** The single screen. Everything is sized from a 1024x600 design, whatever density the unit reports. */
public final class MainActivity extends Activity {
    private static final int BG = 0xff0a1216, CARD = 0xff1a2a30, ACCENT = 0xff7fe3f0;
    private static final int TEXT = 0xfff2f8f9, DIM = 0xffa9c0c5, GOOD = 0xff8ee6a0, BAD = 0xffffa08a;
    private static final long TICK_MS = 1000, CONTROL_WAIT_MS = 6000;
    private static final String[] COMMAND_NAMES = {"ก่อนหน้า", "เล่น/หยุด", "ถัดไป"};
    private static final String WAITING = "รอผล", NOT_TRIED = "ยังไม่ได้ลอง";
    private static final String PASS = "ผ่าน", NO_RESPONSE = "ไม่ตอบสนอง", BY_EAR = "ฟังด้วยหู";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final CoverSearch covers = new CoverSearch();
    private float unit;
    private MediaProbe media;
    private BroadcastProbe broadcasts;
    private TwModule module;

    private ImageView art;
    private TextView source, title, artist, times, action;
    private TextView checks, channel, sessions, events, vendor, bluetooth, apps, screen;

    private Track current;
    private MediaProbe.Reading target;
    private String coverStatus = NOT_TRIED;
    private Bitmap foundCover;
    private String foundCoverSong;

    private final String[] controlStatus = {NOT_TRIED, NOT_TRIED, NOT_TRIED};
    private int pendingCommand = -1;
    private long pendingSince;
    private String songBefore;
    private int stateBefore;
    private long positionBefore;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            refresh();
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        ProbeApp app = (ProbeApp) getApplication();
        media = app.media;
        broadcasts = app.broadcasts;
        module = app.module;
        Point size = new Point();
        getWindowManager().getDefaultDisplay().getSize(size);
        unit = Math.min(size.x / 1024f, size.y / 600f);
        setContentView(buildLayout());
        screen.setText(DeviceInfo.screen(this, getWindowManager().getDefaultDisplay()));
    }

    @Override
    protected void onResume() {
        super.onResume();
        set(apps, DeviceInfo.apps(this));
        tick.run();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    /** The Bluetooth channel is only borrowed while this screen is in front. */
    @Override
    protected void onStop() {
        module.stop();
        super.onStop();
    }

    // ---- Reading ----

    private void refresh() {
        List<MediaProbe.Reading> readings = media.read();
        List<Track> notes = ProbeNotificationService.readTracks();
        target = pickTarget(readings);
        current = pickTrack(readings, notes);
        checkPendingCommand();

        Track t = current;
        set(title, t == null ? "ยังอ่านชื่อเพลงไม่ได้" : t.title);
        title.setTextColor(t == null ? DIM : TEXT);
        set(artist, t == null ? "เล่นเพลงจากมือถือ กดปุ่มฟัง แล้วข้ามเพลงที่มือถือ"
                : "ศิลปิน: " + Format.orNone(t.artist) + "\nอัลบั้ม: " + Format.orNone(t.album));
        set(source, t == null ? "แหล่งข้อมูล: ยังไม่มี"
                : "แหล่งข้อมูล: " + t.source + (t.pkg == null ? "" : "\n" + t.pkg));
        set(times, t == null ? "" : "สถานะ " + Format.state(t.state)
                + "   เวลา " + Format.time(t.positionMs) + " / " + Format.time(t.durationMs));

        Bitmap cover = t == null ? null : t.art;
        if (cover == null && foundCover != null && foundCoverSong.equals(songOf(t))) cover = foundCover;
        art.setImageBitmap(cover);

        renderChecks(t);
        renderSessions(readings, notes);
        renderEvents();
        set(channel, module.status + module.lastSent + "\n" + module.heard());
        set(bluetooth, DeviceInfo.bluetooth(this));
        set(vendor, VendorApp.summary(this) + "\nกำลังเฝ้าฟัง " + broadcasts.watchedCount() + " ชื่อ");
    }

    private static boolean isBluetooth(MediaProbe.Reading r) {
        return AppMatcher.matches(r.track.pkg, null);
    }

    /** A Bluetooth session wins over any other player on the unit. */
    private static MediaProbe.Reading pickTarget(List<MediaProbe.Reading> all) {
        for (MediaProbe.Reading r : all) if (isBluetooth(r) && r.track.hasTitle()) return r;
        for (MediaProbe.Reading r : all) if (isBluetooth(r)) return r;
        for (MediaProbe.Reading r : all) if (r.track.isPlaying()) return r;
        return all.isEmpty() ? null : all.get(0);
    }

    private Track pickTrack(List<MediaProbe.Reading> all, List<Track> notes) {
        if (module.song.hasTitle()) return module.song;
        for (MediaProbe.Reading r : all) if (isBluetooth(r) && r.track.hasTitle()) return r.track;
        if (broadcasts.avrcp.hasTitle()) return broadcasts.avrcp;
        if (broadcasts.vendor.hasTitle()) return broadcasts.vendor;
        if (target != null && target.track.hasTitle()) return target.track;
        if (broadcasts.music.hasTitle()) return broadcasts.music;
        return notes.isEmpty() ? null : notes.get(0);
    }

    private static String songOf(Track t) {
        return t == null ? "" : t.songKey();
    }

    // ---- Controls ----

    private void listen(int mode) {
        if (!TwModule.present()) {
            set(action, "จอนี้ไม่มีช่องของผู้ผลิต (TWUtil)");
            return;
        }
        module.listen(mode);
        set(action, "ข้ามเพลงที่มือถือ 1 ครั้ง แล้วดูว่าชื่อเพลงขึ้นไหม\nรอ 10 วินาที");
        refresh();
    }

    private void press(int command) {
        refresh();
        songBefore = songOf(current);
        stateBefore = current == null ? -1 : current.state;
        positionBefore = current == null ? -1 : current.positionMs;
        pendingCommand = command;
        pendingSince = SystemClock.elapsedRealtime();
        controlStatus[command] = WAITING;
        String sent = "ส่งคำสั่ง " + COMMAND_NAMES[command] + " ผ่าน ";
        if (TwModule.present()) {
            set(action, sent + "ช่องของจอ");
            module.send(command, r -> set(action, sent + "ช่องของจอ: " + r + "\nฟังว่าเพลงเปลี่ยนไหม"));
        } else {
            set(action, sent + media.send(command, target));
        }
        renderChecks(current);
    }

    /** A press passes only when what we read changes afterwards. */
    private void checkPendingCommand() {
        if (pendingCommand < 0) return;
        boolean changed;
        if (pendingCommand == MediaProbe.PLAY_PAUSE) {
            changed = current != null && current.state != stateBefore;
        } else {
            // "Previous" may restart the same song, which shows up as the position jumping back.
            changed = current != null && (!songOf(current).equals(songBefore)
                    || pendingCommand == MediaProbe.PREVIOUS && current.positionMs >= 0
                    && current.positionMs < positionBefore - 1500);
        }
        boolean timedOut = SystemClock.elapsedRealtime() - pendingSince > CONTROL_WAIT_MS;
        if (!changed && !timedOut) return;
        // Without a song, or without a play state, there is nothing to compare: the owner has to listen.
        boolean blind = songBefore.isEmpty() || pendingCommand == MediaProbe.PLAY_PAUSE && stateBefore == -1;
        controlStatus[pendingCommand] = changed ? PASS : blind ? BY_EAR : NO_RESPONSE;
        set(action, COMMAND_NAMES[pendingCommand] + ": " + (changed ? "ข้อมูลเพลงเปลี่ยนตามคำสั่ง"
                : blind ? "ไม่มีข้อมูลให้ตรวจ ฟังว่าเพลงเปลี่ยนไหม"
                : "ข้อมูลเพลงไม่เปลี่ยน ฟังว่าเพลงเปลี่ยนไหม"));
        pendingCommand = -1;
    }

    // ---- Other buttons ----

    private void openNotificationAccess() {
        try {
            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
        } catch (ActivityNotFoundException | SecurityException e) {
            set(action, "จอนี้ไม่มีหน้าอนุญาตการแจ้งเตือน");
        }
    }

    private void searchCover() {
        refresh();
        boolean sample = current == null || current.artist == null;
        String t = sample ? "1-100" : current.title;
        String a = sample ? "Tattoo Colour" : current.artist;
        String song = songOf(current);
        coverStatus = WAITING;
        set(action, (sample ? "ไม่มีชื่อเพลงและศิลปินครบ จึงค้นด้วยเพลงตัวอย่าง: " : "กำลังค้น: ") + t + " / " + a);
        covers.search(t, a, r -> {
            coverStatus = (r.found ? "พบ" : "ไม่พบ") + (sample ? " (เพลงตัวอย่าง)" : "");
            foundCover = r.image;
            foundCoverSong = song;
            set(action, (sample ? "[เพลงตัวอย่าง] " : "") + r.message);
            if (!isDestroyed()) refresh();
        });
    }

    private void openStockBluetooth() {
        Intent i = getPackageManager().getLaunchIntentForPackage(VendorApp.PKG);
        if (i == null) set(action, "ไม่พบแอป Bluetooth เดิม (" + VendorApp.PKG + ")");
        else startActivity(i);
    }

    private void exportVendorApp() {
        set(action, "กำลังเก็บข้อมูล");
        Context app = getApplicationContext();
        new Thread(() -> {
            String result;
            try {
                result = "เก็บแล้ว:\n" + TextUtils.join("\n", VendorApp.export(app));
            } catch (IOException | RuntimeException e) {
                result = "เก็บไม่ได้: " + e.getMessage();
            }
            String message = result;
            handler.post(() -> set(action, message));
        }, "export").start();
    }

    // ---- Rendering ----

    private void renderChecks(Track t) {
        boolean granted = ProbeNotificationService.isGranted(this);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        line(sb, "1. สิทธิ์อ่านการแจ้งเตือน: ", granted
                ? (ProbeNotificationService.isConnected() ? PASS : "อนุญาตแล้ว รอระบบเชื่อม") : "ยังไม่อนุญาต");
        line(sb, "2. อ่านชื่อเพลง: ", t == null ? "ยังไม่ได้" : PASS + " (" + t.source + ")");
        if (t != null && !AppMatcher.matches(t.pkg, null)) {
            sb.append("    ข้อมูลไม่ได้มาจากแอป Bluetooth เทียบกับมือถือว่าตรงไหม\n");
        }
        for (int i = 0; i < 3; i++) {
            line(sb, (i == 0 ? "3. คุมเพลง " : "    ") + COMMAND_NAMES[i] + ": ", controlStatus[i]);
        }
        line(sb, "4. รูปปกจากมือถือ: ", t == null ? WAITING : t.art != null
                ? PASS + " " + t.art.getWidth() + "×" + t.art.getHeight() : t.artUri != null ? "มีแต่ลิงก์" : "ไม่มี");
        line(sb, "5. ค้นรูปปกจากเน็ต: ", coverStatus);
        sb.append("6. กลับไปหน้าหลักแล้วเพลงยังเล่นต่อไหม: ฟังด้วยหู");
        set(checks, sb);
    }

    private static void line(SpannableStringBuilder sb, String label, String value) {
        sb.append(label);
        int from = sb.length();
        sb.append(value);
        int color = value.startsWith(PASS) || value.startsWith("พบ") ? GOOD
                : value.startsWith("ไม่") || value.startsWith("ยังไม่ได้") && !value.equals(NOT_TRIED)
                || value.startsWith("ยังไม่อนุญาต") ? BAD : TEXT;
        sb.setSpan(new ForegroundColorSpan(color), from, sb.length(), 0);
        sb.append("\n");
    }

    private void renderSessions(List<MediaProbe.Reading> readings, List<Track> notes) {
        StringBuilder sb = new StringBuilder();
        if (media.sessionError != null) sb.append("MediaSession: ").append(media.sessionError).append("\n");
        else if (readings.isEmpty()) sb.append("MediaSession: ไม่มีตัวไหนทำงานอยู่\n");
        for (MediaProbe.Reading r : readings) describe(sb, r.track);
        for (Track n : notes) {
            sb.append("• notification: ").append(n.pkg).append("\n   ").append(n.title)
                    .append(" / ").append(Format.orNone(n.artist)).append("\n");
        }
        set(sessions, sb.toString().trim());
    }

    private static void describe(StringBuilder sb, Track t) {
        sb.append("• ").append(t.source).append(": ").append(t.pkg)
                .append("\n   เพลง ").append(Format.orNone(t.title))
                .append("\n   ศิลปิน ").append(Format.orNone(t.artist))
                .append("\n   อัลบั้ม ").append(Format.orNone(t.album))
                .append("\n   สถานะ ").append(Format.state(t.state))
                .append(", เวลา ").append(Format.time(t.positionMs)).append(" / ").append(Format.time(t.durationMs))
                .append(", รูปปก ").append(t.art != null ? "มี" : t.artUri != null ? "มีแต่ลิงก์" : "ไม่มี").append("\n");
    }

    private void renderEvents() {
        StringBuilder sb = new StringBuilder();
        for (BroadcastProbe.Event e : broadcasts.events) {
            sb.append(sb.length() == 0 ? "" : "\n").append(e.time).append("  ").append(e.text);
            if (e.count > 1) sb.append("  ×").append(e.count);
        }
        set(events, sb.length() == 0 ? "ยังไม่ได้รับ" : sb.toString());
    }

    /** Skips no-op updates so the screen stays still between changes. Colours always follow the text. */
    private static void set(TextView v, CharSequence s) {
        if (!TextUtils.equals(v.getText(), s)) v.setText(s);
    }

    // ---- Layout ----

    private int px(float designPx) {
        return Math.round(designPx * unit);
    }

    private View buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setBackgroundColor(BG);
        root.setPadding(px(20), px(14), px(20), px(14));
        root.addView(buildLeft(), new LinearLayout.LayoutParams(px(470), ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout list = column();
        list.setPadding(px(20), 0, 0, px(20));
        checks = section(list, "ผลทดสอบ");
        channel = section(list, "ช่องของจอ (TWUtil)");
        sessions = section(list, "เพลงที่ระบบเห็น");
        events = section(list, "broadcast ที่ได้รับ (ล่าสุดอยู่บน)");
        vendor = section(list, "ช่องทางของผู้ผลิตจอ");
        bluetooth = section(list, "Bluetooth ของจอ");
        apps = section(list, "แอป Bluetooth / TLink / ZLink");
        screen = section(list, "ข้อมูลจอ");
        ScrollView scroll = new ScrollView(this);
        scroll.setScrollbarFadingEnabled(false);
        scroll.addView(list);
        root.addView(scroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        return root;
    }

    private View buildLeft() {
        LinearLayout left = column();
        LinearLayout top = new LinearLayout(this);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(rounded(0xff1c2f36));
        art.setClipToOutline(true);
        top.addView(art, new LinearLayout.LayoutParams(px(120), px(120)));
        LinearLayout words = column();
        words.setPadding(px(16), 0, 0, 0);
        title = text(30, TEXT, 2);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        artist = text(20, DIM, 2);
        words.addView(title);
        words.addView(artist);
        top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        left.addView(top);

        times = text(20, TEXT, 1);
        source = text(18, DIM, 2);
        left.addView(times, spaced(8));
        left.addView(source, spaced(2));

        LinearLayout listen = row(left, 8, 60);
        button(listen, "ฟังทางที่ 1", true, v -> listen(TwModule.SHARED));
        button(listen, "ฟังทางที่ 2", true, v -> listen(TwModule.DIRECT));
        LinearLayout controls = row(left, 8, 60);
        for (int i = 0; i < 3; i++) {
            int command = i;
            button(controls, COMMAND_NAMES[i], true, v -> press(command));
        }
        LinearLayout second = row(left, 8, 52);
        button(second, "เปิดหน้า BT เดิม", false, v -> openStockBluetooth());
        button(second, "ค้นรูปปก", false, v -> searchCover());
        LinearLayout third = row(left, 8, 52);
        button(third, "เก็บข้อมูลจอ", false, v -> exportVendorApp());
        button(third, "อนุญาตแจ้งเตือน", false, v -> openNotificationAccess());

        action = text(17, ACCENT, 5);
        left.addView(action, spaced(8));
        return left;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row(LinearLayout parent, int gap, int height) {
        LinearLayout r = new LinearLayout(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(height));
        p.topMargin = px(gap);
        parent.addView(r, p);
        return r;
    }

    private TextView section(LinearLayout parent, String heading) {
        TextView h = text(20, ACCENT, 1);
        h.setText(heading);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        parent.addView(h, spaced(parent.getChildCount() == 0 ? 0 : 14));
        TextView body = text(20, TEXT, Integer.MAX_VALUE);
        parent.addView(body, spaced(2));
        return body;
    }

    private LinearLayout.LayoutParams spaced(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = px(top);
        return p;
    }

    private TextView text(int size, int color, int maxLines) {
        TextView v = new TextView(this);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        v.setTextColor(color);
        v.setMaxLines(maxLines);
        if (maxLines < Integer.MAX_VALUE) v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    private void button(LinearLayout row, String label, boolean primary, View.OnClickListener onClick) {
        TextView b = text(primary ? 24 : 20, primary ? BG : TEXT, 1);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.GRAY),
                rounded(primary ? ACCENT : CARD), null));
        b.setOnClickListener(onClick);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        if (row.getChildCount() > 0) p.leftMargin = px(10);
        row.addView(b, p);
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(px(12));
        return d;
    }
}
