package app.rangerbt.player;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** The single screen: the song that plays, or an invitation to play one. */
public final class MainActivity extends Activity {
    private static final String STOCK_APP = "com.tw.bt";
    private static final int TEXT = 0xfff1f2f3, DIM = 0xffa9acb1;
    private static final int KEY = 0xff1b1c1f, KEY_MIDDLE = 0xff26282b, KEY_PRESSED = 0xff34373b;
    private static final int HAIRLINE = 0x14f1f2f3, HIGHLIGHT = 0x24ffffff;

    // Where things stand in the drawing.
    private static final int LINE_Y = 392, COVER = 328, COVER_X = 40, COVER_Y = 32;
    private static final int TEXT_X = COVER_X + COVER + 48, TEXT_W = Stage.WIDTH - 40 - TEXT_X;
    private static final int BOTTOM = COVER_Y + COVER;
    private static final int KEYS_W = 464, KEYS_H = 96;

    private PlayerApp app;
    private Typeface regular, medium;

    private View upper, lower, edge;
    private LightLine line;
    private ImageView cover;
    private TextView source;
    private View phone, keys, connect;
    private TextBlock title, artist, album, waiting, help, hint;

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
        for (View v : new View[]{title, artist, album, source, phone, keys}) visible(v, playing);
        for (View v : new View[]{waiting, help, hint, connect}) visible(v, !playing);
        line.set(c == null ? Accent.DEFAULT : c.accent, !playing);
        if (c != null) {
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(c.image);
        } else {
            cover.setScaleType(ImageView.ScaleType.CENTER);
            cover.setImageResource(playing ? R.drawable.ic_note : R.drawable.ic_bluetooth);
        }
        if (!playing) {
            hint.set(app.problem == null ? getString(R.string.waiting_already)
                    : getString(R.string.no_link, app.problem));
            return;
        }
        boolean named = s.title != null;
        title.set(!named ? getString(R.string.unnamed) : c != null && c.fullTitle != null ? c.fullTitle
                : Song.isCut(s.title) ? s.title + "…" : s.title);
        artist.set(!named ? getString(R.string.unnamed_help) : Song.isCut(s.artist) ? s.artist + "…" : s.artist);
        album.set(s.album == null ? "" : s.album);
        stackTexts();
    }

    private static void visible(View v, boolean yes) {
        v.setVisibility(yes ? View.VISIBLE : View.INVISIBLE);
    }

    /** The texts stand on the cover's lower edge, each on top of the next. */
    private void stackTexts() {
        artist.setTranslationY(-album.contentHeight());
        title.setTranslationY(-album.contentHeight() - artist.contentHeight() - 8);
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
        f.addView(upper = panel(0xff191a1c, 0xff121314));
        f.addView(lower = panel(0xff0f1011, 0xff0a0b0c));
        f.addView(edge = new View(this));
        edge.setBackgroundColor(0x2effffff);

        f.addView(cover = new ImageView(this));
        GradientDrawable empty = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xff1d1e21, 0xff26282b});
        empty.setCornerRadius(12);
        cover.setBackground(empty);
        cover.setForeground(outline(12));
        cover.setClipToOutline(true);
        cover.setContentDescription(getString(R.string.cover));
        f.addView(line = new LightLine(this));

        f.addView(source = label(R.string.source, 24, DIM, regular));
        source.setGravity(Gravity.CENTER_VERTICAL);
        f.addView(phone = phoneButton());
        f.addView(title = new TextBlock(this, TEXT_W, regular, TEXT, 1.25f, 2, 96, 88, 80, 72, 64, 56));
        f.addView(artist = new TextBlock(this, TEXT_W, regular, TEXT, 4 / 3f, 1, 36));
        f.addView(album = new TextBlock(this, TEXT_W, regular, DIM, 1.5f, 1, 24));
        f.addView(keys = keys());

        f.addView(waiting = new TextBlock(this, TEXT_W, regular, TEXT, 1.375f, 1, 64));
        f.addView(help = new TextBlock(this, TEXT_W, regular, DIM, 44 / 28f, 2, 28));
        f.addView(hint = new TextBlock(this, TEXT_W, regular, DIM, 1.5f, 2, 24));
        waiting.set(getString(R.string.waiting));
        help.set(getString(R.string.waiting_help));
        TextView button = label(R.string.connect, 32, TEXT, medium);
        button.setGravity(Gravity.CENTER);
        button.setBackground(key(KEY_MIDDLE));
        shape(button, 20);
        button.setOnClickListener(v -> openStockApp());
        f.addView(connect = button);
    }

    private void place(int w, int h) {
        int x = (w - Stage.WIDTH) / 2;
        int keysY = LINE_Y + (h - LINE_Y - KEYS_H) / 2;
        Stage.at(upper, 0, 0, w, LINE_Y);
        Stage.at(lower, 0, LINE_Y, w, h - LINE_Y);
        Stage.at(edge, 0, LINE_Y - 1, w, 1);
        Stage.at(line, 0, LINE_Y - LightLine.ABOVE, w, LightLine.ABOVE + LightLine.LINE + LightLine.BELOW);
        Stage.at(cover, x + COVER_X, COVER_Y, COVER, COVER);
        Stage.at(source, x + TEXT_X, COVER_Y, 240, 48);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, 48, Gravity.END);
        p.topMargin = COVER_Y;
        p.rightMargin = x + 40;
        phone.setLayoutParams(p);
        for (View v : new View[]{title, artist, album}) Stage.at(v, x + TEXT_X, COVER_Y + 48, TEXT_W, BOTTOM - COVER_Y - 48);
        Stage.at(hint, x + TEXT_X, COVER_Y, TEXT_W, BOTTOM - COVER_Y);
        Stage.at(help, x + TEXT_X, COVER_Y, TEXT_W, 236);
        Stage.at(waiting, x + TEXT_X, COVER_Y, TEXT_W, 140);
        for (View v : new View[]{keys, connect}) Stage.at(v, (w - KEYS_W) / 2, keysY, KEYS_W, KEYS_H);
    }

    private View keys() {
        LinearLayout bank = new LinearLayout(this);
        bank.setBackgroundColor(HAIRLINE);
        addKey(bank, R.drawable.ic_previous, R.string.previous, 144, KEY, UnitLink.PREVIOUS);
        addKey(bank, R.drawable.ic_play_pause, R.string.play_pause, 174, KEY_MIDDLE, UnitLink.PLAY_PAUSE);
        addKey(bank, R.drawable.ic_next, R.string.next, 144, KEY, UnitLink.NEXT);
        shape(bank, 20);
        return bank;
    }

    private void addKey(LinearLayout bank, int icon, int name, int width, int color, int command) {
        ImageView v = new ImageView(this);
        v.setImageResource(icon);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(getString(name));
        v.setBackground(key(color));
        v.setOnClickListener(x -> send(command));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, KEYS_H);
        // The gap shows the bank behind it: the thin line between two keys.
        if (bank.getChildCount() > 0) p.leftMargin = 1;
        bank.addView(v, p);
    }

    private View phoneButton() {
        TextView b = label(R.string.phone, 20, TEXT, regular);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setPadding(20, 0, 20, 0);
        b.setCompoundDrawablePadding(12);
        Drawable icon = getDrawable(R.drawable.ic_phone);
        icon.setBounds(0, 0, 24, 24);
        b.setCompoundDrawables(icon, null, null, null);
        b.setBackground(key(0xff212326));
        shape(b, 12);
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

    private View panel(int top, int bottom) {
        View v = new View(this);
        v.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom}));
        return v;
    }

    private static Drawable key(int color) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(KEY_PRESSED));
        d.addState(new int[]{}, new ColorDrawable(color));
        d.setExitFadeDuration(160);
        return d;
    }

    /** Rounds a button and gives it the thin edge that catches light at the top. */
    private static void shape(View v, int radius) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline o) {
                o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
            }
        });
        v.setClipToOutline(true);
        GradientDrawable light = new GradientDrawable();
        light.setColor(HIGHLIGHT);
        LayerDrawable both = new LayerDrawable(new Drawable[]{light, outline(radius)});
        both.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL);
        both.setLayerHeight(0, 1);
        v.setForeground(both);
    }

    private static Drawable outline(int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.TRANSPARENT);
        d.setStroke(1, HAIRLINE);
        d.setCornerRadius(radius);
        return d;
    }
}
