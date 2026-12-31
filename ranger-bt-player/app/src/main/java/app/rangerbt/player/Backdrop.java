package app.rangerbt.player;

/** Turns a cover into the soft, dark colours behind it. Done once per cover, so nothing blurs on screen. */
final class Backdrop {
    static final int WIDTH = 64, HEIGHT = 34;
    /** Colour behind a song without a cover. */
    static final int PLAIN = 0xff1c1c1e;

    /** How far colours run into each other, as a part of the cover's side. */
    private static final float SPREAD = 0.13f;
    private static final float SATURATION = 1.3f;
    private static final float LIGHT_TOP = 0.58f, LIGHT_BOTTOM = 0.38f;
    /** Never brighter than this, so that white text stays readable on a white cover too. */
    private static final float MAX_LIGHT = 88;

    private Backdrop() {}

    /** Takes a square of side * side pixels, gives WIDTH * HEIGHT. */
    static int[] of(int[] pixels, int side) {
        float[][] across = weights(WIDTH, side), down = weights(HEIGHT, side);
        // First blur along each row, then down each column.
        float[][] rows = new float[side * WIDTH][3];
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < WIDTH; x++) {
                float[] sum = rows[y * WIDTH + x];
                for (int i = 0; i < side; i++) {
                    int p = pixels[y * side + i];
                    float w = across[x][i];
                    sum[0] += w * (p >> 16 & 255);
                    sum[1] += w * (p >> 8 & 255);
                    sum[2] += w * (p & 255);
                }
            }
        }
        int[] out = new int[WIDTH * HEIGHT];
        float[] c = new float[3];
        for (int y = 0; y < HEIGHT; y++) {
            float dim = LIGHT_TOP + (LIGHT_BOTTOM - LIGHT_TOP) * y / (HEIGHT - 1);
            for (int x = 0; x < WIDTH; x++) {
                for (int k = 0; k < 3; k++) {
                    c[k] = 0;
                    for (int i = 0; i < side; i++) c[k] += down[y][i] * rows[i * WIDTH + x][k];
                }
                float light = 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2];
                float scale = Math.min(dim, MAX_LIGHT / Math.max(1, light));
                int argb = 0xff;
                for (int k = 0; k < 3; k++) {
                    float v = (light + (c[k] - light) * SATURATION) * scale;
                    argb = argb << 8 | Math.max(0, Math.min(255, Math.round(v)));
                }
                out[y * WIDTH + x] = argb;
            }
        }
        return out;
    }

    /** For each output position, the share of every input pixel. */
    private static float[][] weights(int to, int from) {
        float[][] all = new float[to][from];
        for (int o = 0; o < to; o++) {
            float centre = (o + 0.5f) / to, sum = 0;
            for (int i = 0; i < from; i++) {
                float d = ((i + 0.5f) / from - centre) / SPREAD;
                sum += all[o][i] = (float) Math.exp(-d * d / 2);
            }
            for (int i = 0; i < from; i++) all[o][i] /= sum;
        }
        return all;
    }
}
