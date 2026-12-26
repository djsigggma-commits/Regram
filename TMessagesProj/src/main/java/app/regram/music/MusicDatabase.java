package app.regram.music;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;

/** Accessed only on MusicLibrary's serial queue. No credentials or external service tokens. */
final class MusicDatabase extends SQLiteOpenHelper {
    private final int account;

    MusicDatabase(Context context, int account, long userId) {
        super(context, "regram_music_" + account + "_" + userId + ".db", null, 3);
        this.account = account;
    }

    @Override public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE tracks (id INTEGER PRIMARY KEY, message BLOB NOT NULL, attach_path TEXT, offline_path TEXT, liked INTEGER NOT NULL DEFAULT 0, played_at INTEGER NOT NULL DEFAULT 0, date INTEGER NOT NULL, download_requested INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE playlists (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL)");
        db.execSQL("CREATE TABLE playlist_tracks (playlist_id INTEGER NOT NULL REFERENCES playlists(id) ON DELETE CASCADE, track_id INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, position INTEGER NOT NULL, PRIMARY KEY(playlist_id,track_id))");
        createPlaylistOrderIndex(db);
        createPlays(db);
    }

    private static void createPlays(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE plays (id INTEGER PRIMARY KEY AUTOINCREMENT, track_id INTEGER NOT NULL REFERENCES tracks(id) ON DELETE CASCADE, started_at INTEGER NOT NULL)");
        db.execSQL("CREATE INDEX plays_by_track ON plays(track_id,id)");
    }

    private static void createPlaylistOrderIndex(SQLiteDatabase db) {
        db.execSQL("CREATE INDEX IF NOT EXISTS playlist_tracks_order ON playlist_tracks(playlist_id,position,track_id)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) createPlaylistOrderIndex(db);
        if (oldVersion < 3) {
            createPlays(db);
            // v2 knows only the last start per track. Preserve that evidence, not invented repeats.
            db.execSQL("INSERT INTO plays(track_id,started_at) SELECT id,played_at FROM (SELECT id,played_at FROM tracks WHERE played_at>0 ORDER BY played_at DESC,id DESC LIMIT 500) ORDER BY played_at,id");
        }
    }

    void transaction(Runnable action) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            action.run();
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void put(MessageObject message) {
        if (!MusicLibrary.canStore(message)) return;
        SerializedData data = new SerializedData(message.messageOwner.getObjectSize());
        try {
            message.messageOwner.serializeToStream(data);
            ContentValues values = new ContentValues();
            values.put("id", message.getDocument().id);
            values.put("message", data.toByteArray());
            values.put("attach_path", message.messageOwner.attachPath);
            values.put("date", message.messageOwner.date);
            SQLiteDatabase db = getWritableDatabase();
            if (db.insertWithOnConflict("tracks", null, values, SQLiteDatabase.CONFLICT_IGNORE) == -1) {
                values.remove("id");
                db.update("tracks", values, "id=?", new String[]{Long.toString(message.getDocument().id)});
            }
        } finally {
            data.cleanup();
        }
    }

    void putAll(ArrayList<MessageObject> messages) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            for (MessageObject message : messages) put(message);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    static final class Play {
        final long id, trackId, time;
        Play(long id, long trackId, long time) { this.id = id; this.trackId = trackId; this.time = time; }
    }

    // MusicLibrary.write owns the transaction for each change, including the legacy recent index.
    void recordStart(MessageObject message, long time) {
        if (!MusicLibrary.canStore(message) || message.currentAccount != account) return;
        put(message);
        long track = message.getDocument().id;
        update(track, "played_at", time);
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT INTO plays(track_id,started_at) VALUES(?,?)", new Object[]{track, time});
        db.execSQL("DELETE FROM plays WHERE id <= (SELECT id FROM plays ORDER BY id DESC LIMIT 1 OFFSET 500)");
    }

    ArrayList<Play> plays() {
        ArrayList<Play> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT id,track_id,started_at FROM plays ORDER BY id DESC LIMIT 500", null)) {
            while (cursor.moveToNext()) result.add(new Play(cursor.getLong(0), cursor.getLong(1), cursor.getLong(2)));
        }
        return result;
    }

    void forget(Play play) {
        SQLiteDatabase db = getWritableDatabase();
        if (db.delete("plays", "id=? AND track_id=?", new String[]{Long.toString(play.id), Long.toString(play.trackId)}) == 0) return;
        db.execSQL("UPDATE tracks SET played_at=COALESCE((SELECT started_at FROM plays WHERE track_id=? ORDER BY id DESC LIMIT 1),0) WHERE id=?", new Object[]{play.trackId, play.trackId});
    }

    void clearHistory() {
        getWritableDatabase().delete("plays", null, null);
        getWritableDatabase().execSQL("UPDATE tracks SET played_at=0 WHERE played_at>0");
    }

    void update(long id, String column, long value) {
        ContentValues values = new ContentValues();
        values.put(column, value);
        getWritableDatabase().update("tracks", values, "id=?", new String[]{Long.toString(id)});
    }

    void offline(long id, String path) {
        ContentValues values = new ContentValues();
        values.put("offline_path", path);
        getWritableDatabase().update("tracks", values, "id=?", new String[]{Long.toString(id)});
    }

    String offlinePath(long id) {
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT offline_path FROM tracks WHERE id=?", new String[]{Long.toString(id)})) {
            return cursor.moveToFirst() ? cursor.getString(0) : null;
        }
    }

    long createPlaylist(String name) {
        ContentValues values = new ContentValues();
        values.put("name", name);
        return getWritableDatabase().insertOrThrow("playlists", null, values);
    }

    void renamePlaylist(long id, String name) {
        ContentValues values = new ContentValues(); values.put("name", name);
        getWritableDatabase().update("playlists", values, "id=?", new String[]{Long.toString(id)});
    }

    void deletePlaylist(long id) {
        getWritableDatabase().delete("playlists", "id=?", new String[]{Long.toString(id)});
    }

    void addToPlaylist(long playlist, long track) {
        SQLiteDatabase db = getWritableDatabase();
        db.execSQL("INSERT OR IGNORE INTO playlist_tracks(playlist_id,track_id,position) SELECT ?,?,COALESCE(MAX(position),-1)+1 FROM playlist_tracks WHERE playlist_id=?", new Object[]{playlist, track, playlist});
    }

    void removeFromPlaylist(long playlist, long track) {
        getWritableDatabase().delete("playlist_tracks", "playlist_id=? AND track_id=?", new String[]{Long.toString(playlist), Long.toString(track)});
    }

    void move(long playlist, long track, boolean up) {
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long position;
            try (Cursor cursor = db.rawQuery("SELECT position FROM playlist_tracks WHERE playlist_id=? AND track_id=?", new String[]{Long.toString(playlist), Long.toString(track)})) {
                if (!cursor.moveToFirst()) return;
                position = cursor.getLong(0);
            }
            // Positions are unique within a playlist: inserts append MAX+1 and moves swap two positions.
            // Deletions can leave gaps; there is no need to renumber every remaining entry.
            String neighborSql = up
                    ? "SELECT track_id,position FROM playlist_tracks WHERE playlist_id=? AND position<? ORDER BY position DESC,track_id DESC LIMIT 1"
                    : "SELECT track_id,position FROM playlist_tracks WHERE playlist_id=? AND position>? ORDER BY position,track_id LIMIT 1";
            try (Cursor cursor = db.rawQuery(neighborSql, new String[]{Long.toString(playlist), Long.toString(position)})) {
                if (cursor.moveToFirst()) {
                    long neighbor = cursor.getLong(0), neighborPosition = cursor.getLong(1);
                    db.execSQL("UPDATE playlist_tracks SET position=? WHERE playlist_id=? AND track_id=?", new Object[]{neighborPosition, playlist, track});
                    db.execSQL("UPDATE playlist_tracks SET position=? WHERE playlist_id=? AND track_id=?", new Object[]{position, playlist, neighbor});
                }
            }
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    MusicLibrary.Snapshot read() {
        MusicLibrary.Snapshot state = new MusicLibrary.Snapshot();
        HashMap<Long, MusicLibrary.Playlist> playlists = new HashMap<>();
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT id,message,attach_path,offline_path,liked,played_at,download_requested FROM tracks ORDER BY date DESC,id DESC", null)) {
            while (cursor.moveToNext()) {
                SerializedData data = new SerializedData(cursor.getBlob(1));
                try {
                    TLRPC.Message message = TLRPC.Message.TLdeserialize(data, data.readInt32(true), true);
                    if (message == null) continue;
                    String offline = cursor.getString(3);
                    boolean downloaded = offline != null && new File(offline).isFile();
                    message.attachPath = downloaded ? offline : cursor.getString(2);
                    MessageObject object = new MessageObject(account, message, false, true);
                    // MediaController skips undownloaded queue entries when offline.
                    object.mediaExists |= downloaded;
                    object.attachPathExists |= downloaded;
                    if (!MusicLibrary.canStore(object)) continue;
                    MusicLibrary.Track track = new MusicLibrary.Track(cursor.getLong(0), object, cursor.getInt(4) != 0,
                            cursor.getLong(5), downloaded ? offline : null, cursor.getInt(6) != 0);
                    state.byId.put(track.id, track);
                    state.tracks.add(track);
                } catch (Exception e) { FileLog.e(e); }
                finally { data.cleanup(); }
            }
        }
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT id,name FROM playlists ORDER BY id", null)) {
            while (cursor.moveToNext()) {
                MusicLibrary.Playlist playlist = new MusicLibrary.Playlist(cursor.getLong(0), cursor.getString(1));
                state.playlists.add(playlist);
                playlists.put(playlist.id, playlist);
            }
        }
        // One ordered scan instead of one SQL query per playlist (including empty playlists).
        try (Cursor cursor = getReadableDatabase().rawQuery("SELECT playlist_id,track_id FROM playlist_tracks ORDER BY playlist_id,position,track_id", null)) {
            while (cursor.moveToNext()) {
                MusicLibrary.Playlist playlist = playlists.get(cursor.getLong(0));
                MusicLibrary.Track track = state.byId.get(cursor.getLong(1));
                if (playlist != null && track != null) playlist.tracks.add(track);
            }
        }
        return state;
    }

    void clear() {
        SQLiteDatabase db = getWritableDatabase();
        db.delete("playlist_tracks", null, null);
        db.delete("playlists", null, null);
        db.delete("tracks", null, null);
    }
}
