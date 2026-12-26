package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

import tw.nekomimi.nekogram.helpers.MainTabsHelper;

/** Edit a draft. Pager positions must not change in the middle of a drag or a swipe-back. */
public final class TabOrderActivity extends UniversalFragment {
    private static final String KEY = "regramTabOrder1";
    private String draft = loadOrder();

    public static String loadOrder() {
        return MainTabsHelper.setOrder(MessagesController.getGlobalMainSettings().getString(KEY, MainTabsHelper.DEFAULT_ORDER));
    }

    @Override protected CharSequence getTitle() { return getString(R.string.RegramTabOrder); }

    @Override public View createView(Context context) {
        View view = super.createView(context);
        listView.setSections();
        listView.adapter.setApplyBackground(false);
        listView.listenReorder((section, rows) -> {
            StringBuilder result = new StringBuilder();
            for (UItem row : rows) result.append((char) row.id);
            if (result.length() == draft.length()) draft = result.toString();
        });
        listView.allowReorder(true);
        listView.setReorderClampToSection(true);
        return view;
    }

    private int label(char slot) {
        return switch (slot) {
            case 'c' -> MainTabsHelper.isFeedTabShown()
                    ? (getMessagesController().newsFeedAllowed() ? R.string.NewsTitle : R.string.Feed) : R.string.MainTabsContacts;
            case 's' -> MainTabsHelper.isCallsTabShown(currentAccount) ? R.string.MainTabsCalls : R.string.Settings;
            case 'm' -> R.string.RegramMusicTitle;
            case 'p' -> R.string.MainTabsProfile;
            default -> R.string.OpenExteraPlugins;
        };
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asButton(-3, R.drawable.msg_discussion, getString(R.string.MainTabsChats)).setEnabled(false));
        adapter.reorderSectionStart();
        for (int i = 0; i < draft.length(); i++) {
            char slot = draft.charAt(i);
            items.add(UItem.asButton(slot, R.drawable.msg_list, getString(label(slot)),
                    MainTabsHelper.visible(slot) ? "" : getString(R.string.RegramTabHidden)));
        }
        adapter.reorderSectionEnd();
        items.add(UItem.asShadow(getString(R.string.RegramTabOrderHint)));
        items.add(UItem.asButton(-1, R.drawable.ic_ab_done, getString(R.string.Apply)));
        items.add(UItem.asButton(-2, R.drawable.msg_reset, getString(R.string.Reset)));
        items.add(UItem.asShadow());
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (listView.isReordering()) return;
        if (item.id == -1) {
            if (!draft.equals(MainTabsHelper.order())) {
                var editor = MessagesController.getGlobalMainSettings().edit();
                if (draft.equals(MainTabsHelper.DEFAULT_ORDER)) editor.remove(KEY);
                else editor.putString(KEY, draft);
                editor.apply();
                MainTabsHelper.setOrder(draft);
                if (getParentLayout() != null) getParentLayout().rebuildFragments(0);
            }
            finishFragment();
        } else if (item.id == -2) {
            draft = MainTabsHelper.DEFAULT_ORDER;
            listView.adapter.update(true);
        } else if (draft.indexOf(item.id) >= 0) {
            String[] positions = new String[draft.length()];
            for (int i = 0; i < positions.length; i++) positions[i] = (i + 2) + " · " + getString(label(draft.charAt(i)));
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(R.string.RegramTabMove))
                    .setItems(positions, (d, target) -> {
                        int from = draft.indexOf(item.id);
                        draft = new StringBuilder(draft).deleteCharAt(from).insert(target, (char) item.id).toString();
                        listView.adapter.update(true);
                    }).setNegativeButton(getString(R.string.Cancel), null).create());
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) { return false; }
}
