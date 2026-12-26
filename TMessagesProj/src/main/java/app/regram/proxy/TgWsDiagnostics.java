package app.regram.proxy;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Locale;

/** Only allow-listed counters and route names may leave the runtime. Never log the native status string. */
public final class TgWsDiagnostics {
    private static final ArrayDeque<String> events = new ArrayDeque<>();
    private static boolean logging;
    private static String previous;

    public final long active, total, up, down, connectMs, rejected;
    public final String backend;
    public final boolean fallback, failed;

    public TgWsDiagnostics(String status) {
        active = number(status, "active");
        total = number(status, "total");
        up = number(status, "bytes_up");
        down = number(status, "bytes_down");
        connectMs = number(status, "connect_ms");
        rejected = number(status, "handshake_rejected");
        fallback = "true".equals(field(status, "fallback_used"));
        failed = field(status, "status").startsWith("FAILED");
        switch (field(status, "actual_backend")) {
            case "cf_proxy_ws": backend = "Cloudflare"; break;
            case "cf_worker_ws": backend = "Worker"; break;
            case "direct_ws": backend = "WebSocket"; break;
            case "direct_tcp": case "tcp_fallback": backend = "TCP"; break;
            default: backend = "—";
        }
    }

    private static String field(String status, String key) {
        int start = status.startsWith(key + "=") ? 0 : status.indexOf(";" + key + "=") + 1;
        if (start == 0 && !status.startsWith(key + "=")) return "";
        start += key.length() + 1;
        int end = status.indexOf(';', start);
        return status.substring(start, end == -1 ? status.length() : end);
    }

    private static long number(String status, String key) {
        String value = field(status, key);
        if (value.isEmpty()) return 0;
        try { return Math.max(0, Long.parseLong(value)); }
        catch (NumberFormatException invalid) { return 0; }
    }

    static synchronized void setLogging(boolean enabled) {
        logging = enabled;
        if (!enabled) clear();
    }

    static synchronized void event(String message) {
        if (!logging) return;
        if (events.size() == 100) events.removeFirst();
        events.addLast(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + message);
    }

    private String summary() {
        return backend + " active=" + active + " total=" + total + " fallback=" + fallback
                + " connect_ms=" + connectMs + " rejected=" + rejected + " failed=" + failed;
    }

    static synchronized void sample(String status) {
        if (!logging || status.isEmpty()) return;
        String summary = new TgWsDiagnostics(status).summary();
        if (!summary.equals(previous)) event(summary);
        previous = summary;
    }

    public static synchronized void clear() {
        previous = null;
        events.clear();
    }

    public static synchronized String log() {
        StringBuilder result = new StringBuilder();
        for (String line : events) result.append(line).append('\n');
        return result.toString();
    }

    public String report() {
        return "re:gram • TgWsProxy 1.11.10\n" + TgWsProxy.state() + " " + TgWsProxy.network() + " profile=" + TgWsProxy.profile() + "\n"
                + summary() + " up=" + up + " down=" + down + "\n" + log();
    }
}
