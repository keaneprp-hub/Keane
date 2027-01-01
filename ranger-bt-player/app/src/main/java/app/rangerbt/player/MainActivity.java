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
    private static final int WHITE = 0xffffffff, DIM = 0xb3ffffff, GLASS = 0x29ffffff;

    // Where things stand in the drawing. The cover is centred in the height; the rest follows it.
    private static final int EDGE = 56, COVER = 328;
    private static final int TEXT_X = EDGE + COVER + 56, TEXT_W = Stage.WIDTH - 40 - TEXT_X;
    /** The first button's middle is this far into the texts, so that its picture starts where they do. */
    private static final int KEY_X = 30, KEY_STEP = 230, KEY_W = 168, KEY_H = 144;
    private static final int CONNECT_W = 328, CONNECT_H = 88;

    private PlayerApp app;
    private Typeface regular, medium;

    private ImageView backdrop, cover;
    private View previous, playPause, next, connect;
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
        for (View v : new View[]{title, artist, previous, playPause, next}) visible(v, playing);
        for (View v : new View[]{waiting, help, connect}) visible(v, !playing);
        backdrop.setImageBitmap(c == null ? null : c.backdrop);
        if (c != null) {
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(c.image);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER);
            // A song with a name gets its picture in a moment, so an icon would only flash up.
            cover.setImageResource(!playing ? R.drawable.ic_arrow : s.title == null ? R.drawable.ic_note : 0);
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
        // What is seen while there is no cover.
        backdrop.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xff32302e, 0xff1a1918}));
        backdrop.setScaleType(ImageView.ScaleType.FIT_XY);

        f.addView(cover = new ImageView(this));
        GradientDrawable empty = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff45423f, 0xff2f2d2b});
        empty.setCornerRadius(14);
        cover.setBackground(empty);
        cover.setClipToOutline(true);
        cover.setElevation(24);
        cover.setContentDescription(getString(R.string.cover));

        f.addView(title = new Marquee(this, TEXT_W, medium, WHITE, 1.29f, 60, 54));
        f.addView(artist = new Marquee(this, TEXT_W, regular, DIM, 1.5f, 32));
        f.addView(previous = key(R.drawable.ic_previous, R.string.previous, UnitLink.PREVIOUS));
        f.addView(playPause = key(R.drawable.ic_play_pause, R.string.play_pause, UnitLink.PLAY_PAUSE));
        f.addView(next = key(R.drawable.ic_next, R.string.next, UnitLink.NEXT));

        f.addView(waiting = new TextBlock(this, TEXT_W, medium, WHITE, 1.29f, 52));
        waiting.set(getString(R.string.waiting));
        f.addView(help = new TextBlock(this, TEXT_W, regular, DIM, 44 / 28f, 28));
        TextView button = label(R.string.connect, 30, 0xff111111, medium);
        button.setGravity(Gravity.CENTER);
        button.setBackground(pill(CONNECT_H, WHITE, 0xffc7c7cc));
        button.setOnClickListener(v -> openStockApp());
        f.addView(connect = button);
    }

    private void place(int w, int h) {
        int x = (w - Stage.WIDTH) / 2, y = (h - COVER) / 2;
        Stage.at(backdrop, 0, 0, w, h);
        Stage.at(cover, x + EDGE, y, COVER, COVER);
        // Every text stands on the bottom of its box.
        Stage.at(title, x + TEXT_X, y, TEXT_W, 95);
        Stage.at(artist, x + TEXT_X, y, TEXT_W, 146);
        Stage.at(waiting, x + TEXT_X, y, TEXT_W, 90);
        Stage.at(help, x + TEXT_X, y, TEXT_W, 184);
        int keyX = x + TEXT_X + KEY_X - KEY_W / 2, keyY = y + 262 - KEY_H / 2;
        Stage.at(previous, keyX, keyY, KEY_W, KEY_H);
        Stage.at(playPause, keyX + KEY_STEP, keyY, KEY_W, KEY_H);
        Stage.at(next, keyX + 2 * KEY_STEP, keyY, KEY_W, KEY_H);
        Stage.at(connect, x + TEXT_X, y + COVER - CONNECT_H, CONNECT_W, CONNECT_H);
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
