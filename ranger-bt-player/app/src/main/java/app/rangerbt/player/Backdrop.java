package app.rangerbt.player;

/**
 * Turns a cover into the soft, dark colours behind it. Done once per cover, so nothing blurs on screen.
 * The colours are worked out in OKLab, where equal steps look equal: L is the lightness, a and b the
 * colour, and the distance from grey is how strong the colour is.
 */
final class Backdrop {
    static final int WIDTH = 64, HEIGHT = 34;

    /** How far colours run into each other, as a part of the cover's side. */
    private static final float SPREAD = 0.17f;
    /** The middle lightness, and how much of the cover's light and dark is left. */
    private static final float LIGHT = 0.335f, CONTRAST = 0.3f;
    /** The upper end keeps white text readable on a white cover too. */
    private static final float MIN_LIGHT = 0.2f, MAX_LIGHT = 0.43f;
    private static final float STRENGTH = 0.8f, MAX_STRENGTH = 0.082f;
    /** Below this a cover counts as black and white. */
    private static final float GREY = 0.02f;
    /** How far a hue may be from the main one, as a slope. Far hues would mix to one the cover does not have. */
    private static final float ASIDE = 0.3f;
    private static final int HUES = 24;

    private Backdrop() {}

    /** Takes a square of side * side pixels, gives WIDTH * HEIGHT. */
    static int[] of(int[] pixels, int side) {
        // Lightness, then a, b and strength, each times its weight, then the weight: strong colours count more.
        float[][] in = new float[pixels.length][];
        float meanLight = 0, meanStrength = 0;
        for (int i = 0; i < pixels.length; i++) {
            float[] c = lab(pixels[i]);
            float strength = length(c[1], c[2]), weight = GREY + strength;
            in[i] = new float[]{c[0], c[1] * weight, c[2] * weight, strength * weight, weight};
            meanLight += c[0] / pixels.length;
            meanStrength += strength / pixels.length;
        }
        float[] main = meanStrength < GREY ? null : mainHue(pixels);
        float[][] soft = blur(in, side);

        int[] out = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            float down = (y + 0.5f) / HEIGHT;
            for (int x = 0; x < WIDTH; x++) {
                float right = (x + 0.5f) / WIDTH;
                float[] s = soft[y * WIDTH + x];
                float a = s[1] / s[4], b = s[2] / s[4], strength = s[3] / s[4];
                float light = between(MIN_LIGHT, LIGHT + CONTRAST * (s[0] - meanLight), MAX_LIGHT)
                        * (1.06f - 0.3f * down) * (1.03f - 0.1f * right);
                float goal = 0.4f * GREY;
                if (main != null) {
                    float along = Math.max(0.35f * strength, a * main[0] + b * main[1]);
                    float aside = between(-ASIDE * along, b * main[0] - a * main[1], ASIDE * along);
                    a = along * main[0] - aside * main[1];
                    b = along * main[1] + aside * main[0];
                    goal = MAX_STRENGTH * Math.min(1, 0.35f + 20 * meanStrength) * (1 - 0.45f * mud(a, b));
                }
                // As strong as the colours were before they ran into each other, and weaker where it is dark.
                float scale = Math.min(goal, strength * STRENGTH) * Math.min(1, light / 0.3f)
                        / Math.max(1e-6f, length(a, b));
                out[y * WIDTH + x] = rgb(light, a * scale, b * scale);
            }
        }
        return out;
    }

    /** 1 for a yellowish green, which turns to mud when dark, down to 0 for colours far from it. */
    private static float mud(float a, float b) {
        double degrees = (Math.toDegrees(Math.atan2(b, a)) + 360) % 360;
        return (float) Math.max(0, 1 - Math.abs(degrees - 112) / 45);
    }

    /** The direction of the hue that has most of the picture, counted by strength. Null if there is none. */
    static float[] mainHue(int[] pixels) {
        float[][] sum = new float[HUES][3];
        for (int p : pixels) {
            float[] c = lab(p);
            float strength = length(c[1], c[2]);
            if (strength < 0.025f || c[0] < 0.12f) continue;
            double turn = Math.atan2(c[2], c[1]) / (2 * Math.PI);
            float[] s = sum[(int) ((turn + 1) % 1 * HUES) % HUES];
            s[0] += strength;
            s[1] += c[1];
            s[2] += c[2];
        }
        float most = 0, a = 0, b = 0;
        for (int i = 0; i < HUES; i++) {
            float[] before = sum[(i + HUES - 1) % HUES], here = sum[i], after = sum[(i + 1) % HUES];
            float score = here[0] + 0.6f * (before[0] + after[0]);
            if (score <= most) continue;
            most = score;
            a = before[1] + here[1] + after[1];
            b = before[2] + here[2] + after[2];
        }
        float n = length(a, b);
        return n == 0 ? null : new float[]{a / n, b / n};
    }

    /** First along each row, then down each column. */
    private static float[][] blur(float[][] in, int side) {
        int n = in[0].length;
        float[][] across = weights(WIDTH, side), down = weights(HEIGHT, side);
        float[][] rows = new float[side * WIDTH][n], out = new float[HEIGHT * WIDTH][n];
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < WIDTH; x++) {
                for (int i = 0; i < side; i++) add(rows[y * WIDTH + x], in[y * side + i], across[x][i]);
            }
        }
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                for (int i = 0; i < side; i++) add(out[y * WIDTH + x], rows[i * WIDTH + x], down[y][i]);
            }
        }
        return out;
    }

    private static void add(float[] to, float[] what, float weight) {
        for (int k = 0; k < to.length; k++) to[k] += weight * what[k];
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

    private static float between(float low, float v, float high) {
        return Math.max(low, Math.min(high, v));
    }

    private static float length(float a, float b) {
        return (float) Math.sqrt(a * a + b * b);
    }

    static float[] lab(int argb) {
        float r = linear(argb >> 16 & 255), g = linear(argb >> 8 & 255), b = linear(argb & 255);
        float l = (float) Math.cbrt(0.41222147f * r + 0.53633254f * g + 0.05144599f * b);
        float m = (float) Math.cbrt(0.21190350f * r + 0.68069955f * g + 0.10739696f * b);
        float s = (float) Math.cbrt(0.08830246f * r + 0.28171884f * g + 0.62997870f * b);
        return new float[]{0.21045426f * l + 0.79361779f * m - 0.00407205f * s,
                1.97799850f * l - 2.42859221f * m + 0.45059371f * s,
                0.02590404f * l + 0.78277177f * m - 0.80867577f * s};
    }

    private static int rgb(float light, float a, float b) {
        float l = cube(light + 0.39633778f * a + 0.21580376f * b);
        float m = cube(light - 0.10556135f * a - 0.06385417f * b);
        float s = cube(light - 0.08948418f * a - 1.29148555f * b);
        return 0xff << 24 | step(4.07674166f * l - 3.30771159f * m + 0.23096993f * s) << 16
                | step(-1.26843800f * l + 2.60975740f * m - 0.34131940f * s) << 8
                | step(-0.00419609f * l - 0.70341861f * m + 1.70761470f * s);
    }

    private static float cube(float v) {
        return v * v * v;
    }

    private static float linear(int step) {
        float v = step / 255f;
        return v <= 0.04045f ? v / 12.92f : (float) Math.pow((v + 0.055f) / 1.055f, 2.4);
    }

    private static int step(float linear) {
        float v = between(0, linear, 1);
        return Math.round(255 * (v <= 0.0031308f ? 12.92f * v : 1.055f * (float) Math.pow(v, 1 / 2.4) - 0.055f));
    }
}
