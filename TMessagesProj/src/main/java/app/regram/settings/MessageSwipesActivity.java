package app.regram.settings;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;
import java.util.ArrayList;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;
import app.regram.chats.ChatsConfig;
import app.regram.chats.MessageSwipe;

public final class MessageSwipesActivity extends UniversalFragment {
    private final int[] actions = {MessageSwipe.action(false), MessageSwipe.action(true)};
    private int distance = MessageSwipe.distance();
    private static final int[] LABELS = {R.string.DoubleTapIncoming, R.string.DoubleTapOutgoing, R.string.RegramSwipeDistance};

    @Override protected CharSequence getTitle() { return getString(R.string.OEChatsMessageSwipes); }

    private String[] options(int row) {
        if (row == 2) return new String[]{"40 dp", "50 dp", "60 dp", "70 dp"};
        return new String[]{getString(R.string.Reply), getString(R.string.MessageMenu), getString(R.string.Select), getString(R.string.RegramSwipeOff)};
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        for (int i = 0; i < LABELS.length; i++) {
            items.add(UItem.asButton(i + 1, 0, getString(LABELS[i]), i == 2 ? distance + " dp" : options(i)[actions[i]]));
        }
        items.add(UItem.asShadow(getString(R.string.RegramSwipeHint)));
        items.add(UItem.asButton(-1, R.drawable.ic_ab_done, getString(R.string.Apply)));
        items.add(UItem.asButton(-2, R.drawable.msg_reset, getString(R.string.Reset)));
        items.add(UItem.asShadow());
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -1) {
            ChatsConfig.swipeIncoming.setConfigInt(actions[0]);
            ChatsConfig.swipeOutgoing.setConfigInt(actions[1]);
            ChatsConfig.swipeDistance.setConfigInt(distance);
            finishFragment();
        } else if (item.id == -2) {
            actions[0] = actions[1] = MessageSwipe.REPLY;
            distance = 50;
            listView.adapter.update(true);
        } else if (item.id > 0 && item.id <= LABELS.length) {
            int row = item.id - 1;
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider()).setTitle(getString(LABELS[row]))
                    .setItems(options(row), (d, index) -> {
                        if (row == 2) distance = 40 + 10 * index;
                        else actions[row] = index;
                        listView.adapter.update(true);
                    }).setNegativeButton(getString(R.string.Cancel), null).create());
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) { return false; }
}
