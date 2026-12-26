package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;
import java.util.ArrayList;
import java.util.Locale;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import org.telegram.ui.Stories.StoriesUtilities;
import app.regram.appearance.SettingsHistory;
import app.regram.appearance.SettingsHistory.Change;
import app.regram.appearance.SettingsHistory.Delta;

public final class SettingsHistoryActivity extends UniversalFragment {
    @Override protected CharSequence getTitle() { return getString(R.string.RegramChanges); }

    private static String label(Delta d) {
        int id = switch (d.key()) {
            case "RegramSwipeIn" -> R.string.RegramSwipeIn;
            case "RegramSwipeOut" -> R.string.RegramSwipeOut;
            case "RegramSwipeDp" -> R.string.RegramSwipeDistance;
            case "dontScrollOnSend" -> R.string.DontScrollOnSend;
            default -> LocaleController.getStringResId(d.key());
        };
        return id == 0 ? d.key() : getString(id);
    }

    private static String value(Delta d, int n) {
        if (d.flag()) return getString(n == 1 ? R.string.NotificationsOn : R.string.NotificationsOff);
        if (d.key().endsWith("Color")) return n == 0 ? getString(R.string.RegramQuickOriginal) : String.format(Locale.US, "#%06X", n & 0xffffff);
        return switch (d.key()) {
            case "RegramSwipeIn", "RegramSwipeOut" -> getString(new int[]{R.string.Reply, R.string.MessageMenu, R.string.Select, R.string.RegramSwipeOff}[n]);
            case "RegramMentionPosition" -> getString(new int[]{R.string.RegramMentionBefore, R.string.RegramMentionAfter, R.string.RegramMentionInstead}[n]);
            case "RegramMentionSize" -> getString(new int[]{R.string.RegramMentionSmall, R.string.RegramMentionMedium, R.string.RegramMentionLarge}[n]);
            case "RegramMonoSource" -> getString(new int[]{R.string.RegramMonoButton, R.string.RegramMonoAccent, R.string.RegramMonoHeader,
                    R.string.RegramMonoLinks, R.string.RegramMonoFloating, R.string.RegramMonoOutgoing, R.string.RegramMonoCustomColor}[n]);
            case "RegramRadiusIn", "RegramRadiusOut", "RegramRadiusJoined", "RegramSwipeDp", "RegramQuickBubbleRadius",
                    "RegramQuickFolderRadius", "RegramQuickNavigationRadius" -> n < 0 ? getString(R.string.RegramRadiusAuto) : n + " dp";
            default -> n == -1 && d.key().endsWith("Transparency") ? getString(R.string.RegramQuickLinked) : n + "%";
        };
    }

    private static String diff(Delta d) { return value(d, d.before) + " → " + value(d, d.after); }

    @Override public void onResume() {
        super.onResume();
        if (listView != null) listView.adapter.update(false);
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        SettingsHistory.start();
        items.add(UItem.asCheck(-1, getString(R.string.RegramRecordChanges)).setChecked(SettingsHistory.enabled()));
        items.add(UItem.asButton(-2, R.drawable.msg_delete, getString(R.string.ClearHistory)));
        items.add(UItem.asShadow(getString(R.string.RegramChangesHint)));
        var changes = SettingsHistory.entries();
        if (changes.isEmpty()) items.add(UItem.asShadow(getString(R.string.RegramNoRecordedChanges)));
        for (Change change : changes) {
            int size = change.values().size();
            Delta first = change.values().get(0);
            String title = label(first) + (size > 1 ? " +" + (size - 1) : "");
            String time = LocaleController.formatDateTime(change.when / 1000, true);
            UItem item = UItem.asButtonWithSubtext(items.size(), R.drawable.msg_recent, title, time + " · " + diff(first), 0, 64);
            item.object2 = change;
            items.add(item);
        }
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -1) {
            SettingsHistory.setEnabled(!SettingsHistory.enabled());
            listView.adapter.update(false);
        } else if (item.id == -2) {
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.ClearHistory))
                    .setMessage(getString(R.string.RegramClearChangesHint)).setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.Clear), (d, w) -> { SettingsHistory.clear(); listView.adapter.update(false); }).create());
        } else if (item.object2 instanceof Change change) {
            StringBuilder details = new StringBuilder();
            for (Delta d : change.values()) details.append(label(d)).append("\n").append(diff(d)).append("\n\n");
            var dialog = new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(LocaleController.formatDateTime(change.when / 1000, true)).setNegativeButton(getString(R.string.Close), null);
            if (SettingsHistory.canUndo(change)) {
                dialog.setPositiveButton(getString(R.string.Undo), (d, w) -> restore(change));
            } else details.append(getString(R.string.RegramChangeStale));
            showDialog(dialog.setMessage(details.toString().trim()).create());
        }
    }

    private void restore(Change change) {
        if (!SettingsHistory.undo(change)) {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(R.string.RegramChangeStale)).show();
            return;
        }
        Theme.applyCommonTheme();
        Theme.applyDialogsTheme();
        Theme.applyChatTheme(false, true);
        StoriesUtilities.updateColors();
        for (int i = 0; i < UserConfig.MAX_ACCOUNT_COUNT; i++) {
            if (!UserConfig.getInstance(i).isClientActivated()) continue;
            NotificationCenter.getInstance(i).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_ALL);
            NotificationCenter.getInstance(i).postNotificationName(NotificationCenter.dialogsNeedReload);
        }
        if (parentLayout != null) parentLayout.rebuildAllFragmentViews(false, false);
        listView.adapter.update(false);
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) { return false; }
}
