package app.regram.music;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

/** The event log is loaded only while visible. Entries refer to the current account's library. */
public final class MusicHistoryActivity extends UniversalFragment implements MusicLibrary.Listener {
    private MusicLibrary library;
    private ArrayList<MusicDatabase.Play> plays;
    private boolean ranked, active, failed;
    private int request;

    @Override protected CharSequence getTitle() { return getString(R.string.RegramPlays); }

    @Override public void onResume() {
        super.onResume();
        library = MusicLibrary.getInstance(currentAccount);
        library.addListener(this);
        active = true;
        reload();
    }

    @Override public void onPause() {
        active = false;
        request++;
        if (library != null) library.removeListener(this);
        AndroidUtilities.cancelRunOnUIThread(redraw);
        super.onPause();
    }

    private final Runnable redraw = new Runnable() {
        @Override public void run() {
            if (!active || listView == null) return;
            if (listView.isComputingLayout() || listView.getScrollState() != 0) {
                AndroidUtilities.runOnUIThread(this, 80);
            } else listView.adapter.update(false);
        }
    };

    private void refresh() {
        AndroidUtilities.cancelRunOnUIThread(redraw);
        AndroidUtilities.runOnUIThread(redraw);
    }

    @Override public void onMusicLibraryChanged() { reload(); }
    @Override public void onMusicPlaybackChanged() {} // Pausing/resuming does not add a play.
    @Override public void onMusicLibraryError(int id) {
        if (active && getParentActivity() != null) BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(id)).show();
    }

    private void reload() {
        if (!active) return;
        int token = ++request;
        library.loadPlays(result -> {
            if (!active || token != request) return;
            failed = result == null;
            plays = result;
            refresh();
        });
    }

    static final class Entry {
        final MusicDatabase.Play play;
        int count = 1;
        Entry(MusicDatabase.Play play) { this.play = play; }
    }

    static ArrayList<Entry> entries(ArrayList<MusicDatabase.Play> plays, boolean ranked) {
        ArrayList<Entry> rows = new ArrayList<>();
        if (!ranked) {
            for (var play : plays) rows.add(new Entry(play));
        } else {
            LinkedHashMap<Long, Entry> unique = new LinkedHashMap<>();
            for (var play : plays) {
                Entry entry = unique.get(play.trackId);
                if (entry == null) unique.put(play.trackId, new Entry(play));
                else entry.count++;
            }
            rows.addAll(unique.values());
            // Stable ties: the most recently started track comes first.
            rows.sort((a, b) -> Integer.compare(b.count, a.count));
        }
        return rows;
    }

    @Override protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asCheck(-1, getString(R.string.RegramMostPlayed)).setChecked(ranked));
        items.add(UItem.asButton(-2, R.drawable.msg_delete, getString(R.string.ClearHistory)));
        items.add(UItem.asShadow(getString(ranked ? R.string.RegramMostPlayedHint : R.string.RegramPlaysHint)));
        if (plays == null) {
            if (failed) items.add(UItem.asButton(-3, getString(R.string.RegramMusicRetry)));
            else items.add(UItem.asShadow(getString(R.string.Loading)));
            return;
        }
        int count = 0;
        for (Entry entry : entries(plays, ranked)) {
            MusicLibrary.Track track = library.state().byId.get(entry.play.trackId);
            if (track == null) continue;
            String subtitle = (ranked ? entry.count + "× · " : "") + LocaleController.formatDateTime(entry.play.time / 1000, true) + " · " + track.artist();
            UItem item = UItem.asButtonWithSubtext(++count, R.drawable.msg_filled_data_music, track.title(), subtitle, 0, 64);
            item.object2 = entry.play;
            items.add(item);
        }
        if (count == 0) items.add(UItem.asShadow(getString(R.string.RegramNoPlays)));
    }

    @Override protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -1) {
            ranked = !ranked;
            refresh();
        } else if (item.id == -2) {
            showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                    .setTitle(getString(R.string.RegramClearMusicHistory)).setMessage(getString(R.string.RegramClearMusicHint))
                    .setNegativeButton(getString(R.string.Cancel), null)
                    .setPositiveButton(getString(R.string.Clear), (d, w) -> library.clearHistory()).create());
        } else if (item.id == -3) reload();
        else if (item.object2 instanceof MusicDatabase.Play play) {
            MusicLibrary.Track track = library.state().byId.get(play.trackId);
            if (track == null) return;
            ArrayList<MusicLibrary.Track> queue = new ArrayList<>();
            queue.add(track);
            library.play(queue, track);
        }
    }

    @Override protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (ranked || !(item.object2 instanceof MusicDatabase.Play play)) return false;
        showDialog(new AlertDialog.Builder(getParentActivity(), getResourceProvider())
                .setTitle(getString(R.string.RegramForgetPlay)).setMessage(LocaleController.formatDateTime(play.time / 1000, true))
                .setNegativeButton(getString(R.string.Cancel), null)
                .setPositiveButton(getString(R.string.Delete), (d, w) -> library.forget(play)).create());
        return true;
    }
}
