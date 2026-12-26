"""Exercise the Java controller and the actual Go MTProxy listener over loopback."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

import pytest

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'
GO = ROOT / 'TMessagesProj/tgwsproxy'
JAVA = MAIN / 'java/app/regram/proxy'


def test_tgws_import():
    manifest = json.loads((ROOT / 'docs/changes/tgwsproxy.json').read_text())
    assert manifest['version'] == '1.11.10'
    assert manifest['archive_sha256'] == '6f38dd4725d86aaffc4e89cc5f005ae4079a854e73e96fa3df9142528b502bc1'
    assert manifest['adapted'] == ['tg-ws-proxy.go']
    assert {item['path'] for item in manifest['modified']} == {
        'TMessagesProj/build.gradle', 'TMessagesProj/src/main/java/app/regram/settings/RegramFeaturesActivity.java',
        'TMessagesProj/src/main/java/org/telegram/tgnet/ConnectionsManager.java'}
    options = json.loads((ROOT / 'docs/changes/tgws-settings.json').read_text())
    assert manifest['embedded_tree_sha256'] == options['previous_tree_sha256']
    expected = manifest['added'].copy()
    for item in options['modified']:
        path = item['path']
        if path in expected:
            assert expected[path] == item['before_sha256']
        expected[path] = item['sha256']
    expected.update(options['added'])
    editor = json.loads((ROOT / 'docs/changes/tgws-editor.json').read_text())
    for item in editor['modified']:
        assert expected[item['path']] == item['before_sha256']
        expected[item['path']] = item['sha256']
    expected.update(editor['added'])
    optimized = json.loads((ROOT / 'docs/changes/tgws-optimized.json').read_text())
    assert optimized['previous_tree_sha256'] == options['embedded_tree_sha256']
    for item in optimized['modified']:
        assert expected[item['path']] == item['before_sha256']
        expected[item['path']] = item['sha256']
    latency = json.loads((ROOT / 'docs/changes/latency.json').read_text())
    for item in latency['modified']:
        if item['path'].endswith('/PluginControlActivity.java'):
            continue  # follows actions.json; verified by test_quick_actions
        assert expected[item['path']] == item['before_sha256']
        expected[item['path']] = item['sha256']
    expected.update(latency['added'])
    for path, digest in expected.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    files = sorted(p.relative_to(GO) for p in GO.rglob('*') if p.suffix == '.go' or p.name in ('go.mod', 'go.sum'))
    hashes = {str(p): hashlib.sha256((GO / p).read_bytes()).hexdigest() for p in files}
    def tree_digest():
        listing = ''.join(f'{digest}  {path}\n' for path, digest in hashes.items())
        return hashlib.sha256(listing.encode()).hexdigest()
    assert tree_digest() == optimized['embedded_tree_sha256']
    for path in optimized['new_go_files']:
        del hashes[path]
    for path, digest in optimized['before_go_sha256'].items():
        assert path in hashes and hashes[path] != digest
        hashes[path] = digest
    assert len(hashes) == manifest['native_files'] + len(options['new_go_files'])
    assert tree_digest() == options['embedded_tree_sha256']


def test_tgws_routes_and_locales():
    manager = (MAIN / 'java/org/telegram/tgnet/ConnectionsManager.java').read_text()
    assert manager.index('TgWsProxy.route(currentAccount, standardProxy)') < manager.index('native_init(currentAccount')
    assert 'TgWsProxy.route(-1, enabled && settings != null && settings.isValid())' in manager
    assert 'TgWsProxy.onNetworkChanged()' in manager
    hub = (MAIN / 'java/app/regram/settings/RegramFeaturesActivity.java').read_text()
    assert 'presentFragment(new TgWsSettingsActivity())' in hub
    proxies = (MAIN / 'java/org/telegram/ui/ProxyListActivity.java').read_text()
    assert 'useProxyRow = rowCount++;\n        bypassRow = rowCount++;' in proxies
    assert 'TgWsProxy.setEnabled(!TgWsProxy.enabled())' in proxies
    assert 'R.string.TgWsActivate' in proxies and 'new TgWsSettingsActivity()' in proxies
    assert 'position == bypassRow) {\n                return -12;' in proxies
    locales = [{n.get('name') for n in ET.parse(MAIN / 'res' / lang / 'regram_tgws.xml').getroot()}
               for lang in ('values', 'values-ru')]
    assert locales[0] == locales[1] and 'TgWsTitle' in locales[0]


def test_tgws_embedded_dependencies():
    if not shutil.which('go'):
        pytest.skip('Go needed to inspect Android dependencies')
    env = dict(os.environ, GOOS='android', GOARCH='arm64', CGO_ENABLED='1', GOWORK='off')
    deps = subprocess.check_output(['go', 'list', '-mod=readonly', '-deps', '.'], cwd=GO,
                                   env=env, text=True, timeout=60).splitlines()
    assert {'tg-ws-proxy/mtproxyfrontend', 'tg-ws-proxy/tgwsroute', 'crypto/tls'} <= set(deps)
    assert not any(d.startswith(('github.com/amnezia-vpn/', 'gvisor.dev/',
                                 'github.com/refraction-networking/utls')) for d in deps)


def test_tgws_jni_lifecycle(tmp_path):
    if sys.platform != 'linux' or not all(shutil.which(x) for x in ('go', 'gcc', 'javac', 'java')):
        pytest.skip('Linux, Go, gcc and JDK needed for host JNI integration')
    include = Path(shutil.which('javac')).resolve().parents[1] / 'include'
    env = dict(os.environ, CGO_ENABLED='1', CGO_CFLAGS=f'-I{include} -I{include}/linux', GOWORK='off')
    subprocess.run(['go', 'build', '-mod=readonly', '-tags', 'regram_jni', '-buildmode=c-shared',
                    '-o', str(tmp_path / 'libtgwsproxy.so'), '.'], cwd=GO, env=env, check=True, timeout=180)
    files = {
        'android/content/SharedPreferences.java': '''package android.content;
            import java.util.concurrent.ConcurrentHashMap;
            public class SharedPreferences extends ConcurrentHashMap<String,Object> {
              public SharedPreferences edit(){return this;}
              public SharedPreferences putBoolean(String k,boolean v){put(k,v);return this;}
              public void apply(){}
              public boolean getBoolean(String k,boolean v){return (boolean)getOrDefault(k,v);}
              public int getInt(String k,int v){return (int)getOrDefault(k,v);}
              public String getString(String k,String v){return (String)getOrDefault(k,v);}
            }''',
        'android/net/Network.java': '''package android.net; public record Network(int id) {}''',
        'android/net/ConnectivityManager.java': '''package android.net;
            public class ConnectivityManager {
              public static int link=1;
              public Network getActiveNetwork(){return link==0?null:new Network(link);}
            }''',
        'android/content/Context.java': '''package android.content;
            public class Context {public static final int MODE_PRIVATE=0;
              private final SharedPreferences p=new SharedPreferences();
              public <T> T getSystemService(Class<T> type){return type.cast(new android.net.ConnectivityManager());}
              public SharedPreferences getSharedPreferences(String name,int flags){return p;}}''',
        'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;
            public class ApplicationLoader {
              public static final android.content.Context applicationContext=new android.content.Context();
              public static boolean wifi=true; public static boolean isConnectedToWiFi(){return wifi;}}''',
        'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger;
            public class FileLog {public static void e(Throwable error){throw new AssertionError(error);}}''',
        'org/telegram/tgnet/ConnectionsManager.java': '''package org.telegram.tgnet;
            public class ConnectionsManager {
              public static volatile int port; public static String[] keys=new String[5];
              public static java.util.function.LongConsumer callback;
              public void checkProxy(String host,int p,String user,String pass,String key,java.util.function.LongConsumer cb){
                assert host.equals("127.0.0.1") && p==port && key.equals(keys[0]); callback=cb;
              }
              public static void native_setProxySettings(int a,String host,int p,String user,String pass,String key){
                assert host.isEmpty() || host.equals("127.0.0.1");
                assert user.isEmpty() && pass.isEmpty(); keys[a]=key; port=p;
              }
            }''',
        'app/regram/proxy/Check.java': r'''package app.regram.proxy;
            import java.net.*;
            import org.telegram.messenger.ApplicationLoader;
            import org.telegram.tgnet.ConnectionsManager;
            import static app.regram.proxy.TgWsProxy.*;
            public class Check {
              static void ready(String route) throws Exception {
                for(int i=0;i<500 && state()==State.STARTING;i++)Thread.sleep(10);
                assert state()==State.LISTENING : state();
                String status=status();
                assert status.contains("status=LISTENING_ROUTE_READY;") : status;
                assert !status.contains("secret_fingerprint=") && !status.contains("last_error=");
                assert status.contains("selected_backend="+route+";") : status;
                assert !status.contains("actual_backend="+route+";");
                assert status.contains("host=127.0.0.1;port="+ConnectionsManager.port+";");
                assert ConnectionsManager.keys[0].matches("dd[0-9a-f]{32}");
                assert ConnectionsManager.keys[0].equals(ConnectionsManager.keys[4]);
              }
              static void stopped() throws Exception {
                for(int i=0;i<500;i++){
                  if(TgWsNative.status().contains("status=STOPPED;"))return;
                  Thread.sleep(10);
                }
                throw new AssertionError("listener not stopped");
              }
              static void exercise() throws Exception {
                String policy=TgWsPolicy.build(0,false,false,"a.com|b.com|c.com,@worker_enabled=1");
                assert policy.contains("@route_order=cf_proxy_ws,");
                assert policy.contains("@cfproxy_no_tls=1") && !policy.contains("@worker_enabled=1");
                assert !policy.contains("@cf_cached_domains=") && policy.contains("@route_tcp_fallback=0");
                assert TgWsPolicy.domains("A.com\nb.com\nc.com\nA.com").equals("a.com|b.com|c.com");
                String fallback=TgWsPolicy.build(2,true,true,"");
                assert fallback.contains("@route_order=cf_proxy_ws|direct_ws|tcp_fallback,");
                assert fallback.contains("@cfproxy_no_tls=0");
                assert TgWsPolicy.dcAddresses(TgWsPolicy.DEFAULT_DC).equals(TgWsPolicy.DEFAULT_DC);
                for(String bad:new String[]{"2:127.0.0.1","1:11.0.0.256","3:1.2.3.4,@route_direct_ws=1","1:1.2.3.4\n1:2.3.4.5","7:1.2.3.4"})
                  assert TgWsPolicy.dcAddresses(bad).isEmpty():bad;
                assert TgWsPolicy.manualDomains("A.org\nb.org\na.org").equals("a.org|b.org");
                assert TgWsPolicy.manualDomains("one.net\nfoo.com,@worker_enabled=1").isEmpty();
                assert TgWsPolicy.hostname("x.workers.dev/path").isEmpty();
                assert !TgWsPolicy.validPort(65536) && !TgWsPolicy.validPort(1023) && TgWsPolicy.validPort(1443);
                assert TgWsPolicy.pool(99)==0 && TgWsPolicy.pool(8)==8;
                assert !route(0,false) && state()==State.OFF;
                assert !route(4,false) && ConnectionsManager.port==0;
                assert Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.getName().equals("tgws-local"));
                try(ServerSocket occupied=new ServerSocket(1443,1,InetAddress.getByName("127.0.0.1"))){
                  setEnabled(true);assert enabled();ready("cf_proxy_ws");
                  assert ConnectionsManager.port!=1443;
                  try(Socket socket=new Socket("127.0.0.1",ConnectionsManager.port)){
                    socket.setSoTimeout(2000);socket.getOutputStream().write(new byte[64]);
                    assert socket.getInputStream().read()==-1;
                  }
                }
                String secret=ConnectionsManager.keys[0];
                onNetworkChanged();assert secret.equals(ConnectionsManager.keys[0]);
                android.net.ConnectivityManager.link=2;onNetworkChanged();ready("cf_proxy_ws");
                assert !secret.equals(ConnectionsManager.keys[0]) : "WiFi handover ignored";
                secret=ConnectionsManager.keys[0];
                for(int i=0;i<5;i++)onNetworkChanged();
                assert secret.equals(ConnectionsManager.keys[0]) : "duplicate broadcast restarted proxy";
                preferences().put(MOBILE,1);ApplicationLoader.wifi=false;onNetworkChanged();
                ready("direct_ws");assert !secret.equals(ConnectionsManager.keys[0]);
                preferences().put(PROFILE,WIFI);refresh(false);ready("cf_proxy_ws");
                assert profile().equals(WIFI) && network().equals(MOBILE);
                secret=ConnectionsManager.keys[0];ApplicationLoader.wifi=true;onNetworkChanged();ready("cf_proxy_ws");
                assert !secret.equals(ConnectionsManager.keys[0]);
                preferences().put(PROFILE,MOBILE);refresh(false);ready("direct_ws");
                assert profile().equals(MOBILE) && network().equals(WIFI);
                preferences().remove(PROFILE);refresh(false);ready("cf_proxy_ws");
                ApplicationLoader.wifi=false;onNetworkChanged();ready("direct_ws");
                assert !route(-1,true) && state()==State.PAUSED;stopped();
                assert route(-1,false);ready("direct_ws");
                preferences().put(MOBILE,4);refresh(false);
                for(int i=0;i<500 && state()==State.STARTING;i++)Thread.sleep(10);
                assert state()==State.FAILED && ConnectionsManager.port==9;
                preferences().put(WORKER,"test.workers.dev");preferences().put(LEGACY,true);
                preferences().put(MANUAL,"one.net\ntwo.net");preferences().put(POOL,6);
                preferences().put(DC,"2:149.154.167.51");preferences().put(TCP,true);
                preferences().put("mobile_tcp",false);preferences().put(LOG,true);
                try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){preferences().put(PORT,s.getLocalPort());}
                refresh(false);ready("cf_worker_ws");assert ConnectionsManager.port==preferences().getInt(PORT,0);
                for(int m=0;m<TgWsPolicy.modeCount();m++){
                  preferences().put(MOBILE,m);
                  String cfg=TgWsPolicy.build(preferences(),MOBILE);
                  assert cfg.startsWith("2:149.154.167.51,@") && cfg.contains("@mtproto_pool=6");
                  assert !cfg.contains("|tcp_fallback") && cfg.contains("@route_order="+TgWsPolicy.order(m)+",");
                  assert cfg.contains("@worker_transport=legacy_websocket")==TgWsPolicy.usesWorker(m);
                  assert cfg.contains("@cf_manual_domains=one.net|two.net")==TgWsPolicy.order(m).contains("cf_proxy_ws");
                  refresh(false);ready(TgWsPolicy.order(m).split("\\|")[0]);
                }
                assert TgWsPolicy.build(preferences(),WIFI).contains("|tcp_fallback");
                check(new ConnectionsManager()); assert ping()==CHECKING;
                ConnectionsManager.callback.accept(42);assert ping()==42;
                long[] sample=latencyHistory();assert sample.length==1 && sample[0]==42;
                sample[0]=1;assert latencyHistory()[0]==42;
                check(new ConnectionsManager());ConnectionsManager.callback.accept(-1);
                assert latencyHistory()[1]==-1;
                clearLatencyHistory();assert latencyHistory().length==0 && ping()==NO_TEST;
                for(int i=0;i<40;i++){
                  check(new ConnectionsManager());ConnectionsManager.callback.accept(i);assert ping()==i;
                }
                assert latencyHistory().length==30 && latencyHistory()[0]==10 && latencyHistory()[29]==39;
                var field=Class.forName("app.regram.proxy.TgWsProxy$Worker").getDeclaredField("queue");
                field.setAccessible(true);
                var queue=(java.util.concurrent.ScheduledThreadPoolExecutor)field.get(null);
                assert queue.getQueue().size()<=1 : "completed probes accumulated timeout tasks";
                check(new ConnectionsManager());refresh(true);ready("cf_worker_ws");
                ConnectionsManager.callback.accept(3);assert ping()==NO_TEST && latencyHistory().length==0;
                String unsafe="actual_backend=cf_worker_ws;last_error=private.test;secret_fingerprint=PRIVATE;active=11;total=42";
                TgWsDiagnostics.sample(unsafe);
                String report=new TgWsDiagnostics(unsafe).report();
                assert report.contains("Worker active=11 total=42") && !report.contains("private.test") && !report.contains("PRIVATE");
                assert !report.contains("workers.dev") && !report.contains(ConnectionsManager.keys[0]);
                for(int i=0;i<105;i++)TgWsDiagnostics.event("test "+i);
                assert TgWsDiagnostics.log().lines().count()==100;
                preferences().put(LOG,false);updateLogging();assert TgWsDiagnostics.log().isEmpty();
                for(int i=0;i<10;i++)refresh(true);
                preferences().put(ENABLED,false);refresh(false);stopped();
                assert state()==State.OFF && ConnectionsManager.port==1080;
                assert queue.getQueue().isEmpty() : "scheduled work left after shutdown";
                assert ConnectionsManager.keys[0].isEmpty() && ConnectionsManager.keys[4].isEmpty();
              }
              public static void main(String[] args){try{exercise();System.exit(0);}
                catch(Throwable t){t.printStackTrace();System.exit(1);}}
            }''',
    }
    for name, source in files.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(source)
    sources = [JAVA / f'{name}.java' for name in ('TgWsNative', 'TgWsProxy', 'TgWsPolicy', 'TgWsDiagnostics')]
    subprocess.run(['javac', '-d', tmp_path, *sources, *tmp_path.rglob('*.java')], check=True)
    subprocess.run(['java', '-ea', f'-Djava.library.path={tmp_path}', '-cp', tmp_path,
                    'app.regram.proxy.Check'], check=True, timeout=25)
