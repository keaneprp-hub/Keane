package app.rangerbt.player;

/** Picks the colour of the light line from a cover. */
final class Accent {
    static final int DEFAULT = 0xff7fe3f0;
    private static final int BINS = 24;
    /** A cover needs this share of clearly coloured area, or it counts as grey. */
    private static final float MIN_COLOURED = 0.03f;

    private Accent() {}

    /** The strongest hue of the pixels, always bright enough to shine on the dark panel. */
    static int of(int[] pixels) {
        float[] weight = new float[BINS], hue = new float[BINS], saturation = new float[BINS];
        float total = 0;
        for (int p : pixels) {
            int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
            int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            if (max < 50 || max - min < max / 4) continue;
            float s = (max - min) / (float) max;
            float h = max == r ? (g - b) / (float) (max - min) : max == g ? 2 + (b - r) / (float) (max - min)
                    : 4 + (r - g) / (float) (max - min);
            h = (h + 6) % 6 / 6;
            int bin = Math.min(BINS - 1, (int) (h * BINS));
            float w = s * max / 255;
            weight[bin] += w;
            hue[bin] += h * w;
            saturation[bin] += s * w;
            total += w;
        }
        if (total < pixels.length * MIN_COLOURED) return DEFAULT;
        int best = 0;
        for (int i = 1; i < BINS; i++) if (weight[i] > weight[best]) best = i;
        float s = Math.max(0.35f, Math.min(0.6f, saturation[best] / weight[best]));
        return fromHueAndSaturation(hue[best] / weight[best], s);
    }

    /** Full brightness: the saturation cap keeps even blue readable. */
    private static int fromHueAndSaturation(float h, float s) {
        return 0xff000000 | channel(h + 1 / 3f, s) << 16 | channel(h, s) << 8 | channel(h - 1 / 3f, s);
    }

    private static int channel(float t, float s) {
        t = (t + 1) % 1;
        float c = t < 1 / 6f ? t * 6 : t < 1 / 2f ? 1 : t < 2 / 3f ? (2 / 3f - t) * 6 : 0;
        return Math.round(255 * (1 - s + s * c));
    }
}
