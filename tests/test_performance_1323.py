"""Executable bounded-work/regression tests; not device FPS or battery measurements."""
from pathlib import Path
import re
import sqlite3

from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java/app/regram'


def code(name):
    return (JAVA / name).read_text()


def test_music_writes_share_snapshot_and_keep_callbacks_errors_and_disposal(tmp_path):
    source = code('music/MusicLibrary.java')
    methods = '\n'.join(method(source, signature) for signature in (
        'private void write(Runnable action, Runnable applied)',
        'private void scheduleSnapshotRead(Runnable applied)',
    ))
    compile_run(tmp_path, {'BatchTest.java': '''import java.util.*;
public class BatchTest {
 static class Queue {ArrayDeque<Runnable> tasks=new ArrayDeque<>();void postRunnable(Runnable r){tasks.add(r);}
  void drain(){while(!tasks.isEmpty())tasks.remove().run();}}
 static class AndroidUtilities {static Queue ui=new Queue();static void runOnUIThread(Runnable r){ui.postRunnable(r);}}
 static class FileLog {static void e(Exception e){}}
 static class R {static class string {static int RegramMusicStorageError;}}
 static class Owner {String attachPath;}
 static class Document {long id;}
 static class MessageObject {int currentAccount;Owner messageOwner=new Owner();boolean mediaExists,attachPathExists;
  Document getDocument(){return null;}}
 static class Track {MessageObject message;}
 static class Snapshot {int value;ArrayList<Track> tracks=new ArrayList<>();HashMap<Long,Track> byId=new HashMap<>();Snapshot(int v){value=v;}}
 static class MediaController {static MediaController getInstance(){return new MediaController();}
  boolean isMusicLibraryPlaylist(){return false;}ArrayList<MessageObject> getPlaylist(){return new ArrayList<>();}}
 class Database {int value,reads;boolean fail;
  void transaction(Runnable r){int old=value;try{r.run();}catch(RuntimeException e){value=old;throw e;}}
  Snapshot read(){reads++;if(fail)throw new IllegalStateException();return new Snapshot(value);}}
 static class Online {void applyCached(MessageObject message){}}Online online=new Online();
 Queue queue=new Queue();Database database=new Database();boolean disposed,ready,snapshotReadPending;
 int account,changes,errors,callbacks,resumes;Snapshot snapshot=new Snapshot(0),recommendationSnapshot;
 Object recommendationCache;ArrayList<Runnable> snapshotCallbacks=new ArrayList<>();
 void changed(){changes++;}void error(int resource){errors++;}void resumeDownloads(){resumes++;}
 __METHODS__
 void flush(){queue.drain();AndroidUtilities.ui.drain();}
 public static void main(String[] args){
  BatchTest t=new BatchTest();
  for(int i=0;i<1000;i++)t.write(()->t.database.value++,()->t.callbacks++);
  t.flush();assert t.snapshot.value==1000 && t.database.reads==1 && t.callbacks==1000;
  assert t.changes==1 && t.resumes==1 && t.ready;
  t.write(()->{t.database.value=9000;throw new IllegalStateException();},()->t.callbacks++);
  t.write(()->t.database.value++,()->t.callbacks++);t.flush();
  assert t.snapshot.value==1001 && t.database.reads==2 && t.callbacks==1002 && t.errors==1;
  t.database.fail=true;t.write(()->t.database.value++,()->t.callbacks++);t.flush();
  assert t.callbacks==1003 && t.errors==2 && !t.snapshotReadPending && t.snapshotCallbacks.isEmpty();
  t.database.fail=false;t.write(()->t.database.value++,()->t.callbacks++);t.flush();
  assert t.snapshot.value==1003 && t.callbacks==1004;
  int reads=t.database.reads;t.write(()->t.database.value++,()->t.callbacks++);
  t.queue.tasks.remove().run();t.disposed=true;t.flush();
  assert t.database.reads==reads && t.callbacks==1004 && t.snapshotCallbacks.isEmpty();
  t.write(()->{throw new AssertionError("Disposed action executed");},null);t.flush();
 }
}'''.replace('__METHODS__', methods)}, 'BatchTest')


def test_recommendations_preserve_stable_priority_order_and_cache_track_metadata(tmp_path):
    source = code('music/MusicLibrary.java')
    track = method(source, 'public static final class Track')
    recommendations = method(source, 'public ArrayList<Track> recommendations(boolean refresh)')
    compile_run(tmp_path, {'RecommendationTest.java': '''import java.util.*;
public class RecommendationTest {
 static class LocaleController {
  static LocaleController instance=new LocaleController();static Locale current=Locale.US;
  static LocaleController getInstance(){return instance;}Locale getCurrentLocale(){return current;}
 }
 static class MessageObject {int titleCalls,artistCalls;String title,artist;
  MessageObject(String t,String a){title=t;artist=a;}
  String getMusicTitle(){titleCalls++;return title;}String getMusicAuthor(){artistCalls++;return artist;}}
 __TRACK__
 static class Snapshot {ArrayList<Track> tracks=new ArrayList<>();}
 Snapshot snapshot=new Snapshot(),recommendationSnapshot;ArrayList<Track> recommendationCache;
 Locale recommendationLocale;long recommendationSeed=718;
 __RECOMMENDATIONS__
 ArrayList<Track> reference(){
  ArrayList<Track> result=new ArrayList<>(snapshot.tracks);HashSet<String> artists=new HashSet<>();
  for(Track t:snapshot.tracks)if(t.liked||t.playedAt>0)artists.add(t.artist().toLowerCase(Locale.ROOT));
  Collections.shuffle(result,new Random(recommendationSeed));
  result.sort(Comparator.comparingInt(t->artists.contains(t.artist().toLowerCase(Locale.ROOT))?0:1));
  if(result.size()>12)result.subList(12,result.size()).clear();return result;
 }
 public static void main(String[] args){
  RecommendationTest t=new RecommendationTest();Random random=new Random(1337);
  for(int size:new int[]{0,1,11,12,13,100,10000}){
   t.snapshot=new Snapshot();
   for(int i=0;i<size;i++)t.snapshot.tracks.add(new Track(i,
    new MessageObject("Title "+i,"Artist "+random.nextInt(100)),random.nextInt(4)==0,
    random.nextInt(5)==0?i+1:0,null,false));
   ArrayList<Track> expected=t.reference();assert expected.equals(t.recommendations(false));
   Object cached=t.recommendationCache;
   for(int i=0;i<100;i++)assert expected.equals(t.recommendations(false));
   assert cached==t.recommendationCache;
   ArrayList<Track> result=t.recommendations(false);result.clear();assert expected.equals(t.recommendations(false));
   t.recommendations(true);assert t.reference().equals(t.recommendations(false));
  }
  MessageObject message=new MessageObject("İSTANBUL","ARTIST");Track track=new Track(1,message,false,0,null,false);
  for(int i=0;i<10000;i++){
   assert track.matches("artist");assert track.matches("i\\u0307stanbul");assert !track.matches("absent");
   track.title();track.artist();
  }
  assert message.titleCalls==1 && message.artistCalls==1;
  LocaleController.current=Locale.forLanguageTag("ru");
  assert track.matches("artist");track.title();track.artist();
  assert message.titleCalls==2 && message.artistCalls==2;
  Object before=t.recommendationCache;t.recommendations(false);assert before!=t.recommendationCache;
 }
}'''.replace('__TRACK__', track).replace('__RECOMMENDATIONS__', recommendations)}, 'RecommendationTest')


def test_music_sql_index_migration_three_query_snapshot_and_two_row_moves():
    source = code('music/MusicDatabase.java')
    db = sqlite3.connect(':memory:')
    db.execute('PRAGMA foreign_keys=ON')
    for statement in re.findall(r'db\.execSQL\("(CREATE TABLE [^"\n]+)"\)', source):
        db.execute(statement)
    # Same idempotent operation on a v1 database preserves user data and membership.
    db.executemany('INSERT INTO tracks(id,message,date) VALUES(?,X\'00\',0)', [(i,) for i in range(1000)])
    db.execute("INSERT INTO playlists(id,name) VALUES(1,'Keep me')")
    db.executemany('INSERT INTO playlist_tracks VALUES(1,?,?)', [(i, i * 2) for i in range(1000)])
    index = re.search(r'db\.execSQL\("(CREATE INDEX IF NOT EXISTS playlist_tracks_order[^"\n]+)"\)', source).group(1)
    db.execute(index); db.execute(index)
    assert db.execute('SELECT COUNT(*) FROM playlist_tracks').fetchone()[0] == 1000
    assert 'if (oldVersion < 2) createPlaylistOrderIndex(db)' in source
    read = method(source, 'MusicLibrary.Snapshot read()')
    assert read.count('.rawQuery(') == 3
    assert 'for (MusicLibrary.Playlist playlist : state.playlists)' not in read
    queries = re.findall(r'"(SELECT track_id,position FROM playlist_tracks[^"\n]+)"', source)
    update = 'UPDATE playlist_tracks SET position=? WHERE playlist_id=? AND track_id=?'
    for up, target, expected in [(True, 500, [498, 500, 499, 501]), (False, 500, [498, 499, 500, 501])]:
        position = db.execute('SELECT position FROM playlist_tracks WHERE playlist_id=1 AND track_id=?', (target,)).fetchone()[0]
        query = queries[0 if up else 1]
        plan = str(db.execute('EXPLAIN QUERY PLAN ' + query, (1, position)).fetchall())
        assert 'playlist_tracks_order' in plan and 'TEMP B-TREE' not in plan
        neighbor, other_position = db.execute(query, (1, position)).fetchone()
        before = db.total_changes
        db.execute(update, (other_position, 1, target)); db.execute(update, (position, 1, neighbor))
        assert db.total_changes - before == 2
        order = [row[0] for row in db.execute('SELECT track_id FROM playlist_tracks ORDER BY position')]
        assert order[498:502] == expected
    assert db.execute(queries[0], (1, 0)).fetchone() is None
    assert db.execute(queries[1], (1, 1998)).fetchone() is None
    db.execute('DELETE FROM playlist_tracks WHERE track_id=499')  # Gap is valid.
    assert db.execute(queries[0], (1, 1000)).fetchone() == (498, 996)
    all_members = re.search(r'"(SELECT playlist_id,track_id FROM playlist_tracks ORDER BY[^"\n]+)"', read).group(1)
    assert len(db.execute(all_members).fetchall()) == 999


def test_removing_download_uses_committed_path_not_stale_track(tmp_path):
    source = code('music/MusicLibrary.java')
    remove = method(source, 'public void removeDownload(Track track)')
    compile_run(tmp_path, {'RemoveTest.java': '''import java.io.*;import java.util.*;
public class RemoveTest {
 static class Track {long id=7;String offlinePath;}
 static class Database {String path;long requested=1;String offlinePath(long id){return path;}
  void update(long id,String column,long value){requested=value;}void offline(long id,String p){path=p;}}
 HashSet<Long> failedDownloads=new HashSet<>();ArrayList<Runnable> jobs=new ArrayList<>();Database database=new Database();
 void write(Runnable r){jobs.add(r);}
 __REMOVE__
 public static void main(String[] args)throws Exception{
  RemoveTest t=new RemoveTest();Track stale=new Track();File file=File.createTempFile("music", ".audio");
  t.removeDownload(stale);t.database.path=file.getAbsolutePath(); // Earlier copy commits after the UI removal.
  t.jobs.remove(0).run();assert !file.exists() && t.database.path==null && t.database.requested==0;
  assert t.failedDownloads.contains(7L);
 }
}'''.replace('__REMOVE__', remove)}, 'RemoveTest')


def test_playback_only_notifications_do_not_rebuild_music_ui():
    activity = code('music/MusicActivity.java')
    update = method(activity, 'public void onMusicPlaybackChanged()')
    assert 'updatePlaybackState()' in update
    assert 'buildRows' not in update and 'notifyDataSetChanged' not in update
    assert 'cover.' not in method(activity, 'void updatePlaybackState()')
    search = code('music/MusicSearchActivity.java')
    assert 'rebuildResults' not in method(search, 'public void onMusicPlaybackChanged()')
    assert 'track.matches(needle)' in search
    library = code('music/MusicLibrary.java')
    assert 'private final HashSet<Long> known = new HashSet<>()' in library
    assert 'for (MessageObject message : results) known.add' not in library
    assert 'if (!messages.isEmpty()) write(' in library


def test_toolbar_selection_only_updates_changed_tabs(tmp_path):
    source = code('appearance/FloatingToolbarView.java')
    select = method(source, 'public void setSelectedTab(int index)')
    compile_run(tmp_path, {'ToolbarTest.java': '''import java.util.*;
public class ToolbarTest {
 static class Tab {int index,updates;boolean selected;Tab(int i){index=i;}
  boolean isSelected(){return selected;}void updateStyle(boolean s){selected=s;updates++;}}
 int selected=-1;ArrayList<Tab> tabs=new ArrayList<>();
 __SELECT__
 public static void main(String[] args){
  ToolbarTest t=new ToolbarTest();for(int i=0;i<7;i++)t.tabs.add(new Tab(i));
  t.setSelectedTab(0);assert t.tabs.get(0).updates==1;
  for(int i=0;i<10000;i++)t.setSelectedTab(0);
  assert t.tabs.get(0).updates==1;
  for(int i=1;i<7;i++){t.setSelectedTab(i);for(Tab tab:t.tabs)assert tab.selected==(tab.index==i);}
  int sum=0;for(Tab tab:t.tabs)sum+=tab.updates;assert sum==13;
  t.setSelectedTab(-1);for(Tab tab:t.tabs)assert !tab.selected;
 }
}'''.replace('__SELECT__', select)}, 'ToolbarTest')
    style = method(source, 'void updateStyle(boolean selected)')
    assert 'new RippleDrawable' not in style and 'roundRect(' not in style
    assert 'selectionBackground.setColor(selected ? background : Color.TRANSPARENT)' in style
    assert 'rippleMask.setCornerRadius(radius)' in style
    assert '!TextUtils.equals(tab.badgeValue, value)' in source


def test_build_sync_excludes_outputs_not_source_or_runtime_dependencies():
    build = (ROOT / 'tools/build.sh').read_text()
    for pattern in ('/artifacts/', '/reports/', '/regram-crash.*'):
        assert f"--exclude '{pattern}'" in build
    assert "--exclude '/TMessagesProj/src/'" not in build
    assert "--exclude '/TMessagesProj/jni/'" not in build
