package app.rangerbt.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.view.View;

/** The strip of light across the panel. The unit sends no song time, so it never shows progress. */
final class LightLine extends View {
    static final int ABOVE = 40, LINE = 6, BELOW = 96;
    /** Width of the lit part while waiting for a song. */
    private static final int WAITING_WIDTH = 464;

    private final Paint paint = new Paint();
    private final Paint mask = new Paint();
    private int accent = Accent.DEFAULT;
    private boolean waiting = true;

    LightLine(Context c) {
        super(c);
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    void set(int accent, boolean waiting) {
        if (this.accent == accent && this.waiting == waiting) return;
        this.accent = accent;
        this.waiting = waiting;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth(), end = ABOVE + LINE;
        paint.setColor(0xff2b2d30);
        canvas.drawRect(0, ABOVE, w, end, paint);
        float left = waiting ? (w - WAITING_WIDTH) / 2f : 0, right = w - left;
        if (waiting) canvas.saveLayer(left, 0, right, end + BELOW, null);
        else shade(canvas, left, right, 0, ABOVE, 0, 0x1f);
        paint.setColor(accent);
        canvas.drawRect(left, ABOVE, right, end, paint);
        shade(canvas, left, right, end, end + BELOW, 0x33, 0);
        if (waiting) {
            mask.setShader(new LinearGradient(left, 0, right, 0, new int[]{0, 0xff000000, 0xff000000, 0},
                    new float[]{0, 0.36f, 0.64f, 1}, Shader.TileMode.CLAMP));
            canvas.drawRect(left, 0, right, end + BELOW, mask);
            canvas.restore();
        }
    }

    private void shade(Canvas canvas, float left, float right, float top, float bottom, int from, int to) {
        paint.setShader(new LinearGradient(0, top, 0, bottom, tint(from), tint(to), Shader.TileMode.CLAMP));
        canvas.drawRect(left, top, right, bottom, paint);
        paint.setShader(null);
    }

    private int tint(int alpha) {
        return accent & 0xffffff | alpha << 24;
    }
}
