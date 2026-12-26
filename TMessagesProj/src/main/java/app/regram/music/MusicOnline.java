package app.regram.music;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** Native music adapter. Python extraction adapted from narezany/MargyGram (GPL-2.0-or-later).
 * Synthetic document ids are never sent to Telegram. Explicit profile saves upload the audio first.
 * All callbacks run on the UI thread. */
public final class MusicOnline {
    private static final String PREFIX = "regram-online-v1:";
    private static final ExecutorService SEARCH = Executors.newFixedThreadPool(2);
    private static final ExecutorService DOWNLOAD = Executors.newFixedThreadPool(2);
    private static final java.util.Map<Long, Item> ITEMS = java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<Long, Item>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long, Item> entry) { return size() > 512; }
    });
    private static final ConcurrentHashMap<Long, Integer> MESSAGE_IDS = new ConcurrentHashMap<>();
    private static final AtomicInteger NEXT_MESSAGE_ID = new AtomicInteger(-1);
    private static PyObject module;
    private static int playGeneration;

    public static final class Item {
        public final String source, externalId, title, artist, cover, url;
        public final int duration;
        public final long id;
        Item(JSONObject json) throws Exception {
            source = json.getString("source"); externalId = json.getString("id");
            if (!(source.equals("sc") || source.equals("yt") || source.equals("bc")) || externalId.isEmpty() || externalId.length() > 200)
                throw new IllegalArgumentException("Invalid music identity");
            title = json.optString("title", ""); artist = json.optString("artist", "");
            duration = Math.max(0, json.optInt("duration"));
            String art = json.optString("cover", ""); cover = art.startsWith("https://") ? art : "";
            url = json.optString("url", ""); id = stableId(source, externalId);
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("source", source).put("id", externalId).put("title", title)
                    .put("artist", artist).put("duration", duration).put("cover", cover).put("url", url);
        }
    }

    static long stableId(String source, String externalId) throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest((source + ":" + externalId).getBytes(StandardCharsets.UTF_8));
        long value = 0;
        for (int i = 0; i < 8; i++) value = (value << 8) | (hash[i] & 255L);
        return -((value & 0x3fffffffffffffffL) + 1);
    }

    public static Item item(MessageObject message) {
        if (!isExternal(message)) return null;
        long id = message.getDocument().id;
        Item known = ITEMS.get(id);
        if (known != null) return known;
        try {
            Item parsed = new Item(new JSONObject(message.messageOwner.message.substring(PREFIX.length())));
            if (parsed.id != id) return null;
            ITEMS.put(id, parsed); return parsed;
        } catch (Exception e) { return null; }
    }

    public static boolean isExternal(MessageObject message) {
        return message != null && message.messageOwner != null && message.getDocument() != null
                && message.getDocument().id < 0 && message.getDocument().dc_id == 0
                && message.messageOwner.message != null && message.messageOwner.message.startsWith(PREFIX)
                && message.getDialogId() == 0;
    }

    static int messageId(long documentId) {
        return MESSAGE_IDS.computeIfAbsent(documentId, key -> NEXT_MESSAGE_ID.getAndDecrement());
    }

    private static MessageObject message(int account, Item item) throws Exception {
        TLRPC.TL_message raw = new TLRPC.TL_message();
        raw.id = messageId(item.id); raw.out = true;
        raw.peer_id = new TLRPC.TL_peerUser(); raw.dialog_id = 0;
        raw.date = (int) (System.currentTimeMillis() / 1000); raw.flags |= 512;
        raw.message = PREFIX + item.json(); raw.attachPath = "";
        TLRPC.TL_document document = new TLRPC.TL_document();
        document.id = item.id; document.date = raw.date; document.file_reference = new byte[0];
        document.mime_type = "audio/mp4";
        TLRPC.TL_documentAttributeAudio audio = new TLRPC.TL_documentAttributeAudio();
        audio.flags = 3; audio.title = item.title; audio.performer = item.artist; audio.duration = item.duration;
        document.attributes.add(audio);
        TLRPC.TL_documentAttributeFilename filename = new TLRPC.TL_documentAttributeFilename();
        filename.file_name = "online-" + (-item.id) + ".m4a"; document.attributes.add(filename);
        TLRPC.TL_messageMediaDocument media = new TLRPC.TL_messageMediaDocument();
        media.flags |= 1; media.document = document; raw.media = media;
        ITEMS.put(item.id, item);
        return new MessageObject(account, raw, false, true);
    }

    private static synchronized PyObject python() {
        if (module == null) {
            if (!Python.isStarted()) {
                try { Python.start(new AndroidPlatform(ApplicationLoader.applicationContext)); }
                catch (IllegalStateException e) { if (!Python.isStarted()) throw e; }
            }
            PyObject next = Python.getInstance().getModule("regram_music_online");
            next.callAttr("init", new File(ApplicationLoader.applicationContext.getCacheDir(), "regram-yt-dlp").getAbsolutePath());
            module = next;
        }
        return module;
    }

    public static final class Result {
        public final ArrayList<MessageObject> messages = new ArrayList<>();
        public String error;
        public boolean ok() { return error == null; }
    }
    public static final class Request {
        volatile boolean closed;
        Future<?> future;
        public void close() { closed = true; if (future != null) future.cancel(true); }
    }

    private final int account;
    private final File directory;
    private final Runnable changed;
    private final Consumer<String> error;
    private final HashMap<Long, ArrayList<Consumer<Boolean>>> waiters = new HashMap<>();
    private final java.util.HashSet<Long> visibleErrors = new java.util.HashSet<>();
    private final ConcurrentHashMap<Long, AtomicInteger> progress = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, File> cached = new ConcurrentHashMap<>();
    private volatile boolean disposed;

    MusicOnline(int account, long owner, Runnable changed, Consumer<String> error) {
        this.account = account; this.changed = changed; this.error = error;
        directory = new File(ApplicationLoader.applicationContext.getCacheDir(), "regram-online/" + account + "_" + owner + "/" + java.util.UUID.randomUUID());
    }

    public Request search(String source, String query, int limit, Consumer<Result> callback) {
        Request request = new Request();
        request.future = SEARCH.submit(() -> {
            if (disposed || request.closed) return;
            Result result = new Result();
            try {
                JSONObject answer = new JSONObject(python().callAttr("search", source, query, limit).toString());
                if (!answer.optBoolean("ok")) result.error = answer.optString("error", "other");
                else {
                    JSONArray items = answer.optJSONArray("items");
                    if (items != null) for (int i = 0; i < items.length(); i++) {
                        try { result.messages.add(message(account, new Item(items.getJSONObject(i)))); }
                        catch (Exception invalid) { FileLog.e(invalid); }
                    }
                }
            } catch (Exception e) { FileLog.e(e); result.error = "network"; }
            AndroidUtilities.runOnUIThread(() -> { if (!disposed && !request.closed) callback.accept(result); });
        });
        return request;
    }

    public boolean busy(long id) { return progress.containsKey(id); }
    public int progress(long id) { AtomicInteger p = progress.get(id); return p == null ? -1 : p.get(); }
    int activeDownloads() { return progress.size(); }

    boolean applyCached(MessageObject message) {
        if (!isExternal(message)) return false;
        message.messageOwner.id = messageId(message.getDocument().id);
        String path = message.messageOwner.attachPath;
        File file = path == null || path.isEmpty() ? null : new File(path);
        if (file == null || !file.isFile() || file.length() == 0) file = cached.get(message.getDocument().id);
        if (file == null || !file.isFile() || file.length() == 0) return false;
        fill(message, file); return true;
    }

    private static void fill(MessageObject message, File file) {
        message.messageOwner.attachPath = file.getAbsolutePath();
        message.mediaExists = message.attachPathExists = true;
        TLRPC.Document document = message.getDocument(); document.size = file.length();
        String name = file.getName();
        if (!name.endsWith(".audio")) {
            document.mime_type = name.endsWith(".mp3") ? "audio/mpeg" : name.endsWith(".webm") ? "audio/webm"
                    : name.endsWith(".ogg") || name.endsWith(".opus") ? "audio/ogg" : "audio/mp4";
        }
    }

    void fetch(MessageObject message, Consumer<Boolean> done) { fetch(message, done, true); }

    private void fetch(MessageObject message, Consumer<Boolean> done, boolean showError) {
        if (disposed) return;
        Item item = item(message);
        if (item == null) { done.accept(false); return; }
        if (applyCached(message)) { done.accept(true); return; }
        if (showError) visibleErrors.add(item.id);
        ArrayList<Consumer<Boolean>> pending = waiters.get(item.id);
        Consumer<Boolean> applied = ok -> { if (ok) applyCached(message); done.accept(ok); };
        if (pending != null) { pending.add(applied); return; }
        pending = new ArrayList<>(); pending.add(applied); waiters.put(item.id, pending);
        AtomicInteger counter = new AtomicInteger(); progress.put(item.id, counter); changed.run();
        DOWNLOAD.execute(() -> {
            File ready = null; String failure = "other";
            try {
                if (disposed) return;
                if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("Music cache unavailable");
                JSONObject answer = new JSONObject(python().callAttr("download", item.source, item.externalId, item.url,
                        new File(directory, Long.toString(-item.id)).getAbsolutePath(), counter).toString());
                failure = answer.optString("error", "other");
                if (answer.optBoolean("ok")) {
                    File candidate = new File(answer.getString("path")).getCanonicalFile();
                    if (candidate.getParentFile().equals(directory.getCanonicalFile()) && candidate.isFile() && candidate.length() > 0) ready = candidate;
                }
                if (ready != null && !disposed) {
                    ready = MusicAudioFile.audioOnly(ready, counter);
                    cached.put(item.id, ready); trimCache(ready);
                }
            } catch (Exception e) { ready = null; FileLog.e(e); failure = "network"; }
            finally {
                if (ready == null) {
                    File[] leftovers = directory.listFiles((dir, name) -> name.startsWith(Long.toString(-item.id) + "."));
                    if (leftovers != null) for (File file : leftovers) file.delete();
                }
                File file = ready; String reason = failure;
                if (disposed) deleteTree(directory);
                AndroidUtilities.runOnUIThread(() -> {
                    progress.remove(item.id);
                    ArrayList<Consumer<Boolean>> callbacks = waiters.remove(item.id);
                    if (disposed) return;
                    boolean ok = file != null && file.isFile();
                    boolean report = visibleErrors.remove(item.id);
                    if (!ok && report) error.accept(reason);
                    if (callbacks != null) for (Consumer<Boolean> callback : callbacks) {
                        try { callback.accept(ok); } catch (RuntimeException e) { FileLog.e(e); }
                    }
                    changed.run();
                });
            }
        });
    }

    private void trimCache(File keep) {
        File[] files = directory.listFiles(); if (files == null) return;
        long total = 0; for (File file : files) total += file.length();
        Arrays.sort(files, java.util.Comparator.comparingLong(File::lastModified));
        MessageObject playing = MediaController.getInstance().getPlayingMessageObject();
        String active = playing == null ? null : playing.messageOwner.attachPath;
        for (File file : files) {
            if (total <= 400L * 1024 * 1024) break;
            if (file.equals(keep) || file.getAbsolutePath().equals(active) || file.getName().contains(".part")) continue;
            try {
                if (progress.containsKey(-Long.parseLong(file.getName().split("\\.", 2)[0]))) continue;
            } catch (NumberFormatException ignored) {}
            long size = file.length(); if (file.delete()) total -= size;
        }
    }

    /** Called before Telegram's loader/streamer, also for Next/Previous and the notification controls. */
    public static boolean interceptPlayback(MessageObject message, boolean silent) {
        ++playGeneration;
        if (!isExternal(message)) return false;
        MusicLibrary library = MusicLibrary.getInstance(message.currentAccount);
        MusicOnline online = library.online();
        if (online.applyCached(message)) return false;
        // Stop/cancel the previous Telegram download too; its completion must not supersede this selection.
        MediaController.getInstance().cleanupPlayer(true, false);
        final int generation = ++playGeneration;
        online.fetch(message, ok -> {
            if (ok && !online.disposed && generation == playGeneration)
                MediaController.getInstance().playMessage(message, silent);
        });
        return true;
    }

    public static void cancelPendingPlayback() { ++playGeneration; }

    public static void prefetch(MessageObject message) {
        if (isExternal(message)) MusicLibrary.getInstance(message.currentAccount).online().fetch(message, ok -> {}, false);
    }

    /** Download without changing playback, liking the track or showing duplicate error bulletins. */
    public static void fetchForProfile(MessageObject message, Consumer<Boolean> callback) {
        if (!isExternal(message)) {
            callback.accept(false);
            return;
        }
        MusicOnline online = MusicLibrary.getInstance(message.currentAccount).online();
        if (online.disposed) callback.accept(false);
        else online.fetch(message, callback, false);
    }

    void close() {
        disposed = true;
        for (AtomicInteger counter : progress.values()) counter.set(-1);
        waiters.clear(); visibleErrors.clear(); cached.clear();
        DOWNLOAD.execute(() -> deleteTree(directory));
    }
    private static void deleteTree(File file) {
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteTree(child);
        file.delete();
    }
}
