package app.rangerbt.player;

import android.graphics.Bitmap;

/** A cover with what was learned together with it. */
final class Cover {
    final Bitmap image;
    /** Small and soft, to be stretched over the whole screen. */
    final Bitmap backdrop;
    /** The whole title, when the unit had cut it. Otherwise null. */
    final String fullTitle;

    Cover(Bitmap image, Bitmap backdrop, String fullTitle) {
        this.image = image;
        this.backdrop = backdrop;
        this.fullTitle = fullTitle;
    }
}
