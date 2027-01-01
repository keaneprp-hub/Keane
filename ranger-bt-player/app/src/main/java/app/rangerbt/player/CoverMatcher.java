package app.rangerbt.player;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Strict title + artist comparison: a missing cover is better than a wrong one. */
final class CoverMatcher {
    static final int NO = 0, ALIKE = 1, SAME = 2;

    private static final Pattern FEAT_BRACKET =
            Pattern.compile("[(\\[]\\s*(feat|ft|featuring)\\b[^)\\]]*([)\\]]|$)");
    /** What video titles carry and song titles do not. */
    private static final Pattern VIDEO_BRACKET =
            Pattern.compile("[(\\[]\\s*(official\\b[^)\\]]*|mv|m/v|lyrics?( video)?)\\s*([)\\]]|$)");
    /** Which series or film a song is from. Shops add it, MusicBrainz mostly does not. */
    private static final Pattern SOURCE_BRACKET = Pattern.compile(
            "[(\\[]\\s*(from\\b|ost\\b|original (motion picture )?soundtrack|เพลงประกอบ|เพลงจาก)[^)\\]]*([)\\]]|$)");
    /**
     * The English name many Thai songs carry behind the Thai one, which one shop shows and the next does
     * not. What tells two recordings of a song apart, like "(live)", is no such name and stays.
     */
    private static final Pattern ENGLISH_BRACKET = Pattern.compile("(?<=\\p{InThai}\\s{0,3})[(\\[]"
            + "(?![^)\\]]*\\b(live|remix|mix|acoustic|version|ver|demo|instrumental|karaoke|backing|cover|session"
            + "|new|edit|unplugged|reprise|remaster(ed)?|rerecorded|concert|piano|orchestra|part|pt)\\b)"
            + "(?=[^)\\]]*[a-z])[^)\\]\\p{InThai}]*([)\\]]|$)");
    /** The unit can cut a bracket so early that the patterns above do not know it: "(เพลงปร", "(Offic". */
    private static final Pattern CUT_BRACKET = Pattern.compile("[(\\[]\\s*([^)\\]]{3,})$");
    private static final String[] LEFT_OUT = {"feat", "official", "เพลงประกอบ", "เพลงจาก"};
    private static final Pattern FEAT_TAIL = Pattern.compile("\\s(feat|ft|featuring)\\b.*$");
    private static final Pattern ARTIST_SPLIT = Pattern.compile("\\s*(,|&|;|/|\\sx\\s|\\sand\\s)\\s*");
    // Marks (\p{M}) are kept: Thai vowels and tone marks change the word.
    private static final Pattern NOISE = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern INNER_MARK = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]");
    private static final Pattern EDGES = Pattern.compile("^" + NOISE + "|" + NOISE + "$");

    private CoverMatcher() {}

    /**
     * The search for a song. Any of the title's words may match; compare() then decides. The last word
     * of a cut text may go on. That matters most in Thai: a title without spaces is one word there.
     */
    static String query(Song song) {
        return "recording:(" + words(song.title) + ") AND artist:(" + words(song.artist) + ")";
    }

    /**
     * Marks around a word go, marks inside it stay: the search knows "1-100" but not "1" and "100".
     * plain() is lower case, which also keeps AND, OR and NOT from being read as commands.
     */
    private static String words(String s) {
        StringBuilder out = new StringBuilder();
        String last = "";
        for (String word : plain(s).split("\\s+")) {
            String w = EDGES.matcher(word).replaceAll("");
            if (w.isEmpty()) continue;
            out.append(out.length() > 0 ? " " : "").append(INNER_MARK.matcher(w).replaceAll("\\\\$0"));
            last = w;
        }
        // One or two letters begin too many words to be worth a search.
        if (isOpen(s) && last.length() > 2) out.append('*');
        return out.toString();
    }

    /**
     * ALIKE: one of the titles lacks something. Either the unit has cut it and the rest is unknown, or
     * only the other one carries an English name.
     */
    static int compare(Song song, String foundTitle, List<String> foundArtists) {
        String t = key(song.title), f = key(foundTitle);
        if (t.isEmpty() || f.isEmpty()) return NO;
        // Most songs of a pack end here, which spares the unit the slow part.
        if (!t.startsWith(f) && !f.startsWith(t)) return NO;
        boolean alike = t.equals(f) || isOpen(song.title) && f.startsWith(t)
                || t.equals(thaiKey(foundTitle)) || f.equals(thaiKey(song.title));
        if (!alike) return NO;
        for (String artist : foundArtists) {
            if (sameArtist(song.artist, artist)) return t.equals(f) ? SAME : ALIKE;
        }
        return NO;
    }

    /** Whether the end is missing. When the cut fell in a part that key() leaves out, the rest is whole. */
    private static boolean isOpen(String s) {
        return Song.isCut(s) && key(s).equals(NOISE.matcher(fold(s)).replaceAll(""));
    }

    static boolean sameArtist(String a, String b) {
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
        return NOISE.matcher(plain(s)).replaceAll("");
    }

    /** The same title, with or without its English name. */
    static boolean sameTitle(String a, String b) {
        String ka = key(a), kb = key(b);
        return ka.equals(kb) || ka.equals(thaiKey(b)) || kb.equals(thaiKey(a));
    }

    private static String thaiKey(String s) {
        return key(ENGLISH_BRACKET.matcher(plain(s)).replaceAll(" "));
    }

    /** Lower case, without the parts that differ between shops for the same song. */
    private static String plain(String s) {
        String t = fold(s);
        for (Pattern bracket : new Pattern[]{FEAT_BRACKET, VIDEO_BRACKET, SOURCE_BRACKET}) {
            t = bracket.matcher(t).replaceAll(" ");
        }
        Matcher cut = CUT_BRACKET.matcher(t);
        if (Song.isCut(s) && cut.find()) {
            for (String word : LEFT_OUT) if (word.startsWith(cut.group(1))) t = t.substring(0, cut.start());
        }
        return FEAT_TAIL.matcher(t).replaceAll("");
    }
}
