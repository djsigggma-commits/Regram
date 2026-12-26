package app.regram.player;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.concurrent.atomic.AtomicInteger;
import org.telegram.messenger.ApplicationLoader;

/** Main-thread settings for the shared music player. No preferences or UI callbacks in the PCM loop. */
public final class MusicSound {
    private static SharedPreferences prefs;
    private static final String KEY = "curve1";
    private static MusicDsp.Curve saved = MusicDsp.Curve.FLAT;
    static volatile MusicDsp.Curve current = saved;
    static volatile Meter preview;

    private MusicSound() {}

    public static void initialize() {
        if (prefs != null) return;
        prefs = ApplicationLoader.applicationContext.getSharedPreferences("regram_music_sound", Context.MODE_PRIVATE);
        current = saved = MusicDsp.Curve.decode(prefs.getInt(KEY, saved.encode()));
    }

    static Meter begin() {
        initialize();
        current = saved;
        return preview = new Meter();
    }

    static void change(Meter token, MusicDsp.Curve draft) {
        if (preview == token) current = draft;
    }

    static void finish(Meter token, boolean apply) {
        if (preview != token) return;
        if (apply) {
            saved = current;
            prefs.edit().putInt(KEY, saved.encode()).apply();
        } else current = saved;
        preview = null;
    }

    /** Keep only two peak values between frames, never samples or a reference to the dialog. */
    static final class Meter {
        private final AtomicInteger peaks = new AtomicInteger();
        void publish(int value) {
            int old, next;
            do {
                old = peaks.get();
                next = Math.max(old >>> 16, value >>> 16) << 16 | Math.max(old & 65535, value & 65535);
            } while (!peaks.compareAndSet(old, next));
        }
        int read() { return peaks.getAndSet(0); }
    }
}
