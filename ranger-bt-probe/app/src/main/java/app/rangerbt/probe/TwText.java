package app.rangerbt.probe;

/** Text inside the maker's messages. */
final class TwText {
    private TwText() {}

    /** obj3 / obj4 of a TWUtil.TWObject. A message with a single text carries it directly: that is obj3. */
    static String of(Object message, String field) {
        if (message == null) return null;
        if (message instanceof CharSequence || message instanceof byte[]) {
            return field.equals("obj3") ? Track.clean(Extras.text(message)) : null;
        }
        try {
            Object v = message.getClass().getField(field).get(message);
            return v == null ? null : Track.clean(Extras.text(v));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Some versions of the firmware put the album behind the artist: "artist-#album". */
    static String[] artistAndAlbum(String s) {
        if (s == null) return new String[]{null, null};
        int at = s.indexOf("-#");
        return at < 0 ? new String[]{Track.clean(s), null}
                : new String[]{Track.clean(s.substring(0, at)), Track.clean(s.substring(at + 2))};
    }
}
