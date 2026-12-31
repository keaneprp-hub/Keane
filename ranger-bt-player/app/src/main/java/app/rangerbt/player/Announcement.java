package app.rangerbt.player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * com.tw.bt announces a song as separate messages with nothing to tell them apart but their order:
 * the artist, then the title, often twice in a row. When it lacks one of the two it sends only its
 * own word for "unknown". So the texts are collected until they stop coming, then read from the end.
 */
final class Announcement {
    /** com.tw.bt's word in the languages this unit is likely to use. */
    private static final List<String> UNKNOWN = Arrays.asList("Unknown", "ไม่รู้จัก", "未知");

    private final List<String> texts = new ArrayList<>();
    private boolean heard;

    void add(String text) {
        heard = true;
        String t = text == null ? "" : text.trim();
        if (!t.isEmpty() && !UNKNOWN.contains(t)) texts.add(t);
    }

    /** The announced song, or null when what came makes no sense. Starts over afterwards. */
    Song take() {
        int n = texts.size();
        Song song = n >= 2 ? Song.of(texts.get(n - 1), texts.get(n - 2))
                : n == 0 && heard ? Song.unnamed() : null;
        texts.clear();
        heard = false;
        return song;
    }
}
