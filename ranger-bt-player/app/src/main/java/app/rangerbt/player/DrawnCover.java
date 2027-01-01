package app.rangerbt.player;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * The picture of a song that has no cover: plain shapes, without any text. The artist gives the colours
 * and the song the shapes, so a song always looks the same.
 */
final class DrawnCover {
    /** Background, shapes, accent. */
    private static final int[][] COLORS = {
            {0xff1f3a5f, 0xffe8dcc4, 0xffd9572b}, {0xff5b2333, 0xfff2d0a4, 0xffe07a5f},
            {0xff20443c, 0xffe9e3c9, 0xffdd9f3b}, {0xff33303f, 0xffd8d3e0, 0xffc75c5c},
            {0xff8a3b1e, 0xfff3e3cc, 0xff26404f}, {0xff2c2f33, 0xffdfe3dc, 0xff6f9a8d},
            {0xffb98a2f, 0xff2a2620, 0xfff4ead2}, {0xff3d5a80, 0xfff0ede2, 0xffee8a5d},
            {0xff0f5257, 0xfff4e8d0, 0xfff26b5b}, {0xff4a3f6b, 0xffefe6dd, 0xffe8a33d},
            {0xffc8553d, 0xfff6e7cb, 0xff2b3a42}, {0xffd8c9a7, 0xff2f3e46, 0xffb5432e},
    };
    static final int SIDE = 3, CELLS = SIDE * SIDE, MAX_BLANK = 3;
    /** Whole pixels, so that no line shows where two shapes meet. */
    private static final int CELL = 110;
    static final int BLANK = 0;
    private static final int QUARTER = 1, HALF = 2, DISC = 3, DOT = 4, CORNER = 5, KINDS = 6;

    /** Index into COLORS. */
    final int colors;
    /** For each cell what is in it, how often it is turned by 90 degrees, and whether it has the accent. */
    final int[] kind = new int[CELLS], turns = new int[CELLS];
    final boolean[] accent = new boolean[CELLS];

    DrawnCover(Song song) {
        byte[] a = Covers.hash(name(song.artist)), s = Covers.hash(name(song.title) + "\n" + name(song.artist));
        colors = (a[0] & 255) % COLORS.length;
        int blank = 0, accents = 0;
        for (int i = 0; i < CELLS; i++) {
            int shape = s[i] & 255, color = s[i + CELLS] & 255;
            kind[i] = shape % KINDS;
            if (kind[i] == BLANK && ++blank > MAX_BLANK) kind[i] = QUARTER;
            turns[i] = color % 4;
            accent[i] = kind[i] != BLANK && color / 4 % 3 == 0;
            if (accent[i]) accents++;
        }
        for (int i = 0; accents == 0; i++) {
            if (kind[i] != BLANK) {
                accent[i] = true;
                accents++;
            }
        }
    }

    /** As for a real cover, small differences in spelling do not count. */
    private static String name(String s) {
        String key = CoverMatcher.key(s);
        return key.isEmpty() ? String.valueOf(s) : key;
    }

    Bitmap draw() {
        int[] c = COLORS[colors];
        Bitmap b = Bitmap.createBitmap(SIDE * CELL, SIDE * CELL, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(c[0]);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < CELLS; i++) {
            if (kind[i] == BLANK) continue;
            paint.setColor(accent[i] ? c[2] : c[1]);
            canvas.save();
            canvas.translate(i % SIDE * CELL, i / SIDE * CELL);
            canvas.rotate(turns[i] * 90, CELL / 2f, CELL / 2f);
            canvas.drawPath(shape(kind[i]), paint);
            canvas.restore();
        }
        return b;
    }

    private static Path shape(int kind) {
        float u = CELL, half = u / 2;
        Path p = new Path();
        switch (kind) {
            case QUARTER:
                p.arcTo(-u, -u, u, u, 0, 90, false);
                p.lineTo(0, 0);
                break;
            case HALF:
                p.addArc(0, -half, u, half, 0, 180);
                break;
            case DISC:
                p.addCircle(half, half, half, Path.Direction.CW);
                break;
            case DOT:
                p.addCircle(half, half, half / 2, Path.Direction.CW);
                break;
            case CORNER:
                p.lineTo(u, 0);
                p.lineTo(0, u);
                break;
            default:
                throw new IllegalArgumentException("shape " + kind);
        }
        p.close();
        return p;
    }
}
