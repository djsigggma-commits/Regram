package app.regram.player;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.LruCache;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.SerializedData;
import org.telegram.tgnet.TLRPC;

import java.io.File;

import app.regram.music.MusicOnline;

/** Explicit external-audio upload; never passes a synthetic document id to Telegram.
 * Entry points and callbacks run on the UI thread, independently of player navigation. */
public final class ProfileMusicUpload {
    private static final long TIMEOUT_MS = 10 * 60 * 1000L;
    private static final LruCache<String, TLRPC.Document> documents = new LruCache<>(128);

    public interface Callback {
        void onResult(TLRPC.Document document, TLRPC.TL_error error);
    }

    private ProfileMusicUpload() {}

    static String key(MessageObject message) {
        return message.currentAccount + ":" + UserConfig.getInstance(message.currentAccount).getClientUserId()
                + ":" + message.getDocument().id;
    }

    private static SharedPreferences preferences(MessageObject message) {
        return ApplicationLoader.applicationContext.getSharedPreferences("regram_profile_music_"
                + message.currentAccount + "_" + UserConfig.getInstance(message.currentAccount).getClientUserId(), Context.MODE_PRIVATE);
    }

    public static TLRPC.Document getDocument(MessageObject message) {
        if (!MusicOnline.isExternal(message)) return message.getDocument();
        String key = key(message);
        TLRPC.Document document = documents.get(key);
        if (document != null) return document;
        SerializedData data = null;
        try {
            String encoded = preferences(message).getString(Long.toString(message.getDocument().id), null);
            if (encoded == null) return null;
            if (encoded.length() > 1024 * 1024) throw new IllegalArgumentException("Oversized profile music document");
            data = new SerializedData(Base64.decode(encoded, Base64.NO_WRAP));
            document = TLRPC.Document.TLdeserialize(data, data.readInt32(true), true);
            if (!(document instanceof TLRPC.TL_document) || document.id <= 0) throw new IllegalArgumentException("Invalid profile music document");
            documents.put(key, document);
            return document;
        } catch (Exception e) {
            FileLog.e(e);
            forget(message);
            return null;
        } finally {
            if (data != null) data.cleanup();
        }
    }

    public static void forget(MessageObject message) {
        documents.remove(key(message));
        preferences(message).edit().remove(Long.toString(message.getDocument().id)).apply();
    }

    private static void remember(MessageObject message, TLRPC.Document document) {
        SerializedData data = new SerializedData();
        try {
            document.serializeToStream(data);
            preferences(message).edit().putString(Long.toString(message.getDocument().id),
                    Base64.encodeToString(data.toByteArray(), Base64.NO_WRAP)).apply();
            documents.put(key(message), document);
        } finally {
            data.cleanup();
        }
    }

    public static TLRPC.TL_error error(String text) {
        TLRPC.TL_error error = new TLRPC.TL_error();
        error.code = -1;
        error.text = text;
        return error;
    }

    public static void upload(MessageObject message, Callback callback) {
        TLRPC.Document known = getDocument(message);
        if (known != null) {
            callback.onResult(known, null);
            return;
        }
        Upload upload = new Upload(message, callback);
        try {
            upload.start();
        } catch (Exception e) {
            FileLog.e(e);
            upload.finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
        }
    }

    private static final class Upload implements NotificationCenter.NotificationCenterDelegate {
        final MessageObject message;
        final Callback callback;
        final int account;
        final long owner;
        final Runnable timeout = () -> finish(null, error("REGRAM_MUSIC_TIMEOUT"));
        File file;
        String path;
        int requestId;
        boolean finished;
        boolean listening;
        boolean watchingLogout;

        Upload(MessageObject message, Callback callback) {
            this.message = message;
            this.callback = callback;
            account = message.currentAccount;
            owner = UserConfig.getInstance(account).getClientUserId();
        }

        boolean validAccount() {
            return owner != 0 && owner == UserConfig.getInstance(account).getClientUserId();
        }

        void start() {
            if (!validAccount()) {
                finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                return;
            }
            NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.appDidLogout);
            watchingLogout = true;
            AndroidUtilities.runOnUIThread(timeout, TIMEOUT_MS);
            MusicOnline.fetchForProfile(message, ok -> {
                if (finished) return;
                if (!validAccount()) {
                    finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                } else if (!ok) {
                    finish(null, error("REGRAM_MUSIC_DOWNLOAD_FAILED"));
                } else {
                    // The online cache may be evicted/disposed while Telegram reads the file.
                    // Upload our own snapshot, not the playback/cache path.
                    Utilities.globalQueue.postRunnable(() -> {
                        File copy = null;
                        try {
                            File source = new File(message.messageOwner.attachPath);
                            File directory = new File(ApplicationLoader.applicationContext.getCacheDir(), "profile-music-uploads");
                            if (!directory.isDirectory() && !directory.mkdirs()) throw new java.io.IOException("Upload cache unavailable");
                            copy = File.createTempFile("audio-", suffix(message.getDocument().mime_type), directory);
                            if (!source.isFile() || source.length() == 0 || !AndroidUtilities.copyFile(source, copy))
                                throw new java.io.IOException("Audio copy failed");
                        } catch (Exception e) {
                            FileLog.e(e);
                            if (copy != null) copy.delete();
                            copy = null;
                        }
                        final File ready = copy;
                        AndroidUtilities.runOnUIThread(() -> beginUpload(ready));
                    });
                }
            });
        }

        void beginUpload(File ready) {
            if (finished) {
                if (ready != null) ready.delete();
                return;
            }
            file = ready;
            if (!validAccount()) {
                finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                return;
            }
            if (file == null) {
                finish(null, error("REGRAM_MUSIC_DOWNLOAD_FAILED"));
                return;
            }
            path = file.getAbsolutePath();
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.addObserver(this, NotificationCenter.fileUploaded);
            center.addObserver(this, NotificationCenter.fileUploadFailed);
            listening = true;
            try {
                FileLoader.getInstance(account).uploadFile(path, false, false, ConnectionsManager.FileTypeAudio);
            } catch (Exception e) {
                FileLog.e(e);
                finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
            }
        }

        @Override
        public void didReceivedNotification(int id, int currentAccount, Object... args) {
            if (finished || currentAccount != account) return;
            if (id == NotificationCenter.appDidLogout) {
                finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                return;
            }
            // FileLoader notifications need value equality, not String object identity.
            if (path == null || args.length == 0 || !path.equals(args[0])) return;
            if (!validAccount()) {
                finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                return;
            }
            if (id == NotificationCenter.fileUploadFailed) {
                finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
            } else if (id == NotificationCenter.fileUploaded) {
                unlisten();
                if (args.length < 2 || !(args[1] instanceof TLRPC.InputFile)) {
                    finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
                    return;
                }
                TLRPC.TL_inputMediaUploadedDocument media = new TLRPC.TL_inputMediaUploadedDocument();
                media.file = (TLRPC.InputFile) args[1];
                media.mime_type = message.getDocument().mime_type;
                TLRPC.TL_documentAttributeAudio audio = new TLRPC.TL_documentAttributeAudio();
                audio.flags = 3;
                audio.title = message.getMusicTitle();
                audio.performer = message.getMusicAuthor();
                audio.duration = message.getDuration();
                media.attributes.add(audio);
                TLRPC.TL_documentAttributeFilename filename = new TLRPC.TL_documentAttributeFilename();
                String title = audio.title == null ? "Audio" : audio.title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
                filename.file_name = title.substring(0, Math.min(120, title.length())) + suffix(media.mime_type);
                media.attributes.add(filename);
                TLRPC.TL_messages_uploadMedia request = new TLRPC.TL_messages_uploadMedia();
                request.peer = new TLRPC.TL_inputPeerSelf();
                request.media = media;
                try {
                    requestId = ConnectionsManager.getInstance(account).sendRequest(request, (response, failure) ->
                            AndroidUtilities.runOnUIThread(() -> {
                                if (finished) return;
                                requestId = 0;
                                if (!validAccount()) {
                                    finish(null, error("REGRAM_MUSIC_ACCOUNT_CHANGED"));
                                } else if (failure != null) {
                                    finish(null, failure);
                                } else if (response instanceof TLRPC.TL_messageMediaDocument
                                        && ((TLRPC.TL_messageMediaDocument) response).document instanceof TLRPC.TL_document
                                        && ((TLRPC.TL_messageMediaDocument) response).document.id > 0) {
                                    TLRPC.Document document = ((TLRPC.TL_messageMediaDocument) response).document;
                                    try {
                                        remember(message, document);
                                    } catch (Exception e) {
                                        FileLog.e(e);
                                        finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
                                        return;
                                    }
                                    finish(document, null);
                                } else {
                                    finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
                                }
                            }), ConnectionsManager.RequestFlagFailOnServerErrors);
                } catch (Exception e) {
                    FileLog.e(e);
                    finish(null, error("REGRAM_MUSIC_UPLOAD_FAILED"));
                }
            }
        }

        void unlisten() {
            if (!listening) return;
            listening = false;
            NotificationCenter center = NotificationCenter.getInstance(account);
            center.removeObserver(this, NotificationCenter.fileUploaded);
            center.removeObserver(this, NotificationCenter.fileUploadFailed);
        }

        void finish(TLRPC.Document document, TLRPC.TL_error failure) {
            if (finished) return;
            finished = true;
            AndroidUtilities.cancelRunOnUIThread(timeout);
            unlisten();
            if (watchingLogout) {
                watchingLogout = false;
                NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.appDidLogout);
            }
            if (requestId != 0) ConnectionsManager.getInstance(account).cancelRequest(requestId, true);
            if (failure != null && path != null) FileLoader.getInstance(account).cancelFileUpload(path, false);
            if (file != null) file.delete();
            callback.onResult(document, failure);
        }
    }

    private static String suffix(String mime) {
        if ("audio/mpeg".equals(mime)) return ".mp3";
        if ("audio/ogg".equals(mime) || "audio/opus".equals(mime)) return ".ogg";
        if ("audio/webm".equals(mime)) return ".webm";
        return ".m4a";
    }
}
