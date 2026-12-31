package app.rangerbt.player;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Holds the screen as it was drawn: 1024 wide and about 544 high, in the design's own pixels. On this
 * unit one design pixel is one real pixel. Anywhere else the whole drawing is scaled to fit.
 */
final class Stage extends FrameLayout {
    static final int WIDTH = 1024;
    /** The lowest height that still holds everything, for a system bar that is taller than drawn. */
    private static final int MIN_HEIGHT = 528;

    interface Placer {
        /** Puts everything in place for a drawing of this size, in design pixels. */
        void place(int width, int height);
    }

    final FrameLayout drawing;
    private final Placer placer;

    Stage(Context c, Placer placer) {
        super(c);
        this.placer = placer;
        drawing = new FrameLayout(c);
        drawing.setClipChildren(false);
        drawing.setPivotX(0);
        drawing.setPivotY(0);
        addView(drawing);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec), h = MeasureSpec.getSize(heightSpec);
        float scale = Math.min(w / (float) WIDTH, h / (float) MIN_HEIGHT);
        LayoutParams p = (LayoutParams) drawing.getLayoutParams();
        int width = Math.round(w / scale), height = Math.round(h / scale);
        if (p.width != width || p.height != height) {
            p.width = width;
            p.height = height;
            drawing.setScaleX(scale);
            drawing.setScaleY(scale);
            placer.place(width, height);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    static void at(View v, int x, int y, int w, int h) {
        LayoutParams p = new LayoutParams(w, h);
        p.leftMargin = x;
        p.topMargin = y;
        v.setLayoutParams(p);
    }
}
