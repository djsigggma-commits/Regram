package app.regram.player;

import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;

import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

import java.io.IOException;

/** Worker-thread bridge to public lyrics services. No credentials or login bypass. */
final class ExtraLyrics {
    private static PyObject module;

    private static synchronized PyObject python() {
        if (module == null) {
            if (!Python.isStarted()) {
                try {
                    Python.start(new AndroidPlatform(ApplicationLoader.applicationContext));
                } catch (IllegalStateException e) {
                    if (!Python.isStarted()) throw e;
                }
            }
            module = Python.getInstance().getModule("regram_lyrics");
        }
        return module;
    }

    static Lyrics request(OnlineLyrics.Query query, OnlineLyrics.Provider provider) throws Exception {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        JSONObject result = new JSONObject(python().callAttr("lookup", provider.name(),
                query.title, query.artist == null ? "" : query.artist, query.duration).toString());
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        String status = result.optString("status");
        if ("missing".equals(status)) return null;
        if (!"ok".equals(status)) throw new IOException("Lyrics service unavailable: " + provider.name());
        return Lyrics.parse(result.optString("text", null), Lyrics.SOURCE_ONLINE, provider.label);
    }
}
