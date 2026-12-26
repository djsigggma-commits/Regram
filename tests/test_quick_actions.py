"""Compile the product policies, not Python rewrites of their logic."""
import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET

from test_settings_link_branding import ROOT, JAVA, SOURCE, method

APP = JAVA / 'app/regram'


def test_actions_manifest_and_resources():
    doc = json.loads((ROOT / 'docs/changes/actions.json').read_text())
    files = dict(doc['added'])
    for patch in doc['modified']:
        assert re.fullmatch('[a-f0-9]{64}', patch['before_sha256'])
        assert patch['sha256'] != patch['before_sha256']
        files[patch['path']] = patch['sha256']
    for name in ('latency', 'looks', 'history', 'templates', 'sound', 'external-listens'):
        for patch in json.loads((ROOT / f'docs/changes/{name}.json').read_text())['modified']:
            if patch['path'] in files:
                assert files[patch['path']] == patch['before_sha256']
                files[patch['path']] = patch['sha256']
    for name, digest in files.items():
        assert hashlib.sha256((ROOT / name).read_bytes()).hexdigest() == digest, name
    en, ru = [{item.attrib['name'] for item in ET.parse(JAVA.parent / 'res' / lang / 'regram_actions.xml').getroot() if item.text}
              for lang in ['values', 'values-ru']]
    assert en == ru and len(en) >= 30
    for rules, count in [('regram_backup_rules', 1), ('regram_data_extraction_rules', 2)]:
        xml = ET.parse(JAVA.parent / 'res/xml' / (rules + '.xml'))
        assert len(xml.findall(".//exclude[@path='regram_local_notes.xml']")) == count
    assert 'LocalNotesActivity.clearAccount(currentAccount, getClientUserId())' in (JAVA / 'org/telegram/messenger/UserConfig.java').read_text()


def execute(tmp_path, body):
    source = tmp_path / 'Checks.java'
    source.write_text('import java.util.*; import java.util.regex.*; public class Checks {\n' + body + '\n}')
    subprocess.run(['javac', str(source)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'Checks'], check=True)


def test_shortcut_allowlist_and_scoping(tmp_path):
    links = (APP / 'settings/ShortcutsActivity.java').read_text()
    helper = SOURCE.read_text()
    notes = (APP / 'chats/LocalNotesActivity.java').read_text()
    body = 'static class SettingsHelper {\n' + '\n'.join(re.findall(r'    private static final String HOST_\w+ = "[^"]+";', helper))
    body += re.search(r'private static final Set<String> REGRAM_SCREENS = .*?;', helper, re.S).group()
    body += method(helper, 'private static boolean isRegramHost(') + method(helper, 'public static boolean isDeepLink(') + '}\n'
    body += links[links.index('private static final String ROOT'):links.index('private static LinkedHashSet')]
    body += method(notes, 'private static String prefix(') + re.search('private static final Pattern TAG = .*?;', notes).group()
    execute(tmp_path, body + '''
        public static void main(String[] args) {
            assert allowed(ROOT+"navigation?r=transitionAnimation");
            assert allowed(ROOT+"settings?screen=regram_native_visual&r=chipFolders");
            assert allowed(ROOT+"settings?screen=translator&r=translationProvider");
            assert !allowed(null);
            for(String suffix : new String[]{"navigation?r=x&v=secret", "settings?screen=localPin&r=test",
                    "settings?screen=send_logs&r=go", "settings?screen=emoji&r=one%26v=x", "features?r=",
                    "settings?r=123", "unknown?r=go", "plugins?p=run", "navigation?r=x#frag", "features?r=x\\n"}) {
                assert !allowed(ROOT+suffix):suffix;
            }
            assert !allowed("https://other.invalid/regramoff/settings?r=test");
            assert !prefix(0, 123).startsWith(prefix(0, 12));
            assert !prefix(1, 123).equals(prefix(0, 123));
            Matcher m = TAG.matcher("#друзья и #Work_42 x#not_a_tag");
            assert m.find() && m.group().equals("#друзья");
            assert m.find() && m.group().equals("#Work_42"); assert !m.find();
        }
    ''')


def test_plugin_profile_rechecks_identity_version_safe_mode_and_visibility(tmp_path):
    controls = (APP / 'plugins/ui/PluginControlActivity.java').read_text()
    execute(tmp_path, '''
        boolean visible=true, busy=true, stopped;
        void refresh(){}
        void failed(){stopped=true; busy=false;}
        static class Plugin {
            boolean enabled, loaded; String id="test", version="1", loadError;
        }
        static class NotificationCenter {
            static final int pluginsUpdated=1;
            static NotificationCenter getGlobalInstance(){return new NotificationCenter();}
            void postNotificationName(int id){}
        }
        static class PluginsController {
            static PluginsController current=new PluginsController();
            Plugin p=new Plugin(); int calls; boolean safe;
            static PluginsController getInstance(){return current;}
            boolean isEngineEnabled(){return true;} boolean isPluginEngineAvailable(){return true;}
            boolean isSafeMode(){return safe;} Plugin getPlugin(String id){return p;}
            void setPluginEnabled(String id,boolean target,java.util.function.Consumer<String> callback){
                calls++; p.enabled=target; callback.accept(null);
            }
        }
    ''' + method(controls, 'private static boolean available(') + method(controls, 'private static String key(')
        + method(controls, 'private void applyNext(') + '''
        public static void main(String[] args){
            var controller=PluginsController.current;
            for(int i=0;i<6;i++){
                Checks screen=new Checks(); Plugin plugin=new Plugin(); controller.p=plugin;
                String expected=key(plugin,false); controller.safe=i==0;
                if(i==1)controller.p=new Plugin();
                if(i==2)plugin.version="2";
                if(i==3)plugin.enabled=true;
                if(i==4)screen.visible=false;
                screen.applyNext(List.of(plugin),List.of(expected),0);
                assert !screen.busy;
                assert screen.stopped==(i!=5);
                assert controller.calls==(i==5?1:0);
            }
        }
    ''')


def test_music_mixes_boundaries(tmp_path):
    music = (APP / 'music/MusicLibrary.java').read_text()
    execute(tmp_path, '''
        record Track(boolean liked, boolean offline, long playedAt) {}
        ArrayList<Track> tracks = new ArrayList<>();
    ''' + method(music, 'public ArrayList<Track> mix(') + '''
        public static void main(String[] args) {
            Checks state = new Checks(); long day=86400000L, now=day*100;
            Track first=new Track(true,false,0), a=new Track(true,true,now-day*30),
                  b=new Track(false,false,now-day*7), c=new Track(true,false,now-1), d=new Track(true,true,now-day*31);
            state.tracks.addAll(List.of(first,a,b,c,d));
            assert state.mix(0,now).equals(List.of(a,d)); assert state.mix(1,now).equals(List.of(first));
            assert state.mix(2,now).equals(List.of(first,d)); assert state.mix(3,now).equals(List.of(c,b));
            assert state.mix(42,now).isEmpty(); assert state.tracks.equals(List.of(first,a,b,c,d));
        }
    ''')


def test_timer_cannot_pause_another_account_voice_or_replaced_session(tmp_path):
    timer = (APP / 'player/SleepTimer.java').read_text()
    code = timer[timer.index('private static int owner'):timer.index('public static String label')]
    execute(tmp_path, code.replace('SleepTimer::expire', 'Checks::expire').replace('private SleepTimer() {}', '') + '''
        static class SystemClock {static long elapsedRealtime(){return 100;}}
        static class UserConfig {
            static long uid=3; static UserConfig getInstance(int a){return new UserConfig();} long getClientUserId(){return uid;}
        }
        static class AndroidUtilities {
            static Runnable next; static void cancelRunOnUIThread(Runnable r){if(next==r)next=null;}
            static void runOnUIThread(Runnable r,long ms){assert next==null; next=r;}
        }
        static class MessageObject {
            int currentAccount=1; boolean voice; boolean isMusic(){return !voice;} boolean isVoice(){return voice;} boolean isRoundVideo(){return false;}
        }
        static class MediaController {
            static MediaController instance=new MediaController();static MediaController getInstance(){return instance;}
            MessageObject track=new MessageObject();int pauses;
            MessageObject getPlayingMessageObject(){return track;} boolean isMessagePaused(){return false;} void pauseMessage(MessageObject m){pauses++;}
        }
        public static void main(String[] args) {
            MediaController player=MediaController.instance;
            schedule(1,5); schedule(1,15); assert deadline==900100; AndroidUtilities.next.run(); assert player.pauses==1;
            assert AndroidUtilities.next==null && !owns(1);
            schedule(0,30); AndroidUtilities.next.run(); assert player.pauses==1;
            schedule(1,30); UserConfig.uid=8; AndroidUtilities.next.run(); assert player.pauses==1;
            schedule(1,30); player.track.voice=true; AndroidUtilities.next.run(); assert player.pauses==1;
            schedule(1,5); schedule(1,0); assert AndroidUtilities.next==null;
        }
    ''')
