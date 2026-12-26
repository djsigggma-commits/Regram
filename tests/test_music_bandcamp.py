"""Bandcamp provider: offline yt-dlp doubles and real Java identity policies, not live playback."""
import hashlib
import html
import json
from pathlib import Path
import urllib.parse

import pytest

from test_music_online import online
from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/regram/music"
TRACK = "https://artist.bandcamp.com/track/first-song"


def card(url=TRACK, title="First & Last", artist="Artist", cover="//f4.bcbits.com/img/test_10.jpg"):
    return '''<li class="searchresult data-search">
 <div class="art"><a href="%s"><img src="%s"></a></div>
 <div class="result-info"><div class="itemtype">TRACK</div>
 <div class="heading"><a href="%s">%s <span>Live</span></a></div>
 <div class="subhead">by <a> %s </a></div>
 <div class="itemurl"><a href="%s">not the title</a></div></div></li>''' % (
        html.escape(url, quote=True), cover, html.escape(url, quote=True), html.escape(title),
        html.escape(artist), html.escape(url, quote=True))


def downloader(online, monkeypatch, pages):
    calls, options, initialized = [], [], []

    class Extractor:
        def initialize(self): initialized.append(True)
        def _download_webpage(self, url, query, **kwargs):
            parsed = urllib.parse.urlsplit(url)
            assert parsed.scheme == "https" and parsed.netloc == "bandcamp.com" and parsed.path == "/search"
            params = urllib.parse.parse_qs(parsed.query)
            assert params["item_type"] == ["t"]
            assert params["q"] == [query]
            calls.append(params)
            value = pages.get(int(params["page"][0]), "<ul></ul>")
            if isinstance(value, Exception):
                raise value
            return value

    class DL:
        def __init__(self, opts): options.append(opts)
        def __enter__(self): return self
        def __exit__(self, *args): pass
        def get_info_extractor(self, name):
            assert name == "Bandcamp"
            return Extractor()

    monkeypatch.setattr(online.yt_dlp, "YoutubeDL", DL, raising=False)
    return calls, options, initialized


def test_bandcamp_metadata_and_identity_survive_full_extraction(online):
    search = online._entry("bc", {"url": TRACK + "?from=search&search_item_id=42#fragment", "title": "First Song"})
    full = online._entry("bc", {"id": "123456789", "webpage_url": TRACK + "/", "title": "Artist - First Song",
                               "track": "First Song", "artists": ["Artist", "Guest"], "duration": 123.75,
                               "thumbnail": "https://f4.bcbits.com/img/cover.jpg"})
    assert search["id"] == full["id"] == hashlib.sha256(TRACK.encode()).hexdigest()
    assert full["source"] == "bc" and full["url"] == TRACK
    assert full["title"] == "First Song" and full["artist"] == "Artist, Guest"
    assert full["duration"] == 123 and full["cover"].endswith("cover.jpg")
    assert online._entry("bc", {"url": "https://artist.bandcamp.com/album/record", "id": "42"}) is None


def test_bandcamp_search_uses_yt_dlp_paginates_deduplicates_and_keeps_metadata(online, monkeypatch):
    second = "https://artist.bandcamp.com/track/second"
    third = "https://another.bandcamp.com/track/third"
    calls, options, initialized = downloader(online, monkeypatch, {
        1: card(TRACK + "?from=search") + card(TRACK + "?from=search&page=1") + card(second)
           + card("https://artist.bandcamp.com/album/not-a-track") + card("https://evil.test/track/wrong"),
        2: card(second) + card(third, title="日本語 #19 + Remix", artist="Another & Guest"),
    })
    result = json.loads(online.search("bc", "  #19 + 日本 & remix  ", 3))
    assert result["ok"] and [i["url"] for i in result["items"]] == [TRACK, second, third]
    assert result["items"][0]["title"] == "First & Last Live"
    assert result["items"][0]["artist"] == "Artist"
    assert result["items"][0]["cover"] == "https://f4.bcbits.com/img/test_10.jpg"
    assert result["items"][2]["artist"] == "Another & Guest"
    assert all(c["q"] == ["#19 + 日本 & remix"] for c in calls)
    assert [c["page"] for c in calls] == [["1"], ["2"]] and initialized == [True]
    assert options[0]["skip_download"] and options[0]["noplaylist"]
    assert options[0]["js_runtimes"] == {} and not options[0]["geo_bypass"]


def test_bandcamp_search_stops_on_empty_or_repeated_pages_and_caps_work(online, monkeypatch):
    calls, _, _ = downloader(online, monkeypatch, {1: card(), 2: card()})
    assert len(json.loads(online.search("bc", "song", 100))["items"]) == 1
    assert len(calls) == 2
    calls, _, _ = downloader(online, monkeypatch, {})
    assert json.loads(online.search("bc", "song")) == {"items": [], "ok": True}
    assert len(calls) == 1
    calls, _, _ = downloader(online, monkeypatch, {
        i: card("https://artist.bandcamp.com/track/song-%d" % i) for i in range(1, 20)})
    assert len(json.loads(online.search("bc", "song", 100))["items"]) == 10
    assert len(calls) == 10  # Bounded even if the service keeps emitting undersized pages.


def test_bandcamp_empty_query_does_not_start_yt_dlp(online):
    assert json.loads(online.search("bc", "  ")) == {"items": [], "ok": True}


@pytest.mark.parametrize("failure,error", [
    ("<html><title>Client Challenge</title></html>", "blocked"),
    (RuntimeError("Impersonation target is not available"), "blocked"),
    (RuntimeError("HTTP Error 403: Forbidden"), "blocked"),
    (RuntimeError("connection timed out"), "network"),
    ("", "network"),
])
def test_bandcamp_service_failures_are_errors_not_empty_results_or_other_sources(online, monkeypatch, failure, error):
    calls, _, _ = downloader(online, monkeypatch, {1: failure})
    answer = json.loads(online.search("bc", "song"))
    assert not answer["ok"] and answer["error"] == error and len(calls) == 1


@pytest.mark.parametrize("url", [
    "file:///etc/passwd", "http://artist.bandcamp.com/track/song", "https://artist.bandcamp.com.evil.test/track/song",
    "https://evilbandcamp.com/track/song", "https://user:password@artist.bandcamp.com/track/song",
    "https://127.0.0.1/track/song", "https://artist.bandcamp.com:4443/track/song",
    "https://artist.bandcamp.com/album/album", "https://artist.bandcamp.com/music",
    "https://bandcamp.com/search?q=song", "https://artist.bandcamp.com/track/song/extra", "https://[invalid/track/song",
])
def test_bandcamp_download_rejects_unsafe_hosts_and_collections_before_io(online, tmp_path, url):
    result = json.loads(online.download("bc", "fixture", url, str(tmp_path / "out" / "audio")))
    assert result["error"] == "unavailable" and not (tmp_path / "out").exists()


def test_bandcamp_download_uses_single_android_audio_file_without_ffmpeg(online, monkeypatch, tmp_path):
    calls, options = [], []

    class DL:
        def __init__(self, opts): self.opts = opts; options.append(opts)
        def __enter__(self): return self
        def __exit__(self, *args): pass
        def extract_info(self, url, download):
            calls.append((url, download))
            path = self.opts["outtmpl"].replace("%(ext)s", "mp3")
            Path(path).write_bytes(b"audio fixture")
            return {"id": "123", "webpage_url": TRACK, "track": "First Song", "artist": "Artist",
                    "duration": 150, "ext": "mp3", "requested_downloads": [{"filepath": path}]}

    monkeypatch.setattr(online.yt_dlp, "YoutubeDL", DL, raising=False)
    result = json.loads(online.download("bc", "identity", TRACK, str(tmp_path / "audio")))
    assert result["ok"] and Path(result["path"]).read_bytes() == b"audio fixture"
    assert result["title"] == "First Song" and result["artist"] == "Artist" and result["duration"] == 150
    assert calls == [(TRACK, True)]
    assert "ext=mp3" in options[0]["format"] and "protocol^=http" in options[0]["format"]
    assert options[0]["postprocessors"] == [] and options[0]["fixup"] == "never"
    assert options[0]["max_filesize"] == 256 * 1024 * 1024 and options[0]["noplaylist"]
    assert "extractor_args" not in options[0]  # No YouTube clients or signature machinery.


def test_bandcamp_native_item_validation_and_persistence(tmp_path):
    source = (JAVA / "MusicOnline.java").read_text()
    item = method(source, "public static final class Item")
    stable_id = method(source, "static long stableId(")
    compile_run(tmp_path, {
        "org/json/JSONObject.java": '''package org.json; import java.util.*;
public class JSONObject {
 private final Map<String,Object> data=new HashMap<>();
 public JSONObject put(String key,Object value){data.put(key,value);return this;}
 public String getString(String key){return (String)data.get(key);}
 public String optString(String key,String fallback){return (String)data.getOrDefault(key,fallback);}
 public int optInt(String key){return ((Number)data.getOrDefault(key,0)).intValue();}
}''',
        "BandcampItemTest.java": '''import org.json.JSONObject;import java.security.*;import java.nio.charset.*;
public class BandcampItemTest {
__ITEM__
__STABLE__
 public static void main(String[] args)throws Exception{
  for(String source:new String[]{"sc","yt","bc"}){
   Item item=new Item(new JSONObject().put("source",source).put("id","fixture").put("title","Track")
      .put("artist","Artist").put("url","https://artist.bandcamp.com/track/song").put("duration",120));
   assert item.id<0&&item.duration==120;
   Item restored=new Item(item.json());assert restored.id==item.id&&restored.source.equals(source);
  }
  assert stableId("bc","fixture")!=stableId("sc","fixture");
  for(String source:new String[]{"unknown","", "bandcamp"}){
   try{new Item(new JSONObject().put("source",source).put("id","fixture"));throw new AssertionError();}
   catch(IllegalArgumentException expected){}
  }
 }
}'''.replace("__ITEM__", item).replace("__STABLE__", stable_id),
    }, "BandcampItemTest")


def test_four_native_provider_chips_and_bilingual_search_hint():
    source = (JAVA / "MusicSearchActivity.java").read_text()
    assert 'String[] SOURCES = {"", "sc", "yt", "bc"}' in source
    assert 'new TextView[SOURCES.length]' in source
    assert '"SoundCloud", "YouTube Music", "Bandcamp"' in source
    assert 'library.online().search(SOURCES[provider], query, onlineLimit' in source
    for locale in ("values", "values-ru"):
        assert "Bandcamp" in (ROOT / "TMessagesProj/src/main/res" / locale / "regram_music.xml").read_text()
