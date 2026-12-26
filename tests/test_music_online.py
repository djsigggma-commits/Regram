"""Native external music policies. Offline doubles, not device or live-service tests."""
import importlib.util
import json
from pathlib import Path
import sys
import types

import pytest
from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
MUSIC = ROOT / 'TMessagesProj/src/main/java/app/regram/music'


@pytest.fixture
def online(monkeypatch):
    fake = types.ModuleType('yt_dlp')
    fake.version = types.SimpleNamespace(__version__='fixture')
    monkeypatch.setitem(sys.modules, 'yt_dlp', fake)
    spec = importlib.util.spec_from_file_location('test_regram_music_online', ROOT / 'TMessagesProj/src/main/python/regram_music_online.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def test_search_validates_source_and_empty_queries_without_requests(online, monkeypatch):
    monkeypatch.setattr(online, '_search', lambda *args: (_ for _ in ()).throw(AssertionError('network')))
    assert json.loads(online.search('sc', '  ')) == {'items': [], 'ok': True}
    assert json.loads(online.search('unknown', 'query'))['error'] == 'unavailable'


def test_native_source_search_and_limit_clamping(online, monkeypatch):
    calls = []
    monkeypatch.setattr(online, '_search', lambda *args: calls.append(args) or [{'id': 'fixture'}])
    for source in ('sc', 'yt', 'bc'):
        assert json.loads(online.search(source, ' #19 aphex twin ', 500))['items'] == [{'id': 'fixture'}]
        assert calls[-1] == (source, '#19 aphex twin', 100)


def test_yt_music_items_have_real_metadata_covers_and_duration(online, monkeypatch):
    item = {'playlistItemData': {'videoId': 'EPMSImeIeNY'}, 'flexColumns': [
        {'musicResponsiveListItemFlexColumnRenderer': {'text': {'runs': [{'text': '#19'}]}}},
        {'musicResponsiveListItemFlexColumnRenderer': {'text': {'runs': [{'text': 'Aphex Twin'}, {'text': ' • '}, {'text': '10:15'}]}}},
    ], 'thumbnail': {'musicThumbnailRenderer': {'thumbnail': {'thumbnails': [{'url': 'https://example.org/cover=w120-h120'}]}}}}
    monkeypatch.setattr(online, '_ytm', lambda *args: {'contents': [{'musicResponsiveListItemRenderer': item}] * 2})
    result = online._ytm_search('#19 aphex twin', 30)
    assert len(result) == 1
    assert result[0]['title'] == '#19' and result[0]['artist'] == 'Aphex Twin'
    assert result[0]['duration'] == 615 and 'w544-h544' in result[0]['cover']
    assert result[0]['url'] == 'https://music.youtube.com/watch?v=EPMSImeIeNY'


def test_soundcloud_skips_blocked_paid_previews_and_unsupported_transcodings(online):
    base = {'id': 1, 'title': 'Track', 'user': {'username': 'Artist'}, 'duration': 123000,
            'artwork_url': 'https://i1.sndcdn.com/artworks-fixture-large.jpg', 'permalink_url': 'https://soundcloud.com/a/b'}
    data = {'collection': [dict(base, policy='SNIP'), dict(base, policy='BLOCK'),
                           dict(base, media={'transcodings': [{'format': {'protocol': 'encrypted-hls'}}]}), base]}
    result = online._sc_tracks(data, 20)
    assert len(result) == 1 and result[0]['duration'] == 123 and result[0]['artist'] == 'Artist'
    assert result[0]['cover'].endswith('-t500x500.jpg')


@pytest.mark.parametrize('text,expected', [('HTTP 403 forbidden', 'blocked'), ('private video', 'unavailable'),
                                         ('DRM protected', 'unavailable'), ('connection timed out', 'network'),
                                         ('No video formats', 'format'), ('JavaScript runtime required', 'js')])
def test_service_errors_are_explicit_not_browser_fallbacks(online, text, expected):
    assert online._classify(Exception(text)) == expected


def test_download_uses_local_file_no_ffmpeg_and_supports_cancellation(online, monkeypatch, tmp_path):
    options = []
    class DL:
        def __init__(self, opts): self.opts = opts; options.append(opts)
        def __enter__(self): return self
        def __exit__(self, *args): pass
        def extract_info(self, url, download):
            assert download
            self.opts['progress_hooks'][0]({'status': 'downloading', 'total_bytes': 100, 'downloaded_bytes': 50})
            path = self.opts['outtmpl'].replace('%(ext)s', 'm4a')
            Path(path).write_bytes(b'fixture')
            return {'id': 'EPMSImeIeNY', 'title': 'Title', 'ext': 'm4a', 'requested_downloads': [{'filepath': path}]}
    monkeypatch.setattr(online.yt_dlp, 'YoutubeDL', DL, raising=False)
    class Progress:
        value = 0
        def get(self): return self.value
        def set(self, value): self.value = value
    progress = Progress()
    result = json.loads(online.download('yt', 'EPMSImeIeNY', None, str(tmp_path / 'audio'), progress))
    assert result['ok'] and Path(result['path']).read_bytes() == b'fixture' and progress.value == 500
    assert options[-1]['postprocessors'] == [] and options[-1]['hls_prefer_native']
    assert options[-1]['max_filesize'] == 256 * 1024 * 1024
    assert options[-1]['js_runtimes'] == {} and not options[-1]['geo_bypass']
    progress.value = -1
    assert json.loads(online.download('yt', 'EPMSImeIeNY', None, str(tmp_path / 'cancelled'), progress))['error'] == 'cancelled'
    assert not (tmp_path / 'cancelled.m4a').exists()


@pytest.mark.parametrize('url', ['file:///etc/passwd', 'http://soundcloud.com/a/b', 'https://soundcloud.com.evil.test/a/b',
                                 'https://user:password@soundcloud.com/a/b', 'https://127.0.0.1/audio'])
def test_download_rejects_non_service_urls_before_creating_files(online, tmp_path, url):
    result = json.loads(online.download('sc', '123', url, str(tmp_path / 'output' / 'audio')))
    assert not result['ok'] and not (tmp_path / 'output').exists()


def test_real_java_source_ids_and_message_ids_do_not_alias(tmp_path):
    source = (MUSIC / 'MusicOnline.java').read_text()
    ids = method(source, 'static long stableId(')
    messages = method(source, 'static int messageId(')
    compile_run(tmp_path, {'IdentityTest.java': '''import java.security.*;import java.nio.charset.*;import java.util.*;
import java.util.concurrent.*;import java.util.concurrent.atomic.*;
public class IdentityTest {
 static final ConcurrentHashMap<Long,Integer> MESSAGE_IDS=new ConcurrentHashMap<>();
 static final AtomicInteger NEXT_MESSAGE_ID=new AtomicInteger(-1);
 __IDS__
 __MESSAGES__
 public static void main(String[] args)throws Exception{
  HashSet<Long> ids=new HashSet<>();HashSet<Integer> messages=new HashSet<>();
  for(String source:new String[]{"sc","yt","bc"})for(int i=0;i<10000;i++){
   long id=stableId(source,""+i);assert id<0&&ids.add(id);assert id==stableId(source,""+i);
   assert messages.add(messageId(id));assert messageId(id)<0;
  }
  assert messageId(-1)!=messageId(-1-(1L<<30)); // No truncated 30-bit hash aliases in Telegram's queue map.
 }
}'''.replace('__IDS__', ids).replace('__MESSAGES__', messages)}, 'IdentityTest')


def test_actual_playback_gate_ignores_stale_failed_stopped_and_logged_out_requests(tmp_path):
    source = (MUSIC / 'MusicOnline.java').read_text()
    intercept = method(source, 'public static boolean interceptPlayback(')
    cancel = method(source, 'public static void cancelPendingPlayback(')
    compile_run(tmp_path, {'MusicOnline.java': '''import java.util.*;import java.util.function.*;
class MessageObject {int currentAccount;boolean external=true,cached;MessageObject(int a){currentAccount=a;}}
class MusicLibrary {static final MusicLibrary instance=new MusicLibrary();MusicOnline online=new MusicOnline();
 static MusicLibrary getInstance(int account){return instance;}MusicOnline online(){return online;}}
class MediaController {static final MediaController instance=new MediaController();MessageObject played;
 static MediaController getInstance(){return instance;}
 void cleanupPlayer(boolean notify,boolean stop){MusicOnline.cancelPendingPlayback();}
 void playMessage(MessageObject message,boolean silent){if(!MusicOnline.interceptPlayback(message,silent))played=message;}}
public class MusicOnline {
 static int playGeneration;boolean disposed;ArrayList<Consumer<Boolean>> callbacks=new ArrayList<>();
 static boolean isExternal(MessageObject m){return m.external;}
 boolean applyCached(MessageObject m){return m.cached;}
 void fetch(MessageObject m,Consumer<Boolean> callback){callbacks.add(ok->{m.cached=ok;callback.accept(ok);});}
 __INTERCEPT__
 __CANCEL__
 public static void main(String[] args){
  MusicOnline online=MusicLibrary.instance.online;MediaController player=MediaController.instance;
  MessageObject a=new MessageObject(0),b=new MessageObject(0);
  assert interceptPlayback(a,false)&&interceptPlayback(b,false);
  online.callbacks.get(0).accept(true);assert player.played==null;
  online.callbacks.get(1).accept(true);assert player.played==b;
  MessageObject c=new MessageObject(0);interceptPlayback(c,false);cancelPendingPlayback();
  online.callbacks.get(2).accept(true);assert player.played==b;
  MessageObject d=new MessageObject(0);interceptPlayback(d,false);online.callbacks.get(3).accept(false);assert player.played==b;
  MessageObject e=new MessageObject(0);interceptPlayback(e,false);online.disposed=true;
  online.callbacks.get(4).accept(true);assert player.played==b;
 }
}'''.replace('__INTERCEPT__', intercept).replace('__CANCEL__', cancel)}, 'MusicOnline')


def test_synthetic_documents_never_enter_telegram_streaming_or_remote_actions():
    controller = (ROOT / 'TMessagesProj/src/main/java/org/telegram/messenger/MediaController.java').read_text()
    play = method(controller, 'public boolean playMessage(final MessageObject messageObject, boolean silent)')
    assert play.index('MusicOnline.interceptPlayback') < play.index('FileLoader.getInstance')
    next_track = method(controller, 'private void checkIsNextMusicFileDownloaded(')
    assert next_track.index('MusicOnline.prefetch(nextAudio)') < next_track.index('FileLoader.getInstance')
    assert 'MusicOnline.cancelPendingPlayback()' in method(controller, 'public boolean pauseMessage(MessageObject messageObject, boolean smoothFade)')
    assert 'MusicOnline.cancelPendingPlayback()' in method(controller, 'public void cleanupPlayer(boolean notify, boolean stopService, boolean byVoiceEnd, boolean transferPlayerToPhotoViewer)')
    library = (MUSIC / 'MusicLibrary.java').read_text()
    resume = method(library, 'private void resumeDownloads(')
    assert 'MusicOnline.isExternal(track.message)' in resume and 'online.fetch(track.message' in resume
    assert 'online.close()' in library and 'online.applyCached(fresh.message)' in library
    player = (ROOT / 'TMessagesProj/src/main/java/app/regram/player/PlayerSheet.java').read_text()
    assert 'if (!noForwards && !app.regram.music.MusicOnline.isExternal(mo))' in player
    art = (ROOT / 'TMessagesProj/src/main/java/app/regram/player/PlayerArt.java').read_text()
    assert 'ImageLocation.getForPath(online.cover)' in art
    search = (MUSIC / 'MusicSearchActivity.java').read_text()
    assert 'new PlayerMiniView(context, this, getResourceProvider())' in search
    assert 'miniPlayer.getTargetOffset(false)' in search
    assert 'miniPlayer.setHostPosition(0, 1)' in search
    audio = (MUSIC / 'MusicAudioFile.java').read_text()
    assert 'MediaExtractor.SAMPLE_FLAG_ENCRYPTED' in audio and 'progress.get() < 0' in audio
    assert 'temporary.renameTo(target)' in audio and 'source.delete()' in audio
