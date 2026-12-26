"""Exercise the Java link builder and dispatcher against inert Android page doubles."""
import hashlib
import json
from pathlib import Path
import re
import subprocess

from test_settings_link_branding import JAVA, ROOT, SOURCE, method


def test_settings_changes_are_tracked():
    changes = json.loads((ROOT / 'docs/changes/features-links.json').read_text())
    actions = {i['path']: i for i in json.loads((ROOT / 'docs/changes/actions.json').read_text())['modified']}
    for item in changes['modified']:
        digest = item['sha256']
        if item['path'] in actions:
            patch = actions[item['path']]
            assert patch['before_sha256'] == digest
            digest = patch['sha256']
        assert hashlib.sha256((ROOT / item['path']).read_bytes()).hexdigest() == digest


def test_settings_round_trip(tmp_path):
    source = SOURCE.read_text()
    methods = '\n'.join(method(source, signature) for signature in (
        'private static boolean isRegramHost(', 'private static void moveRows(',
        'private static String categoryForKey(', 'public static String linkPathFor(',
        'public static String settingsLink(', 'public static void processDeepLink(',
        'private static BaseNekoSettingsActivity settingsPage(', 'private static String nagramScreen('))
    methods = methods.replace('app.regram.settings.', '')
    fields = source[source.index('    private static final String HOST_NAGRAM'):source.index('    private static void moveRows(')]
    fields = fields.replace(method(source, 'private static boolean isRegramHost('), '')
    fields += re.search(r'private static final Set<String> REGRAM_SCREENS = .*?;', source, re.S).group()
    types = sorted(set(re.findall(r'new (\w+Activity)\(', methods)))
    pages = ''
    for page in types:
        parent = 'BaseNekoXSettingsActivity' if page == 'NekoTranslatorSettingsActivity' else 'BaseNekoSettingsActivity'
        pages += f'static class {page} extends {parent} {{ {page}(int... args){{}} }}\n'
    cases = ''
    for file in (JAVA / 'app/regram/settings').glob('*Activity.java'):
        match = re.search(r'String getKey\(\)\s*\{\s*return "(regram_\w+)";', file.read_text())
        if match and match[1] != 'regram_features':
            cases += f'check("{match[1]}", "{file.stem}");\n'
    assert cases.count('check(') >= 10
    code = '''import java.util.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
public class Links {
    static class TextUtils { static boolean isEmpty(String s) { return s==null || s.isEmpty(); } }
    static class Uri {
        final URI uri;
        Uri(String s) { uri=URI.create(s); }
        static Uri parse(String s) {return new Uri(s);}
        public String toString(){return uri.toString();}
        List<String> getPathSegments(){return List.of(uri.getPath().substring(1).split("/"));}
        String getQueryParameter(String k){
            if(uri.getRawQuery()!=null) for(String p:uri.getRawQuery().split("&")) {
                if(p.startsWith(k+"="))return URLDecoder.decode(p.substring(k.length()+1), StandardCharsets.UTF_8);
            }
            return null;
        }
        Builder buildUpon(){return new Builder(toString());}
        static class Builder {
            String s; Builder(String s){this.s=s;}
            Builder appendQueryParameter(String k,String v){s+=(s.contains("?")?"&":"?")+k+"="+URLEncoder.encode(v, StandardCharsets.UTF_8);return this;}
            Uri build(){return new Uri(s);}
        }
    }
    interface Callback {void presentFragment(BaseFragment f);}
    static class Activity {}
    static class AndroidUtilities {static void runOnUIThread(Runnable r){r.run();}}
    static class PasscodeHelper {static String getSettingsKey(){return "device_key";}}
    static void sendLogs(Activity a, boolean b){throw new AssertionError();}
    static class BaseFragment {
        static final int SCREEN_STICKERS=1, SCREEN_MENUS=2, SCREEN_MEDIA=3, SCREEN_HIDING=4;
        void scrollToRow(String k, Runnable r){rowSeen=k;}
        void importToRow(String k,String v,Runnable r){rowSeen=k;valueSeen=v;}
    }
    static class BaseNekoSettingsActivity extends BaseFragment {}
    static class BaseNekoXSettingsActivity extends BaseFragment {}
    static String target, rowSeen, valueSeen;
    static void open(String url,String expected,String key){
        rowSeen=valueSeen=target=null;
        processDeepLink(null,Uri.parse(url), f->target=f.getClass().getSimpleName(), ()->target="unknown");
        assert expected.equals(target) && Objects.equals(key,rowSeen): url+" -> "+target+":"+rowSeen;
    }
    static void check(String screen,String page){
        String link=settingsLink(screen,"chipFolders",null);
        assert link.equals("https://t.me/regramoff/settings?screen="+screen+"&r=chipFolders"):link;
        open(link,page,"chipFolders");
        open("https://t.me/nasettings/"+screen+"?row=chipFolders",page,"chipFolders");
    }
    ''' + fields + methods + pages + '''
    public static void main(String[] args){
    ''' + cases + '''
        check("emoji","NekoEmojiSettingsActivity");check("translator","NekoTranslatorSettingsActivity");
        check("device_key","NekoPasscodeSettingsActivity");
        open(settingsLink("translator","text+&= тест","a&b+%#?"),"NekoTranslatorSettingsActivity","text+&= тест");
        assert "a&b+%#?".equals(valueSeen);
        open(settingsLink("exteraless","plugins",null),"OpenExteraSettingsActivity","plugins");
        open("https://t.me/nasettings/chat?r=DoubleTapIncoming","OpenExteraChatsActivity","doubleTapIncoming");
        open(settingsLink("chat","doubleTapIncoming",null),"OpenExteraChatsActivity","doubleTapIncoming");
        open("https://t.me/nasettings/exteraless_appearance?r=nativeVisual","RegramFeaturesActivity","nativeVisual");
        open("https://t.me/regramoff/navigation?r=pluginsTabMenu","OpenExteraAppNavigationActivity","pluginsTabMenu");
        for (String bad : List.of("send_logs","other_device","unknown",""))
            open("https://t.me/regramoff/settings?screen="+bad,"unknown",null);
    }}'''
    path = tmp_path / 'Links.java'
    path.write_text(code)
    subprocess.run(['javac', path], check=True)
    subprocess.run(['java', '-ea', '-cp', tmp_path, 'Links'], check=True)
