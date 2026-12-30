package app.rangerbt.probe;

import java.util.Locale;

/** Decides whether an installed app looks related to Bluetooth, TLink or ZLink. */
final class AppMatcher {
    private AppMatcher() {}

    static boolean matches(String pkg, String label) {
        return test(pkg) || test(label);
    }

    private static boolean test(String s) {
        if (s == null) return false;
        String t = s.toLowerCase(Locale.ROOT);
        if (t.contains("bluetooth") || t.contains("tlink") || t.contains("zlink")
                || t.contains("บลูทูธ") || t.contains("蓝牙")) {
            return true;
        }
        for (String word : t.split("[^a-z0-9]+")) {
            if (word.startsWith("bt")) return true;
        }
        return false;
    }
}
