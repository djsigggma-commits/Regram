package app.regram.music;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DispatchQueue;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Locale;

import app.regram.player.PlayerActions;

/** Account-scoped library. Network callbacks and listeners are UI-thread only; disk I/O is not. */
public final class MusicLibrary implements NotificationCenter.NotificationCenterDelegate {
    private static final MusicLibrary[] instances = new MusicLibrary[UserConfig.MAX_ACCOUNT_COUNT];
    private static final DispatchQueue[] queues = new DispatchQueue[UserConfig.MAX_ACCOUNT_COUNT];

    public static MusicLibrary getInstance(int account) {
        if (instances[account] == null) instances[account] = new MusicLibrary(account);
        return instances[account];
    }

    public interface Listener {
        void onMusicLibraryChanged();
        default void onMusicPlaybackChanged() { onMusicLibraryChanged(); }
        default void onMusicLibraryError(int stringId) {}
    }

    public static final class Track {
        public final long id;
        public final MessageObject message;
        public final boolean liked;
        public final long playedAt;
        public final String offlinePath;
        public final boolean downloadRequested;
        Track(long id, MessageObject message, boolean liked, long playedAt, String offlinePath, boolean requested) {
            this.id = id; this.message = message; this.liked = liked; this.playedAt = playedAt;
            this.offlinePath = offlinePath; downloadRequested = requested;
        }
        private String title, artist, artistKey, searchText;
        private Locale metadataLocale;
        private void refreshMetadataLocale() {
            Locale locale = LocaleController.getInstance().getCurrentLocale();
            if (metadataLocale != locale) {
                metadataLocale = locale;
                title = artist = artistKey = searchText = null;
            }
        }
        public String title() {
            refreshMetadataLocale();
            if (title == null) title = message.getMusicTitle();
            return title;
        }
        public String artist() {
            refreshMetadataLocale();
            if (artist == null) artist = message.getMusicAuthor();
            return artist;
        }
        private String artistKey() {
            refreshMetadataLocale();
            if (artistKey == null) artistKey = artist().toLowerCase(Locale.ROOT);
            return artistKey;
        }
        public boolean matches(String normalizedQuery) {
            refreshMetadataLocale();
            if (searchText == null) searchText = (title() + " " + artist()).toLowerCase(Locale.ROOT);
            return searchText.contains(normalizedQuery);
        }
        public boolean offline() { return offlinePath != null; }
    }

    public static final class Playlist {
        public final long id;
        public final String name;
        public final ArrayList<Track> tracks = new ArrayList<>();
        Playlist(long id, String name) { this.id = id; this.name = name; }
    }

    public static final class Snapshot {
        public final ArrayList<Track> tracks = new ArrayList<>();
        public final ArrayList<Playlist> playlists = new ArrayList<>();
        final HashMap<Long, Track> byId = new HashMap<>();
        public ArrayList<Track> liked() {
            ArrayList<Track> result = new ArrayList<>();
            for (Track track : tracks) if (track.liked) result.add(track);
            return result;
        }
        public ArrayList<Track> recent() {
            ArrayList<Track> result = new ArrayList<>();
            for (Track track : tracks) if (track.playedAt > 0) result.add(track);
            result.sort(Comparator.comparingLong((Track t) -> t.playedAt).reversed());
            return result;
        }
        public ArrayList<Track> mix(int rule, long now) {
            ArrayList<Track> result = new ArrayList<>();
            for (Track track : tracks) {
                boolean include = switch (rule) {
                    case 0 -> track.offline();
                    case 1 -> track.playedAt == 0;
                    case 2 -> track.liked && track.playedAt < now - 30L * 86_400_000;
                    case 3 -> track.playedAt > 0 && track.playedAt >= now - 7L * 86_400_000;
                    default -> false;
                };
                if (include) result.add(track);
            }
            if (rule == 3) result.sort(Comparator.comparingLong((Track t) -> t.playedAt).reversed());
            return result;
        }
        public Playlist playlist(long id) {
            for (Playlist playlist : playlists) if (playlist.id == id) return playlist;
            return null;
        }
    }

    private final int account;
    private final DispatchQueue queue;
    private final MusicDatabase database;
    private final MusicOnline online;
    private final File offlineDirectory;
    private final LinkedHashSet<Listener> listeners = new LinkedHashSet<>();
    private final HashMap<String, Track> downloads = new HashMap<>();
    private final HashSet<Long> failedDownloads = new HashSet<>();
    private final HashSet<Long> copying = new HashSet<>();
    private final HashMap<Long, Boolean> pendingLikes = new HashMap<>();
    private final HashMap<Long, Integer> likeVersions = new HashMap<>();
    private int likeVersion;
    private Snapshot snapshot = new Snapshot();
    private boolean ready;
    private volatile boolean disposed;
    private long recommendationSeed = System.currentTimeMillis();
    private Snapshot recommendationSnapshot;
    private Locale recommendationLocale;
    private ArrayList<Track> recommendationCache;
    // Accessed only on the serial queue; several queued mutations share one snapshot read/publication.
    private boolean snapshotReadPending;
    private final ArrayList<Runnable> snapshotCallbacks = new ArrayList<>();
    private Search chatsSearch;
    public boolean loading, endReached, loadError;

    private MusicLibrary(int account) {
        this.account = account;
        long owner = UserConfig.getInstance(account).getClientUserId();
        // Reuse the serial queue across logout/login, so old cleanup finishes before a new session reads.
        if (queues[account] == null) queues[account] = new DispatchQueue("music-library-" + account);
        queue = queues[account];
        database = new MusicDatabase(ApplicationLoader.applicationContext, account, owner);
        online = new MusicOnline(account, owner, this::changed, code -> error(onlineError(code)));
        offlineDirectory = new File(ApplicationLoader.applicationContext.getFilesDir(), "music/" + account + "_" + owner);
        NotificationCenter center = NotificationCenter.getInstance(account);
        center.addObserver(this, NotificationCenter.messagePlayingDidStart);
        center.addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        center.addObserver(this, NotificationCenter.messagePlayingDidReset);
        center.addObserver(this, NotificationCenter.fileLoaded);
        center.addObserver(this, NotificationCenter.fileLoadFailed);
        center.addObserver(this, NotificationCenter.appDidLogout);
        write(() -> {});
    }

    public Snapshot state() { return snapshot; }
    public MusicOnline online() { return online; }
    static int onlineError(String code) {
        if ("blocked".equals(code)) return R.string.RegramMusicOnlineBlocked;
        if ("unavailable".equals(code) || "format".equals(code) || "js".equals(code)) return R.string.RegramMusicOnlineUnavailable;
        return R.string.RegramMusicOnlineNetwork;
    }
    public void addListener(Listener listener) { listeners.add(listener); }
    public void removeListener(Listener listener) { listeners.remove(listener); }
    public boolean isDownloading(Track track) {
        return online.busy(track.id) || downloads.containsKey(FileLoader.getAttachFileName(track.message.getDocument())) || copying.contains(track.id);
    }
    public boolean isLiked(Track track) {
        Boolean pending = pendingLikes.get(track.id);
        return pending != null ? pending : resolve(track.message).liked;
    }
    public Track resolve(MessageObject message) {
        long id = message.getDocument().id;
        Track existing = snapshot.byId.get(id);
        if (existing != null) { online.applyCached(existing.message); return existing; }
        online.applyCached(message);
        return new Track(id, message, false, 0, null, false);
    }

    static boolean canStore(MessageObject message) {
        return message != null && message.isMusic() && message.getDocument() != null && message.getDocument().id != 0
                && !message.isSecretMedia() && message.messageOwner.ttl_period == 0;
    }

    private void changed() {
        if (disposed) return;
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.musicLibraryUpdated);
        for (Listener listener : new ArrayList<>(listeners)) listener.onMusicLibraryChanged();
    }
    private void error(int resource) {
        if (!disposed) for (Listener listener : new ArrayList<>(listeners)) listener.onMusicLibraryError(resource);
    }
    private void write(Runnable action) { write(action, null); }
    private void write(Runnable action, Runnable applied) {
        queue.postRunnable(() -> {
            if (disposed) return;
            try {
                database.transaction(action);
                scheduleSnapshotRead(applied);
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (disposed) return;
                    if (applied != null) { applied.run(); changed(); }
                    error(R.string.RegramMusicStorageError);
                });
            }
        });
    }

    private void scheduleSnapshotRead(Runnable applied) {
        if (applied != null) snapshotCallbacks.add(applied);
        if (snapshotReadPending) return;
        snapshotReadPending = true;
        queue.postRunnable(() -> {
            snapshotReadPending = false;
            ArrayList<Runnable> callbacks = new ArrayList<>(snapshotCallbacks);
            snapshotCallbacks.clear();
            if (disposed) return;
            try {
                Snapshot result = database.read();
                AndroidUtilities.runOnUIThread(() -> {
                    if (disposed) return;
                    snapshot = result; ready = true;
                    // Do not retain the previous snapshot (and all of its MessageObjects) in this cache.
                    recommendationSnapshot = null; recommendationCache = null;
                    for (Runnable callback : callbacks) callback.run();
                    // Keep an already-built playback queue usable after pinning or removing a download.
                    MediaController player = MediaController.getInstance();
                    if (player.isMusicLibraryPlaylist()) for (MessageObject message : player.getPlaylist()) {
                        if (message.currentAccount != account || message.getDocument() == null) continue;
                        Track fresh = result.byId.get(message.getDocument().id);
                        if (fresh == null) continue;
                        online.applyCached(fresh.message);
                        message.messageOwner.attachPath = fresh.message.messageOwner.attachPath;
                        message.mediaExists = fresh.message.mediaExists;
                        message.attachPathExists = fresh.message.attachPathExists;
                    }
                    resumeDownloads(); changed();
                });
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> {
                    if (disposed) return;
                    for (Runnable callback : callbacks) callback.run();
                    changed(); error(R.string.RegramMusicStorageError);
                });
            }
        });
    }

    public void toggleLike(Track track) {
        final boolean like = !isLiked(track);
        final int version = ++likeVersion;
        pendingLikes.put(track.id, like); likeVersions.put(track.id, version);
        final boolean download = like && !PlayerActions.noForwards(track.message);
        failedDownloads.remove(track.id);
        write(() -> {
            database.put(track.message);
            database.update(track.id, "liked", like ? 1 : 0);
            database.update(track.id, "download_requested", download ? 1 : 0);
        }, () -> {
            if (Integer.valueOf(version).equals(likeVersions.get(track.id))) {
                pendingLikes.remove(track.id); likeVersions.remove(track.id);
            }
        });
        changed();
    }

    public void download(Track track) {
        if (PlayerActions.noForwards(track.message)) { error(R.string.RegramMusicProtected); return; }
        failedDownloads.remove(track.id);
        write(() -> { database.put(track.message); database.update(track.id, "download_requested", 1); });
    }

    public void removeDownload(Track track) {
        failedDownloads.add(track.id); // Do not requeue a shared FileLoader request after explicit removal.
        write(() -> {
            // The UI Track can predate an in-flight copy. Read the committed path on the same queue.
            String path = database.offlinePath(track.id);
            database.update(track.id, "download_requested", 0);
            database.offline(track.id, null);
            if (path != null) new File(path).delete();
        });
    }

    public void createPlaylist(String name) { createPlaylist(name, null); }
    public void createPlaylist(String name, Track firstTrack) {
        String clean = cleanName(name);
        if (clean == null) return;
        write(() -> {
            long id = database.createPlaylist(clean);
            if (firstTrack != null) { database.put(firstTrack.message); database.addToPlaylist(id, firstTrack.id); }
        });
    }
    public void renamePlaylist(long id, String name) {
        String clean = cleanName(name);
        if (clean != null) write(() -> database.renamePlaylist(id, clean));
    }
    private static String cleanName(String name) {
        return MusicLayout.cleanPlaylistName(name);
    }
    public void clearHistory() { write(database::clearHistory); }
    void forget(MusicDatabase.Play play) { write(() -> database.forget(play)); }

    // Only the history screen needs the event list. Keep ordinary snapshots and playback lightweight.
    void loadPlays(java.util.function.Consumer<ArrayList<MusicDatabase.Play>> callback) {
        queue.postRunnable(() -> {
            if (disposed) return;
            try {
                ArrayList<MusicDatabase.Play> plays = database.plays();
                AndroidUtilities.runOnUIThread(() -> { if (!disposed) callback.accept(plays); });
            } catch (Exception e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> { if (!disposed) callback.accept(null); });
            }
        });
    }
    public void deletePlaylist(long id) { write(() -> database.deletePlaylist(id)); }
    public void addToPlaylist(long id, Track track) {
        write(() -> { database.put(track.message); database.addToPlaylist(id, track.id); });
    }
    public void removeFromPlaylist(long id, Track track) { write(() -> database.removeFromPlaylist(id, track.id)); }
    public void move(long id, Track track, boolean up) { write(() -> database.move(id, track.id, up)); }

    public void play(ArrayList<Track> tracks, Track current) {
        ArrayList<MessageObject> messages = new ArrayList<>();
        MessageObject selected = null;
        for (Track track : tracks) {
            Track fresh = resolve(track.message);
            messages.add(fresh.message);
            if (track.id == current.id) selected = fresh.message;
        }
        if (selected == null) { selected = resolve(current.message).message; messages.add(selected); }
        MediaController controller = MediaController.getInstance();
        MessageObject playing = controller.getPlayingMessageObject();
        if (playing != null && playing.currentAccount == account && playing.getDocument() != null
                && playing.getDocument().id == current.id && !controller.isMessagePaused()) {
            controller.pauseMessage(playing);
        } else {
            if (!controller.setMusicLibraryPlaylist(messages, selected)) error(R.string.RegramMusicPlaybackFailed);
        }
    }

    public ArrayList<Track> recommendations(boolean refresh) {
        if (refresh) {
            recommendationSeed = System.currentTimeMillis();
            recommendationCache = null;
        }
        Locale locale = LocaleController.getInstance().getCurrentLocale();
        if (recommendationSnapshot != snapshot || recommendationLocale != locale || recommendationCache == null) {
            ArrayList<Track> shuffled = new ArrayList<>(snapshot.tracks);
            HashSet<String> artists = new HashSet<>();
            for (Track track : snapshot.tracks) if (track.liked || track.playedAt > 0) artists.add(track.artistKey());
            Collections.shuffle(shuffled, new java.util.Random(recommendationSeed));
            ArrayList<Track> result = new ArrayList<>(12);
            // Same stable two-group ordering as sorting the shuffled list, without O(n log n) comparisons.
            for (Track track : shuffled) {
                if (artists.contains(track.artistKey())) result.add(track);
                if (result.size() == 12) break;
            }
            if (result.size() < 12) for (Track track : shuffled) {
                if (!artists.contains(track.artistKey())) result.add(track);
                if (result.size() == 12) break;
            }
            recommendationSnapshot = snapshot;
            recommendationLocale = locale;
            recommendationCache = result;
        }
        return new ArrayList<>(recommendationCache);
    }

    public void loadMore(boolean refresh) {
        if (disposed || loading && !refresh || endReached && !refresh) return;
        if (refresh || chatsSearch == null) {
            if (chatsSearch != null) chatsSearch.close();
            endReached = false;
            chatsSearch = new Search("");
        }
        loading = true; loadError = false; changed();
        chatsSearch.next(() -> {
            loading = false;
            endReached = chatsSearch.end;
            loadError = chatsSearch.failed;
            changed();
        });
    }

    /** Independent paginated, cancellable Telegram music search, also used for the chat library. */
    public final class Search {
        public final ArrayList<MessageObject> results = new ArrayList<>();
        public final String query;
        public boolean end, busy, failed;
        private boolean closed;
        private final HashSet<Long> known = new HashSet<>();
        private int request, offsetId, rate;
        private long offsetDialog;
        private TLRPC.InputPeer offsetPeer = new TLRPC.TL_inputPeerEmpty();
        Search(String query) { this.query = query; }
        public void close() {
            closed = true;
            if (request != 0) ConnectionsManager.getInstance(account).cancelRequest(request, true);
            request = 0;
        }
        public void next(Runnable done) {
            if (closed || disposed || busy || end) return;
            busy = true; failed = false;
            TLRPC.TL_messages_searchGlobal req = new TLRPC.TL_messages_searchGlobal();
            req.q = query; req.filter = new TLRPC.TL_inputMessagesFilterMusic(); req.limit = 50;
            req.offset_id = offsetId; req.offset_rate = rate; req.offset_peer = offsetPeer;
            request = ConnectionsManager.getInstance(account).sendRequest(req, (response, err) -> AndroidUtilities.runOnUIThread(() -> {
                if (closed || disposed) return;
                busy = false; request = 0;
                if (err != null || !(response instanceof TLRPC.messages_Messages)) {
                    failed = true; done.run(); return;
                }
                TLRPC.messages_Messages res = (TLRPC.messages_Messages) response;
                MessagesController.getInstance(account).putUsers(res.users, false);
                MessagesController.getInstance(account).putChats(res.chats, false);
                MessagesStorage.getInstance(account).putUsersAndChats(res.users, res.chats, true, true);
                ArrayList<MessageObject> messages = new ArrayList<>();
                for (TLRPC.Message raw : res.messages) {
                    MessageObject message = new MessageObject(account, raw, false, true);
                    if (canStore(message)) {
                        messages.add(message);
                        if (known.add(message.getDocument().id)) results.add(message);
                    }
                }
                end = res.messages.size() < req.limit;
                if (!res.messages.isEmpty()) {
                    TLRPC.Message last = res.messages.get(res.messages.size() - 1);
                    TLRPC.InputPeer peer = MessagesController.getInstance(account).getInputPeer(MessageObject.getDialogId(last));
                    long dialog = MessageObject.getDialogId(last);
                    if (last.id == offsetId && dialog == offsetDialog && res.next_rate == rate) end = true;
                    offsetId = last.id; offsetDialog = dialog; rate = res.next_rate; offsetPeer = peer;
                }
                if (!messages.isEmpty()) write(() -> database.putAll(messages));
                done.run();
            }));
        }
    }
    public Search search(String query) { return new Search(query.trim()); }

    private void resumeDownloads() {
        if (!ready || disposed) return;
        for (Track track : snapshot.tracks) {
            if (downloads.size() + copying.size() + online.activeDownloads() >= 3) break;
            if (!track.downloadRequested || track.offline() || failedDownloads.contains(track.id)
                    || Boolean.FALSE.equals(pendingLikes.get(track.id))
                    || isDownloading(track) || PlayerActions.noForwards(track.message)) continue;
            if (MusicOnline.isExternal(track.message)) {
                online.fetch(track.message, ok -> {
                    if (disposed) return;
                    Track current = resolve(track.message);
                    if (ok && current.downloadRequested && !failedDownloads.contains(track.id)) {
                        copyOffline(current, new File(track.message.messageOwner.attachPath));
                    } else if (!ok) failedDownloads.add(track.id);
                    resumeDownloads();
                });
                continue;
            }
            File cached = null;
            String path = track.message.messageOwner.attachPath;
            if (path != null && !path.isEmpty() && new File(path).isFile()) cached = new File(path);
            if (cached == null) cached = FileLoader.getInstance(account).getPathToMessage(track.message.messageOwner);
            if (cached.isFile()) {
                copyOffline(track, cached);
            } else {
                downloads.put(FileLoader.getAttachFileName(track.message.getDocument()), track);
                FileLoader.getInstance(account).loadFile(track.message.getDocument(), track.message, FileLoader.PRIORITY_NORMAL, 0);
            }
        }
    }

    private void copyOffline(Track track, File source) {
        copying.add(track.id);
        queue.postRunnable(() -> {
            if (disposed) return;
            File temporary = new File(offlineDirectory, track.id + ".part");
            File target = new File(offlineDirectory, track.id + ".audio");
            boolean success = false;
            try {
                if (!offlineDirectory.isDirectory() && !offlineDirectory.mkdirs()) throw new java.io.IOException("Music directory unavailable");
                try (FileInputStream input = new FileInputStream(source); FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[65536]; int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (disposed) throw new java.io.IOException("Music session closed");
                        output.write(buffer, 0, count);
                    }
                    output.getFD().sync();
                }
                if (!temporary.renameTo(target)) throw new java.io.IOException("Cannot commit offline track");
                if (MusicOnline.isExternal(track.message)) database.put(track.message);
                database.offline(track.id, target.getAbsolutePath());
                success = true;
            } catch (Exception e) { FileLog.e(e); temporary.delete(); }
            final boolean copied = success;
            AndroidUtilities.runOnUIThread(() -> {
                copying.remove(track.id);
                if (disposed) return;
                if (!copied) { failedDownloads.add(track.id); error(R.string.RegramMusicDownloadFailed); }
                write(() -> {});
            });
        });
    }

    @Override public void didReceivedNotification(int event, int currentAccount, Object... args) {
        if (disposed) return;
        if (event == NotificationCenter.appDidLogout) {
            disposed = true;
            online.close();
            if (chatsSearch != null) chatsSearch.close();
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.removeObserver(this, NotificationCenter.messagePlayingDidStart);
            center.removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
            center.removeObserver(this, NotificationCenter.messagePlayingDidReset);
            center.removeObserver(this, NotificationCenter.fileLoaded);
            center.removeObserver(this, NotificationCenter.fileLoadFailed);
            center.removeObserver(this, NotificationCenter.appDidLogout);
            listeners.clear(); downloads.clear();
            queue.postRunnable(() -> {
                database.clear(); database.close();
                File[] files = offlineDirectory.listFiles();
                if (files != null) for (File file : files) file.delete();
                offlineDirectory.delete();
            });
            instances[account] = null;
        } else if (event == NotificationCenter.messagePlayingDidStart) {
            MessageObject message = (MessageObject) args[0];
            if (currentAccount == account && canStore(message) && message.currentAccount == account) {
                long startedAt = System.currentTimeMillis();
                write(() -> database.recordStart(message, startedAt));
            }
        } else if (event == NotificationCenter.messagePlayingPlayStateChanged || event == NotificationCenter.messagePlayingDidReset) {
            // Playback-only changes do not invalidate collections, recommendations or artwork.
            for (Listener listener : new ArrayList<>(listeners)) listener.onMusicPlaybackChanged();
        } else if (event == NotificationCenter.fileLoaded || event == NotificationCenter.fileLoadFailed) {
            Track track = downloads.remove((String) args[0]);
            if (track == null) return;
            Track current = resolve(track.message);
            if (event == NotificationCenter.fileLoaded && current.downloadRequested && !failedDownloads.contains(track.id)) {
                copyOffline(current, (File) args[1]);
            } else if (event == NotificationCenter.fileLoadFailed) {
                failedDownloads.add(track.id); error(R.string.RegramMusicDownloadFailed);
            }
            changed(); resumeDownloads();
        }
    }
}
