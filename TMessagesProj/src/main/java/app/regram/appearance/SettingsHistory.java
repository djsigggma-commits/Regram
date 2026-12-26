package app.regram.appearance;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;

import app.regram.chats.ChatsConfig;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.config.ConfigItem;

/** Main-thread journal for an explicit list of UI settings shared by all accounts. */
public final class SettingsHistory {
    private static final int LIMIT = 40;
    private static final String LOG = "changes1";
    private static final LinkedHashMap<String, Rule> rules = new LinkedHashMap<>();
    private static final LinkedHashSet<String> dirty = new LinkedHashSet<>();
    private static final ArrayList<Change> history = new ArrayList<>();
    private static SharedPreferences prefs, store;
    private static boolean recording;
    private SettingsHistory() {}

    private static final class Rule {
        final ConfigItem pref;
        final int min, max;
        Integer baseline;
        Rule(ConfigItem pref, int min, int max) {
            this.pref = pref;
            this.min = min;
            this.max = max;
        }
        boolean valid(int value) {
            return value >= min && value <= max && (pref != ChatsConfig.swipeDistance || value % 10 == 0);
        }
        Integer read() {
            try {
                int value = pref.type == ConfigItem.configTypeBool
                        ? (prefs.getBoolean(pref.key, (boolean) pref.defaultValue) ? 1 : 0)
                        : prefs.getInt(pref.key, (int) pref.defaultValue);
                return valid(value) ? value : null;
            } catch (ClassCastException invalid) { return null; }
        }
    }

    public static final class Delta {
        private final Rule rule;
        public final int before, after;
        Delta(Rule rule, int before, int after) { this.rule = rule; this.before = before; this.after = after; }
        public String key() { return rule.pref.key; }
        public boolean flag() { return rule.pref.type == ConfigItem.configTypeBool; }
    }

    public static final class Change {
        public final long when;
        private final ArrayList<Delta> deltas = new ArrayList<>();
        Change(long when) { this.when = when; }
        public java.util.List<Delta> values() { return java.util.Collections.unmodifiableList(deltas); }
    }

    private static void allow(ConfigItem item, int min, int max) {
        if (item.type != ConfigItem.configTypeBool && item.type != ConfigItem.configTypeInt) return;
        Rule rule = new Rule(item, min, max);
        rule.baseline = rule.read();
        rules.put(item.key, rule);
    }

    public static void start() {
        if (store != null) return;
        ChatsConfig.ensureLoaded();
        prefs = NekoConfig.getPreferences();
        store = ApplicationLoader.applicationContext.getSharedPreferences("regram_settings_history", Context.MODE_PRIVATE);
        recording = store.getBoolean("enabled", true);
        for (var field : AppearanceProfile.Field.values()) allow(field.pref, field.low, field.high);
        allow(ChatsConfig.swipeIncoming, 0, 3);
        allow(ChatsConfig.swipeOutgoing, 0, 3);
        allow(ChatsConfig.swipeDistance, 40, 70);
        allow(ChatsConfig.incomingRadius, -1, BubbleShape.MAX_RADIUS);
        allow(ChatsConfig.outgoingRadius, -1, BubbleShape.MAX_RADIUS);
        allow(ChatsConfig.joinedRadius, 0, BubbleShape.MAX_JOINED);
        allow(ChatsConfig.removeMessageTail, 0, 1);
        allow(ChatsConfig.keepAttachButton, 0, 1);
        allow(ChatsConfig.unreadCapsule, 0, 1);
        allow(NekoConfig.hideKeyboardOnChatScroll, 0, 1);
        allow(NekoConfig.dontScrollOnSend, 0, 1);
        String saved = store.getString(LOG, "");
        if (saved.length() <= 131072) {
            for (String line : saved.split("\n", LIMIT + 1)) {
                Change change = decode(line);
                if (change != null) history.add(change);
                if (history.size() == LIMIT) break;
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(listener);
    }

    private static Change decode(String line) {
        if (line.isEmpty() || line.length() > 3200) return null;
        String[] parts = line.split(",", -1);
        if (parts.length < 2 || parts.length > rules.size() + 1) return null;
        try {
            Change change = new Change(Long.parseLong(parts[0]));
            if (change.when <= 0) return null;
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            for (int i = 1; i < parts.length; i++) {
                String[] pair = parts[i].split(":", -1);
                if (pair.length != 3 || !seen.add(pair[0])) return null;
                Rule rule = rules.get(pair[0]);
                int before = Integer.parseInt(pair[1]), after = Integer.parseInt(pair[2]);
                if (rule == null || !rule.valid(before) || !rule.valid(after) || before == after) return null;
                change.deltas.add(new Delta(rule, before, after));
            }
            return change;
        } catch (NumberFormatException invalid) { return null; }
    }

    private static void save() {
        StringBuilder text = new StringBuilder();
        for (Change change : history) {
            text.append(change.when);
            for (Delta d : change.deltas) text.append(',').append(d.key()).append(':').append(d.before).append(':').append(d.after);
            text.append('\n');
        }
        if (text.length() == 0) store.edit().remove(LOG).apply();
        else store.edit().putString(LOG, text.toString()).apply();
    }

    // SharedPreferences delivers one callback per key. A profile or Apply is one undo step.
    private static final Runnable flushTask = SettingsHistory::flush;
    private static final SharedPreferences.OnSharedPreferenceChangeListener listener = (source, key) -> {
        if (key == null) {
            dirty.clear();
            for (Rule rule : rules.values()) rule.baseline = rule.read();
        } else if (rules.containsKey(key)) {
            if (dirty.isEmpty()) AndroidUtilities.runOnUIThread(flushTask);
            dirty.add(key);
        }
    };

    private static void flush() {
        if (dirty.isEmpty()) return;
        Change change = new Change(System.currentTimeMillis());
        for (String key : dirty) {
            Rule rule = rules.get(key);
            Integer before = rule.baseline, after = rule.read();
            rule.baseline = after;
            if (recording && before != null && after != null && !before.equals(after)) change.deltas.add(new Delta(rule, before, after));
        }
        dirty.clear();
        if (!change.deltas.isEmpty()) {
            history.add(0, change);
            if (history.size() > LIMIT) history.remove(LIMIT);
            save();
        }
    }

    public static boolean enabled() { return recording; }
    public static void setEnabled(boolean enabled) {
        flush();
        recording = enabled;
        store.edit().putBoolean("enabled", enabled).apply();
    }
    public static ArrayList<Change> entries() { flush(); return new ArrayList<>(history); }
    public static void clear() { flush(); history.clear(); save(); }

    public static boolean canUndo(Change change) {
        if (!history.contains(change)) return false;
        for (Delta d : change.deltas) {
            Integer current = d.rule.read();
            if (current == null || current != d.after) return false;
            ConfigItem item = d.rule.pref;
            if ((d.flag() ? (item.Bool() ? 1 : 0) : item.Int()) != d.after) return false;
        }
        return true;
    }

    public static boolean undo(Change change) {
        synchronized (NekoConfig.sync) {
            flush();
            if (!canUndo(change)) return false;
            var edit = prefs.edit();
            for (Delta d : change.deltas) {
                if (d.flag()) edit.putBoolean(d.key(), d.before != 0);
                else edit.putInt(d.key(), d.before);
                if (d.flag()) d.rule.pref.changed(d.before != 0);
                else d.rule.pref.changed(d.before);
                d.rule.baseline = d.before;
            }
            edit.apply();
            history.remove(change);
            save();
            return true;
        }
    }
}
