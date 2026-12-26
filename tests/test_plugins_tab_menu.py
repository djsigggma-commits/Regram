import hashlib
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'
UI = MAIN / 'java/app/regram/plugins/ui'


def test_plugins_tab_menu_manifest_and_ui():
    change = json.loads((ROOT / 'docs/changes/plugins-tab-menu.json').read_text())
    features = [m for patch in ('features-links', 'plugin-share', 'actions', 'history')
                for m in json.loads((ROOT / f'docs/changes/{patch}.json').read_text())['modified']]
    for path, digest in {**change['added'], **{m['path']: m['sha256'] for m in change['modified']}}.items():
        for follow in features:
            if follow['path'] == path:
                assert follow['before_sha256'] == digest
                digest = follow['sha256']
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    tabs = (MAIN / 'java/org/telegram/ui/MainTabsActivity.java').read_text()
    assert tabs.count('v -> processLongClick(v, tabIndex)') == 2
    assert 'return openPluginsMenu(button);' in tabs
    assert 'PluginsTabMenu.canOpen(id)' in tabs and 'PluginSettingsActivity.newInstance(id)' in tabs
    assert 'PluginIcons.apply(icon, plugin, currentAccount' in tabs
    assert 'menu.getItemsCount() == 0' in tabs and 'new PluginsTabSettingsActivity()' in tabs
    screen = (UI / 'PluginsTabSettingsActivity.java').read_text()
    assert 'PluginsTabMenu.entries(true)' in screen and 'PluginsTabMenu.entries(false)' in tabs
    assert 'item.object = key;' in screen and 'PluginsTabMenu.setShown(key, shown)' in screen
    assert 'new PluginsTabSettingsActivity()' in (UI / 'PluginsActivity.java').read_text()
    for lang in ['values', 'values-ru']:
        strings = ET.parse(MAIN / 'res' / lang / 'regram_plugins_tab.xml').getroot()
        for name in ['Menu', 'Catalog', 'ShowCatalog', 'Hint', 'Items', 'Empty', 'Unavailable']:
            assert strings.findtext(f"string[@name='RegramPluginsTab{name}']")


def test_plugins_tab_menu_visibility_and_revalidation(tmp_path):
    # Compile the actual policy with a fake plugin registry and an in-memory preference store.
    tabs = (MAIN / 'java/org/telegram/ui/MainTabsActivity.java').read_text()
    menu_code = tabs[tabs.index('    private void dismissPluginsMenu()'):tabs.index('    private boolean processLongClick(')]
    stubs = {
        'android.content.SharedPreferences': '''
            import java.util.*;
            public class SharedPreferences {
                final Map<String, Boolean> prefs = new HashMap<>();
                public boolean getBoolean(String k, boolean d) { return prefs.getOrDefault(k, d); }
                public Editor edit() { return new Editor(); }
                public class Editor {
                    public void putBoolean(String k, boolean v) { prefs.put(k, v); }
                    public void remove(String k) { prefs.remove(k); }
                    public void apply() {}
                }
            }''',
        'org.telegram.messenger.MessagesController': '''
            import android.content.SharedPreferences;
            public class MessagesController {
                static final SharedPreferences p = new SharedPreferences();
                public static SharedPreferences getGlobalMainSettings() { return p; }
            }''',
        'org.telegram.messenger.LocaleController': '''
            public class LocaleController {
                public static LocaleController getInstance() { return new LocaleController(); }
                public java.util.Locale getCurrentLocale() { return java.util.Locale.ENGLISH; }
            }''',
        'app.regram.plugins.Plugin': '''
            public class Plugin {
                public String id, name, icon;
                public boolean loaded = true, hasSettings = true, enabled = true;
                public Plugin(String id, String name) {this.id = id; this.name = name;}
                public String getDisplayName() {return name;}
                public boolean isEnabled() {return enabled;}
            }''',
        'app.regram.plugins.PluginsController': '''
            import java.util.*;
            public class PluginsController {
                static final PluginsController instance = new PluginsController();
                public static PluginsController getInstance() {return instance;}
                public boolean enabled = true, safe, ready = true;
                public boolean isEngineEnabled() {return enabled;}
                public boolean isSafeMode() {return safe;}
                public boolean isPluginEngineAvailable() {return ready;}
                public final List<Plugin> plugins = new ArrayList<>();
                public List<Plugin> getPluginsSnapshot() {return new ArrayList<>(plugins);}
                public Plugin getPlugin(String id) {return plugins.stream().filter(p -> id.equals(p.id)).findFirst().orElse(null);}
            }''',
        'app.regram.plugins.ui.PluginControlActivity': '''
            public class PluginControlActivity {
                static void addShortcut(MenuHost host, MenuHost.ItemOptions options){options.actions.add(()->host.opened="controls");}
            }''',
        'app.regram.plugins.ui.MenuHost': '''
            import java.util.*;
            import app.regram.plugins.Plugin;
            public class MenuHost {
                static class View {
                    static final int INVISIBLE = 4;
                    boolean isAttachedToWindow() {return true;}
                    View getRootView() {return this;}
                    int getHeight() {return 1200;}
                    Object getContext() {return this;}
                    void setVisibility(int v) {}
                    Object getLayoutParams() {return null;}
                }
                static class FrameLayout { static class LayoutParams {int width,height; LayoutParams(LayoutParams p) {}} }
                static class BackupImageView { BackupImageView(Object ctx) {} }
                static class PluginIcons { static boolean apply(BackupImageView v, Plugin p, int a, String f, Runnable r){return false;} }
                static class ActionBarMenuSubItem { View getImageView(){return null;} void addView(Object v,Object p){} }
                static class MainTabsHelper { static boolean isPluginsTabHidden(){return false;} }
                static class Gravity { static final int CENTER_HORIZONTAL=1; }
                static class R {
                    static class drawable { static int settings_business, msg_plugins; }
                    static class string { static String RegramPluginsTabCatalog="Catalog", RegramPluginsTabUnavailable="gone"; }
                }
                static class PluginSettingsActivity { static String newInstance(String id){return id;} }
                static class PluginsTabSettingsActivity {}
                static class BulletinFactory {
                    static MenuHost of(MenuHost h) {return h;}
                }
                static class ItemOptions {
                    List<Runnable> actions = new ArrayList<>();
                    Runnable onDismiss;
                    static ItemOptions makeOptions(MenuHost host, View anchor){return new ItemOptions();}
                    void add(int icon, String name, Runnable callback){actions.add(callback);}
                    int getItemsCount(){return actions.size();}
                    ActionBarMenuSubItem getLast(){return null;}
                    void setOnDismiss(Runnable r){onDismiss=r;}
                    void setGravity(int v){} void setMaxHeight(int v){} void show(){}
                    void dismiss(){onDismiss.run();}
                }
                final int currentAccount=2, INDEX_PLUGINS=6;
                ItemOptions pluginsMenu;
                Object opened;
                Object getParentActivity(){return this;}
                String getString(String text){return text;}
                int dp(int px){return px;}
                void onMainTabClick(int index){opened=index;}
                boolean presentFragment(Object screen){opened=screen;return true;}
                MenuHost createErrorBulletin(String s){opened=s;return this;}
                void show(){} void setupPopupMenuStyle(ItemOptions m){}
            ''' + menu_code + '''
                void test(Plugin a, Plugin b, Plugin z) {
                    assert openPluginsMenu(new View()) && pluginsMenu.actions.size()==5;
                    pluginsMenu.actions.get(4).run(); assert opened.equals("controls");
                    pluginsMenu.actions.get(0).run(); assert opened.equals(INDEX_PLUGINS);
                    pluginsMenu.actions.get(2).run(); assert opened.equals(b.id);
                    b.enabled=false;
                    pluginsMenu.actions.get(2).run(); assert opened.equals("gone");
                    b.enabled=true;
                    for (Plugin p : new Plugin[]{null,a,b,z}) PluginsTabMenu.setShown(PluginsTabMenu.key(p),false);
                    assert openPluginsMenu(new View()) && opened instanceof PluginsTabSettingsActivity;
                    for (Plugin p : new Plugin[]{null,a,b,z}) PluginsTabMenu.setShown(PluginsTabMenu.key(p),true);
                }
            }''',
        'app.regram.plugins.ui.Harness': '''
            import java.util.*;
            import app.regram.plugins.*;
            import static app.regram.plugins.ui.PluginsTabMenu.*;
            public class Harness {
                public static void main(String[] args) {
                    var c = PluginsController.getInstance();
                    var a = new Plugin("A", "Alpha"); var b = new Plugin("B", "Alpha");
                    var z = new Plugin("Catalog", "Zulu"); var off = new Plugin("off", "Off");
                    var failed = new Plugin("failed", "Failed"); var no = new Plugin("no", "None");
                    off.enabled = false; failed.loaded = false; no.hasSettings = false;
                    c.plugins.addAll(List.of(z, b, off, failed, no, a));
                    assert entries(false).equals(List.of(a,b,z)) && showCatalog();
                    new MenuHost().test(a,b,z);
                    setShown(key(null), false); setShown(key(b), false);
                    assert !showCatalog() && entries(false).equals(List.of(a,z));
                    assert entries(true).equals(List.of(a,b,z)) && b.enabled && !canOpen(b.id);
                    c.plugins.remove(a); assert !canOpen(a.id);
                    z.loaded = false; assert !canOpen(z.id) && entries(false).isEmpty();
                    b.name = "Renamed"; assert !canOpen(b.id);
                    setShown(key(b), true); assert canOpen(b.id) && !showCatalog();
                    c.safe = true; assert entries(true).isEmpty() && !canOpen(b.id);
                    c.safe = false; c.ready = false; assert entries(true).isEmpty();
                    c.ready = true; c.enabled = false; assert !canOpen(b.id);
                    c.enabled = true; setShown(key(null), true); assert showCatalog() && canOpen(b.id);
                }
            }''',
    }
    for name, body in stubs.items():
        package, cls = name.rsplit('.', 1)
        (tmp_path / f'{cls}.java').write_text(f'package {package};\n{body}')
    subprocess.run(['javac', '-d', tmp_path, UI / 'PluginsTabMenu.java', *tmp_path.glob('*.java')], check=True)
    subprocess.run(['java', '-ea', '-cp', tmp_path, 'app.regram.plugins.ui.Harness'], check=True)
