package app.rangerbt.probe;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

/** Reads broadcast extras whose names we do not know in advance. */
final class Extras {
    private static final String HIDDEN = "(ซ่อน)";
    private static final Pattern PRIVATE_KEY =
            Pattern.compile(".*(device|addr|mac|phone|number|call|contact|btname|pin).*");
    private static final Pattern PRIVATE_VALUE = Pattern.compile(
            "(?s).*(\\+?\\d[\\d -]{5,}\\d|([0-9A-Fa-f]{2}[:_-]){5}[0-9A-Fa-f]{2}).*");
    private static final int MAX = 60;

    private Extras() {}

    /** Text for the screen. The owner sends photos of it, so phone names, numbers and addresses stay hidden. */
    static String shown(String key, Object value) {
        String v = text(value);
        if (PRIVATE_KEY.matcher(lastPart(key)).matches() || PRIVATE_VALUE.matcher(v).matches()) return HIDDEN;
        return v.length() > MAX ? v.substring(0, MAX) + "…" : v;
    }

    static String text(Object v) {
        if (v instanceof byte[]) return new String((byte[]) v, StandardCharsets.UTF_8).trim();
        if (v instanceof Object[]) return Arrays.toString((Object[]) v);
        return String.valueOf(v);
    }

    /** Puts a value in the track if its name says what it is. Times are left out: their unit is unknown. */
    static void read(Track t, String key, Object value) {
        if (!(value instanceof CharSequence || value instanceof byte[])) return;
        String k = lastPart(key);
        String v = Track.clean(text(value));
        if (k.contains("artist") || k.contains("singer")) t.artist = v;
        else if (k.contains("album")) t.album = v;
        else if (k.contains("title") || k.matches("(song|track|music)_?(name)?")) t.title = v;
    }

    private static String lastPart(String key) {
        return key.substring(key.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }
}
