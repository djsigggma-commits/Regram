package app.regram.music;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Parcelable;
import android.util.SparseArray;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.utils.glass.source.GlassSourceRenderNode;
import org.telegram.ui.LaunchActivity;
import org.telegram.ui.MainTabsActivity;
import org.telegram.ui.MainTabsLayout;

import java.util.ArrayList;

import app.regram.appearance.MainTabsUiHelper;
import app.regram.player.CoverImage;
import app.regram.player.PlayerActions;
import app.regram.player.PlayerIcon;
import app.regram.player.PlayerSheet;

/** Music home and its real collections, sharing Telegram's playback, artwork and mini-player. */
public class MusicActivity extends BaseFragment implements MainTabsActivity.TabFragmentDelegate, MusicLibrary.Listener {
    private static final int HOME = 0, LIKED = 1, RECENT = 2, PLAYLIST = 3, ALL = 4, MIX = 5;
    private static final int[] MIX_NAMES = {R.string.RegramMixOffline, R.string.RegramMixUnplayed,
            R.string.RegramMixRediscover, R.string.RegramMixWeek};
    private static final int TEXT = 0, HEADER = 1, SEARCH = 2, FAVORITES = 3, CAROUSEL = 4, TRACK = 5, PLAYLISTS = 6, ACTION = 7, HOME_TITLE = 8;
    private final boolean hasMainTabs;
    private final int section;
    private final long playlistId;
    private MusicLibrary library;
    private RecyclerListView list;
    private Adapter adapter;
    private int bottomInset, miniPlayerPadding;
    private int topInset = AndroidUtilities.statusBarHeight, leftInset, rightInset;
    private MusicTheme musicTheme;
    private View statusProtection;
    private final int[] location = new int[2];
    private final SparseArray<Parcelable> carouselPositions = new SparseArray<>();
    private final ArrayList<Row> rows = new ArrayList<>();
    private ArrayList<MusicLibrary.Track> visibleTracks = new ArrayList<>();
    private ArrayList<MusicLibrary.Track> recommendations;

    public MusicActivity(boolean hasMainTabs) { this(hasMainTabs, HOME, 0); }
    public MusicActivity() { this(false); }
    private MusicActivity(boolean tabs, int section, long playlistId) {
        hasMainTabs = tabs; this.section = section; this.playlistId = playlistId;
    }

    @Override public boolean onFragmentCreate() {
        library = MusicLibrary.getInstance(currentAccount);
        library.addListener(this);
        return super.onFragmentCreate();
    }
    @Override public void onFragmentDestroy() {
        library.removeListener(this);
        super.onFragmentDestroy();
    }
    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override public boolean isLightStatusBar() { return musicTheme != null && !musicTheme.colors.dark; }
    @Override public View createView(Context context) {
        musicTheme = new MusicTheme(getResourceProvider());
        setHasOwnBackground(true);
        actionBar.setAddToContainer(section != HOME);
        actionBar.setVisibility(section == HOME ? View.GONE : View.VISIBLE);
        actionBar.setCastShadows(false);
        actionBar.setBackgroundColor(musicTheme.colors.surface);
        actionBar.setTitleColor(musicTheme.colors.onSurface);
        actionBar.setItemsColor(musicTheme.colors.onSurface, false);
        if (!hasMainTabs) actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setAllowOverlayTitle(true);
        actionBar.setTitle(title());
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) {
                if (id == -1) finishFragment();
                else if (id == 1) promptPlaylist(null, null);
                else if (id == 2 && !visibleTracks.isEmpty()) library.play(visibleTracks, visibleTracks.get(0));
                else if (id == 3) showPlaylistMenu(library.state().playlist(playlistId));
                else if (id == 5 && section == RECENT) {
                    MusicHistoryActivity page = new MusicHistoryActivity();
                    page.setCurrentAccount(currentAccount);
                    presentFragment(page);
                } else if (id == 4 && section == RECENT) {
                    showDialog(new AlertDialog.Builder(getParentActivity(), musicTheme)
                            .setTitle(getString(R.string.RegramClearMusicHistory)).setMessage(getString(R.string.RegramClearMusicHint))
                            .setNegativeButton(getString(R.string.Cancel), null)
                            .setPositiveButton(getString(R.string.Clear), (d, w) -> library.clearHistory()).create());
                }
            }
        });
        if (section != HOME) {
            actionBar.createMenu().addItem(2, R.drawable.regram_music_tab).setContentDescription(getString(R.string.RegramMusicPlayAll));
            if (section == RECENT) {
                actionBar.createMenu().addItem(5, R.drawable.msg_recent).setContentDescription(getString(R.string.RegramPlays));
                actionBar.createMenu().addItem(4, R.drawable.msg_delete).setContentDescription(getString(R.string.RegramClearMusicHistory));
            }
            if (section == PLAYLIST) actionBar.createMenu().addItem(3, R.drawable.ic_ab_other).setContentDescription(getString(R.string.AccDescrMoreOptions));
        }
        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(color(Theme.key_windowBackgroundGray));
        list = new RecyclerListView(context, musicTheme) {
            // Rows/child buttons own their clicks. Do not let RecyclerListView synthesize pressed/tap events.
            @Override protected boolean allowSelectChildAtPosition(float x, float y) { return false; }
        };
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setAdapter(adapter = new Adapter());
        list.setClipToPadding(false);
        list.setVerticalScrollBarEnabled(false);
        root.addView(list, LayoutHelper.createFrame(-1, -1));
        if (section == HOME) {
            statusProtection = new View(context);
            statusProtection.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            statusProtection.setBackgroundColor(musicTheme.colors.surface);
            root.addView(statusProtection, LayoutHelper.createFrame(-1, topInset / AndroidUtilities.density, Gravity.TOP));
        }
        fragmentView = root;
        if (hasMainTabs) {
            // Bounded capture shared with Settings/Contacts, without replacing our home header/padding.
            getBaseSimpleGlass().setViews(root, list, null, musicTheme);
        }
        buildRows(); updatePadding();
        if (section == HOME || section == ALL) library.loadMore(false);
        return root;
    }
    @Override public void onResume() {
        super.onResume();
        if (fragmentView != null) {
            musicTheme = new MusicTheme(getResourceProvider());
            fragmentView.setBackgroundColor(musicTheme.colors.surface);
            if (statusProtection != null) statusProtection.setBackgroundColor(musicTheme.colors.surface);
            actionBar.setBackgroundColor(musicTheme.colors.surface);
            actionBar.setTitleColor(musicTheme.colors.onSurface);
            actionBar.setItemsColor(musicTheme.colors.onSurface, false);
        }
        buildRows();
    }
    @Override public void onMusicLibraryChanged() {
        recommendations = null;
        buildRows();
    }
    @Override public void onMusicPlaybackChanged() {
        if (list == null) return;
        // Only visible track titles depend on playback state; keep carousel views/artwork intact.
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof TrackCell) ((TrackCell) child).updatePlaybackState();
        }
        glassEngine.invalidate();
    }
    @Override public void onMusicLibraryError(int stringId) {
        if (getParentActivity() != null && fragmentView != null) BulletinFactory.of(this).createSimpleBulletin(R.raw.info, getString(stringId)).show();
    }
    private int color(int key) { return musicTheme.getColor(key); }
    private String title() {
        if (section == LIKED) return getString(R.string.RegramMusicLiked);
        if (section == RECENT) return getString(R.string.RegramMusicRecent);
        if (section == MIX) return getString(MIX_NAMES[(int) playlistId]);
        if (section == ALL) return getString(R.string.RegramMusicFromChats);
        if (section == PLAYLIST) {
            MusicLibrary.Playlist playlist = library.state().playlist(playlistId);
            return playlist == null ? getString(R.string.RegramMusicPlaylists) : playlist.name;
        }
        return getString(R.string.RegramMusicTitle);
    }
    private void open(int section, long id) {
        MusicActivity page = new MusicActivity(false, section, id);
        page.setCurrentAccount(currentAccount);
        presentFragment(page);
    }
    private void openSearch() {
        MusicSearchActivity page = new MusicSearchActivity();
        page.setCurrentAccount(currentAccount);
        presentFragment(page);
    }
    private void header(String label, String button, Runnable action) {
        Row row = new Row(HEADER, label); row.actionLabel = button; row.action = action; rows.add(row);
    }
    private void carousel(ArrayList<MusicLibrary.Track> tracks, int key) {
        if (tracks.isEmpty()) rows.add(new Row(TEXT, getString(R.string.RegramMusicCollectionEmpty)));
        else { Row row = new Row(CAROUSEL, ""); row.tracks = tracks; row.carouselKey = key; rows.add(row); }
    }
    private void buildRows() {
        if (adapter == null) return;
        MusicLibrary.Snapshot state = library.state();
        rows.clear();
        if (section == HOME) {
            rows.add(new Row(HOME_TITLE, getString(R.string.RegramMusicTitle)));
            Row search = new Row(SEARCH, getString(R.string.RegramMusicSearchHint)); search.action = this::openSearch; rows.add(search);
            rows.add(new Row(FAVORITES, getString(R.string.RegramMusicLiked)));
            header(getString(R.string.RegramMusicRecent), getString(R.string.RegramMusicAll), () -> open(RECENT, 0));
            ArrayList<MusicLibrary.Track> recent = state.recent();
            if (recent.size() > 12) recent.subList(12, recent.size()).clear();
            carousel(recent, RECENT);
            header(getString(R.string.RegramMusicPlaylists), getString(R.string.RegramMixes), () -> {
                String[] labels = new String[MIX_NAMES.length];
                for (int i = 0; i < labels.length; i++) labels[i] = getString(MIX_NAMES[i]);
                showDialog(new AlertDialog.Builder(getParentActivity(), musicTheme).setTitle(getString(R.string.RegramMixes))
                        .setItems(labels, (d, which) -> open(MIX, which)).create());
            });
            rows.add(new Row(PLAYLISTS, ""));
            header(getString(R.string.RegramMusicForYou), getString(R.string.RegramMusicRefresh), () -> {
                recommendations = library.recommendations(true); buildRows();
            });
            if (recommendations == null) recommendations = library.recommendations(false);
            carousel(recommendations, HOME);
            header(getString(R.string.RegramMusicFromChats), getString(R.string.RegramMusicAll), () -> open(ALL, 0));
            visibleTracks = new ArrayList<>(state.tracks);
            visibleTracks.removeIf(t -> MusicOnline.isExternal(t.message));
        } else if (section == LIKED) visibleTracks = state.liked();
        else if (section == RECENT) visibleTracks = state.recent();
        else if (section == MIX) visibleTracks = state.mix((int) playlistId, System.currentTimeMillis());
        else if (section == PLAYLIST) {
            MusicLibrary.Playlist playlist = state.playlist(playlistId);
            visibleTracks = playlist == null ? new ArrayList<>() : new ArrayList<>(playlist.tracks);
            actionBar.setTitle(title());
        } else {
            visibleTracks = new ArrayList<>(state.tracks);
            visibleTracks.removeIf(t -> MusicOnline.isExternal(t.message));
        }
        for (int i = 0; i < visibleTracks.size(); i++) {
            Row row = new Row(TRACK, ""); row.track = visibleTracks.get(i);
            row.first = i == 0; row.last = i == visibleTracks.size() - 1; rows.add(row);
        }
        if (visibleTracks.isEmpty()) rows.add(new Row(TEXT, getString(section == HOME || section == ALL ? R.string.RegramMusicChatsEmpty : R.string.RegramMusicCollectionEmpty)));
        if (section == HOME || section == ALL) {
            if (library.loading) rows.add(new Row(TEXT, getString(R.string.Loading)));
            else {
                Row more = new Row(ACTION, getString(library.loadError ? R.string.RegramMusicRetry : library.endReached ? R.string.RegramMusicRefresh : R.string.RegramMusicLoadMore));
                more.action = () -> library.loadMore(library.endReached); rows.add(more);
            }
        }
        adapter.notifyDataSetChanged();
        glassEngine.invalidate();
    }

    private TextView text(Context context, int size, boolean bold) {
        TextView view = new TextView(context);
        view.setTextSize(size); view.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
        view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        view.setIncludeFontPadding(false);
        if (bold) view.setTypeface(AndroidUtilities.bold());
        return view;
    }
    private void selectable(View view) { view.setBackground(Theme.createSelectorDrawable(color(Theme.key_listSelector), 2)); }
    private LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context); column.setOrientation(LinearLayout.VERTICAL); return column;
    }

    private final class Adapter extends RecyclerListView.SelectionAdapter {
        // RecyclerListView disables attached roots for ordinary RecyclerView.Adapter instances.
        // Keep roots enabled: their own click/long-click listeners and child buttons handle input.
        @Override public boolean isEnabled(RecyclerView.ViewHolder holder) { return true; }
        @Override public int getItemCount() { return rows.size(); }
        @Override public int getItemViewType(int position) { return rows.get(position).type; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            Context context = parent.getContext();
            View view;
            if (type == TRACK) view = new TrackCell(context);
            else if (type == HOME_TITLE) {
                FrameLayout hero = new FrameLayout(context);
                TextView title = text(context, MusicLayout.TITLE_SP, true);
                title.setText(getString(R.string.RegramMusicTitle));
                title.setSingleLine(); title.setEllipsize(TextUtils.TruncateAt.END);
                boolean rtl = org.telegram.messenger.LocaleController.isRTL;
                int startMargin = hasMainTabs ? 20 : 64;
                hero.addView(title, LayoutHelper.createFrame(-1, 72, Gravity.TOP, rtl ? 76 : startMargin, 0, rtl ? startMargin : 76, 0));
                ImageView add = new ImageView(context); add.setImageResource(R.drawable.msg_add);
                add.setScaleType(ImageView.ScaleType.CENTER); add.setColorFilter(musicTheme.colors.onSecondaryContainer);
                add.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), musicTheme.colors.secondaryContainer,
                        Theme.multAlpha(musicTheme.colors.onSecondaryContainer, 0.15f)));
                add.setContentDescription(getString(R.string.RegramMusicNewPlaylist));
                add.setOnClickListener(v -> promptPlaylist(null, null));
                hero.addView(add, LayoutHelper.createFrame(48, 48, Gravity.END | Gravity.CENTER_VERTICAL, rtl ? 16 : 0, 0, rtl ? 0 : 16, 0));
                if (!hasMainTabs) {
                    ImageView back = new ImageView(context); back.setImageResource(R.drawable.ic_ab_back);
                    back.setScaleType(ImageView.ScaleType.CENTER); back.setColorFilter(musicTheme.colors.onSurface);
                    back.setContentDescription(getString(R.string.AccDescrGoBack)); back.setOnClickListener(v -> finishFragment());
                    hero.addView(back, LayoutHelper.createFrame(48, 48, Gravity.START | Gravity.CENTER_VERTICAL, 8, 0, 8, 0));
                }
                view = hero;
            } else if (type == CAROUSEL || type == PLAYLISTS) {
                view = new Carousel(context);
            } else if (type == HEADER) {
                LinearLayout header = new LinearLayout(context); header.setGravity(Gravity.CENTER_VERTICAL);
                header.setPadding(dp(20), dp(24), dp(16), dp(12));
                TextView title = text(context, 21, true);
                header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
                TextView button = text(context, 14, true); button.setGravity(Gravity.CENTER);
                button.setMinWidth(dp(48)); button.setMinHeight(dp(32)); selectable(button);
                header.addView(button, new LinearLayout.LayoutParams(-2, dp(32))); view = header;
            } else if (type == FAVORITES) {
                LinearLayout box = new LinearLayout(context); box.setGravity(Gravity.CENTER_VERTICAL);
                box.setMinimumHeight(dp(112));
                box.setPadding(dp(24), dp(18), dp(24), dp(18));
                ImageView heart = new ImageView(context); box.addView(heart, LayoutHelper.createLinear(48, 48));
                LinearLayout labels = column(context);
                labels.addView(text(context, 21, true));
                TextView hint = text(context, 14, true); hint.setPadding(0, dp(8), 0, 0); labels.addView(hint);
                LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(0, -2, 1);
                labelParams.setMarginStart(dp(20));
                box.addView(labels, labelParams); view = box;
            } else {
                TextView label = text(context, type == SEARCH ? 17 : 14, true);
                label.setPadding(dp(20), dp(16), dp(20), dp(16));
                label.setMinHeight(dp(type == SEARCH ? MusicLayout.SEARCH_HEIGHT : 48)); view = label;
            }
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(-1, -2);
            if (type == FAVORITES || type == SEARCH || type == TRACK) {
                params.leftMargin = params.rightMargin = dp(MusicLayout.SIDE); params.bottomMargin = dp(type == TRACK ? 2 : type == SEARCH ? 16 : 4);
            }
            view.setLayoutParams(params);
            return new RecyclerView.ViewHolder(view) {};
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row row = rows.get(position); Context context = holder.itemView.getContext();
            if (row.type == TRACK) ((TrackCell) holder.itemView).bind(row.track, row.first, row.last);
            else if (row.type == HEADER) {
                LinearLayout header = (LinearLayout) holder.itemView;
                TextView title = (TextView) header.getChildAt(0), button = (TextView) header.getChildAt(1);
                title.setText(row.label); title.setTextColor(color(Theme.key_windowBackgroundWhiteBlackText));
                button.setText(row.actionLabel); button.setTextColor(color(Theme.key_windowBackgroundWhiteBlueText4));
                button.setVisibility(row.action == null ? View.GONE : View.VISIBLE);
                button.setOnClickListener(row.action == null ? null : v -> row.action.run());
                button.setContentDescription(row.actionLabel == null ? row.label : row.label + ". " + row.actionLabel);
            } else if (row.type == FAVORITES) {
                LinearLayout box = (LinearLayout) holder.itemView;
                int background = musicTheme.colors.primary;
                int foreground = musicTheme.colors.onPrimary;
                GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{background,
                        androidx.core.graphics.ColorUtils.blendARGB(background, musicTheme.colors.surfaceContainer, 0.28f)});
                gradient.setCornerRadius(dp(28));
                box.setBackground(gradient);
                ImageView heart = (ImageView) box.getChildAt(0);
                PlayerIcon icon = PlayerIcon.fill(PlayerIcon.HEART, 40); icon.setColor(foreground); heart.setImageDrawable(icon);
                LinearLayout labels = (LinearLayout) box.getChildAt(1);
                TextView title = (TextView) labels.getChildAt(0), hint = (TextView) labels.getChildAt(1);
                title.setText(row.label); title.setTextColor(foreground);
                hint.setText(getString(R.string.RegramMusicLikedInfo)); hint.setTextColor(foreground);
                box.setOnClickListener(v -> open(LIKED, 0));
                box.setContentDescription(row.label + ". " + getString(R.string.RegramMusicLikedInfo));
            } else if (row.type == CAROUSEL || row.type == PLAYLISTS) {
                ((Carousel) holder.itemView).bind(row);
            } else if (row.type == HOME_TITLE) {
                FrameLayout hero = (FrameLayout) holder.itemView;
                ((TextView) hero.getChildAt(0)).setTextColor(musicTheme.colors.onSurface);
                ImageView add = (ImageView) hero.getChildAt(1);
                add.setColorFilter(musicTheme.colors.onSecondaryContainer);
                add.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(24), musicTheme.colors.secondaryContainer,
                        Theme.multAlpha(musicTheme.colors.onSecondaryContainer, 0.15f)));
                if (!hasMainTabs) ((ImageView) hero.getChildAt(2)).setColorFilter(musicTheme.colors.onSurface);
            } else {
                TextView label = (TextView) holder.itemView; label.setText(row.label);
                label.setTextColor(color(row.type == TEXT || row.type == SEARCH ? Theme.key_windowBackgroundWhiteGrayText : Theme.key_windowBackgroundWhiteBlueText4));
                if (row.type == SEARCH) {
                    label.setBackground(Theme.createRoundRectDrawable(dp(28), color(Theme.key_windowBackgroundWhite)));
                    android.graphics.drawable.Drawable search = context.getResources().getDrawable(R.drawable.ic_ab_search_solar).mutate();
                    search.setColorFilter(color(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN);
                    search.setBounds(0, 0, dp(24), dp(24));
                    label.setCompoundDrawablePadding(dp(12)); label.setCompoundDrawablesRelative(search, null, null, null);
                } else if (row.type == ACTION) selectable(label);
                label.setOnClickListener(row.action == null ? null : v -> row.action.run());
            }
        }
        @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
            if (holder.itemView instanceof Carousel) ((Carousel) holder.itemView).savePosition();
            super.onViewRecycled(holder);
        }
    }

    /** Recycled horizontal rows, not an unbounded LinearLayout rebuilt on every library event. */
    private final class Carousel extends RecyclerView {
        private final LinearLayoutManager manager;
        private final Tiles tiles = new Tiles();
        private Row boundRow;
        private int key = -1, coverSize = MusicLayout.COVER;
        private final ArrayList<MusicLibrary.Playlist> playlists = new ArrayList<>();

        Carousel(Context context) {
            super(context);
            manager = new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false);
            setLayoutManager(manager);
            setAdapter(tiles);
            setNestedScrollingEnabled(false);
            setClipToPadding(false);
            setPadding(dp(MusicLayout.SIDE), 0, dp(MusicLayout.SIDE), 0);
            setHorizontalScrollBarEnabled(false);
            setItemAnimator(null);
            addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                    if (dx != 0 || dy != 0) glassEngine.invalidateScroll();
                }
            });
        }

        void savePosition() {
            if (key >= 0) carouselPositions.put(key, manager.onSaveInstanceState());
        }

        @Override protected void onDetachedFromWindow() {
            savePosition();
            super.onDetachedFromWindow();
        }

        void bind(Row row) {
            int nextKey = row.type == PLAYLISTS ? PLAYLIST : row.carouselKey;
            boolean sameRow = key == nextKey;
            savePosition();
            key = nextKey;
            boundRow = row;
            playlists.clear();
            if (row.type == PLAYLISTS) playlists.addAll(library.state().playlists);
            tiles.notifyDataSetChanged();
            if (!sameRow) {
                Parcelable position = carouselPositions.get(key);
                if (position != null) manager.onRestoreInstanceState(position);
                else manager.scrollToPositionWithOffset(0, 0);
            }
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int widthDp = Math.round(MeasureSpec.getSize(widthSpec) / AndroidUtilities.density);
            coverSize = MusicLayout.coverSize(widthDp);
            int labelsHeight = Math.max(48, Math.round(40 * getResources().getConfiguration().fontScale + 8));
            super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(dp(coverSize + labelsHeight), MeasureSpec.EXACTLY));
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            if (w != oldw && oldw != 0) post(tiles::notifyDataSetChanged);
        }

        private final class Tiles extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
            @Override public int getItemCount() {
                return boundRow == null ? 0 : boundRow.type == PLAYLISTS ? playlists.size() + 1 : boundRow.tracks.size();
            }
            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                return new RecyclerView.ViewHolder(new CoverTile(parent.getContext())) {};
            }
            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                CoverTile tile = (CoverTile) holder.itemView;
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(dp(coverSize), -2);
                params.setMarginEnd(dp(16)); tile.setLayoutParams(params);
                tile.image.getLayoutParams().height = dp(coverSize);
                if (boundRow.type == PLAYLISTS) {
                    if (position == 0) {
                        tile.bind(null, getString(R.string.RegramMusicNewPlaylist), "", true);
                        tile.setOnClickListener(v -> promptPlaylist(null, null));
                        tile.setOnLongClickListener(null);
                    } else {
                        MusicLibrary.Playlist playlist = playlists.get(position - 1);
                        tile.bind(playlist.tracks.isEmpty() ? null : playlist.tracks.get(0), playlist.name,
                                org.telegram.messenger.LocaleController.formatPluralString("RegramMusicTrackCount", playlist.tracks.size()), false);
                        tile.setOnClickListener(v -> open(PLAYLIST, playlist.id));
                        tile.setOnLongClickListener(v -> { showPlaylistMenu(playlist); return true; });
                    }
                } else {
                    MusicLibrary.Track track = boundRow.tracks.get(position);
                    tile.bind(track, track.title(), track.artist(), false);
                    tile.setOnClickListener(v -> library.play(boundRow.tracks, track));
                    tile.setOnLongClickListener(v -> { showTrackMenu(track); return true; });
                }
            }
            @Override public void onViewRecycled(@NonNull RecyclerView.ViewHolder holder) {
                ((CoverTile) holder.itemView).cover.setMessage(null);
                super.onViewRecycled(holder);
            }
        }
    }

    private final class CoverTile extends LinearLayout {
        final FrameLayout image;
        final CoverImage cover;
        final ImageView plus;
        final TextView name, artist;

        CoverTile(Context context) {
            super(context); setOrientation(VERTICAL); selectable(this);
            image = new FrameLayout(context);
            addView(image, new LinearLayout.LayoutParams(-1, dp(MusicLayout.COVER)));
            cover = new CoverImage(context, 42); cover.setRadius(dp(20));
            image.addView(cover, LayoutHelper.createFrame(-1, -1));
            plus = new ImageView(context); plus.setImageResource(R.drawable.msg_add); plus.setScaleType(ImageView.ScaleType.CENTER);
            image.addView(plus, LayoutHelper.createFrame(-1, -1));
            name = text(context, 14, true); name.setSingleLine(); name.setEllipsize(TextUtils.TruncateAt.END);
            name.setPadding(dp(2), dp(10), dp(2), 0); addView(name, new LinearLayout.LayoutParams(-1, -2));
            artist = text(context, 13, true); artist.setSingleLine(); artist.setEllipsize(TextUtils.TruncateAt.END);
            artist.setPadding(dp(2), dp(4), dp(2), 0); addView(artist, new LinearLayout.LayoutParams(-1, -2));
        }

        void bind(MusicLibrary.Track track, String title, String subtitle, boolean create) {
            image.setBackground(Theme.createRoundRectDrawable(dp(20), musicTheme.colors.surfaceContainer));
            plus.setColorFilter(musicTheme.colors.primary); plus.setVisibility(create ? VISIBLE : GONE);
            cover.setVisibility(create ? GONE : VISIBLE);
            cover.setColors(musicTheme.colors.surfaceContainer, musicTheme.colors.onSurfaceVariant);
            cover.setMessage(track == null ? null : track.message);
            name.setText(title); name.setTextColor(musicTheme.colors.onSurface);
            artist.setText(subtitle); artist.setTextColor(musicTheme.colors.onSurfaceVariant);
            artist.setVisibility(subtitle.isEmpty() ? GONE : VISIBLE);
            setContentDescription(subtitle.isEmpty() ? title : title + ". " + subtitle);
        }
    }

    private final class TrackCell extends FrameLayout {
        final CoverImage cover;
        final TextView title, artist;
        final ImageView heart, more;
        private long trackId;
        TrackCell(Context context) {
            super(context); setMinimumHeight(dp(MusicLayout.TRACK_HEIGHT));
            boolean rtl = org.telegram.messenger.LocaleController.isRTL;
            int start = rtl ? Gravity.RIGHT : Gravity.LEFT, end = rtl ? Gravity.LEFT : Gravity.RIGHT;
            cover = new CoverImage(context, 25); cover.setRadius(dp(12));
            addView(cover, LayoutHelper.createFrame(MusicLayout.TRACK_COVER, MusicLayout.TRACK_COVER, start | Gravity.CENTER_VERTICAL, rtl ? 0 : 12, 0, rtl ? 12 : 0, 0));
            LinearLayout labels = column(context); title = text(context, 16, true); artist = text(context, 14, true);
            title.setSingleLine(); title.setEllipsize(TextUtils.TruncateAt.END);
            artist.setSingleLine(); artist.setEllipsize(TextUtils.TruncateAt.END);
            labels.addView(title); labels.addView(artist, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
            addView(labels, LayoutHelper.createFrame(-1, -2, Gravity.CENTER_VERTICAL, rtl ? 92 : 76, 0, rtl ? 76 : 92, 0));
            heart = new ImageView(context); heart.setScaleType(ImageView.ScaleType.CENTER); selectable(heart);
            addView(heart, LayoutHelper.createFrame(48, 48, end | Gravity.CENTER_VERTICAL, rtl ? 36 : 0, 0, rtl ? 0 : 36, 0));
            more = new ImageView(context); more.setScaleType(ImageView.ScaleType.CENTER); more.setImageResource(R.drawable.ic_ab_other); selectable(more);
            more.setContentDescription(getString(R.string.AccDescrMoreOptions));
            addView(more, LayoutHelper.createFrame(36, 48, end | Gravity.CENTER_VERTICAL));
        }
        void updatePlaybackState() {
            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
            boolean active = playing != null && playing.currentAccount == currentAccount
                    && playing.getDocument() != null && playing.getDocument().id == trackId;
            title.setTextColor(color(active ? Theme.key_windowBackgroundWhiteBlueText4 : Theme.key_windowBackgroundWhiteBlackText));
        }
        void bind(MusicLibrary.Track track, boolean first, boolean last) {
            setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(MusicLayout.topRadius(first)), dp(MusicLayout.topRadius(first)),
                    dp(MusicLayout.bottomRadius(last)), dp(MusicLayout.bottomRadius(last)),
                    color(Theme.key_windowBackgroundWhite), color(Theme.key_listSelector), Color.WHITE));
            cover.setColors(color(Theme.key_windowBackgroundGray), color(Theme.key_windowBackgroundWhiteGrayText)); cover.setMessage(track.message);
            title.setText(track.title());
            trackId = track.id;
            updatePlaybackState();
            String status = track.offline() ? " · " + getString(R.string.RegramMusicOffline) : library.isDownloading(track) ? " · " + getString(R.string.RegramMusicDownloading) : "";
            int seconds = Math.max(0, (int) track.message.getDuration());
            String duration = seconds > 0 ? " · " + AndroidUtilities.formatShortDuration(seconds) : "";
            artist.setText(track.artist() + duration + status); artist.setTextColor(color(Theme.key_windowBackgroundWhiteGrayText));
            boolean liked = library.isLiked(track);
            PlayerIcon icon = liked ? PlayerIcon.fill(PlayerIcon.HEART, 24) : PlayerIcon.stroke(PlayerIcon.HEART, 24);
            icon.setColor(color(liked ? Theme.key_windowBackgroundWhiteBlueText4 : Theme.key_windowBackgroundWhiteGrayText)); heart.setImageDrawable(icon);
            heart.setContentDescription(getString(liked ? R.string.RegramMusicUnlike : R.string.RegramMusicLike));
            heart.setOnClickListener(v -> library.toggleLike(library.resolve(track.message)));
            more.setColorFilter(color(Theme.key_windowBackgroundWhiteGrayText), PorterDuff.Mode.SRC_IN);
            more.setOnClickListener(v -> showTrackMenu(track));
            setOnClickListener(v -> library.play(visibleTracks, track));
            setOnLongClickListener(v -> { showTrackMenu(track); return true; });
            setContentDescription(track.title() + ". " + track.artist() + status);
        }
    }

    private void showTrackMenu(MusicLibrary.Track initial) {
        MusicLibrary.Track track = library.resolve(initial.message);
        ArrayList<CharSequence> labels = new ArrayList<>(); ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.RegramMusicOpenPlayer)); actions.add(() -> {
            MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
            if (playing == null || playing.currentAccount != currentAccount || playing.getDocument() == null
                    || playing.getDocument().id != track.id) library.play(visibleTracks, track);
            if (getParentActivity() instanceof LaunchActivity) showDialog(new PlayerSheet(getParentActivity(), getResourceProvider()));
        });
        labels.add(getString(library.isLiked(track) ? R.string.RegramMusicUnlike : R.string.RegramMusicLike)); actions.add(() -> library.toggleLike(track));
        labels.add(getString(R.string.RegramMusicAddToPlaylist)); actions.add(() -> choosePlaylist(track));
        if (!PlayerActions.noForwards(track.message)) {
            labels.add(getString(track.offline() ? R.string.RegramMusicRemoveDownload : R.string.RegramMusicDownload));
            actions.add(() -> { if (track.offline()) library.removeDownload(track); else library.download(track); });
            labels.add(getString(R.string.ShareFile)); actions.add(() -> {
                if (getParentActivity() instanceof LaunchActivity) PlayerActions.share((LaunchActivity) getParentActivity(), track.message);
            });
        }
        if (!MusicOnline.isExternal(track.message)) {
            labels.add(getString(R.string.RegramMusicShowInChat)); actions.add(() -> {
                if (getParentActivity() instanceof LaunchActivity) PlayerActions.showInChat((LaunchActivity) getParentActivity(), track.message);
            });
        }
        if (section == PLAYLIST) {
            labels.add(getString(R.string.RegramMusicRemoveFromPlaylist)); actions.add(() -> library.removeFromPlaylist(playlistId, track));
            labels.add(getString(R.string.RegramMusicMoveUp)); actions.add(() -> library.move(playlistId, track, true));
            labels.add(getString(R.string.RegramMusicMoveDown)); actions.add(() -> library.move(playlistId, track, false));
        }
        showMenu(track.title(), labels, actions);
    }
    private void showMenu(String title, ArrayList<CharSequence> labels, ArrayList<Runnable> actions) {
        if (getParentActivity() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getParentActivity(), musicTheme); builder.setTitle(title);
        builder.setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> actions.get(which).run());
        builder.setNegativeButton(getString(R.string.Cancel), null); showDialog(builder.create());
    }
    private void choosePlaylist(MusicLibrary.Track track) {
        ArrayList<CharSequence> labels = new ArrayList<>(); ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.RegramMusicNewPlaylist)); actions.add(() -> promptPlaylist(null, track));
        for (MusicLibrary.Playlist playlist : library.state().playlists) {
            labels.add(playlist.name); actions.add(() -> library.addToPlaylist(playlist.id, track));
        }
        showMenu(getString(R.string.RegramMusicAddToPlaylist), labels, actions);
    }
    private void showPlaylistMenu(MusicLibrary.Playlist playlist) {
        if (playlist == null || getParentActivity() == null) return;
        ArrayList<CharSequence> labels = new ArrayList<>(); ArrayList<Runnable> actions = new ArrayList<>();
        labels.add(getString(R.string.RegramMusicRenamePlaylist)); actions.add(() -> promptPlaylist(playlist, null));
        labels.add(getString(R.string.RegramMusicDeletePlaylist)); actions.add(() -> {
            AlertDialog.Builder confirm = new AlertDialog.Builder(getParentActivity(), musicTheme);
            confirm.setTitle(getString(R.string.RegramMusicDeletePlaylist));
            confirm.setMessage(getString(R.string.RegramMusicDeletePlaylistInfo));
            confirm.setPositiveButton(getString(R.string.Delete), (dialog, which) -> {
                library.deletePlaylist(playlist.id); if (section == PLAYLIST) finishFragment();
            });
            confirm.setNegativeButton(getString(R.string.Cancel), null); showDialog(confirm.create());
        });
        showMenu(playlist.name, labels, actions);
    }
    private void promptPlaylist(MusicLibrary.Playlist playlist, MusicLibrary.Track firstTrack) {
        if (getParentActivity() == null) return;
        showDialog(new MusicPlaylistDialog(getParentActivity(), musicTheme,
                getString(playlist == null ? R.string.RegramMusicNewPlaylist : R.string.RegramMusicRenamePlaylist),
                playlist == null ? null : playlist.name, name -> {
                    if (playlist == null) library.createPlaylist(name, firstTrack); else library.renamePlaylist(playlist.id, name);
                }));
    }

    @Override public boolean canParentTabsSlide(MotionEvent event, boolean forward) {
        if (!hasMainTabs || list == null) return false;
        // The horizontal album rows own their swipe; do not turn it into a pager/tab gesture.
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (!(child instanceof Carousel)) continue;
            child.getLocationOnScreen(location);
            if (event.getRawX() >= location[0] && event.getRawX() < location[0] + child.getWidth()
                    && event.getRawY() >= location[1] && event.getRawY() < location[1] + child.getHeight()) return false;
        }
        return true;
    }
    @Override public GlassSourceRenderNode getGlassSource() {
        return hasMainTabs ? getBaseSimpleGlass().getGlassSource() : null;
    }
    @Override public GlassSourceRenderNode getFrostedGlassSource() {
        return hasMainTabs ? getBaseSimpleGlass().getFrostedGlassSource() : null;
    }
    @Override public void onParentScrollToTop() { if (list != null) list.smoothScrollToPosition(0); }
    @Override public void setMiniPlayerInset(float inset, int padding) { miniPlayerPadding = padding; updatePadding(); }
    @Override public void onInsets(int left, int top, int right, int bottom) {
        leftInset = left; topInset = top; rightInset = right; bottomInset = bottom;
        if (statusProtection != null) {
            statusProtection.getLayoutParams().height = top;
            statusProtection.requestLayout();
        }
        updatePadding();
    }
    private void updatePadding() {
        if (list == null) return;
        int tabs = hasMainTabs && MainTabsLayout.isBottomNavigationVisible() ? dp(MainTabsUiHelper.getTabsViewHeightDp()) : 0;
        list.setPadding(leftInset, section == HOME ? topInset + dp(16) : dp(12), rightInset,
                bottomInset + tabs + miniPlayerPadding + dp(20));
    }
    private static final class Row {
        final int type; final String label;
        String actionLabel; Runnable action; MusicLibrary.Track track; ArrayList<MusicLibrary.Track> tracks;
        boolean first, last; int carouselKey;
        Row(int type, String label) { this.type = type; this.label = label; }
    }
}
