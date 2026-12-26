"""Run actual presentation and monitor update logic with no Android or plugin runtime."""
from test_quick_actions import APP, execute, method


def test_latency_summary_distinguishes_errors_and_zero(tmp_path):
    dialog = (APP / 'settings/TgWsLatencyDialog.java').read_text()
    execute(tmp_path, '''
        static class R { static class string {
            static final String TgWsHistoryOff="off", TgWsHistoryHint="empty", TgWsMs="ms",
                TgWsLatest="latest", TgWsMean="avg", TgWsMisses="failed";
        } }
        static String getString(String value){return value;}
    ''' + method(dialog, 'private static String describe(') + '''
        public static void main(String[] args) {
            assert describe(new long[]{1}, false).equals("off");
            assert describe(new long[0], true).equals("empty");
            assert describe(new long[]{0,-1,50},true).equals("latest: 50 ms\\navg: 25 ms\\nfailed: 1 / 3");
            assert describe(new long[]{-1},true).equals("latest: —\\navg: —\\nfailed: 1 / 1");
        }
    ''')
    assert 'TgWsProxy.check(' not in method(dialog, 'public void run()')
    assert 'removeCallbacks(this)' in method(dialog, 'protected void onDetachedFromWindow()')


def test_monitor_only_rebinds_changed_rows_when_idle(tmp_path):
    ui = (APP / 'plugins/ui/PluginControlActivity.java').read_text()
    execute(tmp_path, '''
        static class R { static class string {static int TgWsMs;} }
        static String getString(int n){return "ms";}
        static class Plugin {String id; boolean loaded=true; Plugin(String id){this.id=id;}}
        static class Row {
            Object object2,object;long longValue; String value;
            void setValue(String value){this.value=value;}
        }
        static class ListView {
            ListView adapter=this; int changed=-1; boolean computing;
            Row[] rows={new Row(),new Row(),new Row()};
            Row getItem(int i){return rows[i];} int getItemCount(){return rows.length;}
            void notifyItemChanged(int i){assert !computing && changed==-1; changed=i;}
            boolean isComputingLayout(){return computing;} int getScrollState(){return 0;}
        }
        static class PluginsController {
            static PluginsController current=new PluginsController();
            static PluginsController getInstance(){return current;}
            Plugin a=new Plugin("a"),b=new Plugin("b");long last;
            PluginsController getWatchdog(){return this;}
            Plugin getPlugin(String id){return id.equals("a")?a:b;}
            long lastUiMillis(String id,boolean peak){return id.equals("a") ? (peak ? 20 : last) : 0;}
        }
        static class AndroidUtilities {
            static int posted;
            static void runOnUIThread(Runnable task,int delay){posted++;}
        }
        boolean visible=true,monitor=true,rebuilt;
        Runnable sample=this::updateTimings;
        ListView listView=new ListView();
        boolean available(PluginsController controller){return true;}
        void refresh(){rebuilt=true;}
    ''' + method(ui, 'private static void setTiming(').replace('UItem row','Row row')
        + method(ui, 'private void updateTimings()').replace('UItem row','Row row') + '''
        public static void main(String[] args){
            Checks ui=new Checks(); ListView list=ui.listView; var controller=PluginsController.current;
            list.rows[1].object2=controller.a;list.rows[2].object2=controller.b;
            setTiming(list.rows[1],0,20);setTiming(list.rows[2],0,0);
            ui.updateTimings(); assert list.changed==-1 && !ui.rebuilt;
            controller.last=13;list.computing=true;ui.updateTimings();assert list.changed==-1;
            list.computing=false;ui.updateTimings();assert list.changed==1 && list.rows[1].value.equals("13 / 20 ms");
            list.changed=-1;ui.updateTimings();assert list.changed==-1;
            controller.a.loaded=false;ui.updateTimings();assert ui.rebuilt;
            int posted=AndroidUtilities.posted;ui.visible=false;ui.updateTimings();assert posted==AndroidUtilities.posted;
        }
    ''')
