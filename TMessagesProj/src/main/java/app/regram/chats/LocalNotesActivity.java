package app.regram.chats;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputFilter;
import android.text.InputType;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** Private per-account notes, independent of Telegram's synced contact notes. */
public final class LocalNotesActivity extends UniversalFragment {
    private static final Pattern TAG = Pattern.compile("(?<![\\p{L}\\p{N}_])#[\\p{L}\\p{N}_]{1,48}(?![\\p{L}\\p{N}_])");
    private final TreeSet<String> tags = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private String filter;

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences("regram_local_notes", Context.MODE_PRIVATE);
    }

    private static String prefix(int account, long owner) { return account + ":" + owner + ":"; }

    public static void clearAccount(int account, long owner) {
        if (owner == 0) return;
        String prefix = prefix(account, owner);
        var store = prefs();
        var editor = store.edit();
        for (String key : store.getAll().keySet()) if (key.startsWith(prefix)) editor.remove(key);
        editor.apply();
    }

    public static void edit(BaseFragment host, long peer, Runnable changed) {
        long owner = host.getUserConfig().getClientUserId();
        if (owner == 0 || peer <= 0 || host.getParentActivity() == null) return;
        String key = prefix(host.getCurrentAccount(), owner) + peer;
        EditTextBoldCursor field = new EditTextBoldCursor(host.getParentActivity());
        field.setTextSize(16);
        field.setTextColor(host.getThemedColor(Theme.key_dialogTextBlack));
        field.setHintTextColor(host.getThemedColor(Theme.key_windowBackgroundWhiteHintText));
        field.setHint(getString(R.string.RegramNoteHint));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setMaxLines(8);
        field.setFilters(new InputFilter[] { new InputFilter.LengthFilter(2048) });
        field.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(8));
        field.setText(prefs().getString(key, ""));
        field.setSelection(field.length());
        AlertDialog dialog = new AlertDialog.Builder(host.getParentActivity(), host.getResourceProvider())
                .setTitle(getString(R.string.RegramLocalNote)).setView(field)
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Save), (d, w) -> {
                    if (owner != host.getUserConfig().getClientUserId()) return;
                    String value = field.getText().toString().trim();
                    if (value.isEmpty()) prefs().edit().remove(key).apply();
                    else prefs().edit().putString(key, value).apply();
                    if (changed != null) changed.run();
                }).create();
        dialog.setOnShowListener(d -> {
            field.requestFocus();
            AndroidUtilities.showKeyboard(field);
        });
        host.showDialog(dialog);
    }

    @Override protected CharSequence getTitle() { return getString(R.string.RegramLocalNotes); }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        String prefix = prefix(currentAccount, getUserConfig().getClientUserId());
        TreeMap<Long, String> notes = new TreeMap<>();
        tags.clear();
        for (var entry : prefs().getAll().entrySet()) {
            if (!entry.getKey().startsWith(prefix) || !(entry.getValue() instanceof String value)) continue;
            boolean matches = filter == null;
            var matcher = TAG.matcher(value);
            while (matcher.find()) {
                tags.add(matcher.group());
                if (matcher.group().equalsIgnoreCase(filter)) matches = true;
            }
            if (matches) notes.put(Long.parseLong(entry.getKey().substring(prefix.length())), value);
        }
        if (!tags.isEmpty() || filter != null) items.add(UItem.asButton(-1, R.drawable.msg_list, getString(R.string.RegramTags), filter));
        items.add(UItem.asShadow(getString(R.string.RegramNotesHelp)));
        for (var entry : notes.entrySet()) {
            var user = getMessagesController().getUser(entry.getKey());
            String title = user == null ? Long.toString(entry.getKey()) : UserObject.getUserName(user);
            UItem item = UItem.asButtonWithSubtext(items.size(), R.drawable.msg_edit, title,
                    entry.getValue().replace('\n', ' '), 0, 64);
            item.object = entry.getKey();
            items.add(item);
        }
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -1) {
            ArrayList<String> choices = new ArrayList<>(tags);
            choices.add(0, getString(R.string.RegramMusicAll));
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.RegramTags))
                    .setItems(choices.toArray(new String[0]), (d, i) -> {
                        filter = i == 0 ? null : choices.get(i);
                        listView.adapter.update(false);
                    }).create());
        } else if (item.object instanceof Long peer) edit(this, peer, () -> listView.adapter.update(false));
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) { return false; }
}
