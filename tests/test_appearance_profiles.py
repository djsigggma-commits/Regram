import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET

from test_settings_link_branding import ROOT, JAVA


def test_appearance_manifest():
    m = json.loads((ROOT / 'docs/changes/looks.json').read_text())
    files = {**m['added'], **{entry['path']: entry['sha256'] for entry in m['modified']}}
    for change in json.loads((ROOT / 'docs/changes/looks-input.json').read_text())['modified']:
        assert files[change['path']] == change['before_sha256']
        files[change['path']] = change['sha256']
    for name in ('motion', 'history', 'templates', 'sound'):
        for change in json.loads((ROOT / f'docs/changes/{name}.json').read_text())['modified']:
            if change['path'] in files:
                assert files[change['path']] == change['before_sha256']
                files[change['path']] = change['sha256']
    for path, digest in files.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    en, ru = [{node.attrib['name'] for node in ET.parse(JAVA.parent/'res'/lang/'regram_looks.xml').getroot() if node.text}
              for lang in ('values', 'values-ru')]
    assert en == ru and 'RegramLookUndo' in en
    screen = (JAVA / 'app/regram/settings/AppearanceProfilesActivity.java').read_text()
    assert 'Intent.EXTRA_TEXT, profile.encode()' in screen
    assert 'QuickTheme.endResolve(owner)' in screen
    assert 'text.setError(' not in screen and 'error.setVisibility(View.VISIBLE)' in screen
    assert 'new AppearanceProfilesActivity()' in (JAVA / 'app/regram/settings/ShortcutsActivity.java').read_text()
    assert 'new AppearanceProfilesActivity()' in (JAVA / 'app/regram/settings/QuickThemeActivity.java').read_text()


def test_appearance_round_trip_and_atomic_undo(tmp_path):
    profile = (JAVA / 'app/regram/appearance/AppearanceProfile.java').read_text()
    config = (JAVA / 'tw/nekomimi/nekogram/NekoConfig.java').read_text()
    fields = re.findall(r'public static ConfigItem (regram(?:Quick|Mono|AllLeft|Mention)\w*) = addConfig\("(\w+)", configType(Bool|Int), ([^;]+)\);', config)
    assert len(fields) == 35
    lines = [f'public static ConfigItem {name}=new ConfigItem("{key}", {0 if kind == "Bool" else 1}, {default});'
             for name,key,kind,default in fields]
    sources = {
        'app/regram/appearance/AppearanceProfile.java': profile,
        'tw/nekomimi/nekogram/config/ConfigItem.java': '''package tw.nekomimi.nekogram.config;
        public class ConfigItem {
            public static final int configTypeBool=0;
            public final int type;public final String key;Object value;
            public ConfigItem(String k,int t,Object v){key=k;type=t;value=v;}
            public void changed(Object x){value=x;}
            public boolean Bool(){return (Boolean)value;}public int Int(){return (Integer)value;}
        }''',
        'tw/nekomimi/nekogram/NekoConfig.java': '''package tw.nekomimi.nekogram;
            import tw.nekomimi.nekogram.config.ConfigItem;
            public class NekoConfig {
                public static final Object sync=new Object();
                static final Prefs p=new Prefs(); public static Prefs getPreferences(){return p;}
                public static class Prefs extends java.util.HashMap<String,Object> {
                    public int writes;
                    public String getString(String k,String d){return (String)getOrDefault(k,d);}
                    public Prefs edit(){return this;}
                    public void putString(String k,String v){put(k,v);}
                    public void putBoolean(String k,boolean v){put(k,v);}
                    public void putInt(String k,int v){put(k,v);}
                    public void apply(){writes++;}
                }
        '''+'\n'.join(lines)+'}',
        'Check.java': '''import app.regram.appearance.AppearanceProfile;
            import static app.regram.appearance.AppearanceProfile.Field.*;
            import static tw.nekomimi.nekogram.NekoConfig.*;
            public class Check {
                static final String prefix="regram-style:1:";
                static String swap(String s, AppearanceProfile.Field field, String value) {
                    String[] parts=s.substring(prefix.length()).split(",");parts[field.ordinal()]=value;
                    return prefix+String.join(",",parts);
                }
                public static void main(String[] args) {
                    var original=AppearanceProfile.capture();String code=original.encode();
                    assert code.startsWith(prefix) && code.length()<AppearanceProfile.LIMIT;
                    assert AppearanceProfile.parse(code).encode().equals(code);
                    assert AppearanceProfile.parse(code.replace(",",", \\n")).encode().equals(code);
                    assert AppearanceProfile.parse(swap(code,CONTRAST,"1 00"))==null;
                    assert !original.apply(false) && getPreferences().writes==0;
                    for (String bad : new String[]{null,"",code+",",code+".0",code.replace(":1:",":2:"),
                            code.substring(0,code.lastIndexOf(',')),swap(code,MONO,"2"),swap(code,SOURCE,"7"),
                            swap(code,IN_COLOR,"1"),swap(code,IN_COLOR,"-16777217"),swap(code,OUT_ALPHA,"81"),
                            swap(code,CONTRAST,"049"),swap(code,QUICK,"true"),swap(code,POSITION,"-1"),
                            swap(code,BOTS,"99999999999999"),swap(code,LEFT,"1;session=abc"),"x".repeat(513)}) {
                        assert AppearanceProfile.parse(bad)==null : bad;
                    }
                    assert getPreferences().writes==0 && AppearanceProfile.previous()==null;
                    var test=AppearanceProfile.parse(swap(swap(swap(code,QUICK,"1"),BRIGHTNESS,"-29"),OUT_COLOR,"-16777216"));
                    assert test.changesFrom(original)==3;
                    assert !regramQuickTheme.Bool() && regramQuickBrightness.Int()==0;
                    getPreferences().putString("not-a-style-key","unchanged");
                    assert test.apply(false) && getPreferences().writes==1;
                    assert regramQuickTheme.Bool() && regramQuickBrightness.Int()==-29;
                    assert regramQuickOutgoingColor.Int()==0xff000000;
                    assert AppearanceProfile.capture().encode().equals(test.encode());
                    assert AppearanceProfile.previous().encode().equals(code);
                    assert AppearanceProfile.previous().apply(true);
                    assert getPreferences().writes==2 && AppearanceProfile.previous()==null;
                    assert AppearanceProfile.capture().encode().equals(code);
                    assert getPreferences().get("not-a-style-key").equals("unchanged");
                }
            }'''
    }
    for path, source in sources.items():
        file = tmp_path / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(source)
    subprocess.run(['javac', *sources], cwd=tmp_path, check=True)
    subprocess.run(['java', '-ea', 'Check'], cwd=tmp_path, check=True)
