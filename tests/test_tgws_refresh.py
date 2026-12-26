"""Exercise the actual settings pages with a strict, synchronous RecyclerView fake."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]


def test_tgws_adapter_casts_match_base_view_factory():
    # The Neko and Telegram HeaderCell classes share a name but are unrelated.
    # A bad cast interrupts layout at the first header, before the screen is usable.
    java = ROOT / 'TMessagesProj/src/main/java'
    base = (java / 'tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java').read_text()
    screen = (java / 'app/regram/settings/TgWsSettingsActivity.java').read_text()
    factory = base[base.index('public RecyclerView.ViewHolder onCreateViewHolder'):]
    binder = screen[screen.index('switch (row.type)'):]
    for kind, cell in [('HEADER', 'HeaderCell'), ('CHECK', 'TextCheckCell'), ('SETTINGS', 'TextSettingsCell'),
                       ('DETAIL_SETTINGS', 'TextDetailSettingsCell'), ('INFO_PRIVACY', 'TextInfoPrivacyCell')]:
        create = factory.split(f'case TYPE_{kind}:', 1)[1].split('break;', 1)[0]
        bind = binder.split(f'case TYPE_{kind}:', 1)[1].split('break;', 1)[0]
        assert f'new {cell}(' in create and f'({cell}) holder.itemView' in bind
        imported = next(line for line in base.splitlines() if line.startswith('import ') and line.endswith(f'.{cell};'))
        assert imported in screen.splitlines(), (kind, imported)


def test_layout_scroll_and_pending_callbacks(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    src = (ROOT / 'TMessagesProj/src/main/java/app/regram/settings/TgWsSettingsActivity.java').read_text()
    # Only replace the visual text/Android dialog rendering. Keep page definitions,
    # click dispatch, adapter guards, choice callbacks and the refresh task verbatim.
    page = src[src.index('    private enum Row'):src.index('    @Override protected String getActionBarTitle')]
    lifecycle = src[src.index('    private boolean listBusy'):src.index('    private static String routeName')]
    clicks = src[src.index('    private boolean available'):src.index('    private void toast')]
    choices = src[src.index('    private void change('):src.index('    private void edit(')]
    choices += src[src.index('    private boolean save('):src.index('    private final class ListAdapter')]
    edits = (ROOT / 'TMessagesProj/src/main/java/app/regram/proxy/TgWsEdits.java').read_text()
    edits = 'static ' + edits[edits.index('public final class TgWsEdits'):]
    assert 'if (id == 1) saveConfig();' in src
    full = src[src.index('        @Override public void notifyDataSetChanged()'):src.index('        @Override public boolean isEnabled')]
    ids = sorted(set(re.findall(r'R.string.(\w+)', page + clicks + choices)))
    harness = '''
import java.util.*;
class Screen {
    static final int TYPE_SETTINGS=1,TYPE_CHECK=2,TYPE_SHADOW=3,TYPE_DETAIL_SETTINGS=4,TYPE_HEADER=5,TYPE_INFO_PRIVACY=6;
    static class R {static class string {static int IDS;}}
    static class View {}
    static class TgWsLatencyDialog {static int opened; static void show(Screen s){opened++;}}
    static class TextCheckCell extends View {void setChecked(boolean value){}}
    static class RecyclerView {
        static final int SCROLL_STATE_IDLE=0;
        boolean attached=true, computing;
        int scroll;
        boolean isAttachedToWindow(){return attached;}
        boolean isComputingLayout(){return computing;}
        int getScrollState(){return scroll;}
    }
    static class AndroidUtilities {
        static final List<Runnable> tasks=new ArrayList<>();
        static void runOnUIThread(Runnable r){tasks.add(r);}
        static void runOnUIThread(Runnable r,long delay){tasks.add(r);}
        static void cancelRunOnUIThread(Runnable r){tasks.removeIf(task->task==r);}
        static void tick(){assert tasks.size()==1:tasks.size();tasks.remove(0).run();}
    }
    EDIT_MODEL
    static class SharedPreferences extends HashMap<String,Object> {
        int writes;
        class Editor {
            Map<String,Object> batch=new HashMap<>();
            Editor putInt(String k,int v){batch.put(k,v);return this;}
            Editor putBoolean(String k,boolean v){batch.put(k,v);return this;}
            Editor putString(String k,String v){batch.put(k,v);return this;}
            Editor remove(String k){batch.put(k,null);return this;}
            void apply(){writes++;batch.forEach((k,v)->{if(v==null)SharedPreferences.this.remove(k);else put(k,v);});}
        }
        boolean getBoolean(String k,boolean v){return (boolean)getOrDefault(k,v);}
        int getInt(String k,int v){return (int)getOrDefault(k,v);}
        String getString(String k,String v){return (String)getOrDefault(k,v);} Editor edit(){return new Editor();}
    }
    static class TgWsPolicy {
        static int mode(int n){return n;} static int modeCount(){return 10;} static boolean usesWorker(int n){return n>=4;}
        static String hostname(String s){return s;} static boolean validPort(int p){return p>=1024 && p<=65535;}
        static String dcAddresses(String s){return s;} static String manualDomains(String s){return s;}
    }
    static class TgWsProxy {
        static String ENABLED="on", TLS="tls", WIFI="wifi", MOBILE="mobile", POOL="pool", WORKER="worker", LEGACY="legacy", LOG="log", DOMAINS="domains";
        enum State {OFF, STARTING, LISTENING, FAILED}
        static State state=State.OFF;
        static int changes, CHECKING=-2;
        static State state(){return state;}
        static String PROFILE="profile", TCP="tcp", PORT="port";
        static SharedPreferences data=new SharedPreferences();
        static SharedPreferences preferences(){return data;}
        static void refresh(boolean restart){changes++;state=State.STARTING;}
        static void setEnabled(boolean v){refresh(false);} static String status(){return "";}
        static void updateLogging(){} static void check(Object c){} static int ping(){return 20;}
    }
    static class TgWsDiagnostics {
        TgWsDiagnostics(String s){} static String log(){return "";} String report(){return "";} static void clear(){}
    }
    static class TgWsDomains {
        enum Result {IDLE,BUSY,UPDATED}
        static Result result=Result.IDLE;
        static Result result(){return result;} static void update(){result=Result.BUSY;}
    }
    static class Intent {
        static int ACTION_SEND,EXTRA_TEXT; Intent(int i){} Intent setType(String s){return this;}
        Intent putExtra(int k,String s){return this;} static Intent createChooser(Intent i,String t){return i;}
    }
    static class ProxyListActivity {}
    interface Click {void choose(Object dialog,int which);}
    static class AlertsCreator {
        static Click createSingleChoiceDialog(Object a,String[] b,String c,int d,Click listener){return listener;}
    }
    Click listener;
    void showDialog(Click c){listener=c;}
    Screen getParentActivity(){return this;} Object getConnectionsManager(){return this;}
    void startActivity(Intent i){} String getString(int n){return "";}
    final RecyclerView listView=new RecyclerView();
    final List<Integer> changed=new ArrayList<>();
    class Adapter {
        void notifyItemChanged(int pos){
            if(!listView.attached || listView.computing || listView.scroll!=0) throw new IllegalStateException("busy");
            changed.add(pos);
        }
        public void notifyDataSetChanged(){notifyItemChanged(-1);}
    }
    Adapter listAdapter;
    int count;
    protected void updateRows(){count=0;}
    int addRow(String...keys){return count++;}
    boolean resumedOnce;
    public void onResume(){if(resumedOnce)listAdapter.notifyDataSetChanged();resumedOnce=true;}
    public void onPause(){} public void onFragmentDestroy(){}
    Object opened;
    boolean closed;
    void finishFragment(){closed=true;onPause();}
    void presentFragment(Object p){opened=p;listView.computing=true;onPause();}
    protected void onItemClick(View view,int position,float x,float y){}
}
class TgWsSettingsActivity extends Screen {
    PAGE_DEF
    LIFECYCLE
    CLICKS
    CHOICES
    void edit(Row row){} void showText(Row row,String s){} void toast(int id){}
    String routeName(int i){return "";}
    String valueOf(Row row){
        switch(row){
            case CURRENT: case STATUS: case RECONNECT: case STATS: return TgWsProxy.state.name();
            case WIFI: case MOBILE: return Integer.toString(TgWsProxy.changes);
            case REFRESH: return TgWsDomains.result.name();
            default: return "";
        }
    }
    class ListAdapter extends Adapter { FULL }
    int pos(Row row){int i=Arrays.asList(page.rows).indexOf(row); assert i>=0;return i;}
    void click(Row row){onItemClick(new TextCheckCell(),pos(row),0,0);}
    void start(){listAdapter=new ListAdapter();updateRows();onResume();AndroidUtilities.tick();changed.clear();}
    void run(){
        start();assert AndroidUtilities.tasks.isEmpty() : "polling while disabled";
        listView.computing=true;
        click(Row.ENABLE);click(Row.ENABLE);AndroidUtilities.tick();assert changed.isEmpty();
        listView.computing=false;listView.scroll=2;AndroidUtilities.tick();assert changed.isEmpty();
        listView.scroll=0;AndroidUtilities.tick();
        assert changed.equals(List.of(pos(Row.CURRENT),pos(Row.STATUS),pos(Row.RECONNECT))):changed;
        changed.clear();AndroidUtilities.tick();assert changed.isEmpty();
        click(Row.PROXIES);assert opened instanceof ProxyListActivity && AndroidUtilities.tasks.isEmpty();
        onResume();AndroidUtilities.tick();assert changed.isEmpty();
        listView.computing=false;listView.attached=false;AndroidUtilities.tick();assert changed.isEmpty();
        listView.attached=true;AndroidUtilities.tick();assert changed.equals(List.of(-1));
        changed.clear();TgWsProxy.state=TgWsProxy.State.LISTENING;listView.computing=true;
        AndroidUtilities.tick();assert changed.isEmpty();
        listView.computing=false;AndroidUtilities.tick();assert changed.size()==3;
        for(Row row:List.of(Row.CONNECTION,Row.ROUTES,Row.CF,Row.DIAG)){
            click(row);assert AndroidUtilities.tasks.isEmpty();
            TgWsSettingsActivity sub=(TgWsSettingsActivity)opened;
            assert sub.page.name().equals(row.name());sub.start();sub.listView.computing=true;
            switch(row){
                case CONNECTION: sub.click(Row.POOL);sub.listener.choose(null,2);break;
                case ROUTES: sub.click(Row.MOBILE_TCP);sub.click(Row.WIFI);sub.listener.choose(null,2);break;
                case CF: sub.click(Row.TLS);sub.click(Row.REFRESH);break;
                case DIAG: sub.click(Row.HISTORY);assert TgWsLatencyDialog.opened==1;sub.click(Row.LOG);break;
            }
            AndroidUtilities.tick();assert sub.changed.isEmpty();sub.listView.computing=false;AndroidUtilities.tick();
            if(row==Row.ROUTES)assert sub.changed.equals(List.of(sub.pos(Row.WIFI),sub.pos(Row.MOBILE)));
            if(row==Row.CF){TgWsDomains.result=TgWsDomains.Result.UPDATED;AndroidUtilities.tick();assert sub.changed.size()==2;}
            sub.onFragmentDestroy();int saved=TgWsProxy.data.writes;
            if(sub.listener!=null)sub.listener.choose(null,1);
            assert !sub.save(Row.PORT,"port","5555");
            assert TgWsProxy.data.writes==saved && AndroidUtilities.tasks.isEmpty();
            listView.computing=false;onResume();AndroidUtilities.tick();
        }
        SharedPreferences store=TgWsProxy.preferences();
        int before=store.writes, restarts=TgWsProxy.changes;
        click(Row.CURRENT);
        TgWsSettingsActivity editor=(TgWsSettingsActivity)opened;
        assert editor.page==Page.EDITOR;editor.start();
        editor.click(Row.PROFILE);editor.listener.choose(null,1);
        assert editor.profileIndex()==1 && !store.containsKey("profile");
        assert editor.save(Row.PORT,"port","5555");
        editor.click(Row.CANCEL);assert editor.closed && !store.containsKey("port");
        listView.computing=false;onResume();AndroidUtilities.tick();
        click(Row.CURRENT);editor=(TgWsSettingsActivity)opened;editor.start();
        assert editor.profileIndex()==0;
        editor.click(Row.PROFILE);editor.listener.choose(null,2);
        editor.click(Row.MOBILE);editor.listener.choose(null,4);
        editor.click(Row.WIFI_TCP);assert editor.checked(Row.WIFI_TCP);
        assert !editor.save(Row.PORT,"port","65536");
        assert editor.save(Row.PORT,"port","5556");
        editor.click(Row.STORE);assert !editor.closed && store.writes==before && TgWsProxy.changes==restarts;
        assert editor.save(Row.WORKER,"worker","example.workers.dev");
        store.put("domains","updated.while.editing");
        editor.click(Row.STORE);assert editor.closed && store.writes==before+1 && TgWsProxy.changes==restarts+1;
        assert store.get("profile").equals("mobile") && store.get("mobile").equals(4);
        assert store.get("port").equals(5556) && store.get("wifi_tcp").equals(true);
        assert store.get("worker").equals("example.workers.dev") && store.get("domains").equals("updated.while.editing");
        onFragmentDestroy();assert AndroidUtilities.tasks.isEmpty();
    }
    public static void main(String[] args){new TgWsSettingsActivity().run();}
}
'''.replace('EDIT_MODEL', edits).replace('PAGE_DEF', page).replace('LIFECYCLE', lifecycle).replace('CLICKS', clicks).replace('CHOICES', choices).replace('FULL', full).replace('IDS', ','.join(ids))
    source = tmp_path / 'Check.java'
    source.write_text(harness)
    subprocess.run(['javac', source], check=True, timeout=20)
    subprocess.run(['java', '-ea', '-cp', tmp_path, 'TgWsSettingsActivity'], check=True, timeout=15)
