"""Exercise the actual outgoing plugin snapshot and incoming document copy without sending."""
import hashlib
import json
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'TMessagesProj/src/main'
JAVA = MAIN / 'java'
PAGE = JAVA / 'app/regram/plugins/ui/PluginsActivity.java'


def method(source, signature):
    start = source.index(signature)
    return source[start:source.index('\n    }', start) + 6]


def test_plugin_share_permissions_and_storage():
    change = json.loads((ROOT / 'docs/changes/plugin-share.json').read_text())
    assert [f['path'] for f in change['modified']] == [str(PAGE.relative_to(ROOT))]
    assert hashlib.sha256(PAGE.read_bytes()).hexdigest() == change['modified'][0]['sha256']
    page = PAGE.read_text()
    assert 'PluginsActivity.this.sharePlugin(plugin);' in page
    share = method(page, 'private void sharePlugin(Plugin plugin)')
    assert share.index('globalQueue.postRunnable') < share.index('preparePluginShare(') < share.index('runOnUIThread') < share.index('Intent.createChooser(')
    assert 'preparingShare = false' in share and 'createErrorBulletin' in share
    prepare = method(page, 'private static Intent preparePluginShare(')
    assert 'context.getExternalCacheDir()' in prepare and 'context.getCacheDir()' not in prepare
    assert 'FLAG_GRANT_WRITE_URI_PERMISSION' not in prepare
    assert ET.parse(MAIN / 'res/xml/provider_paths.xml').find('external-path') is not None
    assert 'AndroidUtilities.isInternalUri(fdint)' in method((JAVA / 'org/telegram/messenger/MediaController.java').read_text(), 'public static String copyFileToCache(Uri uri, String ext, long sizeLimit)')


def test_plugin_share_round_trip(tmp_path):
    prepare = method(PAGE.read_text(), 'private static Intent preparePluginShare(')
    controller = (JAVA / 'app/regram/plugins/PluginsController.java').read_text()
    copy = method((JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(), 'public static boolean copyFile(File sourceFile, File destFile)')
    stub = '''import java.io.*;
import java.nio.file.*;
import java.util.*;
public class ShareTest {
    static File installed = new File("plugins"), external = new File("external");
    static class Context {
        String getPackageName(){return "test";}
        File getExternalCacheDir(){return external;}
    }
    static class Uri {
        final File copy; final String name;
        Uri(File file,String name){this.copy=file;this.name=name;}
    }
    static class FileProvider {
        static Uri getUriForFile(Context c, String authority, File file, String displayName) throws IOException {
            assert authority.equals("test.provider");
            assert file.getCanonicalFile().toPath().startsWith(external.getCanonicalFile().toPath());
            return new Uri(file,displayName);
        }
    }
    static class ClipData {static Uri newRawUri(String label,Uri uri){assert label.equals(uri.name);return uri;}}
    static class Intent {
        static final int ACTION_SEND=1, EXTRA_STREAM=2, FLAG_GRANT_READ_URI_PERMISSION=4;
        Uri clip,stream; int flags;
        Intent(int action){assert action==ACTION_SEND;}
        Intent setType(String mime){assert mime.equals("application/octet-stream");return this;}
        void putExtra(int key,Uri uri){assert key==EXTRA_STREAM;stream=uri;}
        void setClipData(Uri u){clip=u;}
        void addFlags(int f){flags|=f;}
    }
    static class PluginsConstants {
        static final String PLUGIN_EXT=".plugin", PLUGIN_EXT_PY=".py", PLUGIN_EXT_ELYX=".elyx", PLUGIN_EXT_EAF=".eaf";
    }
    static class FileLog {static void e(Throwable e){throw new AssertionError(e);}}
    static class MessageObject {}
    static class PluginsController {
        static PluginsController getInstance(){return new PluginsController();}
        File getPluginsDir(){return installed;}
    ''' + method(controller, 'private static boolean hasPluginExtension(') + method(controller, 'public static boolean isPlugin(File file, MessageObject message)') + '''
    }
    static class AndroidUtilities {
    ''' + copy + '\n    }\n' + prepare.replace('androidx.core.content.FileProvider', 'FileProvider') + '''
    static void reject(File source, String id)throws Exception {
        try {preparePluginShare(new Context(),id,source.toString()); throw new AssertionError();}
        catch(IOException expected) {}
    }
    public static void main(String[] args)throws Exception {
        assert installed.mkdir();
        for (String ext : List.of(".py", ".plugin", ".elyx", ".eaf")) {
            File file = new File(installed,"source"+ext);
            byte[] binary=new byte[1048579];new Random(7).nextBytes(binary);
            Files.write(file.toPath(),binary);
            Intent first=preparePluginShare(new Context(),"test_id",file.toString());
            assert first.clip==first.stream && first.flags==4;
            assert first.stream.name.equals("test_id"+(ext.equals(".py")?".plugin":ext));
            Files.writeString(file.toPath(),"updated");
            Intent second=preparePluginShare(new Context(),"test_id",file.toString());
            assert !second.stream.copy.equals(first.stream.copy);
            assert Arrays.equals(binary,Files.readAllBytes(first.stream.copy.toPath()));
            assert Files.readString(second.stream.copy.toPath()).equals("updated");
            assert first.stream.copy.setLastModified(1);
            preparePluginShare(new Context(),"test_id",file.toString());
            assert !first.stream.copy.exists() && second.stream.copy.isFile();
            reject(file,"../bad");
        }
        File outside=new File("outside.py"); Files.writeString(outside.toPath(),"unrelated");
        reject(outside,"valid");
        Path link=Files.createSymbolicLink(installed.toPath().resolve("link.py"),outside.getAbsoluteFile().toPath());
        reject(link.toFile(),"valid");
        File empty = new File(installed,"empty.plugin");assert empty.createNewFile();reject(empty,"valid");
        File bad = new File(installed,"bad.json");Files.writeString(bad.toPath(),"not a plugin");reject(bad,"valid");
        external=null;reject(new File(installed,"source.py"),"valid");
    }
}'''
    src = tmp_path / 'ShareTest.java'
    src.write_text(stub)
    subprocess.run(['javac', src], cwd=tmp_path, check=True)
    subprocess.run(['java', '-ea', 'ShareTest'], cwd=tmp_path, check=True)
