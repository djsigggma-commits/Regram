package app.regram.proxy;

import org.telegram.messenger.AndroidUtilities;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Optional manual refresh from the same HTTPS source as TgWsProxy Android. */
public final class TgWsDomains {
    private static final AtomicBoolean updating = new AtomicBoolean();
    private static final class Client {
        static final OkHttpClient instance = new OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS)
                .followRedirects(false).build();
    }
    public enum Result { IDLE, BUSY, UPDATED, FAILED }
    private static volatile Result lastResult = Result.IDLE;

    private TgWsDomains() {}

    public static Result result() { return updating.get() ? Result.BUSY : lastResult; }

    public static void update() {
        if (!updating.compareAndSet(false, true)) return;
        Client.instance.newCall(new Request.Builder().url(TgWsPolicy.SOURCE).build()).enqueue(new Callback() {
            @Override public void onFailure(Call call, IOException exception) { finish(""); }

            @Override public void onResponse(Call call, Response response) {
                String domains = "";
                try (Response r = response) {
                    if (r.isSuccessful() && r.body() != null && !r.body().source().request(65537)) {
                        domains = TgWsPolicy.domains(r.body().string());
                    }
                } catch (IOException ignored) {
                    // Preserve the last known list and the built-in pool.
                }
                finish(domains);
            }
        });
    }

    private static void finish(String domains) {
        AndroidUtilities.runOnUIThread(() -> {
            if (!domains.isEmpty() && !domains.equals(TgWsProxy.preferences().getString(TgWsProxy.DOMAINS, ""))) {
                TgWsProxy.preferences().edit().putString(TgWsProxy.DOMAINS, domains).apply();
                TgWsProxy.refresh(false);
            }
            lastResult = domains.isEmpty() ? Result.FAILED : Result.UPDATED;
            updating.set(false);
        });
    }
}
