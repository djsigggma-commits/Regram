package app.regram.chats;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.UserConfig;
import app.regram.appearance.BubbleShape;

/** Private per-login data. Never put text or dialog IDs in shared client preferences. */
public final class ChatTools {
    private ChatTools() {}
    public static final int SLOTS = 32, TITLE_LIMIT = 48, BODY_LIMIT = 2048;
    private static final Pattern VARIABLE = Pattern.compile("\\{(name|date|time)\\}");
    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("regram_chat_tools", Context.MODE_PRIVATE);
    }
    private static String prefix(int account, long owner) { return account + ":" + owner + ":"; }
    static boolean active(int account, long owner) {
        return owner > 0 && UserConfig.getInstance(account).getClientUserId() == owner;
    }
    public static void clearAccount(int account, long owner) {
        if (owner == 0) return;
        String prefix = prefix(account, owner);
        var store = prefs();
        var edit = store.edit();
        for (String key : store.getAll().keySet()) if (key.startsWith(prefix)) edit.remove(key);
        edit.apply();
    }

    static final class Template {
        final int slot;
        final String title, body;
        Template(int slot, String title, String body) { this.slot = slot; this.title = title; this.body = body; }
        String encode() { return title + "\n" + body; }
        static Template parse(int slot, String text) {
            if (slot < 0 || slot >= SLOTS || text == null) return null;
            int split = text.indexOf('\n');
            if (split < 1 || split > TITLE_LIMIT || text.length() - split - 1 > BODY_LIMIT) return null;
            String title = text.substring(0, split), body = text.substring(split + 1);
            if (title.trim().isEmpty() || title.indexOf('\r') >= 0 || body.trim().isEmpty()) return null;
            return new Template(slot, title, body);
        }
        String expand(String name, String date, String time) {
            Matcher match = VARIABLE.matcher(body);
            StringBuilder result = new StringBuilder();
            int previous = 0;
            while (match.find()) {
                result.append(body, previous, match.start());
                result.append(switch (match.group(1)) {
                    case "date" -> date;
                    case "time" -> time;
                    default -> name;
                });
                previous = match.end();
            }
            return result.append(body, previous, body.length()).toString();
        }
    }

    static ArrayList<Template> templates(int account, long owner) {
        ArrayList<Template> result = new ArrayList<>();
        if (!active(account, owner)) return result;
        String key = prefix(account, owner) + "reply:";
        var store = prefs();
        for (int i = 0; i < SLOTS; i++) {
            Template template = Template.parse(i, store.getString(key + i, null));
            if (template != null) result.add(template);
        }
        return result;
    }

    // Called on the UI thread. Refuse an obsolete editor rather than overwriting another template.
    static boolean save(int account, long owner, Template old, String title, String body) {
        if (!active(account, owner)) return false;
        var store = prefs();
        String key = prefix(account, owner) + "reply:";
        int slot = old == null ? 0 : old.slot;
        if (old == null) {
            while (slot < SLOTS && store.contains(key + slot)) slot++;
            if (slot == SLOTS) return false;
        } else if (!old.encode().equals(store.getString(key + slot, null))) return false;
        if (body == null && old != null) store.edit().remove(key + slot).apply();
        else {
            if (title == null || body == null || title.indexOf('\n') >= 0) return false;
            Template updated = Template.parse(slot, title.trim() + "\n" + body);
            if (updated == null) return false;
            store.edit().putString(key + slot, updated.encode()).apply();
        }
        return true;
    }

    /** Immutable, already decoded when a chat opens. Drawing never touches storage. */
    public static final class Style {
        public interface Provider { Style chatStyle(); }
        private static final int[] MAX = {BubbleShape.MAX_RADIUS, BubbleShape.MAX_RADIUS, BubbleShape.MAX_JOINED, 80, 80};
        private static final Style DEFAULT = new Style(new int[]{-1,-1,-1,-1,-1});
        private final int[] values;
        private Style(int[] values) { this.values = values; }
        public int[] draft() { return values.clone(); }
        public int radius(boolean out) { return values[out ? 1 : 0]; }
        public int joined() { return values[2]; }
        public int alpha(boolean out) {
            int transparency = values[out ? 4 : 3];
            return transparency < 0 ? -1 : Math.round(255 * (100 - transparency) / 100f);
        }
        private static boolean valid(int[] values) {
            if (values.length != MAX.length) return false;
            for (int i = 0; i < values.length; i++) if (values[i] < -1 || values[i] > MAX[i]) return false;
            return true;
        }
        static Style parse(String raw) {
            if (raw == null || raw.length() > 32) return null;
            String[] parts = raw.split(",", -1);
            if (parts.length != MAX.length) return null;
            int[] values = new int[MAX.length];
            try {
                for (int i = 0; i < parts.length; i++) values[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException invalid) { return null; }
            return valid(values) && !Arrays.equals(values, DEFAULT.values) ? new Style(values) : null;
        }
        public static Style load(int account, long owner, long dialog) {
            if (dialog == 0 || !active(account, owner)) return null;
            return parse(prefs().getString(prefix(account, owner) + "style:" + dialog, null));
        }
        public static boolean save(int account, long owner, long dialog, int[] values) {
            if (dialog == 0 || !active(account, owner) || !valid(values)) return false;
            String key = prefix(account, owner) + "style:" + dialog;
            if (Arrays.equals(values, DEFAULT.values)) prefs().edit().remove(key).apply();
            else {
                StringBuilder encoded = new StringBuilder();
                for (int value : values) {
                    if (encoded.length() > 0) encoded.append(',');
                    encoded.append(value);
                }
                prefs().edit().putString(key, encoded.toString()).apply();
            }
            return true;
        }
    }
}
