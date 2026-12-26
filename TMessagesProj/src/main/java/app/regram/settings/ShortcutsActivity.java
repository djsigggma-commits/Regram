package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.View;

import org.telegram.messenger.BuildVars;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.ItemOptions;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Pattern;

import app.regram.player.SleepTimer;
import app.regram.plugins.ui.PluginControlActivity;
import app.regram.proxy.TgWsProxy;
import tw.nekomimi.nekogram.helpers.SettingsHelper;
import tw.nekomimi.nekogram.helpers.SettingsSearchResult;

/** Store destinations, never labels, setting values, search queries or plugin-provided URLs. */
public final class ShortcutsActivity extends UniversalFragment {
    private static final String KEY = "regramFavoriteRows1";
    private static final String ROOT = "https://t.me/regramoff/";
    private static final Pattern ROW = Pattern.compile("[A-Za-z][A-Za-z0-9_.-]{0,127}");
    private static final Pattern SCREEN = Pattern.compile("emoji|translator|regram_(?:native_visual|chip_folders|fonts|bluetooth_call_audio|dual_camera|round_video_zoom|tgws|termux_settings|doc_viewer_settings|spen_settings)");

    static boolean allowed(String link) {
        if (link == null || !link.startsWith(ROOT)) return false;
        int query = link.indexOf('?');
        if (query < 0 || !SettingsHelper.isDeepLink(link.substring("https://t.me/".length(), query))) return false;
        String args = link.substring(query + 1);
        if (args.startsWith("screen=")) {
            int end = args.indexOf('&');
            if (end < 0 || !link.startsWith(ROOT + "settings?") || !SCREEN.matcher(args.substring(7, end)).matches()) return false;
            args = args.substring(end + 1);
        }
        return args.startsWith("r=") && ROW.matcher(args.substring(2)).matches();
    }

    private static LinkedHashSet<String> read() {
        LinkedHashSet<String> links = new LinkedHashSet<>();
        for (String line : MessagesController.getGlobalMainSettings().getString(KEY, "").split("\n")) {
            if (allowed(line)) links.add(line);
        }
        return links;
    }

    public static boolean toggleFavorite(Set<String> links, String link) {
        if (!allowed(link)) return false;
        if (!links.remove(link)) links.add(link);
        var editor = MessagesController.getGlobalMainSettings().edit();
        if (links.isEmpty()) editor.remove(KEY);
        else editor.putString(KEY, android.text.TextUtils.join("\n", links));
        editor.apply();
        return true;
    }

    public static void addFavoriteOption(ItemOptions menu, String link) {
        if (!allowed(link)) return;
        int label = read().contains(link) ? R.string.RegramUnpinSetting : R.string.AddToFavorites;
        menu.add(R.drawable.msg_fave, getString(label), () -> toggleFavorite(read(), link));
    }

    private static ArrayList<SettingsSearchResult> commands(BaseFragment host) {
        String path = getString(R.string.RegramCommands);
        ArrayList<SettingsSearchResult> commands = new ArrayList<>();
        commands.add(new SettingsSearchResult(39401, getString(R.string.RegramPluginControl), path,
                getString(R.string.OpenExteraPlugins), R.drawable.msg_plugins, () -> host.presentFragment(new PluginControlActivity())));
        commands.add(new SettingsSearchResult(39402, getString(R.string.RegramSleepTimer), path,
                null, R.drawable.photo_timer, () -> SleepTimer.show(host.getParentActivity(), host.getCurrentAccount())));
        commands.add(new SettingsSearchResult(39405, getString(R.string.RegramLocalNotes), path,
                null, R.drawable.msg_edit, () -> {
                    var page = new app.regram.chats.LocalNotesActivity();
                    page.setCurrentAccount(host.getCurrentAccount());
                    host.presentFragment(page);
                }));
        commands.add(new SettingsSearchResult(39412, getString(R.string.RegramMusicSound), path,
                null, R.drawable.msg_settings_old, () -> app.regram.player.MusicSoundDialog.show(host.getParentActivity(), host.getResourceProvider())));
        commands.add(new SettingsSearchResult(39411, getString(R.string.RegramTemplates), path,
                null, R.drawable.msg_edit, () -> {
                    var page = new app.regram.chats.ReplyTemplatesActivity();
                    page.setCurrentAccount(host.getCurrentAccount());
                    host.presentFragment(page);
                }));
        commands.add(new SettingsSearchResult(39406, getString(R.string.RegramMusicTitle), path,
                null, R.drawable.msg_filled_data_music, () -> {
                    var page = new app.regram.music.MusicActivity();
                    page.setCurrentAccount(host.getCurrentAccount());
                    host.presentFragment(page);
                }));
        commands.add(new SettingsSearchResult(39409, getString(R.string.RegramPlays), path,
                null, R.drawable.msg_recent, () -> {
                    var page = new app.regram.music.MusicHistoryActivity();
                    page.setCurrentAccount(host.getCurrentAccount());
                    host.presentFragment(page);
                }));
        commands.add(new SettingsSearchResult(39410, getString(R.string.RegramChanges), path,
                null, R.drawable.msg_reset, () -> host.presentFragment(new SettingsHistoryActivity())));
        commands.add(new SettingsSearchResult(39408, getString(R.string.RegramLooks), path,
                null, R.drawable.msg_theme, () -> host.presentFragment(new AppearanceProfilesActivity())));
        commands.add(new SettingsSearchResult(39407, getString(R.string.RegramTabOrder), path,
                null, R.drawable.msg_list, () -> host.presentFragment(new TabOrderActivity())));
        commands.add(new SettingsSearchResult(39403, getString(R.string.TgWsTitle), path,
                null, R.drawable.msg_settings_old, () -> host.presentFragment(new TgWsSettingsActivity())));
        commands.add(new SettingsSearchResult(39404, getString(R.string.RegramReport), path,
                null, R.drawable.msg_share, () -> report(host)));
        return commands;
    }

    private static void report(BaseFragment host) {
        var activity = host.getParentActivity();
        if (activity == null) return;
        // Preview the exact outgoing payload. No account IDs, paths, plugin names or raw logs.
        String text = "re:gram " + BuildVars.BUILD_VERSION_STRING + "\nAndroid " + Build.VERSION.RELEASE
                + " (API " + Build.VERSION.SDK_INT + ")\n" + Build.MANUFACTURER + " " + Build.MODEL
                + "\nTgWsProxy: " + TgWsProxy.state() + "\n\n" + getString(R.string.RegramReportTemplate);
        var field = new org.telegram.ui.Components.EditTextBoldCursor(activity);
        field.setTextSize(16);
        field.setTextColor(host.getThemedColor(org.telegram.ui.ActionBar.Theme.key_dialogTextBlack));
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        int padding = org.telegram.messenger.AndroidUtilities.dp(24);
        field.setPadding(padding, 0, padding, 0);
        field.setMaxLines(12);
        field.setFilters(new android.text.InputFilter[]{ new android.text.InputFilter.LengthFilter(4096) });
        field.setText(text);
        host.showDialog(new AlertDialog.Builder(activity, host.getResourceProvider())
                .setTitle(getString(R.string.RegramReport)).setView(field)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.ShareFile), (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, field.getText().toString());
                    activity.startActivity(Intent.createChooser(intent, getString(R.string.RegramReport)));
                }).create());
    }

    public static Set<String> prepareSearch(BaseFragment host, ArrayList<SettingsSearchResult> results) {
        Set<String> links = read();
        ArrayList<SettingsSearchResult> top = new ArrayList<>();
        top.add(new SettingsSearchResult(39400, getString(R.string.RegramShortcuts), getString(R.string.OpenExtera),
                null, R.drawable.msg_fave, () -> host.presentFragment(new ShortcutsActivity())));
        top.addAll(commands(host));
        results.addAll(0, top);
        if (!links.isEmpty()) results.sort((a, b) -> Boolean.compare(links.contains(b.settingLink), links.contains(a.settingLink)));
        return links;
    }

    @Override protected CharSequence getTitle() { return getString(R.string.RegramShortcuts); }

    @Override public View createView(Context context) {
        View view = super.createView(context);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        return view;
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        Set<String> links = read();
        if (!links.isEmpty()) {
            items.add(UItem.asHeader(getString(R.string.RegramFavorites)));
            LinkedHashMap<String, SettingsSearchResult> index = new LinkedHashMap<>();
            for (var entry : SettingsHelper.onCreateSearchArray(this::presentFragment)) {
                if (links.contains(entry.settingLink)) index.put(entry.settingLink, entry);
            }
            for (String link : links) {
                var entry = index.get(link);
                String row = link.substring(link.lastIndexOf('=') + 1);
                String title = entry == null ? fallbackTitle(row) : entry.searchTitle;
                UItem item = UItem.asButton(items.size(), R.drawable.msg_fave, title);
                // UniversalAdapter treats String in object as a sticker name.
                item.object2 = link;
                items.add(item);
            }
        }
        items.add(UItem.asShadow(getString(R.string.RegramFavoritesHelp)));
        items.add(UItem.asHeader(getString(R.string.RegramCommands)));
        for (var command : commands(this)) {
            UItem item = UItem.asButton(command.guid, command.iconResId, command.searchTitle);
            item.object = command.openRunnable;
            items.add(item);
        }
        items.add(UItem.asShadow());
    }

    private static String fallbackTitle(String row) {
        if ("chipFolders".equals(row)) return getString(R.string.RegramChipFolders);
        if ("tgWsEnabled".equals(row)) return getString(R.string.TgWsEnable);
        String key = Character.toUpperCase(row.charAt(0)) + row.substring(1);
        int res = org.telegram.messenger.LocaleController.getStringResId(key);
        return res == 0 ? key.replace('_', ' ').replaceAll("([a-z])([A-Z])", "$1 $2") : getString(res);
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.object instanceof Runnable action) action.run();
        else if (item.object2 instanceof String link && allowed(link)) {
            SettingsHelper.processDeepLink(getParentActivity(), android.net.Uri.parse(link), this::presentFragment,
                    () -> android.widget.Toast.makeText(view.getContext(), getString(R.string.RegramSettingGone), android.widget.Toast.LENGTH_SHORT).show());
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (!(item.object2 instanceof String link) || !allowed(link)) return false;
        ItemOptions.makeOptions(this, view).add(R.drawable.msg_delete, getString(R.string.RegramUnpinSetting), () -> {
            Set<String> links = read();
            if (links.contains(link)) toggleFavorite(links, link);
            listView.adapter.update(false);
        }).show();
        return true;
    }

    @Override public void onResume() {
        super.onResume();
        if (listView != null) listView.adapter.update(false);
    }
}
