package app.rangerbt.player;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;
import android.view.animation.LinearInterpolator;

/**
 * One line of text, centred at the bottom of the view. It steps down through the sizes until it fits
 * the width. A text that never fits runs past instead, and fades at the edges. Before every round it
 * stands still, so that its beginning can be read at a glance.
 */
final class Marquee extends View {
    /** Design pixels a second. */
    private static final int SPEED = 60;
    private static final int REST_MS = 3000;
    /** Between the end of the text and its beginning coming back. */
    private static final int GAP = 96;
    private static final int FADE = 40;

    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint();
    private final int width;
    private final int[] sizes;
    private final float lineHeight;
    private String text = "";
    /** The way to go for one round, or 0 for a text that fits. */
    private float round;
    private float offset;
    private boolean seen;
    private ValueAnimator run;

    /** Sizes go from large to small. */
    Marquee(Context c, int width, Typeface face, int color, float lineHeight, int... sizes) {
        super(c);
        this.width = width;
        this.sizes = sizes;
        this.lineHeight = lineHeight;
        paint.setTypeface(face);
        paint.setColor(color);
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        fade.setShader(new LinearGradient(0, 0, FADE, 0, 0xff000000, 0, Shader.TileMode.CLAMP));
    }

    void set(String s) {
        if (s.equals(text)) return;
        text = s;
        setContentDescription(s);
        float length = 0;
        for (int size : sizes) {
            paint.setTextSize(size);
            length = paint.measureText(s);
            if (length <= width) break;
        }
        round = length <= width ? 0 : length + GAP;
        restart();
        invalidate();
    }

    /** Also told when the whole screen is left, so nothing runs unseen. */
    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        seen = visible;
        restart();
    }

    private void restart() {
        if (run != null) run.cancel();
        run = null;
        offset = 0;
        if (round == 0 || !seen || !ValueAnimator.areAnimatorsEnabled()) return;
        float rest = REST_MS / 1000f * SPEED;
        run = ValueAnimator.ofFloat(-rest, round);
        run.setDuration((long) ((rest + round) / SPEED * 1000));
        run.setInterpolator(new LinearInterpolator());
        run.setRepeatCount(ValueAnimator.INFINITE);
        run.addUpdateListener(a -> {
            float now = Math.max(0, (float) a.getAnimatedValue());
            if (now == offset) return;
            offset = now;
            invalidate();
        });
        run.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float step = paint.getTextSize() * lineHeight, height = getHeight();
        float y = height - (step + paint.ascent() + paint.descent()) / 2;
        if (round == 0) {
            canvas.drawText(text, (width - paint.measureText(text)) / 2, y, paint);
            return;
        }
        // On a layer of its own, so that the fade takes away only the text. Marks may reach past the line.
        float top = height - step * 1.2f, bottom = height + step * 0.2f;
        int layer = canvas.saveLayer(0, top, width, bottom, null);
        canvas.drawText(text, -offset, y, paint);
        canvas.drawText(text, round - offset, y, paint);
        // Nothing is hidden on the left while the text rests.
        float left = Math.min(FADE, Math.min(offset, round - offset));
        canvas.translate(left - FADE, 0);
        canvas.drawRect(FADE - left, top, FADE, bottom, fade);
        canvas.translate(FADE - left + width, 0);
        canvas.scale(-1, 1);
        canvas.drawRect(0, top, FADE, bottom, fade);
        canvas.restoreToCount(layer);
    }
}
