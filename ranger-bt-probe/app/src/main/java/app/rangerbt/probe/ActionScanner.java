package app.rangerbt.probe;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

/** Finds text that looks like a music or Bluetooth broadcast action inside compiled app code. */
final class ActionScanner {
    private static final int MIN = 8, MAX = 100;
    private static final Pattern DOTTED = Pattern.compile("[a-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+){2,}");
    private static final Pattern NOT_AN_ACTION = Pattern.compile(
            "(java|javax|kotlin|androidx|dalvik)\\..*|android\\.(support|view|widget|app|os|graphics|text|permission)\\..*"
                    + "|.*\\.(java|xml|png|so|apk|jar|db|txt|permission\\..*)");
    private static final Pattern MUSIC_WORD = Pattern.compile(".*(music|avrcp|id3|metadata|getelement|a2dp).*");

    private ActionScanner() {}

    static void scan(byte[] data, Collection<String> out) {
        int from = 0;
        for (int i = 0; i <= data.length; i++) {
            if (i < data.length && isNameChar(data[i])) continue;
            // In a dex file every string ends with 0 and starts with its length,
            // and that length byte can itself look like a letter or a digit.
            if (i < data.length && data[i] == 0 && i - from > MIN && data[from] == i - from - 1) from++;
            if (i - from >= MIN && i - from <= MAX) {
                String s = new String(data, from, i - from, java.nio.charset.StandardCharsets.US_ASCII);
                if (looksUseful(s)) out.add(s);
            }
            from = i + 1;
        }
    }

    static boolean looksUseful(String s) {
        if (!DOTTED.matcher(s).matches() || NOT_AN_ACTION.matcher(s).matches()) return false;
        String t = s.toLowerCase(Locale.ROOT);
        return t.startsWith("com.tw.") || MUSIC_WORD.matcher(t).matches() || AppMatcher.matches(s, null);
    }

    private static boolean isNameChar(byte b) {
        return b >= 'a' && b <= 'z' || b >= 'A' && b <= 'Z' || b >= '0' && b <= '9' || b == '.' || b == '_';
    }
}
