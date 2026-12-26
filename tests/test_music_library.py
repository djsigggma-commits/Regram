"""Music library contracts, executable SQLite constraints and Java navigation/queue tests.

These are not Android device playback tests. External providers use a native yt-dlp adapter.
"""
from pathlib import Path
import re
import shutil
import sqlite3
import subprocess
import xml.etree.ElementTree as ET

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "TMessagesProj/src/main"
JAVA = MAIN / "java"


def source(name):
    return (JAVA / name).read_text()


def run_java(tmp_path, files, main):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK unavailable")
    for name, text in files.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
    subprocess.run(["javac", "-d", str(tmp_path), *map(str, tmp_path.rglob("*.java"))], check=True, capture_output=True, text=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), main], check=True, capture_output=True, text=True)


def test_tab_is_optional_account_aware_and_inserted_before_profile():
    config = (MAIN / "kotlin/app/regram/appearance/AppearanceConfig.kt").read_text()
    assert 'addConfig("OEAppearanceShowMusicTab", ConfigItem.configTypeBool, false)' in config
    settings = source("app/regram/settings/OpenExteraAppNavigationActivity.java")
    assert "UItem.asCheck(ID_SHOW_MUSIC_TAB" in settings
    assert "toggleMainTab(AppearanceConfig.showMusicTab)" in settings
    assert '"showMusicTab"' in settings
    tabs = source("org/telegram/ui/MainTabsActivity.java")
    assert "INDEX_CALLS, INDEX_MUSIC, INDEX_PROFILE, INDEX_PLUGINS" in tabs
    assert "page.setCurrentAccount(currentAccount)" in tabs
    assert "new app.regram.music.MusicActivity(true)" in tabs
    assert "showMusic != lastShowMusic" in tabs
    assert "pos < MAX_TABS_COUNT" in tabs
    assert "MainTabsHelper.getMusicPosition()" in tabs
    assert "tabPosition >= 0" in tabs  # Floating toolbar also hides the disabled tab.


def test_actual_navigation_all_visibility_combinations(tmp_path):
    files = {
        "tw/nekomimi/nekogram/helpers/MainTabsHelper.java": source("tw/nekomimi/nekogram/helpers/MainTabsHelper.java"),
        "app/regram/appearance/AppearanceConfig.java": "package app.regram.appearance;public class AppearanceConfig {public static boolean music,feed;public static boolean showMusicTab(){return music;}public static boolean showFeedTab(){return feed;}}",
        "app/regram/appearance/MainTabsUiHelper.java": "package app.regram.appearance;public class MainTabsUiHelper {public static boolean isIosNavigationBar(){return false;}}",
        "org/telegram/ui/MainTabsActivity.java": "package org.telegram.ui;public class MainTabsActivity {public static final int TABS_COUNT=5;}",
        "org/telegram/messenger/UserConfig.java": "package org.telegram.messenger;public class UserConfig {public boolean showCallsTab=true;public static UserConfig getInstance(int i){return new UserConfig();}}",
        "xyz/nextalone/nagram/NaConfig.java": """package xyz.nextalone.nagram;public class NaConfig {
            public static final NaConfig INSTANCE=new NaConfig();
            public static class Flag {public boolean value;public boolean Bool(){return value;}}
            public final Flag titles=new Flag(),contacts=new Flag(),calls=new Flag(),profile=new Flag(),plugins=new Flag();
            public Flag getMainTabsHideTitles(){return titles;}public Flag getMainTabsHideContacts(){return contacts;}
            public Flag getMainTabsHideCallsSettings(){return calls;}public Flag getMainTabsHideProfile(){return profile;}
            public Flag getMainTabsHidePlugins(){return plugins;}}""",
        "NavigationTest.java": """import app.regram.appearance.AppearanceConfig;
            import xyz.nextalone.nagram.NaConfig;import tw.nekomimi.nekogram.helpers.MainTabsHelper;
            import java.util.*;public class NavigationTest {public static void main(String[] args){
            for(String invalid : Arrays.asList(null,"", "csmpp", "csmpux", "csm_x"))
                assert MainTabsHelper.setOrder(invalid).equals("csmpu");
            permutations("", "csmpu");
            }
            static void permutations(String prefix, String left) {
                if(left.length()==0) { check(prefix); return; }
                for(int i=0;i<left.length();i++) permutations(prefix+left.charAt(i),left.substring(0,i)+left.substring(i+1));
            }
            static void check(String order) {
            assert MainTabsHelper.setOrder(order).equals(order);
            for(int flags=0;flags<64;flags++){
                AppearanceConfig.music=(flags&1)!=0;AppearanceConfig.feed=(flags&2)!=0;
                NaConfig.INSTANCE.contacts.value=(flags&4)!=0;NaConfig.INSTANCE.profile.value=(flags&8)!=0;
                NaConfig.INSTANCE.plugins.value=(flags&16)!=0;NaConfig.INSTANCE.calls.value=(flags&32)!=0;
                List<Integer> positions=new ArrayList<>();positions.add(0);
                if(MainTabsHelper.hasContactsOrFeedTab())positions.add(MainTabsHelper.getContactsPosition());
                positions.add(MainTabsHelper.getCallsOrSettingsPosition());
                if(AppearanceConfig.music)positions.add(MainTabsHelper.getMusicPosition());
                else assert MainTabsHelper.getMusicPosition()==-1;
                if(!NaConfig.INSTANCE.profile.value)positions.add(MainTabsHelper.getProfilePosition());
                else assert MainTabsHelper.getProfilePosition()==-1;
                if(!NaConfig.INSTANCE.plugins.value)positions.add(MainTabsHelper.getPluginsPosition());
                else assert MainTabsHelper.getPluginsPosition()==-1;
                assert positions.size()==MainTabsHelper.getFragmentsCount();
                assert new HashSet<>(positions).size()==positions.size();
                int next=1;
                for(char slot:order.toCharArray()){
                    if(slot=='c')assert MainTabsHelper.getContactsPosition()==next;
                    if(!MainTabsHelper.visible(slot))continue;
                    int actual=switch(slot){
                        case 'c' -> MainTabsHelper.getContactsPosition(); case 's' -> MainTabsHelper.getCallsOrSettingsPosition();
                        case 'm' -> MainTabsHelper.getMusicPosition(); case 'p' -> MainTabsHelper.getProfilePosition();
                        case 'u' -> MainTabsHelper.getPluginsPosition(); default -> -1;};
                    assert actual==next++ : order+positions;
                }
                assert next==positions.size();
                assert MainTabsHelper.getTabsViewWidth()==MainTabsHelper.TAB_WIDTH*positions.size()+24;
            }}}""",
    }
    run_java(tmp_path, files, "NavigationTest")


def test_real_sql_preserves_likes_history_and_playlist_membership(tmp_path):
    text = source("app/regram/music/MusicDatabase.java")
    schema = re.findall(r'db\.execSQL\("(CREATE TABLE [^"\n]+)"\)', text)
    assert len(schema) == 4 and any('CREATE TABLE plays (' in s for s in schema)
    path = tmp_path / "music.db"
    db = sqlite3.connect(path)
    db.execute("PRAGMA foreign_keys=ON")
    for statement in schema:
        db.execute(statement)
    db.execute("INSERT INTO tracks(id,message,date,liked,played_at,download_requested) VALUES(7,X'1234',100,1,500,1)")
    db.execute("INSERT INTO tracks(id,message,date) VALUES(8,X'5678',99)")
    db.execute("INSERT INTO playlists(id,name) VALUES(1,'Test')")
    insert = re.search(r'db\.execSQL\("(INSERT OR IGNORE INTO playlist_tracks[^"\n]+)"', text).group(1)
    for track in (7, 8, 7):
        db.execute(insert, (1, track, 1))
    assert db.execute("SELECT track_id,position FROM playlist_tracks ORDER BY position").fetchall() == [(7, 0), (8, 1)]
    # Refreshing message metadata never replaces the favorite/history/download columns.
    db.execute("UPDATE tracks SET message=X'9999',date=101 WHERE id=7")
    db.commit(); db.close()
    db = sqlite3.connect(path); db.execute("PRAGMA foreign_keys=ON")
    assert db.execute("SELECT liked,played_at,download_requested FROM tracks WHERE id=7").fetchone() == (1, 500, 1)
    db.execute("DELETE FROM playlists WHERE id=1")
    assert db.execute("SELECT COUNT(*) FROM playlist_tracks").fetchone()[0] == 0
    assert db.execute("SELECT COUNT(*) FROM tracks").fetchone()[0] == 2
    assert "SQLiteDatabase.CONFLICT_IGNORE" in text
    assert 'values.remove("id")' in text


def test_curated_queue_preserves_order_across_chats_and_reset_is_scoped(tmp_path):
    controller = source("org/telegram/messenger/MediaController.java")
    method = controller.split("public boolean setMusicLibraryPlaylist(", 1)[1].split("public boolean movePlaylistItem(", 1)[0]
    order = controller.split("public boolean isPlaylistOrderReversed() {", 1)[1].split("\n    }", 1)[0]
    java = """import java.util.*;public class QueueTest {
        static class MessageObject {int id;long dialog;MessageObject(int i,long d){id=i;dialog=d;}}
        static class SharedConfig {static boolean shuffleMusic,playOrderReversed;}
        ArrayList<MessageObject> playlist=new ArrayList<>();
        boolean musicLibraryPlaylist,forceLoopCurrentPlaylist,playlistReordered;
        Object currentSavedMusicList;int currentPlaylistNum,clearCount;
        void clearPlaylist(){clearCount++;playlist.clear();musicLibraryPlaylist=false;currentSavedMusicList=null;}
        boolean setPlaylist(ArrayList<MessageObject> messages,MessageObject current,long merge,boolean load,Object params){
            assert !load && merge==0;playlist.addAll(messages);playlist.sort(Comparator.comparingInt(m->m.id));return true;}
        void buildShuffledPlayList(){currentPlaylistNum=playlist.size()-1;}
        public boolean setMusicLibraryPlaylist(METHOD
        public boolean isPlaylistOrderReversed(){ORDER}
        public static void main(String[] args){
            QueueTest player=new QueueTest();ArrayList<MessageObject> songs=new ArrayList<>();
            songs.add(new MessageObject(9,1));songs.add(new MessageObject(3,2));songs.add(new MessageObject(9,3));
            assert player.setMusicLibraryPlaylist(songs,songs.get(1));
            assert player.playlist.equals(songs) && player.currentPlaylistNum==1 && player.clearCount==1;
            assert player.musicLibraryPlaylist && player.playlistReordered && !player.forceLoopCurrentPlaylist;
            assert player.isPlaylistOrderReversed();
            SharedConfig.playOrderReversed=true;assert !player.isPlaylistOrderReversed();
            SharedConfig.shuffleMusic=true;assert !player.isPlaylistOrderReversed();
            player.clearPlaylist();assert !player.musicLibraryPlaylist;
        }}""".replace("METHOD", method).replace("ORDER", order)
    run_java(tmp_path, {"QueueTest.java": java}, "QueueTest")


def test_offline_is_durable_async_capped_and_does_not_export_protected_media():
    library = source("app/regram/music/MusicLibrary.java")
    assert "new DispatchQueue(" in library
    assert 'getFilesDir(), "music/" + account + "_" + owner' in library
    assert '"regram_music_" + account + "_" + userId' in source("app/regram/music/MusicDatabase.java")
    assert "message.messageOwner.ttl_period == 0" in library
    assert "!message.isSecretMedia()" in library
    assert "downloads.size() + copying.size() + online.activeDownloads() >= 3" in library
    assert "PlayerActions.noForwards(track.message)" in library
    assert "output.getFD().sync()" in library and "temporary.renameTo(target)" in library
    assert 'track.id + ".part"' in library
    assert "NotificationCenter.appDidLogout" in library and "database.clear(); database.close()" in library
    assert "center.removeObserver(this, NotificationCenter.fileLoaded)" in library
    assert "closed || disposed" in library  # Stale search callbacks cannot repopulate another account.
    assert "queue = queues[account]" in library  # Relogin reads after the previous session's cleanup.
    database = source("app/regram/music/MusicDatabase.java")
    assert "object.mediaExists |= downloaded" in database
    assert "object.attachPathExists |= downloaded" in database
    assert "message.messageOwner.attachPath = fresh.message.messageOwner.attachPath" in library


def test_fast_heart_toggles_are_ordered_and_protected_songs_never_request_download(tmp_path):
    library = source("app/regram/music/MusicLibrary.java")
    toggle = library.split("public void toggleLike(Track track) {", 1)[1].split("public void download(", 1)[0]
    liked = library.split("public boolean isLiked(Track track) {", 1)[1].split("public Track resolve(", 1)[0]
    java = """import java.util.*;public class LikeTest {
        static class Track {long id=7;Object message=new Object();boolean liked;}
        static class PlayerActions {static boolean protectedTrack;static boolean noForwards(Object message){return protectedTrack;}}
        static class Database {boolean liked;long requested;void put(Object m){}void update(long id,String key,long value){
            if(key.equals("liked"))liked=value!=0;else if(key.equals("download_requested"))requested=value;}}
        final Database database=new Database();final Track track=new Track();
        final HashSet<Long> failedDownloads=new HashSet<>();
        final HashMap<Long,Boolean> pendingLikes=new HashMap<>();
        final HashMap<Long,Integer> likeVersions=new HashMap<>();int likeVersion;
        final ArrayList<Runnable[]> jobs=new ArrayList<>();
        Track resolve(Object message){return track;}
        void changed(){}void write(Runnable action,Runnable applied){jobs.add(new Runnable[]{action,applied});}
        void flush(){Runnable[] job=jobs.remove(0);job[0].run();track.liked=database.liked;job[1].run();}
        public boolean isLiked(Track track){LIKED
        public void toggleLike(Track track){TOGGLE
        public static void main(String[] args){
            LikeTest test=new LikeTest();
            test.toggleLike(test.track);test.toggleLike(test.track);assert !test.isLiked(test.track);
            test.flush();assert !test.isLiked(test.track);test.flush();
            assert !test.database.liked && test.database.requested==0 && test.pendingLikes.isEmpty();
            test.toggleLike(test.track);test.toggleLike(test.track);test.toggleLike(test.track);
            for(int i=0;i<3;i++){assert test.isLiked(test.track);test.flush();}
            assert test.database.liked && test.database.requested==1 && test.likeVersions.isEmpty();
            PlayerActions.protectedTrack=true;test.toggleLike(test.track);test.toggleLike(test.track);
            test.flush();test.flush();assert test.database.liked && test.database.requested==0;
        }}""".replace("LIKED", liked).replace("TOGGLE", toggle)
    run_java(tmp_path, {"LikeTest.java": java}, "LikeTest")


def test_native_collections_actions_search_and_insets_are_wired():
    screen = source("app/regram/music/MusicActivity.java")
    for expected in ("state.liked()", "state.recent()", "library.recommendations(true)", "library.loadMore(",
                     "library.createPlaylist(", "library.renamePlaylist(", "library.deletePlaylist(",
                     "library.addToPlaylist(", "library.removeFromPlaylist(", "library.move(",
                     "library.download(", "library.removeDownload(", "PlayerActions.showInChat(",
                     "PlayerActions.share(", "new MusicSearchActivity()", "new PlayerSheet(",
                     "bottomInset + tabs + miniPlayerPadding"):
        assert expected in screen
    search = source("app/regram/music/MusicLibrary.java")
    assert "TL_inputMessagesFilterMusic" in search
    assert "req.offset_id = offsetId; req.offset_rate = rate; req.offset_peer = offsetPeer" in search
    assert "dialog == offsetDialog" in search  # Message ids are not globally unique.
    player = source("app/regram/player/PlayerSheet.java")
    assert "NotificationCenter.musicLibraryUpdated" in player
    assert "library.toggleLike(library.resolve(mo))" in player


def test_external_sources_are_native_results_not_hidden_web_players():
    search = source("app/regram/music/MusicSearchActivity.java")
    online = source("app/regram/music/MusicOnline.java")
    for forbidden in ("import android.webkit", "new WebView", "Browser.openUrl", "loadUrl(", "addJavascriptInterface"):
        assert forbidden not in search
    assert 'library.online().search(SOURCES[provider], query, onlineLimit' in search
    assert 'String[] SOURCES = {"", "sc", "yt", "bc"}' in search
    assert 'source.equals("bc")' in online
    assert 'library.play(new ArrayList<>(tracks), track)' in search
    assert 'library.toggleLike(library.resolve(track.message))' in search
    assert 'requestGeneration != generation' in search and 'onlineRequest.close()' in search
    assert 'new PlayerSheet(' in search
    assert 'newFixedThreadPool(2)' in online and 'progress.values()' in online
    assert 'generation == playGeneration' in online and 'online.disposed' in online
    assert 'RegramMusicOnlineBlocked' in source('app/regram/music/MusicLibrary.java')


def test_music_copy_and_icons_have_all_resources():
    translations = []
    for locale in ("values", "values-ru"):
        tree = ET.parse(MAIN / f"res/{locale}/regram_music.xml").getroot()
        translations.append({item.attrib["name"]: item for item in tree})
        for item in tree:
            if item.tag == "string": assert item.text and item.text.strip()
    assert translations[0].keys() == translations[1].keys()
    used = set()
    for path in (JAVA / "app/regram/music").glob("*.java"):
        used.update(re.findall(r"R\.string\.(RegramMusic\w+)", path.read_text()))
    assert used <= translations[0].keys()
    assert {"one", "few", "many", "other"} <= {item.attrib["quantity"] for item in translations[1]["RegramMusicTrackCount"]}
    drawables = {p.stem for p in (MAIN / "res").glob("drawable*/*")}
    for path in (JAVA / "app/regram/music").glob("*.java"):
        assert set(re.findall(r"R\.drawable\.(\w+)", path.read_text())) <= drawables
    ET.parse(MAIN / "res/drawable/regram_music_tab.xml")
