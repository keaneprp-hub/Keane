package app.rangerbt.player;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

/** The single screen: the song that plays, or an invitation to play one. */
public final class MainActivity extends Activity {
    private static final String STOCK_APP = "com.tw.bt";
    private static final int WHITE = 0xffffffff, PRESSED = 0xffc7c7cc, BLACK = 0xff111111, DIM = 0xb3ffffff, GLASS = 0x29ffffff, GLASS_PRESSED = 0x52ffffff;

    // Where things stand in the drawing. The cover is centred in the height; the rest follows it.
    private static final int EDGE = 56, COVER = 328;
    private static final int TEXT_X = EDGE + COVER + 48, TEXT_W = Stage.WIDTH - 40 - TEXT_X;
    /** The texts end here, measured from the cover's upper edge. */
    private static final int TEXT_H = 176;
    private static final int KEY_W = 144, KEY_H = 120, CONNECT_H = 96, PILL_H = 56, WIFI_W = 88;

    private PlayerApp app;
    private Typeface regular, medium;

    private ImageView backdrop, cover;
    private TextView source;
    private ImageView wifi;
    private View phone, previous, playPause, next, connect;
    private Marquee title, artist;
    private TextBlock waiting, help;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        app = (PlayerApp) getApplication();
        regular = getResources().getFont(R.font.plex_regular);
        medium = getResources().getFont(R.font.plex_medium);
        Stage stage = new Stage(this, this::place);
        build(stage.drawing);
        setContentView(stage);
    }

    @Override
    protected void onStart() {
        super.onStart();
        app.link.listen();
        app.screen = this::show;
        show();
        ListenService.start(this);
    }

    /** The Bluetooth channel is only borrowed while this screen is in front. */
    @Override
    protected void onStop() {
        app.screen = null;
        app.link.releaseBluetooth();
        super.onStop();
    }

    // ---- What is shown ----

    private void show() {
        Song s = app.song;
        Cover c = app.cover;
        boolean playing = s != null;
        for (View v : new View[]{title, artist, source, wifi, phone, previous, playPause, next}) visible(v, playing);
        for (View v : new View[]{waiting, help, connect}) visible(v, !playing);
        boolean online = app.wifi.isOn();
        wifi.setImageResource(online ? R.drawable.ic_wifi : R.drawable.ic_wifi_off);
        wifi.setColorFilter(online ? BLACK : WHITE);
        wifi.setBackground(online ? pill(PILL_H, WHITE, PRESSED) : pill(PILL_H, GLASS, GLASS_PRESSED));
        wifi.setContentDescription(getString(online ? R.string.wifi_on : R.string.wifi_off));
        backdrop.setImageBitmap(c == null ? null : c.backdrop);
        if (c != null) {
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(c.image);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER);
            cover.setImageResource(playing ? R.drawable.ic_note : R.drawable.ic_bluetooth);
        }
        if (!playing) {
            help.set(app.problem == null ? getString(R.string.waiting_help) : getString(R.string.no_link, app.problem));
            return;
        }
        boolean named = s.title != null;
        title.set(!named ? getString(R.string.unnamed) : c != null && c.fullTitle != null ? c.fullTitle
                : Song.isCut(s.title) ? s.title + "…" : s.title);
        String by = !named ? getString(R.string.unnamed_help) : Song.isCut(s.artist) ? s.artist + "…" : s.artist;
        artist.set(s.album == null ? by : by + " – " + s.album);
    }

    private static void visible(View v, boolean yes) {
        v.setVisibility(yes ? View.VISIBLE : View.INVISIBLE);
    }

    // ---- Buttons ----

    private void send(int command) {
        app.link.send(command, problem -> {
            if (problem != null) say(getString(R.string.not_sent, problem));
        });
    }

    private void openStockApp() {
        Intent i = getPackageManager().getLaunchIntentForPackage(STOCK_APP);
        if (i == null) say(getString(R.string.no_stock_app));
        else startActivity(i);
    }

    private void say(String s) {
        Toast.makeText(this, s, Toast.LENGTH_LONG).show();
    }

    // ---- Building ----

    private void build(FrameLayout f) {
        f.addView(backdrop = new ImageView(this));
        backdrop.setBackgroundColor(Backdrop.PLAIN);
        backdrop.setScaleType(ImageView.ScaleType.FIT_XY);

        f.addView(cover = new ImageView(this));
        GradientDrawable empty = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff48484c, 0xff2f2f33});
        empty.setCornerRadius(16);
        cover.setBackground(empty);
        cover.setClipToOutline(true);
        cover.setElevation(12);
        cover.setContentDescription(getString(R.string.cover));

        f.addView(source = label(R.string.source, 24, DIM, regular));
        source.setGravity(Gravity.CENTER);
        f.addView(wifi = new ImageView(this));
        wifi.setScaleType(ImageView.ScaleType.CENTER);
        wifi.setOnClickListener(v -> app.wifi.toggle());
        f.addView(phone = phoneButton());
        f.addView(title = new Marquee(this, TEXT_W, medium, WHITE, 1.29f, 60, 54));
        f.addView(artist = new Marquee(this, TEXT_W, regular, DIM, 1.5f, 32));
        f.addView(previous = key(R.drawable.ic_previous, R.string.previous, UnitLink.PREVIOUS));
        f.addView(playPause = key(R.drawable.ic_play_pause, R.string.play_pause, UnitLink.PLAY_PAUSE));
        f.addView(next = key(R.drawable.ic_next, R.string.next, UnitLink.NEXT));

        f.addView(waiting = new TextBlock(this, TEXT_W, medium, WHITE, 1.29f, 48));
        waiting.set(getString(R.string.waiting));
        f.addView(help = new TextBlock(this, TEXT_W, regular, DIM, 44 / 28f, 28));
        TextView button = label(R.string.connect, 32, BLACK, medium);
        button.setGravity(Gravity.CENTER);
        button.setBackground(pill(CONNECT_H, WHITE, PRESSED));
        button.setOnClickListener(v -> openStockApp());
        f.addView(connect = button);
    }

    private void place(int w, int h) {
        int x = (w - Stage.WIDTH) / 2, y = (h - COVER) / 2;
        Stage.at(backdrop, 0, 0, w, h);
        Stage.at(cover, x + EDGE, y, COVER, COVER);
        // Centred, because the unit's floating button sits in the corner.
        Stage.at(source, x + EDGE, y - 72, COVER, 48);
        phone.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        int phoneW = phone.getMeasuredWidth(), phoneX = x + Stage.WIDTH - 40 - phoneW;
        Stage.at(phone, phoneX, y - 76, phoneW, PILL_H);
        Stage.at(wifi, phoneX - 16 - WIFI_W, y - 76, WIFI_W, PILL_H);
        // Every text stands on the bottom of its box.
        Stage.at(title, x + TEXT_X, y, TEXT_W, TEXT_H - 52);
        Stage.at(artist, x + TEXT_X, y, TEXT_W, TEXT_H);
        Stage.at(waiting, x + TEXT_X, y, TEXT_W, 108);
        Stage.at(help, x + TEXT_X, y, TEXT_W, 200);
        int keyY = y + COVER - KEY_H, middle = x + TEXT_X + (TEXT_W - KEY_W) / 2, apart = (TEXT_W - KEY_W) / 2 - 24;
        Stage.at(previous, middle - apart, keyY, KEY_W, KEY_H);
        Stage.at(playPause, middle, keyY, KEY_W, KEY_H);
        Stage.at(next, middle + apart, keyY, KEY_W, KEY_H);
        Stage.at(connect, x + TEXT_X, y + COVER - CONNECT_H, TEXT_W, CONNECT_H);
    }

    private View key(int icon, int name, int command) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(getString(name));
        v.setBackground(pill(KEY_H, 0, GLASS));
        v.setOnClickListener(x -> send(command));
        return v;
    }

    private View phoneButton() {
        TextView b = label(R.string.phone, 22, WHITE, medium);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(20, 0, 24, 0);
        b.setCompoundDrawablePadding(12);
        Drawable icon = getDrawable(R.drawable.ic_phone);
        icon.setBounds(0, 0, 26, 26);
        b.setCompoundDrawables(icon, null, null, null);
        b.setBackground(pill(PILL_H, GLASS, GLASS_PRESSED));
        b.setOnClickListener(v -> openStockApp());
        return b;
    }

    private TextView label(int text, int size, int color, Typeface face) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        v.setTextColor(color);
        v.setTypeface(face);
        v.setIncludeFontPadding(false);
        return v;
    }

    /** A button's shape, fully round at the ends, in its resting and its pressed colour. */
    private static Drawable pill(int height, int color, int pressed) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, round(height, pressed));
        d.addState(new int[]{}, round(height, color));
        d.setExitFadeDuration(200);
        return d;
    }

    private static Drawable round(int height, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(height / 2f);
        return d;
    }
}
