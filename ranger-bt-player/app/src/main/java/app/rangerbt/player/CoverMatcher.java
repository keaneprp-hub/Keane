package app.rangerbt.player;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Strict title + artist comparison: a missing cover is better than a wrong one. */
final class CoverMatcher {
    static final int NO = 0, STARTS_ALIKE = 1, SAME = 2;

    private static final Pattern FEAT_BRACKET =
            Pattern.compile("[(\\[]\\s*(feat|ft|featuring)\\b[^)\\]]*([)\\]]|$)");
    private static final Pattern FEAT_TAIL = Pattern.compile("\\s(feat|ft|featuring)\\b.*$");
    private static final Pattern ARTIST_SPLIT = Pattern.compile("\\s*(,|&|;|/|\\sx\\s|\\sand\\s)\\s*");
    // Marks (\p{M}) are kept: Thai vowels and tone marks change the word.
    private static final Pattern NOISE = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");

    private CoverMatcher() {}

    /** STARTS_ALIKE is only possible for a title the unit has cut: the rest of it is unknown. */
    static int compare(Song song, String foundTitle, String foundArtist) {
        String t = key(song.title), f = key(foundTitle);
        if (t.isEmpty() || f.isEmpty() || !sameArtist(song.artist, foundArtist)) return NO;
        if (t.equals(f)) return SAME;
        return Song.isCut(song.title) && f.startsWith(t) ? STARTS_ALIKE : NO;
    }

    private static boolean sameArtist(String a, String b) {
        String ka = key(a);
        String kb = key(b);
        if (ka.isEmpty() || kb.isEmpty()) return false;
        if (ka.equals(kb)) return true;
        // The unit cuts long lists of artists too.
        if (Song.isCut(a) && kb.startsWith(ka)) return true;
        // "A" against "A & B" is the same song credited differently.
        return containsPart(a, kb) || containsPart(b, ka);
    }

    private static boolean containsPart(String many, String oneKey) {
        for (String part : ARTIST_SPLIT.split(fold(many))) {
            if (key(part).equals(oneKey)) return true;
        }
        return false;
    }

    private static String fold(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    static String key(String s) {
        String t = FEAT_BRACKET.matcher(fold(s)).replaceAll(" ");
        t = FEAT_TAIL.matcher(t).replaceAll("");
        return NOISE.matcher(t).replaceAll("");
    }
}
