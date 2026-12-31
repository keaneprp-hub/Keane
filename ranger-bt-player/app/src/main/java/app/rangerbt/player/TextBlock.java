package app.rangerbt.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * One text that always stays inside its width: it steps down through the sizes until it fits on one
 * line, then takes a second line, then ends in "…". Lines stack up from the bottom of the view.
 * Thai marks may reach past a line, which is why this is not a TextView: that would cut them off.
 */
final class TextBlock extends View {
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final int width;
    private final int[] sizes;
    private final int maxLines;
    private final float lineHeight;
    private String text = "";
    private String[] lines = {};

    /**
     * The width is fixed here, so that contentHeight() is right as soon as a text is set.
     * Sizes go from large to small. The second line is only used at the smallest one.
     */
    TextBlock(Context c, int width, Typeface face, int color, float lineHeight, int maxLines, int... sizes) {
        super(c);
        this.width = width;
        paint.setTypeface(face);
        paint.setColor(color);
        this.lineHeight = lineHeight;
        this.maxLines = maxLines;
        this.sizes = sizes;
    }

    void set(String s) {
        if (s.equals(text)) return;
        text = s;
        setContentDescription(s);
        fit();
        invalidate();
    }

    private void fit() {
        lines = new String[0];
        if (text.isEmpty()) return;
        for (int size : sizes) {
            paint.setTextSize(size);
            if (paint.measureText(text) <= width) {
                lines = new String[]{text};
                return;
            }
        }
        if (maxLines == 1) {
            lines = new String[]{cut(text)};
            return;
        }
        StaticLayout l = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build();
        int first = l.getLineEnd(0);
        lines = new String[]{text.substring(0, first).trim(), cut(text.substring(first).trim())};
    }

    private String cut(String s) {
        return TextUtils.ellipsize(s, paint, width, TextUtils.TruncateAt.END).toString();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float step = paint.getTextSize() * lineHeight;
        float ascent = -paint.ascent(), descent = paint.descent();
        for (int i = 0; i < lines.length; i++) {
            float top = getHeight() - step * (lines.length - i);
            canvas.drawText(lines[i], 0, top + (step - ascent - descent) / 2 + ascent, paint);
        }
    }

    /** Height of what is drawn, so that another text can stand on top of it. */
    float contentHeight() {
        return lines.length * paint.getTextSize() * lineHeight;
    }
}
