"""Offline provider fixtures and executable JVM selection/cache/lifecycle contracts."""
import importlib.util
import io
import json
from pathlib import Path
import sys
import time
import types

import pytest

from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
PLAYER = MAIN / "java/app/regram/player"


@pytest.fixture
def lyrics(monkeypatch):
    spec = importlib.util.spec_from_file_location("regram_lyrics", MAIN / "python/regram_lyrics.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    fake = types.ModuleType("yt_dlp")
    monkeypatch.setitem(sys.modules, "yt_dlp", fake)
    music_spec = importlib.util.spec_from_file_location("regram_music_online", MAIN / "python/regram_music_online.py")
    music = importlib.util.module_from_spec(music_spec)
    music_spec.loader.exec_module(music)
    monkeypatch.setitem(sys.modules, "regram_music_online", music)
    return module


def lookup(lyrics, provider):
    return json.loads(lyrics.lookup(provider, "Fixture Song", "Fixture Artist", 120))


def test_netease_matches_metadata_before_fetching_lyrics(lyrics, monkeypatch):
    calls = []
    def get(url, deadline, data=None):
        calls.append(url)
        if "search" in url:
            return {"code": 200, "result": {"songs": [
                {"id": 1, "name": "Other Song", "artists": [{"name": "Fixture Artist"}], "duration": 120000},
                {"id": 2, "name": "Fixture Song", "artists": [{"name": "Fixture Artist"}], "duration": 180000},
                {"id": 3, "name": "Fixture Song", "artists": [{"name": "Fixture Artist"}], "duration": 120000},
            ]}}
        assert "id=3&" in url
        return {"code": 200, "lrc": {"lyric": "[00:01.00]Synthetic fixture line"}}
    monkeypatch.setattr(lyrics, "_json", get)
    result = lookup(lyrics, "NETEASE")
    assert result == {"status": "ok", "text": "[00:01.00]Synthetic fixture line"}
    assert len(calls) == 2


def test_yandex_uses_public_supplement_not_private_credentials(lyrics, monkeypatch):
    def get(url, deadline, data=None):
        if "search" in url:
            return {"result": {"tracks": {"results": [{"id": "42", "title": "Fixture Song", "artists": [{"name": "Fixture Artist"}], "durationMs": 120000}]}}}
        assert url == "https://api.music.yandex.net/tracks/42/supplement"
        return {"result": {"lyrics": {"fullLyrics": "Synthetic fixture line"}}}
    monkeypatch.setattr(lyrics, "_json", get)
    assert lookup(lyrics, "YANDEX") == {"status": "ok", "text": "Synthetic fixture line"}
    monkeypatch.setattr(lyrics, "_json", lambda *args: {"error": {"name": "unauthorized"}})
    assert lookup(lyrics, "YANDEX")["status"] == "error"


def test_genius_only_reads_lyrics_containers_and_preserves_breaks(lyrics, monkeypatch):
    monkeypatch.setattr(lyrics, "_json", lambda *args: {"response": {"sections": [{"hits": [{
        "type": "song", "result": {"title": "Fixture Song", "primary_artist": {"name": "Fixture Artist"}, "url": "https://genius.com/fixture-lyrics"}
    }]}]}})
    monkeypatch.setattr(lyrics, "_request", lambda *args, **kw: '''<h1>Advertisement</h1>
        <div data-lyrics-container="true">One &amp; two<br><a href="/note">Three</a><script>secret</script></div>
        <div class="Lyrics__Container-xyz">Four</div><footer>Not lyrics</footer>''')
    assert lookup(lyrics, "GENIUS") == {"status": "ok", "text": "One & two\nThree\nFour"}


def test_youtube_music_follows_only_lyrics_browse_endpoint(lyrics, monkeypatch):
    calls = []
    def get(url, deadline, data=None):
        calls.append((url, data))
        if "/search?" in url:
            return {"contents": [{"musicResponsiveListItemRenderer": {
                "playlistItemData": {"videoId": "abcdefghijk"}, "flexColumns": [
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Fixture Song"}]}}},
                    {"musicResponsiveListItemFlexColumnRenderer": {"text": {"runs": [{"text": "Fixture Artist"}, {"text": " • "}, {"text": "2:00"}]}}}
                ]}}]}
        if "/next?" in url:
            assert data["videoId"] == "abcdefghijk"
            return {"tabs": [{"browseEndpoint": {"browseId": "MPRErecommendations"}}, {"browseEndpoint": {"browseId": "MPLYtfixture"}}]}
        assert data["browseId"] == "MPLYtfixture"
        return {"musicDescriptionShelfRenderer": {"description": {"runs": [{"text": "Synthetic fixture line\nSecond line"}]}}}
    monkeypatch.setattr(lyrics, "_json", get)
    assert lookup(lyrics, "YOUTUBE") == {"status": "ok", "text": "Synthetic fixture line\nSecond line"}
    assert len(calls) == 3
    assert all(data["context"]["client"]["clientName"] == "WEB_REMIX" for _, data in calls)


@pytest.mark.parametrize("provider", ["YANDEX", "GENIUS", "NETEASE", "YOUTUBE"])
def test_unavailable_services_are_errors_not_negative_results(lyrics, monkeypatch, provider):
    def fail(*args, **kwargs):
        raise OSError("HTTP 403 or timeout")
    monkeypatch.setattr(lyrics, "_json", fail)
    assert lookup(lyrics, provider)["status"] == "error"


@pytest.mark.parametrize("provider", ["YANDEX", "GENIUS", "NETEASE", "YOUTUBE"])
def test_empty_results_are_missing_not_html_or_error_lyrics(lyrics, monkeypatch, provider):
    monkeypatch.setattr(lyrics, "_json", lambda *args: {})
    assert lookup(lyrics, provider) == {"status": "missing"}
    assert json.loads(lyrics.lookup(provider, "", "", 0)) == {"status": "missing"}


@pytest.mark.parametrize("url", ["file:///etc/passwd", "http://genius.com/a", "https://evil.test/a", "https://user:pass@genius.com/a"])
def test_service_supplied_urls_are_validated(lyrics, url):
    with pytest.raises(ValueError):
        lyrics._request(url, time.monotonic() + 10, hosts={"genius.com"})


def test_network_body_deadline_and_redirect_limits(lyrics, monkeypatch):
    class Response(io.BytesIO):
        pass
    class Opener:
        body = b"x" * (lyrics.MAX_BODY + 1)
        def open(self, request, timeout):
            assert 0 < timeout <= 5
            return Response(self.body)
    opener = Opener()
    redirects = []
    def build(handler):
        redirects.append(handler)
        return opener
    monkeypatch.setattr(lyrics.urllib.request, "build_opener", build)
    with pytest.raises(ValueError, match="too large"):
        lyrics._request("https://genius.com/a", time.monotonic() + 10)
    with pytest.raises(TimeoutError):
        lyrics._request("https://genius.com/a", time.monotonic() - 1)
    for target in ("http://genius.com/a", "https://127.0.0.1/a", "https://evil.test/a"):
        with pytest.raises(ValueError, match="redirect"):
            redirects[0].redirect_request(None, None, 302, "", {}, target)


def test_real_java_provider_routing_and_cache_isolation(tmp_path):
    source = (PLAYER / "OnlineLyrics.java").read_text()
    enum = "public enum Provider {" + source.split("public enum Provider {", 1)[1].split("\n    private static String cacheKey", 1)[0]
    key = method(source, "private static String cacheKey(")
    routing = method(source, "private static Source[] sourcesFor(").replace("OnlineLyrics::", "ProviderTest::")
    names = ["Lrclib", "Lrcmux", "BetterLyrics", "Paxsenix", "Binimum", "LyricsPlus"]
    stubs = "\n".join(f'static Found request{name}(Query q){{return new Found("{name}");}}' for name in names)
    java = '''import java.util.*; public class ProviderTest {
        static class Query {String key(){return "artist\\u0001song\\u0001120";}}
        static class Found {String name;Found(String s){name=s;}}
        interface Source {Found request(Query q) throws Exception;}
        static class ExtraLyrics {static String request(Query q,Provider p){return p.name();}}
        static Found foundOrNull(String s){return new Found(s);}
        static Source[] SOURCES={q->new Found("auto")};
        ENUM KEY ROUTING STUBS
        public static void main(String[] args)throws Exception{
            Query q=new Query();Set<String> keys=new HashSet<>();
            for(Provider p:Provider.values()){
                assert keys.add(cacheKey(q,p)) : "Provider caches alias";
                assert Provider.fromId(p.ordinal())==p;
                Source[] sources=sourcesFor(p);assert sources.length==1;
                String name=sources[0].request(q).name;
                if(p==Provider.AUTO)assert name.equals("auto");
                else if(p==Provider.YANDEX||p==Provider.GENIUS||p==Provider.YOUTUBE||p==Provider.NETEASE)
                    assert name.equals(p.name());
                else assert !name.equals("auto");
            }
            assert Provider.fromId(-1)==Provider.AUTO && Provider.fromId(999)==Provider.AUTO;
            assert cacheKey(q,Provider.AUTO).equals(q.key());
        }}'''.replace("ENUM KEY ROUTING STUBS", "\n".join([enum, key, routing, stubs]))
    compile_run(tmp_path, {"ProviderTest.java": java}, "ProviderTest")


def test_real_java_generation_gate_rejects_old_source_track_and_closed_sheet(tmp_path):
    source = (PLAYER / "PlayerSheet.java").read_text()
    gate = method(source, "private boolean isCurrentLyricsRequest(")
    java = '''import java.util.*;public class GateTest {
        boolean detached,closing;int lyricsGeneration;String currentKey="track";
        static class TextUtils {static boolean equals(Object a,Object b){return Objects.equals(a,b);}}
        METHOD
        public static void main(String[] args){GateTest t=new GateTest();
            assert t.isCurrentLyricsRequest("track",0);
            t.lyricsGeneration++;assert !t.isCurrentLyricsRequest("track",0);
            assert t.isCurrentLyricsRequest("track",1);
            t.currentKey="next";assert !t.isCurrentLyricsRequest("track",1);
            t.currentKey="track";t.closing=true;assert !t.isCurrentLyricsRequest("track",1);
            t.closing=false;t.detached=true;assert !t.isCurrentLyricsRequest("track",1);
        }}'''.replace("METHOD", gate)
    compile_run(tmp_path, {"GateTest.java": java}, "GateTest")


def test_real_java_resolver_handles_single_sources_errors_and_automatic_ranking(tmp_path):
    source = (PLAYER / "OnlineLyrics.java").read_text()
    resolver = method(source, "private static Lyrics resolve(") + method(source, "private static Found await(")
    collector = method(source, "private static Lyrics collect(")
    rank = method(source, "private static int rank(")
    java = '''import java.util.*;import java.util.concurrent.*; public class ResolveTest {
        enum Provider {AUTO,GENIUS,NETEASE}
        static class Query {}
        static volatile String latestFetchKey="track";
        static String cacheKey(Query q,Provider p){return "track";}
        static class CallGroup {void cancel(){}}
        static final ThreadLocal<CallGroup> callGroup=new ThreadLocal<>();
        static class Lyrics {
            boolean synced,wordSynced,instrumental;String label;
            Lyrics(String s,int rank){label=s;synced=rank>1;wordSynced=rank>2;}
        }
        static class Found {Lyrics lyrics;Found(Lyrics l){lyrics=l;}}
        interface Source {Found request(Query q)throws Exception;}
        static Source[] selected;
        static Source[] sourcesFor(Provider p){return selected;}
        static ExecutorService workers=Executors.newFixedThreadPool(10);
        static final int LRCLIB_INDEX=2,LRCMUX_INDEX=3,RESOLVE_TIMEOUT_MS=500;
        static class SystemClock {static long elapsedRealtime(){return System.nanoTime()/1000000;}}
        static class FileLog {static void e(Exception e){}static void d(String s){}}
        static class BuildVars {static boolean LOGS_ENABLED;}
        static boolean fits(Query q,Lyrics l){return true;}
        static Lyrics punctuate(Lyrics a,Lyrics b){return a;}
        RESOLVER RANK
        public static void main(String[] args){try{
            Query q=new Query();boolean[] failed={false};
            Lyrics plain=new Lyrics("genius",1);
            selected=new Source[]{query->new Found(plain)};
            assert resolve(q,Provider.GENIUS,failed)==plain && !failed[0];
            selected=new Source[]{query->{throw new IllegalStateException("blocked");}};
            assert resolve(q,Provider.NETEASE,failed)==null && failed[0];
            failed[0]=false;selected=new Source[]{query->null};
            assert resolve(q,Provider.GENIUS,failed)==null && !failed[0];
            Lyrics synced=new Lyrics("netease",2);
            selected=new Source[10];Arrays.fill(selected,(Source)(query->null));
            selected[2]=query->new Found(plain);selected[6]=query->new Found(synced);
            assert resolve(q,Provider.AUTO,failed)==synced;
            Lyrics words=new Lyrics("words",3);selected[0]=query->new Found(words);
            assert resolve(q,Provider.AUTO,failed)==words;
            selected=new Source[]{query->{Thread.sleep(2000);return null;}};
            assert resolve(q,Provider.GENIUS,failed)==null && failed[0];
            latestFetchKey="next";failed[0]=false;
            selected=new Source[]{query->new Found(plain)};
            assert resolve(q,Provider.GENIUS,failed)==null && failed[0];
        }finally{workers.shutdownNow();}}
    }'''.replace("RESOLVER RANK", resolver + "\n" + collector + "\n" + rank)
    compile_run(tmp_path, {"ResolveTest.java": java}, "ResolveTest")


def test_player_consent_and_provider_scoped_caches_are_wired():
    source = (PLAYER / "PlayerSheet.java").read_text()
    assert "OnlineLyrics.loadCached(q, provider," in source
    assert "OnlineLyrics.fetch(q, provider," in source
    assert "OnlineLyrics.knownMissing(q, provider)" in source
    assert source.count("isCurrentLyricsRequest(key, generation)") == 2
    assert "provider == OnlineLyrics.Provider.AUTO && PlayerArt.isPlaying(mo)" in source
    assert "sourceView.setOnClickListener(v -> showLyricsSources())" in source
    dialog = method(source, "private void showLyricsSources()")
    assert "lrclibAllowed.setConfigBool(true)" not in dialog
    assert "OEPlayerLyricsSource" in method(source, "private void showMenu(")
    resolver = (PLAYER / "OnlineLyrics.java").read_text()
    assert "String key = cacheKey(query, provider)" in resolver
    assert "provider != Provider.AUTO ||" in resolver  # Forced provider failures are ERROR.
    assert "if (provider == Provider.AUTO && best == found[LRCMUX_INDEX]" in resolver
    assert "if (!task.isDone()) task.cancel(true)" in resolver
    assert "OEPlayerLyricsSourcesConsent" in (PLAYER / "LyricsView.java").read_text()
