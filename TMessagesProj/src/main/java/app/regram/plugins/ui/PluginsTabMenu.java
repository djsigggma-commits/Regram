package app.regram.plugins.ui;

import android.content.SharedPreferences;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Locale;

import app.regram.plugins.Plugin;
import app.regram.plugins.PluginsController;

/** Native shortcuts inspired by Plugins Tab 1.4.3 by @limeplug. No plugin code runs to build the menu. */
public final class PluginsTabMenu {
    private static final String CATALOG = "regramPluginsTabCatalog";
    private static final String PREFIX = "regramPluginsTabItem_";

    private PluginsTabMenu() {}

    private static SharedPreferences preferences() {
        return MessagesController.getGlobalMainSettings();
    }

    static String key(Plugin plugin) {
        return plugin == null ? CATALOG : PREFIX + plugin.id;
    }

    static boolean shown(String key) {
        return preferences().getBoolean(key, true);
    }

    static void setShown(String key, boolean shown) {
        SharedPreferences.Editor editor = preferences().edit();
        if (shown) editor.remove(key);
        else editor.putBoolean(key, false);
        editor.apply();
    }

    public static boolean showCatalog() {
        return shown(CATALOG);
    }

    private static boolean available(PluginsController controller) {
        return controller.isEngineEnabled() && !controller.isSafeMode() && controller.isPluginEngineAvailable();
    }

    private static boolean eligible(Plugin plugin) {
        // hasPluginSettings(id) would invoke create_settings in Python on the UI thread.
        // Use the same load-time flag as the settings button in PluginCell instead.
        return plugin != null && plugin.id != null && !plugin.id.isEmpty()
                && plugin.isEnabled() && plugin.loaded && plugin.hasSettings;
    }

    public static ArrayList<Plugin> entries(boolean includeHidden) {
        PluginsController controller = PluginsController.getInstance();
        ArrayList<Plugin> entries = new ArrayList<>();
        if (!available(controller)) return entries;
        for (Plugin plugin : controller.getPluginsSnapshot()) {
            if (eligible(plugin) && (includeHidden || shown(key(plugin)))) entries.add(plugin);
        }
        Locale language = LocaleController.getInstance().getCurrentLocale();
        Collator order = Collator.getInstance(language != null ? language : Locale.getDefault());
        entries.sort((a, b) -> {
            int byName = order.compare(a.getDisplayName(), b.getDisplayName());
            return byName != 0 ? byName : a.id.compareTo(b.id);
        });
        return entries;
    }

    public static boolean canOpen(String id) {
        PluginsController controller = PluginsController.getInstance();
        if (!available(controller)) return false;
        Plugin plugin = controller.getPlugin(id);
        return eligible(plugin) && shown(key(plugin));
    }
}
