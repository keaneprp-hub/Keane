package app.rangerbt.player;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

/**
 * One or two lines that always stay inside their width, centred at the bottom of the view.
 * Thai marks may reach past a line, which is why this is not a TextView: that would cut them off.
 */
final class TextBlock extends View {
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final int width;
    private final float lineHeight;
    private String text = "";
    private String[] lines = {};

    TextBlock(Context c, int width, Typeface face, int color, float lineHeight, int size) {
        super(c);
        this.width = width;
        this.lineHeight = lineHeight;
        paint.setTypeface(face);
        paint.setColor(color);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
    }

    void set(String s) {
        if (s.equals(text)) return;
        text = s;
        setContentDescription(s);
        StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), paint, width)
                .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE).build();
        int first = l.getLineEnd(0);
        String rest = s.substring(first).trim();
        lines = rest.isEmpty() ? new String[]{s} : new String[]{s.substring(0, first).trim(),
                TextUtils.ellipsize(rest, paint, width, TextUtils.TruncateAt.END).toString()};
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float step = paint.getTextSize() * lineHeight;
        float ascent = -paint.ascent(), descent = paint.descent();
        for (int i = 0; i < lines.length; i++) {
            float top = getHeight() - step * (lines.length - i);
            canvas.drawText(lines[i], width / 2f, top + (step - ascent - descent) / 2 + ascent, paint);
        }
    }
}
