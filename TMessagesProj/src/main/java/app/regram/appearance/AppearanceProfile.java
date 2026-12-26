package app.regram.appearance;

import java.util.Arrays;

import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;

/** Fixed, versioned data format. No preference names, text, file paths or URLs from the sender. */
public final class AppearanceProfile {
    private static final String VERSION = "regram-style:1:";
    private static final String UNDO = "RegramStyleUndo1";
    public static final int LIMIT = 512;

    // Append incompatible changes under a new version, never reorder the existing fields.
    public enum Field {
        QUICK(NekoConfig.regramQuickTheme), BACKDROP(NekoConfig.regramQuickHideNavigationBackdrop),
        ALPHA(NekoConfig.regramQuickTransparency, 0, 80), CONTRAST(NekoConfig.regramQuickContrast, 50, 150),
        SATURATION(NekoConfig.regramQuickSaturation, 0, 200), BRIGHTNESS(NekoConfig.regramQuickBrightness, -30, 30),
        FOLDERS(NekoConfig.regramQuickFoldersTransparency, 0, 100), BAR(NekoConfig.regramQuickNavigationTransparency, 0, 100),
        IN_ALPHA(NekoConfig.regramQuickIncomingTransparency, -1, 80), OUT_ALPHA(NekoConfig.regramQuickOutgoingTransparency, -1, 80),
        RADIUS(NekoConfig.regramQuickBubbleRadius, -1, 24), FOLDER_RADIUS(NekoConfig.regramQuickFolderRadius, -1, 32),
        BAR_RADIUS(NekoConfig.regramQuickNavigationRadius, -1, 48), BLUR(NekoConfig.regramQuickBlur, 0, 200),
        FOLDER_COLOR(NekoConfig.regramQuickFolderColor, 0xff000000, 0), BAR_COLOR(NekoConfig.regramQuickNavigationColor, 0xff000000, 0),
        IN_COLOR(NekoConfig.regramQuickIncomingColor, 0xff000000, 0), OUT_COLOR(NekoConfig.regramQuickOutgoingColor, 0xff000000, 0),
        MONO(NekoConfig.regramMonoColor), SOURCE(NekoConfig.regramMonoSource, 0, 6),
        CUSTOM(NekoConfig.regramMonoCustomColor, 0xff000000, -1), GRADIENT(NekoConfig.regramMonoGradient),
        AVATARS(NekoConfig.regramMonoAvatars), STORIES(NekoConfig.regramMonoStories), NAMES(NekoConfig.regramMonoNames),
        DIALOGS(NekoConfig.regramMonoDialogs), PROFILES(NekoConfig.regramMonoProfiles), LEFT(NekoConfig.regramAllLeft),
        PRIVATE(NekoConfig.regramAllLeftPrivate), MARKS(NekoConfig.regramAllLeftStatus), MENTIONS(NekoConfig.regramMentionAvatars),
        POSITION(NekoConfig.regramMentionPosition, 0, 2), SIZE(NekoConfig.regramMentionSize, 0, 2),
        CHATS(NekoConfig.regramMentionChats), BOTS(NekoConfig.regramMentionBots);

        final ConfigItem pref;
        final int low, high;
        Field(ConfigItem pref) { this(pref, 0, 1); }
        Field(ConfigItem pref, int low, int high) {
            this.pref = pref;
            this.low = low;
            this.high = high;
        }
        boolean flag() { return pref.type == ConfigItem.configTypeBool; }
    }

    private static final Field[] FIELDS = Field.values();
    private final int[] values = new int[FIELDS.length];
    private AppearanceProfile() {}

    public int get(Field field) { return values[field.ordinal()]; }
    public boolean enabled(Field field) { return get(field) != 0; }

    public static AppearanceProfile capture() {
        AppearanceProfile profile = new AppearanceProfile();
        for (Field field : FIELDS) {
            int value = field.flag() ? (field.pref.Bool() ? 1 : 0) : field.pref.Int();
            profile.values[field.ordinal()] = Math.min(field.high, Math.max(field.low, value));
        }
        return profile;
    }

    public String encode() {
        StringBuilder text = new StringBuilder(VERSION);
        for (int i = 0; i < values.length; i++) {
            if (i > 0) text.append(',');
            text.append(values[i]);
        }
        return text.toString();
    }

    public static AppearanceProfile parse(String code) {
        if (code == null || code.length() > LIMIT || !code.startsWith(VERSION)) return null;
        String[] parts = code.substring(VERSION.length()).split(",", -1);
        if (parts.length != FIELDS.length) return null;
        AppearanceProfile profile = new AppearanceProfile();
        try {
            for (Field field : FIELDS) {
                int index = field.ordinal();
                // Keyboards may insert spaces or a line break after a comma. Never join split digits.
                String number = parts[index].trim();
                int value = Integer.parseInt(number);
                if (value < field.low || value > field.high || !Integer.toString(value).equals(number)) return null;
                profile.values[index] = value;
            }
        } catch (NumberFormatException malformed) {
            return null;
        }
        return profile;
    }

    public static AppearanceProfile previous() {
        return parse(NekoConfig.getPreferences().getString(UNDO, ""));
    }

    public int changesFrom(AppearanceProfile other) {
        int count = 0;
        for (int i = 0; i < values.length; i++) if (other.values[i] != values[i]) count++;
        return count;
    }

    /** Publish only after validating the entire profile; keep undo and changed keys in the same edit. */
    public boolean apply(boolean undo) {
        synchronized (NekoConfig.sync) {
            AppearanceProfile before = capture();
            if (Arrays.equals(before.values, values)) return false;
            var edit = NekoConfig.getPreferences().edit();
            if (undo) edit.remove(UNDO);
            else edit.putString(UNDO, before.encode());
            for (Field field : FIELDS) {
                if (get(field) == before.get(field)) continue;
                if (field.flag()) edit.putBoolean(field.pref.key, enabled(field));
                else edit.putInt(field.pref.key, get(field));
            }
            for (Field field : FIELDS) {
                if (get(field) == before.get(field)) continue;
                if (field.flag()) field.pref.changed(enabled(field));
                else field.pref.changed(get(field));
            }
            edit.apply();
            return true;
        }
    }
}
