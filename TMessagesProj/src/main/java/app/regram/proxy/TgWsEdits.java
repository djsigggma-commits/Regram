package app.regram.proxy;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;

/** A fragment-local overlay. Null means reset. Unedited keys (e.g. downloaded domains) stay live. */
public final class TgWsEdits {
    private final Map<String, Object> changes = new HashMap<>();

    public int getInt(String key, int fallback) {
        if (!changes.containsKey(key)) return TgWsProxy.preferences().getInt(key, fallback);
        Object value = changes.get(key);
        return value == null ? fallback : (int) value;
    }

    public boolean getBoolean(String key, boolean fallback) {
        if (!changes.containsKey(key)) return TgWsProxy.preferences().getBoolean(key, fallback);
        Object value = changes.get(key);
        return value == null ? fallback : (boolean) value;
    }

    public String getString(String key, String fallback) {
        if (!changes.containsKey(key)) return TgWsProxy.preferences().getString(key, fallback);
        String value = (String) changes.get(key);
        return value == null ? fallback : value;
    }

    public void put(String key, Object value) {
        changes.put(key, value);
    }

    public boolean workerMissing() {
        return (TgWsPolicy.usesWorker(getInt(TgWsProxy.WIFI, 0)) || TgWsPolicy.usesWorker(getInt(TgWsProxy.MOBILE, 0)))
                && TgWsPolicy.hostname(getString(TgWsProxy.WORKER, "")).isEmpty();
    }

    public boolean commit() {
        if (workerMissing()) return false;
        if (changes.isEmpty()) return true;
        SharedPreferences.Editor editor = TgWsProxy.preferences().edit();
        for (Map.Entry<String, Object> entry : changes.entrySet()) {
            String key = entry.getKey();
            Object value = entry.getValue();
            if (value == null) editor.remove(key);
            else if (value instanceof Integer) editor.putInt(key, (int) value);
            else if (value instanceof Boolean) editor.putBoolean(key, (boolean) value);
            else editor.putString(key, (String) value);
        }
        editor.apply();
        changes.clear();
        TgWsProxy.refresh(false);
        return true;
    }
}
