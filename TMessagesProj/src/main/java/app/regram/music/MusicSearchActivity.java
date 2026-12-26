package app.regram.music;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.LaunchActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;

import app.regram.player.CoverImage;
import app.regram.player.PlayerActions;
import app.regram.player.PlayerIcon;
import app.regram.player.PlayerMiniView;
import app.regram.player.PlayerSheet;

/** Native provider result lists sharing the library and Telegram's audio player. No browser/WebView. */
public final class MusicSearchActivity extends BaseFragment implements MusicLibrary.Listener {
    private MusicLibrary library;
    private MusicLibrary.Search search;
    private MusicOnline.Request onlineRequest;
    private String query = "";
    private int provider, generation, onlineLimit = 30;
    private boolean initializing, destroyed, onlineBusy, onlineEnd;
    private String onlineError;
    private long openWhenPlayingId;
    private ActionBarMenuItem searchField;
    private MusicTheme musicTheme;
    // Index 0 searches Telegram; external source keys are shared with the Python adapter.
    private static final String[] SOURCES = {"", "sc", "yt", "bc"};
    private final TextView[] chips = new TextView[SOURCES.length];
    private TextView hint;
    private RecyclerView results;
    private ResultsAdapter adapter;
    private ProgressBar progress;
    private PlayerMiniView miniPlayer;
    private final ArrayList<MusicLibrary.Track> tracks = new ArrayList<>();
    private final ArrayList<MessageObject> onlineResults = new ArrayList<>();
    private final Runnable debounce = this::performSearch;

    @Override public boolean onFragmentCreate() {
        library = MusicLibrary.getInstance(currentAccount); library.addListener(this);
        return super.onFragmentCreate();
    }
    private void cancelSearch() {
        ++generation;
        AndroidUtilities.cancelRunOnUIThread(debounce);
        if (search != null) { search.close(); search = null; }
        if (onlineRequest != null) { onlineRequest.close(); onlineRequest = null; }
        onlineBusy = false;
        if (progress != null) progress.setVisibility(View.GONE);
    }
    @Override public void onFragmentDestroy() {
        destroyed = true; cancelSearch(); library.removeListener(this);
        super.onFragmentDestroy();
    }
    private int color(int key) { return musicTheme.getColor(key); }
    @Override public boolean isLightStatusBar() { return musicTheme != null && !musicTheme.colors.dark; }

    @Override public View createView(Context context) {
        initializing = true; cancelSearch();
        musicTheme = new MusicTheme(getResourceProvider()); setHasOwnBackground(true);
        actionBar.setCastShadows(false); actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(getString(R.string.RegramMusicTitle));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        searchField = actionBar.createMenu().addItem(1, R.drawable.ic_ab_search_solar)
                .setIsSearchField(true).setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                    @Override public void onTextChanged(EditText field) {
                        if (initializing) return;
                        query = field.getText().toString().trim();
                        cancelSearch(); onlineResults.clear(); onlineError = null; onlineEnd = false;
                        rebuildResults(); updateHint();
                        if (!query.isEmpty()) AndroidUtilities.runOnUIThread(debounce, 400);
                    }
                    @Override public void onSearchPressed(EditText field) {
                        AndroidUtilities.hideKeyboard(field); performSearch();
                    }
                    @Override public boolean canCollapseSearch() { finishFragment(); return false; }
                });
        searchField.setSearchFieldHint(getString(R.string.RegramMusicSearchHint));
        searchField.getSearchField().setTextSize(18);
        searchField.getSearchField().setTypeface(AndroidUtilities.bold());
        LinearLayout root = new LinearLayout(context); root.setOrientation(LinearLayout.VERTICAL);
        HorizontalScrollView tabs = new HorizontalScrollView(context); tabs.setHorizontalScrollBarEnabled(false); tabs.setFillViewport(true);
        LinearLayout tabContent = new LinearLayout(context); tabContent.setPadding(dp(12), dp(12), dp(12), dp(8));
        String[] labels = {getString(R.string.RegramMusicTelegram), "SoundCloud", "YouTube Music", "Bandcamp"};
        for (int i = 0; i < chips.length; i++) {
            final int index = i;
            TextView chip = new TextView(context); chip.setText(labels[i]); chip.setTextSize(14);
            chip.setTypeface(AndroidUtilities.bold()); chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(16), 0, dp(16), 0); chip.setIncludeFontPadding(false); chip.setMinHeight(dp(40));
            chip.setOnClickListener(v -> setProvider(index)); chips[i] = chip;
            tabContent.addView(chip, LayoutHelper.createLinear(-2, 40, 4, 0, 4, 0));
        }
        tabs.addView(tabContent); root.addView(tabs, LayoutHelper.createLinear(-1, -2));
        hint = new TextView(context); hint.setTextSize(14); hint.setGravity(Gravity.CENTER);
        hint.setTypeface(AndroidUtilities.bold()); hint.setIncludeFontPadding(false);
        hint.setPadding(dp(32), dp(24), dp(32), dp(12)); root.addView(hint, LayoutHelper.createLinear(-1, -2));
        progress = new ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal); progress.setIndeterminate(true);
        progress.setVisibility(View.GONE); root.addView(progress, LayoutHelper.createLinear(-1, 3));
        results = new RecyclerView(context); results.setLayoutManager(new LinearLayoutManager(context));
        results.setAdapter(adapter = new ResultsAdapter()); results.setClipToPadding(false); results.setPadding(0, 0, 0, dp(24));
        results.setItemAnimator(null);
        results.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                if (dy > 0 && !query.isEmpty() && ((LinearLayoutManager) recycler.getLayoutManager()).findLastVisibleItemPosition() >= adapter.getItemCount() - 4) {
                    if (provider == 0 && search != null && !search.failed && !search.busy && !search.end) loadMore();
                    else if (provider != 0 && !onlineBusy && !onlineEnd && onlineError == null) loadMore();
                }
            }
        });
        root.addView(results, new LinearLayout.LayoutParams(-1, 0, 1));
        FrameLayout screen = new FrameLayout(context);
        screen.addView(root, LayoutHelper.createFrame(-1, -1));
        miniPlayer = new PlayerMiniView(context, this, getResourceProvider());
        miniPlayer.setOffsetListener(() -> results.setPadding(0, 0, 0, dp(24) + miniPlayer.getTargetOffset(false)));
        screen.addView(miniPlayer, LayoutHelper.createFrame(-1, PlayerMiniView.HEIGHT_DP + 16, Gravity.BOTTOM));
        miniPlayer.setHostPosition(0, 1);
        fragmentView = screen;
        searchField.openSearch(false); searchField.getSearchField().setText(query);
        searchField.getSearchField().setSelection(searchField.getSearchField().length());
        initializing = false; applyTheme(); updateHint(); performSearch();
        return screen;
    }

    @Override public void onTransitionAnimationEnd(boolean isOpen, boolean backward) {
        super.onTransitionAnimationEnd(isOpen, backward);
        if (isOpen && !backward && searchField != null) {
            searchField.getSearchField().requestFocus(); AndroidUtilities.showKeyboard(searchField.getSearchField());
        }
    }
    private void applyTheme() {
        fragmentView.setBackgroundColor(musicTheme.colors.surface); actionBar.setBackgroundColor(musicTheme.colors.surface);
        actionBar.setItemsColor(musicTheme.colors.onSurfaceVariant, false);
        actionBar.setSearchTextColor(musicTheme.colors.onSurface, false);
        actionBar.setSearchTextColor(musicTheme.colors.onSurfaceVariant, true); actionBar.setSearchCursorColor(musicTheme.colors.primary);
        hint.setTextColor(musicTheme.colors.onSurfaceVariant);
        for (int i = 0; i < chips.length; i++) {
            boolean active = i == provider; chips[i].setSelected(active);
            chips[i].setTextColor(active ? musicTheme.colors.onPrimary : musicTheme.colors.onSurface);
            chips[i].setBackground(Theme.createRoundRectDrawable(dp(28), active ? musicTheme.colors.primary : musicTheme.colors.surfaceContainer));
        }
    }
    private void setProvider(int index) {
        if (index == provider) return;
        cancelSearch(); provider = index; onlineResults.clear(); onlineError = null; onlineEnd = false;
        applyTheme(); updateHint(); performSearch();
    }
    private void updateHint() {
        if (hint == null) return;
        hint.setText(getString(R.string.RegramMusicSearchInfo)); hint.setVisibility(query.isEmpty() ? View.VISIBLE : View.GONE);
    }
    private void performSearch() {
        if (destroyed || adapter == null) return;
        cancelSearch(); onlineResults.clear(); onlineError = null; onlineEnd = false; onlineLimit = 30;
        if (!query.isEmpty()) {
            if (provider == 0) { search = library.search(query); loadMore(); }
            else searchOnline();
        }
        rebuildResults();
    }
    private void loadMore() {
        if (provider != 0) {
            if (!onlineBusy && !onlineEnd && !query.isEmpty()) {
                if (onlineError == null && !onlineResults.isEmpty()) onlineLimit = Math.min(100, onlineLimit + 30);
                searchOnline();
            }
            return;
        }
        if (search == null || search.busy || search.end) return;
        progress.setVisibility(View.VISIBLE);
        search.next(() -> { if (!destroyed) { progress.setVisibility(View.GONE); rebuildResults(); } });
        rebuildResults();
    }
    private void searchOnline() {
        final int requestGeneration = ++generation;
        if (onlineRequest != null) onlineRequest.close();
        onlineBusy = true; onlineError = null; progress.setVisibility(View.VISIBLE); rebuildResults();
        onlineRequest = library.online().search(SOURCES[provider], query, onlineLimit, result -> {
            if (destroyed || requestGeneration != generation) return;
            onlineBusy = false; onlineRequest = null; onlineError = result.error;
            progress.setVisibility(View.GONE);
            if (result.ok()) {
                onlineResults.clear(); onlineResults.addAll(result.messages);
                onlineEnd = onlineResults.size() < onlineLimit || onlineLimit >= 100;
            }
            rebuildResults();
        });
    }
    private void rebuildResults() {
        if (adapter == null) return;
        tracks.clear(); HashSet<Long> known = new HashSet<>();
        if (!query.isEmpty()) {
            if (provider == 0) {
                String needle = query.toLowerCase(Locale.ROOT);
                for (MusicLibrary.Track track : library.state().tracks) if (track.matches(needle) && known.add(track.id)) tracks.add(track);
                if (search != null) for (MessageObject message : search.results) if (known.add(message.getDocument().id)) tracks.add(library.resolve(message));
            } else for (MessageObject message : onlineResults) if (known.add(message.getDocument().id)) tracks.add(library.resolve(message));
        }
        adapter.notifyDataSetChanged();
    }
    @Override public void onResume() {
        super.onResume();
        if (fragmentView != null) {
            musicTheme = new MusicTheme(getResourceProvider()); applyTheme(); rebuildResults();
            if (miniPlayer != null) miniPlayer.update(true);
        }
    }
    @Override public void onPause() { openWhenPlayingId = 0; super.onPause(); }
    @Override public void onMusicLibraryChanged() { rebuildResults(); maybeOpenPlayer(); }
    @Override public void onMusicPlaybackChanged() { maybeOpenPlayer(); }
    private void maybeOpenPlayer() {
        if (openWhenPlayingId == 0 || destroyed) return;
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        if (playing == null || playing.currentAccount != currentAccount || playing.getDocument() == null || playing.getDocument().id != openWhenPlayingId) return;
        openWhenPlayingId = 0;
        if (getParentActivity() instanceof LaunchActivity) showDialog(new PlayerSheet(getParentActivity(), getResourceProvider()));
    }
    @Override public void onMusicLibraryError(int stringId) {
        openWhenPlayingId = 0;
        if (fragmentView != null && getParentActivity() != null) BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(stringId)).show();
    }

    private final class ResultsAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        @Override public int getItemCount() { return query.isEmpty() ? 0 : tracks.size() + 1; }
        @Override public int getItemViewType(int position) { return position < tracks.size() ? 0 : 1; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            View view;
            if (type == 0) view = new ResultCell(parent.getContext());
            else {
                TextView label = new TextView(parent.getContext()); label.setGravity(Gravity.CENTER); label.setTextSize(14);
                label.setPadding(dp(20), dp(24), dp(20), dp(24)); view = label;
            }
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2);
            if (type == 0) { params.leftMargin = params.rightMargin = dp(MusicLayout.SIDE); params.bottomMargin = dp(2); }
            view.setLayoutParams(params); return new RecyclerView.ViewHolder(view) {};
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (position < tracks.size()) ((ResultCell) holder.itemView).bind(tracks.get(position), position == 0, position == tracks.size() - 1);
            else {
                TextView label = (TextView) holder.itemView;
                boolean busy = provider == 0 ? search != null && search.busy : onlineBusy;
                boolean failed = provider == 0 ? search != null && search.failed : onlineError != null;
                boolean end = provider == 0 ? search != null && search.end : onlineEnd;
                label.setText(getString(busy ? R.string.Loading : failed ? provider == 0 ? R.string.RegramMusicRetry : MusicLibrary.onlineError(onlineError)
                        : tracks.isEmpty() ? R.string.RegramMusicNoResults : end ? R.string.RegramMusicEnd : R.string.RegramMusicLoadMore));
                label.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText));
                label.setOnClickListener(v -> { if (provider == 0 && search == null) performSearch(); else loadMore(); });
            }
        }
    }
    private final class ResultCell extends FrameLayout {
        final CoverImage cover;
        final TextView title, artist;
        final ImageView like, more;
        ResultCell(Context context) {
            super(context); setMinimumHeight(dp(MusicLayout.TRACK_HEIGHT));
            boolean rtl = org.telegram.messenger.LocaleController.isRTL;
            int start = rtl ? Gravity.RIGHT : Gravity.LEFT, end = rtl ? Gravity.LEFT : Gravity.RIGHT;
            cover = new CoverImage(context, 24); cover.setRadius(dp(12));
            addView(cover, LayoutHelper.createFrame(MusicLayout.TRACK_COVER, MusicLayout.TRACK_COVER, start | Gravity.CENTER_VERTICAL, rtl ? 0 : 12, 0, rtl ? 12 : 0, 0));
            LinearLayout labels = new LinearLayout(context); labels.setOrientation(LinearLayout.VERTICAL);
            title = new TextView(context); title.setTextSize(16); title.setTypeface(AndroidUtilities.bold()); title.setSingleLine(); title.setEllipsize(TextUtils.TruncateAt.END);
            artist = new TextView(context); artist.setTextSize(14); artist.setTypeface(AndroidUtilities.bold()); artist.setSingleLine(); artist.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title); labels.addView(artist, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
            addView(labels, LayoutHelper.createFrame(-1, -2, Gravity.CENTER_VERTICAL, rtl ? 92 : 76, 0, rtl ? 76 : 92, 0));
            like = new ImageView(context); like.setScaleType(ImageView.ScaleType.CENTER);
            addView(like, LayoutHelper.createFrame(48, 48, end | Gravity.CENTER_VERTICAL, rtl ? 36 : 0, 0, rtl ? 0 : 36, 0));
            more = new ImageView(context); more.setImageResource(R.drawable.ic_ab_other); more.setScaleType(ImageView.ScaleType.CENTER);
            more.setContentDescription(getString(R.string.AccDescrMoreOptions)); addView(more, LayoutHelper.createFrame(36, 48, end | Gravity.CENTER_VERTICAL));
        }
        void bind(MusicLibrary.Track track, boolean first, boolean last) {
            setBackground(Theme.createRoundRectDrawable(dp(MusicLayout.topRadius(first)), dp(MusicLayout.bottomRadius(last)), musicTheme.colors.surfaceContainer));
            cover.setColors(musicTheme.colors.surface, musicTheme.colors.onSurfaceVariant); cover.setMessage(track.message);
            title.setText(track.title()); title.setTextColor(musicTheme.colors.onSurface);
            int duration = Math.max(0, (int) track.message.getDuration());
            artist.setText(track.artist() + (duration > 0 ? " · " + AndroidUtilities.formatShortDuration(duration) : "")
                    + (library.isDownloading(track) ? " · " + getString(R.string.RegramMusicDownloading) : ""));
            artist.setTextColor(musicTheme.colors.onSurfaceVariant);
            boolean liked = library.isLiked(track);
            PlayerIcon icon = liked ? PlayerIcon.fill(PlayerIcon.HEART, 24) : PlayerIcon.stroke(PlayerIcon.HEART, 24);
            icon.setColor(liked ? musicTheme.colors.primary : musicTheme.colors.onSurfaceVariant); like.setImageDrawable(icon);
            like.setContentDescription(getString(liked ? R.string.RegramMusicUnlike : R.string.RegramMusicLike));
            like.setOnClickListener(v -> library.toggleLike(library.resolve(track.message)));
            more.setColorFilter(musicTheme.colors.onSurfaceVariant); more.setOnClickListener(v -> showTrackOptions(track));
            setOnClickListener(v -> { openWhenPlayingId = track.id; library.play(new ArrayList<>(tracks), track); maybeOpenPlayer(); });
            setOnLongClickListener(v -> { showTrackOptions(track); return true; });
        }
    }
    private void showTrackOptions(MusicLibrary.Track track) {
        if (getParentActivity() == null) return;
        ArrayList<CharSequence> labels = new ArrayList<>(); ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.RegramMusicAddToPlaylist)); actions.add(() -> choosePlaylist(track));
        if (!PlayerActions.noForwards(track.message)) {
            labels.add(getString(track.offline() ? R.string.RegramMusicRemoveDownload : R.string.RegramMusicDownload));
            actions.add(() -> { if (track.offline()) library.removeDownload(track); else library.download(track); });
        }
        if (!MusicOnline.isExternal(track.message)) {
            labels.add(getString(R.string.RegramMusicShowInChat)); actions.add(() -> {
                if (getParentActivity() instanceof LaunchActivity) PlayerActions.showInChat((LaunchActivity) getParentActivity(), track.message);
            });
        }
        showDialog(new AlertDialog.Builder(getParentActivity(), musicTheme).setTitle(track.title())
                .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> actions.get(which).run()).create());
    }
    private void choosePlaylist(MusicLibrary.Track track) {
        ArrayList<CharSequence> labels = new ArrayList<>(); labels.add(getString(R.string.RegramMusicNewPlaylist));
        ArrayList<MusicLibrary.Playlist> playlists = new ArrayList<>(library.state().playlists);
        for (MusicLibrary.Playlist playlist : playlists) labels.add(playlist.name);
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), musicTheme).setTitle(getString(R.string.RegramMusicAddToPlaylist));
        builder.setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
            if (which > 0) library.addToPlaylist(playlists.get(which - 1).id, track);
            else showDialog(new MusicPlaylistDialog(getParentActivity(), musicTheme, getString(R.string.RegramMusicNewPlaylist), null,
                    name -> library.createPlaylist(name, track)));
        });
        showDialog(builder.create());
    }
}
