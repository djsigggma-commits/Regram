"""Public lyrics adapters. No credentials, cookies, WebView or login bypass.

Each lookup has a shared time/response budget and returns JSON to OnlineLyrics.
Service blocking/authentication errors stay errors, not negative-cache entries.
"""
import html.parser
import json
import re
import time
import unicodedata
import urllib.parse
import urllib.request

MAX_BODY = 2 * 1024 * 1024
USER_AGENT = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/130.0 Safari/537.36"


def _request(url, deadline, data=None, hosts=None):
    parsed = urllib.parse.urlsplit(url)
    if parsed.scheme != "https" or parsed.username or parsed.password or (hosts and parsed.hostname not in hosts):
        raise ValueError("Unsupported lyrics URL")
    remaining = deadline - time.monotonic()
    if remaining <= 0:
        raise TimeoutError("Lyrics lookup timed out")
    body = json.dumps(data).encode("utf-8") if data is not None else None
    request = urllib.request.Request(url, data=body, headers={
        "User-Agent": USER_AGENT, "Accept": "application/json, text/html",
        "Content-Type": "application/json", "Referer": "https://" + parsed.netloc + "/",
    })
    # Do not follow service-supplied redirects to arbitrary hosts (including local networks).
    class Redirect(urllib.request.HTTPRedirectHandler):
        def redirect_request(self, req, fp, code, msg, headers, newurl):
            target = urllib.parse.urlsplit(newurl)
            if target.scheme != "https" or target.hostname != parsed.hostname:
                raise ValueError("Unsupported lyrics redirect")
            return super().redirect_request(req, fp, code, msg, headers, newurl)
    opener = urllib.request.build_opener(Redirect())
    with opener.open(request, timeout=min(5, remaining)) as response:
        chunks = bytearray()
        while True:
            if time.monotonic() > deadline:
                raise TimeoutError("Lyrics lookup timed out")
            chunk = response.read(min(8192, MAX_BODY + 1 - len(chunks)))
            if not chunk:
                break
            chunks.extend(chunk)
            if len(chunks) > MAX_BODY:
                raise ValueError("Lyrics response too large")
        return chunks.decode("utf-8")


def _json(url, deadline, data=None):
    return json.loads(_request(url, deadline, data))


def _key(value):
    return "".join(c for c in unicodedata.normalize("NFKC", value or "").casefold() if c.isalnum())


def _matches(title, artist, duration, wanted_title, wanted_artist, wanted_duration):
    title, wanted_title = _key(title), _key(wanted_title)
    artist, wanted_artist = _key(artist), _key(wanted_artist)
    return (bool(title and wanted_title and artist and wanted_artist)
            and title == wanted_title
            and (artist in wanted_artist or wanted_artist in artist)
            and not (duration and wanted_duration and abs(duration - wanted_duration) > 5))


class _GeniusText(html.parser.HTMLParser):
    """Read only lyrics containers; preserve line breaks and inline markup text."""
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.depth = 0
        self.parts = []
        self.ignore = 0

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag in ("script", "style"):
            self.ignore += 1
        if tag == "div":
            if self.depth:
                self.depth += 1
            elif attrs.get("data-lyrics-container") == "true" or "Lyrics__Container" in attrs.get("class", ""):
                self.depth = 1
        if self.depth and tag == "br":
            self.parts.append("\n")

    def handle_endtag(self, tag):
        if tag in ("script", "style") and self.ignore:
            self.ignore -= 1
        if self.depth and tag == "div":
            self.depth -= 1
            self.parts.append("\n")

    def handle_data(self, text):
        if self.depth and not self.ignore:
            self.parts.append(text)

    def text(self):
        return "".join(self.parts).strip()


def _genius(title, artist, duration, deadline):
    data = _json("https://genius.com/api/search/multi?q=" + urllib.parse.quote(artist + " " + title), deadline)
    for section in data.get("response", {}).get("sections", []):
        for hit in section.get("hits", []):
            song = hit.get("result") or {}
            if hit.get("type") != "song" or not _matches(song.get("title"), (song.get("primary_artist") or {}).get("name"), 0, title, artist, duration):
                continue
            url = song.get("url", "")
            parser = _GeniusText()
            parser.feed(_request(url, deadline, hosts={"genius.com", "www.genius.com"}))
            if parser.text():
                return parser.text()
    return None


def _netease(title, artist, duration, deadline):
    query = urllib.parse.urlencode({"s": artist + " " + title, "type": 1, "limit": 5})
    data = _json("https://music.163.com/api/search/get?" + query, deadline)
    if data.get("code", 200) != 200:
        raise RuntimeError("NetEase search unavailable")
    for song in (data.get("result") or {}).get("songs", []):
        names = ", ".join(a.get("name", "") for a in song.get("artists", []))
        if not _matches(song.get("name"), names, song.get("duration", 0) / 1000, title, artist, duration):
            continue
        sid = str(song.get("id", ""))
        if not sid.isdigit():
            continue
        data = _json("https://music.163.com/api/song/lyric?id=" + sid + "&lv=-1&kv=-1&tv=-1", deadline)
        if data.get("code", 200) != 200:
            raise RuntimeError("NetEase lyrics unavailable")
        text = (data.get("lrc") or {}).get("lyric")
        if text and not data.get("uncollected"):
            return text
    return None


def _yandex(title, artist, duration, deadline):
    query = urllib.parse.urlencode({"text": artist + " " + title, "type": "track", "page": 0})
    data = _json("https://api.music.yandex.net/search?" + query, deadline)
    if data.get("error"):
        raise RuntimeError("Yandex Music requires authentication or is unavailable")
    for song in ((data.get("result") or {}).get("tracks") or {}).get("results", [])[:5]:
        names = ", ".join(a.get("name", "") for a in song.get("artists", []))
        if not _matches(song.get("title"), names, song.get("durationMs", 0) / 1000, title, artist, duration):
            continue
        sid = str(song.get("id", ""))
        if not sid.isdigit():
            continue
        data = _json("https://api.music.yandex.net/tracks/" + sid + "/supplement", deadline)
        if data.get("error"):
            raise RuntimeError("Yandex Music lyrics require authentication or are unavailable")
        text = ((data.get("result") or {}).get("lyrics") or {}).get("fullLyrics")
        if text:
            return text
    return None


def _youtube(title, artist, duration, deadline):
    # Reuse the native music adapter's response parsers, not its unbounded network calls.
    from regram_music_online import _walk, _runs, _byline, _seconds, _YTM_CLIENT, _YTM_SONGS

    def call(endpoint, data):
        data = dict(data, context={"client": _YTM_CLIENT})
        return _json("https://music.youtube.com/youtubei/v1/" + endpoint + "?prettyPrint=false", deadline, data)

    data = call("search", {"query": artist + " " + title, "params": _YTM_SONGS})
    for row in _walk(data, "musicResponsiveListItemRenderer"):
        cols = [c.get("musicResponsiveListItemFlexColumnRenderer", {}).get("text") for c in row.get("flexColumns", [])]
        if len(cols) < 2:
            continue
        info = _runs(cols[1])
        seconds = next((_seconds(t) for t in reversed(info) if re.fullmatch(r"\d+(?::\d+)+", t)), 0)
        if not _matches("".join(_runs(cols[0])), _byline(info), seconds, title, artist, duration):
            continue
        vid = (row.get("playlistItemData") or {}).get("videoId", "")
        if not re.fullmatch(r"[\w-]{11}", vid):
            continue
        data = call("next", {"videoId": vid, "isAudioOnly": True})
        # Lyrics browse IDs are MPLYt..., unlike recommendations/artist tabs.
        browse = next((e.get("browseId") for e in _walk(data, "browseEndpoint")
                       if str(e.get("browseId", "")).startswith("MPLYt")), None)
        if not browse:
            return None
        data = call("browse", {"browseId": browse})
        for renderer in _walk(data, "musicDescriptionShelfRenderer"):
            text = "".join(_runs(renderer.get("description")))
            if text.strip():
                return text.strip()
        return None
    return None


PROVIDERS = {"YANDEX": _yandex, "GENIUS": _genius, "NETEASE": _netease, "YOUTUBE": _youtube}


def lookup(provider, title, artist, duration):
    try:
        if provider not in PROVIDERS:
            raise ValueError("Unknown lyrics provider")
        if not _key(title) or not _key(artist):
            return json.dumps({"status": "missing"})
        text = PROVIDERS[provider](title, artist, duration, time.monotonic() + 11)
        return json.dumps({"status": "ok", "text": text} if text else {"status": "missing"}, ensure_ascii=False)
    except Exception as error:
        # Never return exception bodies/pages as lyrics.
        return json.dumps({"status": "error", "message": type(error).__name__})
