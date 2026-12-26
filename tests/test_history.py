import hashlib
import json
import re
import sqlite3
import xml.etree.ElementTree as ET

from test_quick_actions import APP, JAVA, ROOT, execute, method


def test_history_manifest_and_local_only_storage():
    manifest = json.loads((ROOT / 'docs/changes/history.json').read_text())
    files = {**manifest['added'], **{c['path']: c['sha256'] for c in manifest['modified']}}
    for name in ('templates', 'sound'):
        for change in json.loads((ROOT/f'docs/changes/{name}.json').read_text())['modified']:
            if change['path'] in files:
                assert files[change['path']] == change['before_sha256']
                files[change['path']] = change['sha256']
    for path, digest in files.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    en, ru = [{node.attrib['name'] for node in ET.parse(JAVA.parent/'res'/lang/'regram_history.xml').getroot() if node.text}
              for lang in ('values', 'values-ru')]
    assert en == ru and {'RegramPlays', 'RegramChanges'} <= en
    for rules, n in [('regram_backup_rules', 1), ('regram_data_extraction_rules', 2)]:
        xml = ET.parse(JAVA.parent / 'res/xml' / (rules + '.xml'))
        assert len(xml.findall(".//exclude[@domain='sharedpref'][@path='regram_settings_history.xml']")) == n
    history = (APP / 'appearance/SettingsHistory.java').read_text()
    assert 'getAll()' not in history and 'configTypeString' not in history
    assert 'SettingsHistory.start()' in (JAVA / 'org/telegram/ui/MainTabsActivity.java').read_text()


def test_v2_upgrade_repeated_plays_trimming_and_clear(tmp_path):
    src = (APP/'music/MusicDatabase.java').read_text()
    sql = re.findall(r'"((?:CREATE |INSERT |SELECT |UPDATE |DELETE )[^"\n]+)"', src)
    def query(prefix):
        return next(s for s in sql if s.startswith(prefix))
    db = sqlite3.connect(tmp_path/'old.db')
    db.execute('PRAGMA foreign_keys=ON')
    for table in ('tracks', 'playlists', 'playlist_tracks'):
        db.execute(query('CREATE TABLE ' + table + ' '))
    db.execute(query('CREATE INDEX IF NOT EXISTS playlist_tracks_order'))
    db.executemany("INSERT INTO tracks(id,message,date,played_at,offline_path,liked) VALUES(?,X'12',1,?,'keep',1)", [(i,i*10) for i in range(531)])
    db.execute("INSERT INTO playlists(id,name) VALUES(1,'A')")
    db.execute('INSERT INTO playlist_tracks VALUES(1,7,0)')
    db.commit()
    with db:
        db.execute(query('CREATE TABLE plays '))
        db.execute(query('CREATE INDEX plays_by_track'))
        db.execute(query('INSERT INTO plays(track_id,started_at) SELECT'))
    read = query('SELECT id,track_id,started_at')
    events = db.execute(read).fetchall()
    assert len(events) == 500 and events[0][1:] == (530,5300) and events[-1][1:] == (31,310)
    assert db.execute('SELECT played_at FROM tracks WHERE id=7').fetchone() == (70,)
    for t in (5500,5500,5600):
        with db:
            db.execute('UPDATE tracks SET played_at=? WHERE id=7',(t,))
            db.execute(query('INSERT INTO plays(track_id,started_at) VALUES'),(7,t))
            db.execute(query('DELETE FROM plays WHERE'))
    assert db.execute('SELECT COUNT(*) FROM plays').fetchone() == (500,)
    events = db.execute(read).fetchall()
    assert [row[2] for row in events[:3]] == [5600,5500,5500]
    with db:
        db.execute('DELETE FROM plays WHERE id=? AND track_id=?',(events[0][0],7))
        db.execute(query('UPDATE tracks SET played_at=COALESCE'),(7,7))
    assert db.execute('SELECT played_at FROM tracks WHERE id=7').fetchone() == (5500,)
    assert db.execute('SELECT COUNT(*) FROM plays WHERE track_id=7').fetchone() == (2,)
    db.execute('DELETE FROM tracks WHERE id=530')
    assert db.execute('SELECT COUNT(*) FROM plays WHERE track_id=530').fetchone() == (0,)
    assert 'delete("plays", null, null)' in method(src,'void clearHistory()')
    with db:
        db.execute('DELETE FROM plays')
        db.execute(query('UPDATE tracks SET played_at=0'))
    assert db.execute('SELECT played_at,liked,offline_path FROM tracks WHERE id=7').fetchone() == (0,1,'keep')
    assert db.execute('SELECT * FROM playlist_tracks').fetchall() == [(1,7,0)]
    assert db.execute('PRAGMA foreign_key_check').fetchall() == []
    db.close()


def test_real_ranking_and_playback_events(tmp_path):
    music = (APP/'music/MusicHistoryActivity.java').read_text()
    library = (APP/'music/MusicLibrary.java').read_text()
    database = (APP/'music/MusicDatabase.java').read_text()
    assert 'if (currentAccount == account && canStore(message) && message.currentAccount == account)' in library
    assert library.count('database.recordStart(') == 1
    assert 'recordStart(' not in library.split('} else if (event == NotificationCenter.messagePlayingPlayStateChanged')[1]
    execute(tmp_path, 'static class MusicDatabase {' + method(database,'static final class Play') + '}'
            + method(music,'static final class Entry') + method(music,'static ArrayList<Entry> entries') + '''
        public static void main(String[] args) {
            var plays = new ArrayList<MusicDatabase.Play>();
            long id=100;
            for(long track: new long[]{5,6,5,7,6,7,7,8}) plays.add(new MusicDatabase.Play(id--,track,1));
            var rows=entries(plays,true);
            assert rows.size()==4 && rows.get(0).count==3 && rows.get(0).play.id==97;
            assert rows.get(1).play.id==100 && rows.get(2).play.id==99 && rows.get(3).count==1;
            var raw=entries(plays,false);
            for(int i=0;i<8;i++)assert raw.get(i).play==plays.get(i) && raw.get(i).count==1;
        }
    ''')


def test_recording_is_bounded_grouped_typed_and_stale_safe(tmp_path):
    src = (APP/'appearance/SettingsHistory.java').read_text()
    body = '''
        static class ConfigItem {
            static final int configTypeBool=0,configTypeInt=1;
            final String key;final Object defaultValue;final int type;Object value;
            ConfigItem(String k,Object v){key=k;defaultValue=value=v;type=v instanceof Boolean ? 0 : 1;}
            void changed(Object v){value=v;}
            boolean Bool(){return (Boolean)value;}int Int(){return (Integer)value;}
        }
        static class SharedPreferences {
            interface OnSharedPreferenceChangeListener {void onSharedPreferenceChanged(SharedPreferences p,String key);}
            Map<String,Object> map=new HashMap<>();Set<String> dirty=new HashSet<>();OnSharedPreferenceChangeListener listener;
            boolean getBoolean(String k,boolean v){return (boolean)map.getOrDefault(k,v);}
            int getInt(String k,int v){return (int)map.getOrDefault(k,v);}
            String getString(String k,String v){return (String)map.getOrDefault(k,v);}
            SharedPreferences edit(){return this;}
            SharedPreferences putInt(String k,int v){map.put(k,v);dirty.add(k);return this;}
            SharedPreferences putBoolean(String k,boolean v){map.put(k,v);dirty.add(k);return this;}
            SharedPreferences putString(String k,String v){map.put(k,v);dirty.add(k);return this;}
            SharedPreferences remove(String k){map.remove(k);dirty.add(k);return this;}
            void apply(){if(listener!=null)for(var k:dirty)listener.onSharedPreferenceChanged(this,k);dirty.clear();}
            void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener v){listener=v;}
        }
        static class AndroidUtilities {static Queue<Runnable> tasks=new ArrayDeque<>();static void runOnUIThread(Runnable r){tasks.add(r);}static void drain(){while(!tasks.isEmpty())tasks.remove().run();}}
        static class Context {static int MODE_PRIVATE;static SharedPreferences store=new SharedPreferences(); SharedPreferences getSharedPreferences(String k,int m){return store;}}
        static class ApplicationLoader {static Context applicationContext=new Context();}
        static class NekoConfig {
            static Object sync=new Object();static SharedPreferences p=new SharedPreferences();static SharedPreferences getPreferences(){return p;}
            static ConfigItem hideKeyboardOnChatScroll=new ConfigItem("scroll",false),dontScrollOnSend=new ConfigItem("sending",false);
        }
        static class AppearanceProfile {enum Field {LEFT; ConfigItem pref=new ConfigItem("left",false);int low=0,high=1;}}
        static class BubbleShape {static int MAX_RADIUS=16,MAX_JOINED=12;}
        static class ChatsConfig {
            static void ensureLoaded(){}
            static ConfigItem swipeIncoming=new ConfigItem("in",0),swipeOutgoing=new ConfigItem("out",0),swipeDistance=new ConfigItem("distance",50),
              incomingRadius=new ConfigItem("radIn",-1),outgoingRadius=new ConfigItem("radOut",-1),joinedRadius=new ConfigItem("near",6),
              removeMessageTail=new ConfigItem("tail",true),keepAttachButton=new ConfigItem("attach",false),unreadCapsule=new ConfigItem("unread",false);
        }
    ''' + 'static ' + src[src.index('public final class SettingsHistory'):] + '''
        public static void main(String[] args){
            var p=NekoConfig.p;var store=Context.store;
            store.map.put("changes1","1,bad:1:0\\n1,distance:50:51\\n1,in:1:2,in:1:2\\n1,left:0:2\\ninvalid");
            SettingsHistory.start();SettingsHistory.start();assert SettingsHistory.entries().isEmpty();
            p.putString("plugin","private").apply();AndroidUtilities.drain();assert SettingsHistory.entries().isEmpty();
            ChatsConfig.swipeIncoming.changed(1);ChatsConfig.swipeDistance.changed(70);
            p.putInt("in",1).apply();p.putInt("distance",70).apply();AndroidUtilities.drain();
            var first=SettingsHistory.entries().get(0);assert first.values().size()==2;
            String encoded=store.getString("changes1","");assert !encoded.contains("private") && !encoded.contains("plugin");
            assert SettingsHistory.decode(encoded.trim()).values().size()==2;
            ChatsConfig.swipeIncoming.changed(2);p.putInt("in",2).apply();AndroidUtilities.drain();
            assert !SettingsHistory.undo(first) && ChatsConfig.swipeDistance.Int()==70;
            assert SettingsHistory.undo(SettingsHistory.entries().get(0));AndroidUtilities.drain();
            assert SettingsHistory.undo(first);AndroidUtilities.drain();assert SettingsHistory.entries().isEmpty();
            assert ChatsConfig.swipeDistance.Int()==50 && p.getInt("in",-1)==0 && !SettingsHistory.undo(first);
            SettingsHistory.setEnabled(false);ChatsConfig.keepAttachButton.changed(true);p.putBoolean("attach",true).apply();
            SettingsHistory.setEnabled(true);assert SettingsHistory.entries().isEmpty();
            for(int i=0;i<45;i++){boolean b=i%2==1;ChatsConfig.keepAttachButton.changed(b);p.putBoolean("attach",b).apply();AndroidUtilities.drain();}
            assert SettingsHistory.entries().size()==40;
            assert SettingsHistory.undo(SettingsHistory.entries().get(0));AndroidUtilities.drain();assert ChatsConfig.keepAttachButton.Bool();
            SettingsHistory.clear();assert SettingsHistory.entries().isEmpty() && !store.map.containsKey("changes1");
            assert p.getString("plugin","").equals("private") && p.getBoolean("attach",false);
        }
    '''
    execute(tmp_path,body)
