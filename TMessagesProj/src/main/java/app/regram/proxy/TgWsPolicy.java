package app.regram.proxy;

import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validated settings for the comma-delimited TgWsProxy Android runtime. */
public final class TgWsPolicy {
    // Indices 0..3 are persisted by the first release. Never reorder them.
    private static final String[] ROUTES = {
            "cf_proxy_ws", "direct_ws", "cf_proxy_ws|direct_ws", "direct_ws|cf_proxy_ws",
            "cf_worker_ws", "cf_worker_ws|cf_proxy_ws", "cf_proxy_ws|cf_worker_ws",
            "cf_worker_ws|direct_ws", "direct_ws|cf_worker_ws", "cf_worker_ws|cf_proxy_ws|direct_ws"
    };
    private static final Pattern HOST = Pattern.compile(
            "(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");
    public static final String SOURCE = "https://raw.githubusercontent.com/Flowseal/tg-ws-proxy/main/.github/cfproxy-domains.txt";
    public static final String DEFAULT_DC = "1:149.154.175.50\n2:149.154.167.51\n3:149.154.175.100\n4:149.154.167.91\n5:149.154.171.5\n203:91.105.192.100";
    public static final int DEFAULT_PORT = 1443;

    private TgWsPolicy() {}

    public static int mode(int value) { return value >= 0 && value < ROUTES.length ? value : 0; }
    public static int modeCount() { return ROUTES.length; }
    public static String order(int value) { return ROUTES[mode(value)]; }
    public static boolean usesWorker(int value) { return order(value).contains("cf_worker_ws"); }
    public static boolean validPort(int port) { return port >= 1024 && port <= 65535; }
    public static int pool(int value) { return value == 4 || value == 6 || value == 8 ? value : 0; }

    public static String hostname(String input) {
        String host = input.trim().toLowerCase(Locale.ROOT);
        return host.length() <= 253 && HOST.matcher(host).matches() ? host : "";
    }

    // A manually entered list is all-or-nothing. The upstream list may contain comments.
    public static String manualDomains(String input) { return parseDomains(input, true); }
    public static String domains(String input) { return parseDomains(input, false); }

    private static String parseDomains(String input, boolean manual) {
        LinkedHashSet<String> hosts = new LinkedHashSet<>();
        for (String line : input.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String host = hostname(line);
            if (host.isEmpty() && manual) return "";
            if (!host.isEmpty()) hosts.add(host);
            if (hosts.size() > 64) return "";
            if (!manual && hosts.size() == 64) break;
        }
        if (!manual && hosts.size() < 3) return "";
        StringBuilder result = new StringBuilder();
        for (String host : hosts) {
            if (result.length() > 0) result.append('|');
            result.append(host);
        }
        return result.toString();
    }

    public static String dcAddresses(String input) {
        LinkedHashSet<String> ids = new LinkedHashSet<>();
        StringBuilder out = new StringBuilder();
        for (String line : input.split("\n")) {
            if (line.trim().isEmpty()) continue;
            String[] pair = line.trim().split(":", -1);
            if (pair.length != 2 || !pair[0].matches("[1-5]|203") || !ids.add(pair[0])) return "";
            String[] octets = pair[1].split("\\.", -1);
            if (octets.length != 4) return "";
            for (String octet : octets) {
                if (!octet.matches("0|[1-9][0-9]{0,2}") || Integer.parseInt(octet) > 255) return "";
            }
            int a = Integer.parseInt(octets[0]), b = Integer.parseInt(octets[1]);
            if (a == 0 || a == 10 || a == 127 || a >= 224 || a == 169 && b == 254 || a == 192 && b == 168
                    || a == 172 && b >= 16 && b <= 31 || a == 100 && b >= 64 && b <= 127) return "";
            if (out.length() != 0) out.append('\n');
            out.append(line.trim());
        }
        return out.toString();
    }

    public static boolean tcp(SharedPreferences prefs, String profile) {
        return prefs.getBoolean(profile + "_tcp", prefs.getBoolean(TgWsProxy.TCP, false));
    }

    static String build(SharedPreferences prefs, String profile) {
        int mode = prefs.getInt(profile, 0);
        String worker = hostname(prefs.getString(TgWsProxy.WORKER, ""));
        String dc = dcAddresses(prefs.getString(TgWsProxy.DC, ""));
        String manual = manualDomains(prefs.getString(TgWsProxy.MANUAL, ""));
        String policy = build(mode, prefs.getBoolean(TgWsProxy.TLS, false), tcp(prefs, profile),
                prefs.getString(TgWsProxy.DOMAINS, ""), dc);
        if (order(mode).contains("cf_proxy_ws") && !manual.isEmpty()) policy += ",@cf_manual_domains=" + manual;
        if (usesWorker(mode)) {
            if (worker.isEmpty()) throw new IllegalArgumentException("Worker host required");
            policy += ",@worker_domain=" + worker + ",@worker_transport="
                    + (prefs.getBoolean(TgWsProxy.LEGACY, false) ? "legacy_websocket" : "chunk_relay");
        }
        return policy + ",@mtproto_pool=" + pool(prefs.getInt(TgWsProxy.POOL, 0));
    }

    static String build(int mode, boolean tls, boolean tcp, String cachedDomains) {
        return build(mode, tls, tcp, cachedDomains, "");
    }

    private static String build(int mode, boolean tls, boolean tcp, String cachedDomains, String dc) {
        String order = order(mode);
        boolean cf = order.contains("cf_proxy_ws");
        boolean direct = order.contains("direct_ws");
        boolean worker = usesWorker(mode);
        boolean first = order.startsWith("cf_proxy_ws");
        if (tcp) order += "|tcp_fallback";
        boolean fallback = order.contains("|");
        String cached = cf ? domains(cachedDomains.replace('|', '\n')) : "";
        String legacy = order.startsWith("cf_worker_ws") ? (fallback ? "worker_first" : "worker_only")
                : first ? (fallback ? "cf_first" : "cf_only") : (fallback ? "direct_with_fallback" : "direct_only");
        return (dc.isEmpty() ? "1:149.154.175.50,2:149.154.167.51,4:149.154.167.91,203:91.105.192.100" : dc.replace('\n', ','))
                + ",@connection_mode=" + legacy
                + ",@cfproxy=" + flag(cf) + ",@cfproxy_priority=" + flag(first && fallback)
                + ",@cfproxy_only=" + flag(cf && !fallback) + ",@cfproxy_no_tls=" + flag(!tls)
                + ",@route_order=" + order + ",@route_direct_ws=" + flag(direct)
                + ",@route_cf_proxy_ws=" + flag(cf) + ",@route_tcp_fallback=" + flag(tcp)
                + ",@route_worker_ws=" + flag(worker) + ",@worker_enabled=" + flag(worker) + ",@route_awg_warp=0"
                + ",@preferred_route=" + order.split("\\|", 2)[0] + ",@route_fallback=" + flag(fallback)
                + (cached.isEmpty() ? "" : ",@cf_cached_domains=" + cached);
    }

    private static int flag(boolean enabled) { return enabled ? 1 : 0; }
}
