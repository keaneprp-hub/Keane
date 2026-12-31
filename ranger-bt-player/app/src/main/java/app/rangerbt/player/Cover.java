package app.rangerbt.player;

import android.graphics.Bitmap;

/** A cover with what was learned together with it. */
final class Cover {
    final Bitmap image;
    final int accent;
    /** The whole title, when the unit had cut it. Otherwise null. */
    final String fullTitle;

    Cover(Bitmap image, int accent, String fullTitle) {
        this.image = image;
        this.accent = accent;
        this.fullTitle = fullTitle;
    }
}
