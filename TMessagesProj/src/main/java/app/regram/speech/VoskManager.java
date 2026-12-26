package app.regram.speech;

import android.content.SharedPreferences;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import app.regram.utils.DownloadProgress;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import tw.nekomimi.nekogram.NekoConfig;
import tw.nekomimi.nekogram.utils.HttpClient;

public final class VoskManager {

    public interface DownloadListener {
        void onProgress(long done, long total);

        void onFinished(VoskModel model, Throwable error);
    }

    private static final String KEY_LANGUAGE = "OEVoskLanguage";
    private static final String READY_MARKER = ".ready";
    private static final int BUFFER_SIZE = 64 * 1024;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final ExecutorService MODEL_INFO_IO = Executors.newSingleThreadExecutor(
            task -> new Thread(task, "vosk-model-info"));
    private static final ArrayList<DownloadListener> listeners = new ArrayList<>();

    private static volatile String downloadingCode;
    private static volatile long downloadedBytes;
    private static volatile long totalBytes;
    private static volatile AtomicBoolean cancelled = new AtomicBoolean();
    private static volatile Call downloadingCall;

    private VoskManager() {
    }

    private static SharedPreferences preferences() {
        return NekoConfig.getPreferences();
    }

    public static String getLanguage() {
        String stored = preferences().getString(KEY_LANGUAGE, null);
        if (!TextUtils.isEmpty(stored)) {
            return stored;
        }
        Locale locale = Locale.getDefault();
        VoskModel guessed = VoskModels.forCurrentLocale(locale.getLanguage(), locale.getCountry());
        return guessed != null ? guessed.code : "en-us";
    }

    public static void setLanguage(String code) {
        preferences().edit().putString(KEY_LANGUAGE, code).apply();
        VoskTranscriber.releaseModel();
    }

    public static File getModelsDir() {
        return ApplicationLoader.getFilesDirFixed("vosk");
    }

    public static File getModelDir(String code) {
        File root = getModelsDir();
        return root == null ? null : new File(root, code);
    }

    public static boolean isInstalled(String code) {
        File dir = getModelDir(code);
        return dir != null && new File(dir, READY_MARKER).exists();
    }

    public static boolean hasAnyModel() {
        for (VoskModel model : VoskModels.all()) {
            if (isInstalled(model.code)) {
                return true;
            }
        }
        return false;
    }

    public static long installedSize(String code) {
        File dir = getModelDir(code);
        return dir == null ? 0 : directorySize(dir);
    }

    /** Settings must not recursively traverse model directories on the UI thread. */
    public static void requestInstalledSize(String code, Utilities.Callback<Long> callback) {
        MODEL_INFO_IO.execute(() -> {
            long size = installedSize(code);
            AndroidUtilities.runOnUIThread(() -> callback.run(size));
        });
    }

    public static String getDownloadingCode() {
        return downloadingCode;
    }

    public static long getDownloadedBytes() {
        return downloadedBytes;
    }

    public static long getTotalBytes() {
        return totalBytes;
    }

    public static void addListener(DownloadListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(DownloadListener listener) {
        listeners.remove(listener);
    }

    public static void cancelDownload() {
        cancelled.set(true);
        Call call = downloadingCall;
        if (call != null) call.cancel();
    }

    public static void download(VoskModel model) {
        if (model == null || downloadingCode != null) {
            return;
        }
        downloadingCode = model.code;
        downloadedBytes = 0;
        totalBytes = model.size;
        cancelled = new AtomicBoolean();
        final AtomicBoolean cancelFlag = cancelled;
        DownloadProgress progress = new DownloadProgress(
                task -> AndroidUtilities.runOnUIThread(task, 100), VoskManager::notifyProgress);
        executor.submit(() -> {
            Throwable error = null;
            try {
                downloadInternal(model, cancelFlag, progress);
            } catch (Throwable e) {
                error = cancelFlag.get() ? new InterruptedException("cancelled") : e;
                if (!(error instanceof InterruptedException)) {
                    FileLog.e(e);
                }
            } finally {
                downloadingCall = null;
            }
            final Throwable result = error;
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    progress.finish();
                } finally {
                    downloadingCode = null;
                    notifyFinished(model, result);
                }
            });
        });
    }

    private static void downloadInternal(VoskModel model, AtomicBoolean cancelFlag,
                                         DownloadProgress progress) throws Exception {
        File root = getModelsDir();
        if (root == null) {
            throw new IOException("no models dir");
        }
        File archive = new File(root, model.code + ".zip");
        File target = new File(root, model.code);
        File staging = new File(root, model.code + ".tmp");
        deleteRecursive(staging);
        archive.delete();

        try {
            downloadAndInstall(model, cancelFlag, progress, archive, staging, target);
        } finally {
            archive.delete();
            deleteRecursive(staging);
        }
    }

    private static void downloadAndInstall(VoskModel model, AtomicBoolean cancelFlag,
                                           DownloadProgress progress, File archive,
                                           File staging, File target) throws Exception {
        OkHttpClient client = HttpClient.INSTANCE.getInstance().newBuilder()
                .callTimeout(0, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
                .build();
        Request request = new Request.Builder().url(model.url).build();
        MessageDigest digest = MessageDigest.getInstance("MD5");
        Call call = client.newCall(request);
        downloadingCall = call;
        if (cancelFlag.get()) {
            call.cancel();
            throw new InterruptedException("cancelled");
        }
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("http " + response.code());
            }
            ResponseBody body = response.body();
            if (body == null) {
                throw new IOException("empty body");
            }
            long contentLength = body.contentLength();
            if (contentLength > 0) {
                totalBytes = contentLength;
            }
            byte[] buffer = new byte[BUFFER_SIZE];
            long done = 0;
            try (InputStream input = body.byteStream();
                 OutputStream output = new FileOutputStream(archive)) {
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (cancelFlag.get()) {
                        throw new InterruptedException("cancelled");
                    }
                    output.write(buffer, 0, read);
                    digest.update(buffer, 0, read);
                    done += read;
                    downloadedBytes = done;
                    progress.update(done, totalBytes);
                }
            }
        }

        if (!TextUtils.isEmpty(model.md5)) {
            StringBuilder hash = new StringBuilder();
            for (byte b : digest.digest()) {
                hash.append(String.format(Locale.US, "%02x", b));
            }
            if (!model.md5.equalsIgnoreCase(hash.toString())) {
                throw new IOException("checksum mismatch");
            }
        }

        unzipStripRoot(archive, staging, cancelFlag);
        if (cancelFlag.get()) {
            throw new InterruptedException("cancelled");
        }
        if (!new File(staging, READY_MARKER).createNewFile()) {
            throw new IOException("cannot mark model ready");
        }
        deleteRecursive(target);
        if (!staging.renameTo(target)) {
            throw new IOException("cannot move model");
        }
    }

    private static void unzipStripRoot(File archive, File target, AtomicBoolean cancelFlag) throws Exception {
        if (!target.isDirectory() && !target.mkdirs()) {
            throw new IOException("cannot create staging dir");
        }
        String canonicalTarget = target.getCanonicalPath() + File.separator;
        boolean extractedFile = false;
        byte[] buffer = new byte[BUFFER_SIZE];
        try (ZipInputStream zip = new ZipInputStream(new java.io.BufferedInputStream(
                new java.io.FileInputStream(archive), BUFFER_SIZE))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (cancelFlag.get()) {
                    throw new InterruptedException("cancelled");
                }
                String name = stripRoot(entry.getName());
                if (TextUtils.isEmpty(name)) {
                    continue;
                }
                File out = new File(target, name);
                if (!out.getCanonicalPath().startsWith(canonicalTarget)) {
                    throw new IOException("bad entry " + entry.getName());
                }
                if (entry.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null) {
                    parent.mkdirs();
                }
                try (OutputStream output = new FileOutputStream(out)) {
                    int read;
                    while ((read = zip.read(buffer)) != -1) {
                        if (cancelFlag.get()) {
                            throw new InterruptedException("cancelled");
                        }
                        output.write(buffer, 0, read);
                    }
                }
                extractedFile = true;
            }
        }
        if (!extractedFile) {
            throw new IOException("empty model archive");
        }
    }

    private static String stripRoot(String name) {
        if (name == null) {
            return null;
        }
        int slash = name.indexOf('/');
        if (slash < 0) {
            return "";
        }
        return name.substring(slash + 1);
    }

    public static void delete(String code) {
        File dir = getModelDir(code);
        if (dir == null) {
            VoskTranscriber.releaseModel();
            return;
        }
        new File(dir, READY_MARKER).delete();
        VoskTranscriber.afterRelease(() -> deleteRecursive(dir));
    }

    private static void deleteRecursive(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursive(child);
            }
        }
        file.delete();
    }

    private static long directorySize(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        if (file.isFile()) {
            return file.length();
        }
        long size = 0;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                size += directorySize(child);
            }
        }
        return size;
    }

    private static void notifyProgress(long done, long total) {
        for (DownloadListener listener : new ArrayList<>(listeners)) {
            try {
                listener.onProgress(done, total);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }

    private static void notifyFinished(VoskModel model, Throwable error) {
        for (DownloadListener listener : new ArrayList<>(listeners)) {
            try {
                listener.onFinished(model, error);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }
    }
}
