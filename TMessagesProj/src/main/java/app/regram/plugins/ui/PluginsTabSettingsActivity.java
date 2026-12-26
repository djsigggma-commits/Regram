package app.regram.plugins.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

import app.regram.plugins.Plugin;

public final class PluginsTabSettingsActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {
    @Override protected CharSequence getTitle() {
        return getString(R.string.RegramPluginsTabMenu);
    }

    @Override public View createView(Context context) {
        View view = super.createView(context);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        return view;
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(-2, R.drawable.msg_plugins, getString(R.string.RegramPluginControl)));
        UItem catalog = UItem.asCheck(-1, getString(R.string.RegramPluginsTabShowCatalog))
                .setChecked(PluginsTabMenu.showCatalog());
        catalog.object = PluginsTabMenu.key(null);
        items.add(catalog);
        items.add(UItem.asShadow(getString(R.string.RegramPluginsTabHint)));
        items.add(UItem.asHeader(getString(R.string.RegramPluginsTabItems)));
        ArrayList<Plugin> plugins = PluginsTabMenu.entries(true);
        for (Plugin plugin : plugins) {
            String key = PluginsTabMenu.key(plugin);
            UItem item = UItem.asCheck(items.size(), plugin.getDisplayName(), plugin.id, false)
                    .setChecked(PluginsTabMenu.shown(key));
            item.object = key;
            items.add(item);
        }
        items.add(UItem.asShadow(plugins.isEmpty() ? getString(R.string.RegramPluginsTabEmpty) : null));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -2) {
            presentFragment(new PluginControlActivity());
            return;
        }
        if (!(view instanceof TextCheckCell cell) || !(item.object instanceof String key)) return;
        boolean shown = !PluginsTabMenu.shown(key);
        PluginsTabMenu.setShown(key, shown);
        item.setChecked(shown);
        cell.setChecked(shown);
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    @Override public void onResume() {
        super.onResume();
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated);
        if (listView != null) listView.adapter.update(false);
    }

    @Override public void onPause() {
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pluginsUpdated);
        super.onPause();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.pluginsUpdated && listView != null) listView.adapter.update(false);
    }
}
