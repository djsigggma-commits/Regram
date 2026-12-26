package app.regram.music;

/** Shared geometry for the reference music screens, in dp/sp (never screenshot pixels). */
final class MusicLayout {
    static final int SIDE = 16;
    static final int TITLE_SP = 32;
    static final int SEARCH_HEIGHT = 56;
    static final int COVER = 132;
    static final int TRACK_HEIGHT = 66;
    static final int TRACK_COVER = 48;
    static final int GROUP_RADIUS = 24;
    static final int INNER_RADIUS = 6;

    private MusicLayout() {}

    static int coverSize(int widthDp) {
        return Math.max(112, Math.min(160, Math.round((widthDp - SIDE * 2) * 0.35f)));
    }

    static int topRadius(boolean first) { return first ? GROUP_RADIUS : INNER_RADIUS; }
    static int bottomRadius(boolean last) { return last ? GROUP_RADIUS : INNER_RADIUS; }

    static String cleanPlaylistName(CharSequence value) {
        if (value == null) return null;
        String clean = value.toString().trim();
        return clean.isEmpty() || clean.length() > 100 ? null : clean;
    }
}
