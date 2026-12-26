package app.regram.plugins.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.regram.plugins.Plugin;
import app.regram.plugins.PluginsController;

/** Snapshot-only UI. Only explicit user actions enter the engine's normal toggle pipeline. */
public final class PluginControlActivity extends UniversalFragment implements NotificationCenter.NotificationCenterDelegate {
    private static final int MONITOR = -1, OVERLAPS = -2;
    private static final String PROFILE = "regramPluginProfile_";
    private final boolean monitor;
    private boolean visible, busy;
    private final Runnable tick = this::refresh;
    private final Runnable sample = this::updateTimings;

    public PluginControlActivity() { this(false); }
    private PluginControlActivity(boolean monitor) { this.monitor = monitor; }

    private static boolean available(PluginsController controller) {
        return controller.isEngineEnabled() && controller.isPluginEngineAvailable() && !controller.isSafeMode();
    }

    public static void addShortcut(BaseFragment host, ItemOptions menu) {
        if (!available(PluginsController.getInstance())) return;
        menu.addGap();
        menu.add(R.drawable.msg_settings_old, getString(R.string.RegramPluginControl),
                () -> host.presentFragment(new PluginControlActivity()));
    }

    @Override protected CharSequence getTitle() {
        return getString(monitor ? R.string.RegramPluginMonitor : R.string.RegramPluginControl);
    }

    @Override public View createView(Context context) {
        View view = super.createView(context);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        return view;
    }

    private static List<Plugin> installed() {
        List<Plugin> snapshot = new ArrayList<>(PluginsController.getInstance().getPluginsSnapshot());
        snapshot.removeIf(p -> p == null || p.id == null || p.id.isEmpty());
        snapshot.sort((a, b) -> a.getDisplayName().compareToIgnoreCase(b.getDisplayName()));
        return snapshot;
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        var controller = PluginsController.getInstance();
        if (!available(controller)) {
            items.add(UItem.asShadow(getString(R.string.RegramPluginOff)));
            return;
        }
        List<Plugin> plugins = installed();
        if (monitor) {
            var watchdog = controller.getWatchdog();
            items.add(UItem.asHeader(getString(R.string.RegramUiTime)));
            for (Plugin plugin : plugins) {
                if (!plugin.loaded || watchdog == null) continue;
                long last = watchdog.lastUiMillis(plugin.id, false);
                long peak = watchdog.lastUiMillis(plugin.id, true);
                UItem row = UItem.asButton(items.size(), plugin.getDisplayName()).setEnabled(false);
                row.object2 = plugin;
                setTiming(row, last, peak);
                items.add(row);
            }
            items.add(UItem.asShadow(getString(R.string.RegramUiHelp)));
            return;
        }
        items.add(UItem.asButton(MONITOR, R.drawable.msg_speed, getString(R.string.RegramPluginMonitor)));
        items.add(UItem.asButton(OVERLAPS, R.drawable.msg_list, getString(R.string.RegramPluginOverlap)));
        items.add(UItem.asShadow());
        items.add(UItem.asHeader(getString(R.string.OpenExteraPlugins)));
        for (Plugin plugin : plugins) {
            String subtitle = plugin.id + " · " + plugin.version;
            if (plugin.loadError != null) subtitle += " · " + getString(R.string.ErrorOccurred);
            UItem item = UItem.asCheck(items.size(), plugin.getDisplayName(), subtitle, false)
                    .setChecked(plugin.enabled).setEnabled(!busy);
            item.object = plugin;
            items.add(item);
        }
        items.add(UItem.asShadow(getString(R.string.RegramPluginHelp)));
        if (plugins.isEmpty()) return;
        items.add(UItem.asHeader(getString(R.string.RegramPluginProfiles)));
        for (int i = 1; i <= 3; i++) {
            var saved = profile(i);
            items.add(UItem.asButton(10000 + i, getString(R.string.RegramProfileSlot) + " " + i,
                    saved.isEmpty() ? "—" : Integer.toString(saved.size())).setEnabled(!busy));
        }
        items.add(UItem.asShadow(getString(R.string.RegramProfilesHelp)));
    }

    private static Set<String> profile(int slot) {
        return MessagesController.getGlobalMainSettings().getStringSet(PROFILE + slot, Collections.emptySet());
    }

    private static String key(Plugin plugin, boolean enabled) {
        return (enabled ? "+" : "-") + plugin.id + ":" + plugin.version;
    }

    private void profileMenu(View anchor, int slot) {
        Set<String> saved = profile(slot);
        ItemOptions menu = ItemOptions.makeOptions(this, anchor);
        if (!saved.isEmpty()) {
            menu.add(R.drawable.ic_ab_done, getString(R.string.Apply), () -> {
                List<Plugin> changes = new ArrayList<>();
                for (Plugin plugin : installed()) {
                    if (saved.contains(key(plugin, !plugin.enabled))) changes.add(plugin);
                }
                // Disable first, then enable in a separate pass. No changes to newly installed versions.
                changes.sort((a, b) -> Boolean.compare(b.enabled, a.enabled));
                confirm(changes);
            });
        }
        menu.add(R.drawable.msg_saved, getString(R.string.Save), () -> {
            Set<String> snapshot = new HashSet<>();
            if (!available(PluginsController.getInstance())) return;
            for (Plugin plugin : installed()) snapshot.add(key(plugin, plugin.enabled));
            if (snapshot.isEmpty()) return;
            Runnable save = () -> {
                MessagesController.getGlobalMainSettings().edit().putStringSet(PROFILE + slot, snapshot).apply();
                refresh();
            };
            if (saved.isEmpty()) save.run();
            else showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(getString(R.string.RegramOverwrite)).setPositiveButton(getString(R.string.Save), (d, w) -> save.run())
                    .setNegativeButton(getString(R.string.Cancel), null).create());
        });
        if (!saved.isEmpty()) menu.add(R.drawable.msg_delete, getString(R.string.Delete), true, () -> {
            MessagesController.getGlobalMainSettings().edit().remove(PROFILE + slot).apply();
            refresh();
        });
        menu.show();
    }

    private void confirm(List<Plugin> changes) {
        if (changes.isEmpty()) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.chats_infotip, getString(R.string.RegramNoChanges)).show();
            return;
        }
        StringBuilder text = new StringBuilder();
        List<String> expected = new ArrayList<>();
        for (Plugin plugin : changes) {
            expected.add(key(plugin, plugin.enabled));
            text.append(getString(plugin.enabled ? R.string.Disable : R.string.Enable)).append(": ")
                    .append(plugin.getDisplayName()).append(" (").append(plugin.id).append(")\n");
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getTitle())
                .setMessage(text).setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Apply), (dialog, which) -> {
                    if (busy || !visible) return;
                    busy = true;
                    refresh();
                    applyNext(changes, expected, 0);
                }).create());
    }

    private void applyNext(List<Plugin> changes, List<String> expected, int index) {
        if (index == changes.size()) {
            busy = false;
            refresh();
            return;
        }
        var controller = PluginsController.getInstance();
        Plugin plugin = changes.get(index);
        if (!visible || !available(controller) || controller.getPlugin(plugin.id) != plugin
                || !expected.get(index).equals(key(plugin, plugin.enabled))) {
            failed();
            return;
        }
        boolean target = !plugin.enabled;
        controller.setPluginEnabled(plugin.id, target, failedId -> {
            Plugin current = controller.getPlugin(plugin.id);
            if (failedId != null || current != plugin || current.enabled != target || target && current.loadError != null) {
                failed();
            } else {
                NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.pluginsUpdated);
                applyNext(changes, expected, index + 1);
            }
        });
    }

    private void failed() {
        busy = false;
        if (visible) BulletinFactory.of(this).createErrorBulletin(getString(R.string.RegramProfileStopped)).show();
        refresh();
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (busy || monitor || !available(PluginsController.getInstance())) return;
        if (item.object instanceof Plugin plugin) confirm(Collections.singletonList(plugin));
        else if (item.id == MONITOR) presentFragment(new PluginControlActivity(true));
        else if (item.id == OVERLAPS) {
            List<String> shared = PluginsController.getInstance().sharedEventTargets();
            String message = shared.isEmpty() ? getString(R.string.RegramNoOverlap)
                    : getString(R.string.RegramOverlapHelp) + "\n\n" + android.text.TextUtils.join("\n\n", shared);
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(getString(R.string.RegramPluginOverlap)).setMessage(message)
                    .setPositiveButton(getString(R.string.Close), null).create());
        } else if (item.id > 10000 && item.id <= 10003) profileMenu(view, item.id - 10000);
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (!(item.object instanceof Plugin plugin) || busy || !available(PluginsController.getInstance())
                || PluginsController.getInstance().getPlugin(plugin.id) != plugin || !plugin.loaded || !plugin.hasSettings) return false;
        return presentFragment(PluginSettingsActivity.newInstance(plugin.id));
    }

    private static void setTiming(UItem row, long last, long peak) {
        row.longValue = last;
        row.object = peak;
        row.setValue(last + " / " + peak + " " + getString(R.string.TgWsMs));
    }

    // Only registry changes rebuild the monitor. Don't re-sort or rebind unchanged rows every second.
    private void updateTimings() {
        if (!visible || !monitor || listView == null) return;
        if (listView.isComputingLayout() || listView.getScrollState() != 0) {
            AndroidUtilities.runOnUIThread(sample, 250);
            return;
        }
        var controller = PluginsController.getInstance();
        var watchdog = controller.getWatchdog();
        if (!available(controller) || watchdog == null) {
            refresh();
            return;
        }
        var adapter = listView.adapter;
        for (int i = 0; i < adapter.getItemCount(); i++) {
            UItem row = adapter.getItem(i);
            if (row == null || !(row.object2 instanceof Plugin plugin)) continue;
            if (!plugin.loaded || controller.getPlugin(plugin.id) != plugin) {
                refresh();
                return;
            }
            long last = watchdog.lastUiMillis(plugin.id, false);
            long peak = watchdog.lastUiMillis(plugin.id, true);
            if (last == row.longValue && row.object instanceof Long previous && peak == previous) continue;
            setTiming(row, last, peak);
            adapter.notifyItemChanged(i);
        }
        AndroidUtilities.runOnUIThread(sample, 1000);
    }

    private void refresh() {
        AndroidUtilities.cancelRunOnUIThread(sample);
        AndroidUtilities.cancelRunOnUIThread(tick);
        if (!visible || listView == null) return;
        if (listView.isComputingLayout() || listView.getScrollState() != 0) {
            AndroidUtilities.runOnUIThread(tick, 150);
            return;
        }
        listView.adapter.update(false);
        if (monitor && listView.adapter.getItemCount() > 2 && available(PluginsController.getInstance())) {
            AndroidUtilities.runOnUIThread(sample, 1000);
        }
    }

    @Override public void onResume() {
        super.onResume();
        visible = true;
        NotificationCenter.getGlobalInstance().addObserver(this, NotificationCenter.pluginsUpdated);
        refresh();
    }

    @Override public void onPause() {
        visible = false;
        AndroidUtilities.cancelRunOnUIThread(sample);
        AndroidUtilities.cancelRunOnUIThread(tick);
        NotificationCenter.getGlobalInstance().removeObserver(this, NotificationCenter.pluginsUpdated);
        super.onPause();
    }

    @Override public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.pluginsUpdated) refresh();
    }
}
