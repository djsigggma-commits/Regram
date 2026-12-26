package app.regram.proxy;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.tgnet.ConnectionsManager;

import java.security.SecureRandom;
import java.util.BitSet;
import java.util.Objects;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/** One loopback MTProxy per process, shared by every initialized Telegram account. */
public final class TgWsProxy {
    public static final String ENABLED = "enabled", WIFI = "wifi", MOBILE = "mobile", TLS = "tls", TCP = "tcp";
    public static final String DOMAINS = "domains", MANUAL = "manual", WORKER = "worker", LEGACY = "legacy";
    public static final String PORT = "port", DC = "dc", POOL = "pool", LOG = "runtime_log";
    public static final String PROFILE = "route_profile";
    public enum State { OFF, PAUSED, STARTING, LISTENING, FAILED }

    private static final BitSet accounts = new BitSet();
    // Do not create a thread, RNG or timer queue for users who leave the bypass off.
    private static final class Worker {
        static final ScheduledThreadPoolExecutor queue = new ScheduledThreadPoolExecutor(1, r -> new Thread(r, "tgws-local"));
        static {
            queue.setRemoveOnCancelPolicy(true);
            queue.setKeepAliveTime(30, TimeUnit.SECONDS);
            queue.allowCoreThreadTimeOut(true);
        }
    }
    private static final class RandomSource {
        static final SecureRandom rng = new SecureRandom();
    }
    private static final class Preferences {
        static final SharedPreferences instance = ApplicationLoader.applicationContext.getSharedPreferences("regram_tgws", Context.MODE_PRIVATE);
    }
    private static ScheduledFuture<?> sampler, probeTimeout;
    private static int preferredPort;
    public static final long NO_TEST = -3, CHECKING = -2;
    private static long ping = NO_TEST;
    // Manual probes only; one bounded, in-memory series for the current listener generation.
    private static final long[] latencies = new long[30];
    private static int latencyCount;
    private static int probe;
    private static boolean standardProxy;
    private static String requested;
    private static String activeNetwork;
    private static Network activeLink;
    private static int generation;
    private static int port;
    private static String secret;
    private static volatile State state = State.OFF;
    // Only the single worker starts/stops the Go runtime. Never wait for Go on a UI/network thread.
    private static boolean running;

    private TgWsProxy() {}

    public static SharedPreferences preferences() {
        return Preferences.instance;
    }

    public static State state() { return state; }
    public static boolean enabled() { return preferences().getBoolean(ENABLED, false); }
    public static void setEnabled(boolean enabled) {
        preferences().edit().putBoolean(ENABLED, enabled).apply();
        refresh(false);
    }

    public static String network() { return ApplicationLoader.isConnectedToWiFi() ? WIFI : MOBILE; }
    public static String profile() { return profileFor(network()); }
    private static String profileFor(String network) {
        String choice = preferences().getString(PROFILE, "");
        return WIFI.equals(choice) || MOBILE.equals(choice) ? choice : network;
    }
    public static int configuredPort() {
        int value = preferences().getInt(PORT, TgWsPolicy.DEFAULT_PORT);
        return TgWsPolicy.validPort(value) ? value : TgWsPolicy.DEFAULT_PORT;
    }
    public static synchronized int currentPort() { return port == 0 ? configuredPort() : port; }
    public static synchronized long ping() { return ping; }
    public static synchronized long[] latencyHistory() {
        return java.util.Arrays.copyOf(latencies, latencyCount);
    }
    public static synchronized void clearLatencyHistory() {
        latencyCount = 0;
        java.util.Arrays.fill(latencies, 0);
        if (ping != CHECKING) ping = NO_TEST;
    }

    // Probe the same MTProto endpoint without putting its ephemeral secret into the saved proxy list.
    public static synchronized void check(ConnectionsManager manager) {
        if (state != State.LISTENING || ping == CHECKING) return;
        int id = ++probe;
        ping = CHECKING;
        probeTimeout = Worker.queue.schedule(() -> finishProbe(id, -1), 20, TimeUnit.SECONDS);
        manager.checkProxy("127.0.0.1", port, "", "", "dd" + secret, time -> finishProbe(id, time));
    }

    private static synchronized void finishProbe(int id, long time) {
        if (id != probe || ping != CHECKING) return;
        cancelProbeTimeout();
        ping = time < 0 ? -1 : time;
        if (latencyCount == latencies.length) {
            System.arraycopy(latencies, 1, latencies, 0, --latencyCount);
        }
        latencies[latencyCount++] = ping;
        TgWsDiagnostics.event(time < 0 ? "probe failed" : "probe " + time + " ms");
    }

    private static void cancelProbeTimeout() {
        if (probeTimeout != null) probeTimeout.cancel(false);
        probeTimeout = null;
    }

    public static synchronized void updateLogging() {
        boolean enabled = preferences().getBoolean(LOG, false);
        TgWsDiagnostics.setLogging(enabled);
        if (enabled && state == State.LISTENING) {
            if (sampler == null) sampler = Worker.queue.scheduleWithFixedDelay(
                    () -> TgWsDiagnostics.sample(status()), 0, 5, TimeUnit.SECONDS);
        } else if (sampler != null) {
            sampler.cancel(false);
            sampler = null;
        }
    }

    /** Called before native_init and when Telegram applies its regular proxy settings. */
    public static synchronized boolean route(int account, boolean standard) {
        if (account >= 0) accounts.set(account);
        standardProxy = standard;
        int previous = generation;
        refresh(false);
        if (requested == null) return false;
        if (previous == generation) {
            if (account >= 0) apply(account);
            else applyAll();
        }
        return true;
    }

    private static Network currentLink() {
        try {
            ConnectivityManager manager = ApplicationLoader.applicationContext.getSystemService(ConnectivityManager.class);
            return manager == null ? null : manager.getActiveNetwork();
        } catch (SecurityException unavailable) {
            return null;
        }
    }

    public static synchronized void onNetworkChanged() {
        if (requested == null) return;
        String network = network();
        Network link = currentLink();
        // Several accounts receive the same broadcast. Rebuild only once, including
        // Wi-Fi -> Wi-Fi handovers where the route profile has not changed.
        if (!network.equals(activeNetwork) || !Objects.equals(link, activeLink)) refresh(true, network, link);
    }

    public static synchronized void refresh(boolean restart) {
        boolean use = !standardProxy && enabled();
        refresh(restart, use ? network() : null, use ? currentLink() : null);
    }

    private static void refresh(boolean restart, String network, Network link) {
        SharedPreferences prefs = preferences();
        String next = null;
        int targetPort = 0;
        if (network != null) {
            targetPort = configuredPort();
            String profile = profileFor(network);
            restart |= !network.equals(activeNetwork) || !Objects.equals(link, activeLink);
            try {
                next = TgWsPolicy.build(prefs, profile);
            } catch (IllegalArgumentException invalid) {
                next = ""; // Invalid Worker configuration: fail closed until corrected.
            }
            restart |= preferredPort != targetPort;
        }
        if (next == null) state = standardProxy && enabled() ? State.PAUSED : State.OFF;
        if (Objects.equals(next, requested) && (!restart || next == null)) return;
        activeNetwork = network;
        activeLink = link;
        preferredPort = targetPort;
        requested = next;
        int token = ++generation;
        ++probe;
        cancelProbeTimeout();
        ping = NO_TEST;
        clearLatencyHistory();
        port = 0;
        secret = null;
        if (next != null) state = State.STARTING;
        if (!standardProxy) applyAll();
        final String policy = next;
        updateLogging();
        TgWsDiagnostics.event(state.name() + (policy == null ? "" : " " + activeNetwork));
        final int requestedPort = targetPort;
        Worker.queue.execute(() -> reconcile(token, policy, requestedPort));
    }

    private static void applyAll() {
        for (int a = accounts.nextSetBit(0); a >= 0; a = accounts.nextSetBit(a + 1)) apply(a);
    }

    private static void apply(int account) {
        if (requested == null) {
            ConnectionsManager.native_setProxySettings(account, "", 1080, "", "", "");
        } else {
            // As with WebProxyTransport, don't silently connect directly while starting or on failure.
            ConnectionsManager.native_setProxySettings(account, "127.0.0.1", port == 0 ? 9 : port,
                    "", "", secret == null ? "" : "dd" + secret);
        }
    }

    private static void reconcile(int token, String policy, int targetPort) {
        synchronized (TgWsProxy.class) {
            if (token != generation) return;
        }
        try {
            if (running) {
                TgWsNative.stop();
                running = false;
            }
            if (policy == null) return;
            if (policy.isEmpty()) {
                synchronized (TgWsProxy.class) {
                    if (token == generation) state = State.FAILED;
                }
                return;
            }
            SecureRandom random = RandomSource.rng;
            byte[] key = new byte[16];
            random.nextBytes(key);
            StringBuilder hex = new StringBuilder(32);
            for (byte b : key) hex.append(Character.forDigit((b & 255) >>> 4, 16)).append(Character.forDigit(b & 15, 16));
            String raw = hex.toString();
            TgWsNative.resetCooldowns();
            for (int i = 0; i < 6; i++) {
                int candidate = i == 0 ? targetPort : 49152 + random.nextInt(16384);
                int result = TgWsNative.start(candidate, raw, policy);
                if (result == -3) {
                    TgWsDiagnostics.event("port busy, retrying");
                    continue;
                }
                if (result != 0) break;
                running = true;
                synchronized (TgWsProxy.class) {
                    // A queued newer generation will close this listener. Never publish a stale endpoint.
                    if (token != generation) return;
                    port = candidate;
                    secret = raw;
                    applyAll();
                    state = State.LISTENING;
                    updateLogging();
                    TgWsDiagnostics.event("LISTENING");
                }
                return;
            }
        } catch (LinkageError | RuntimeException error) {
            FileLog.e(error);
        }
        synchronized (TgWsProxy.class) {
            if (token == generation) {
                state = State.FAILED;
                TgWsDiagnostics.event("FAILED");
            }
        }
    }

    public static String status() {
        if (state != State.LISTENING) return "";
        String value = TgWsNative.status();
        return value == null ? "" : value;
    }
}
