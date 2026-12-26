"""Run the actual external upload + account.saveMusic chain on a JVM, without a live account."""
from pathlib import Path
import shutil
import subprocess
import xml.etree.ElementTree as ET

import pytest
from test_player_profile_menu import method

ROOT = Path(__file__).resolve().parents[1]
PLAYER = ROOT / 'TMessagesProj/src/main/java/app/regram/player'


def test_real_external_profile_upload_lifecycle(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK unavailable')
    sources = {
        'android/content/SharedPreferences.java': '''package android.content;
public interface SharedPreferences {String getString(String k,String d);Editor edit();
 interface Editor {Editor putString(String k,String v);Editor remove(String k);void apply();}}
''',
        'android/content/Context.java': '''package android.content;import java.io.*;import java.util.*;
public class Context {public static int MODE_PRIVATE;public static File root;Map<String,Store> stores=new HashMap<>();
 public File getCacheDir(){return root;}
 public SharedPreferences getSharedPreferences(String n,int m){return stores.computeIfAbsent(n,k->new Store());}
 static class Store implements SharedPreferences,SharedPreferences.Editor {Map<String,String> values=new HashMap<>();
 public String getString(String k,String d){return values.getOrDefault(k,d);}public Editor edit(){return this;}
 public Editor putString(String k,String v){values.put(k,v);return this;}public Editor remove(String k){values.remove(k);return this;}public void apply(){}}}
''',
        'android/util/Base64.java': '''package android.util;public class Base64 {public static int NO_WRAP;
 public static String encodeToString(byte[] b,int f){return java.util.Base64.getEncoder().encodeToString(b);}
 public static byte[] decode(String b,int f){return java.util.Base64.getDecoder().decode(b);}}
''',
        'android/util/LruCache.java': '''package android.util;public class LruCache<K,V> extends java.util.HashMap<K,V>{
 public LruCache(int size){}public void evictAll(){clear();}}
''',
        'org/telegram/tgnet/TLObject.java': '''package org.telegram.tgnet;public class TLObject {public static int FLAG_21=1<<21;}''',
        'org/telegram/tgnet/SerializedData.java': '''package org.telegram.tgnet;import java.nio.*;
public class SerializedData {public long id;public SerializedData(){}public SerializedData(byte[] data){id=ByteBuffer.wrap(data).getLong();}
 public int readInt32(boolean b){return 1;}public byte[] toByteArray(){return ByteBuffer.allocate(8).putLong(id).array();}public void cleanup(){}}
''',
        'org/telegram/tgnet/TLRPC.java': '''package org.telegram.tgnet;import java.util.*;public class TLRPC {
 public static class TL_error {public int code;public String text;}
 public static class Document extends TLObject {public long id,access_hash,size;public int dc_id;public byte[] file_reference;
 public String mime_type="audio/mp4";public ArrayList<DocumentAttribute> attributes=new ArrayList<>();static Map<Long,Document> serialized=new HashMap<>();
 public void serializeToStream(SerializedData d){d.id=id;serialized.put(id,this);}public static Document TLdeserialize(SerializedData d,int i,boolean b){return serialized.get(d.id);}}
 public static class TL_document extends Document {}
 public static class DocumentAttribute {public int flags;public String title,performer,file_name;public double duration;public boolean voice;}
 public static class TL_documentAttributeAudio extends DocumentAttribute {}public static class TL_documentAttributeFilename extends DocumentAttribute {}
 public static class InputFile {}public static class InputMedia {public InputFile file;public String mime_type;public ArrayList<DocumentAttribute> attributes=new ArrayList<>();}
 public static class TL_inputMediaUploadedDocument extends InputMedia {}
 public static class TL_inputPeerSelf {}public static class TL_messages_uploadMedia extends TLObject {public TL_inputPeerSelf peer;public InputMedia media;}
 public static class TL_messageMediaDocument extends TLObject {public Document document;}
 public static class TL_inputDocument {public long id,access_hash;public byte[] file_reference;}
 public static class TL_account_saveMusic extends TLObject {public boolean unsave;public TL_inputDocument id;}
 public static class TL_boolTrue extends TLObject {}public static class TL_boolFalse extends TLObject {}
 public static class UserFull {public int flags2;public Document saved_music;}
}
''',
        'org/telegram/tgnet/ConnectionsManager.java': '''package org.telegram.tgnet;public class ConnectionsManager {
 public static int FileTypeAudio=3,RequestFlagFailOnServerErrors=1;static ConnectionsManager[] instances={new ConnectionsManager(),new ConnectionsManager()};
 public static ConnectionsManager getInstance(int a){return instances[a];}public interface Delegate {void run(TLObject r,TLRPC.TL_error e);}
 public TLObject last;public Delegate callback;public int count,cancels;public boolean failSend;
 public int sendRequest(TLObject r,Delegate d,int flags){if(failSend)throw new IllegalStateException("transport unavailable");last=r;callback=d;return ++count;}
 public void cancelRequest(int id,boolean b){cancels++;}public void reply(TLObject r,TLRPC.TL_error e){Delegate d=callback;callback=null;d.run(r,e);}}
''',
        'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;public class ApplicationLoader {
 public static android.content.Context applicationContext=new android.content.Context();}
''',
        'org/telegram/messenger/AndroidUtilities.java': '''package org.telegram.messenger;import java.io.*;import java.util.*;
public class AndroidUtilities {public static List<Runnable> timers=new ArrayList<>();
 public static void runOnUIThread(Runnable r){r.run();}public static void runOnUIThread(Runnable r,long delay){timers.add(r);}
 public static void cancelRunOnUIThread(Runnable r){timers.remove(r);}public static void expire(){for(Runnable r:new ArrayList<>(timers)){timers.remove(r);r.run();}}
 public static boolean copyFile(File a,File b)throws IOException{java.nio.file.Files.copy(a.toPath(),b.toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);return true;}}
''',
        'org/telegram/messenger/Utilities.java': '''package org.telegram.messenger;public class Utilities {
 public static Queue globalQueue=new Queue();public static class Queue {public void postRunnable(Runnable r){r.run();}}}
''',
        'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger;public class FileLog {public static void e(Throwable t){}}
''',
        'org/telegram/messenger/UserConfig.java': '''package org.telegram.messenger;public class UserConfig {
 static UserConfig[] instances={new UserConfig(101),new UserConfig(202)};public long owner;UserConfig(long o){owner=o;}
 public static UserConfig getInstance(int a){return instances[a];}public long getClientUserId(){return owner;}}
''',
        'org/telegram/messenger/MessageObject.java': '''package org.telegram.messenger;import org.telegram.tgnet.*;
public class MessageObject {public int currentAccount;public boolean external=true,protectedTrack;public TLRPC.Document document=new TLRPC.TL_document();
 public static class Raw {public String attachPath;}public Raw messageOwner=new Raw();
 public MessageObject(int account,long id,String path){currentAccount=account;document.id=id;messageOwner.attachPath=path;}
 public TLRPC.Document getDocument(){return document;}public int getId(){return -1;}
 public String getMusicTitle(){return "Title / with path";}public String getMusicAuthor(){return "Artist";}public int getDuration(){return 123;}}
''',
        'org/telegram/messenger/FileLoader.java': '''package org.telegram.messenger;public class FileLoader {
 static FileLoader[] instances={new FileLoader(),new FileLoader()};public static FileLoader getInstance(int a){return instances[a];}
 public String path;public int uploads,cancels;public void uploadFile(String p,boolean encrypted,boolean small,int type){
 assert !encrypted;path=p;uploads++;}public void cancelFileUpload(String p,boolean encrypted){cancels++;}}
''',
        'org/telegram/messenger/NotificationCenter.java': '''package org.telegram.messenger;import java.util.*;
public class NotificationCenter {public static int fileUploaded=1,fileUploadFailed=2,profileMusicUpdated=3,appDidLogout=4;
 static NotificationCenter[] instances={new NotificationCenter(0),new NotificationCenter(1)};int account;public int updates;
 public interface NotificationCenterDelegate {void didReceivedNotification(int id,int account,Object...args);}
 Map<Integer,Set<NotificationCenterDelegate>> listeners=new HashMap<>();NotificationCenter(int a){account=a;}
 public static NotificationCenter getInstance(int a){return instances[a];}
 public void addObserver(NotificationCenterDelegate d,int id){listeners.computeIfAbsent(id,k->new HashSet<>()).add(d);}
 public void removeObserver(NotificationCenterDelegate d,int id){listeners.getOrDefault(id,new HashSet<>()).remove(d);}
 public void postNotificationName(int id,Object...args){updates++;emit(id,args);}public void emit(int id,Object...args){
 for(NotificationCenterDelegate d:new ArrayList<>(listeners.getOrDefault(id,new HashSet<>())))d.didReceivedNotification(id,account,args);}
 public int observers(){return listeners.values().stream().mapToInt(Set::size).sum();}}
''',
        'org/telegram/messenger/FileRefController.java': '''package org.telegram.messenger;public class FileRefController {
 public static boolean isFileRefError(String s){return "FILE_REFERENCE_EXPIRED".equals(s);}}
''',
        'org/telegram/messenger/MessagesController.java': '''package org.telegram.messenger;import org.telegram.tgnet.*;import java.util.*;
public class MessagesController {static MessagesController[] instances={new MessagesController(),new MessagesController()};
 public static MessagesController getInstance(int a){return instances[a];}public static class SavedMusicIds {public Set<Long> ids=new HashSet<>();
 public void update(long id,boolean save){if(save)ids.add(id);else ids.remove(id);}}
 SavedMusicIds ids=new SavedMusicIds();TLRPC.UserFull full=new TLRPC.UserFull();public SavedMusicIds getSavedMusicIds(){return ids;}
 public TLRPC.UserFull getUserFull(long id){return full;}}
''',
        'org/telegram/messenger/MessagesStorage.java': '''package org.telegram.messenger;import org.telegram.tgnet.*;
public class MessagesStorage {public static int writes;public static MessagesStorage getInstance(int a){return new MessagesStorage();}
 public void updateUserInfo(TLRPC.UserFull u,boolean b){writes++;}}
''',
        'app/regram/music/MusicOnline.java': '''package app.regram.music;import org.telegram.messenger.*;import java.util.function.*;
public class MusicOnline {public static boolean fail;public static int downloads;
 public static boolean isExternal(MessageObject m){return m.external;}
 public static void fetchForProfile(MessageObject m,Consumer<Boolean> cb){downloads++;cb.accept(!fail);}}
''',
    }
    original = (PLAYER / 'PlayerActions.java').read_text()
    methods = '\n'.join(method(original, signature) for signature in (
        'public static boolean isProfileSavePending(', 'public static boolean isSavedToProfile(',
        'public static void saveToProfile(', 'private static void saveToProfile('))
    sources['app/regram/player/Actions.java'] = '''package app.regram.player;
import java.util.*;import org.telegram.messenger.*;import org.telegram.tgnet.*;
public class Actions {
 private static final HashSet<String> pendingProfileSaves=new HashSet<>();
 public interface ResultCallback {void onResult(TLRPC.TL_error error);}
 static boolean noForwards(MessageObject m){return m.protectedTrack;}
 interface Fresh {void run(MessageObject m);}static void refetch(MessageObject m,Fresh c){c.run(m);}
''' + methods + '\n}'
    sources['app/regram/player/UploadTest.java'] = r'''package app.regram.player;
import java.io.*;import java.nio.file.*;import org.telegram.messenger.*;import org.telegram.tgnet.*;import app.regram.music.*;
public class UploadTest {
 static int callbacks;static TLRPC.TL_error failure;
 static void done(TLRPC.TL_error e){callbacks++;failure=e;}
 static MessageObject message(long id,int account,String path){return new MessageObject(account,id,path);}
 static TLRPC.TL_error error(String text){return ProfileMusicUpload.error(text);}
 static void uploaded(int account){FileLoader loader=FileLoader.getInstance(account);
 NotificationCenter.getInstance(account).emit(NotificationCenter.fileUploaded,new String(loader.path),new TLRPC.InputFile());}
 static void registered(int account,long id){TLRPC.TL_messageMediaDocument media=new TLRPC.TL_messageMediaDocument();
 media.document=new TLRPC.TL_document();media.document.id=id;media.document.access_hash=999;media.document.file_reference=new byte[]{1,2};
 ConnectionsManager.getInstance(account).reply(media,null);}
 public static void main(String[] args)throws Exception {
 android.content.Context.root=new File(args[0]);File source=new File(args[0],"playing.m4a");Files.write(source.toPath(),new byte[]{1,2,3,4});
 String originalPath=source.getAbsolutePath();MessageObject track=message(-10,0,originalPath);
 FileLoader files=FileLoader.getInstance(0);ConnectionsManager network=ConnectionsManager.getInstance(0);NotificationCenter events=NotificationCenter.getInstance(0);
 Actions.saveToProfile(track,true,UploadTest::done);assert Actions.isProfileSavePending(track);
 assert files.uploads==1 && network.last==null && callbacks==0 && !Actions.isSavedToProfile(track);
 String uploadPath=files.path;assert !originalPath.equals(uploadPath) && new File(uploadPath).isFile();
 Actions.saveToProfile(track,true,UploadTest::done);assert files.uploads==1;
 events.emit(NotificationCenter.fileUploaded,"unrelated",new TLRPC.InputFile());assert network.last==null;
 uploaded(0);assert events.observers()==1; // keep the logout observer until uploadMedia completes
 assert network.last instanceof TLRPC.TL_messages_uploadMedia;
 TLRPC.TL_messages_uploadMedia request=(TLRPC.TL_messages_uploadMedia)network.last;
 assert request.peer instanceof TLRPC.TL_inputPeerSelf;
 assert request.media.mime_type.equals("audio/mp4") && request.media.attributes.size()==2;
 TLRPC.DocumentAttribute audio=request.media.attributes.get(0);assert audio.title.equals("Title / with path") && audio.performer.equals("Artist") && audio.duration==123 && !audio.voice;
 assert !request.media.attributes.get(1).file_name.contains("/");
 registered(0,500);assert network.last instanceof TLRPC.TL_account_saveMusic;
 TLRPC.TL_account_saveMusic save=(TLRPC.TL_account_saveMusic)network.last;
 assert save.id.id==500 && save.id.access_hash==999 && save.id.file_reference.length==2 && !save.unsave;
 assert !Actions.isSavedToProfile(track) && callbacks==0 : "Success must wait for account.saveMusic";
 network.reply(new TLRPC.TL_boolTrue(),null);
 assert callbacks==1 && failure==null && Actions.isSavedToProfile(track) && !Actions.isProfileSavePending(track);
 assert !new File(uploadPath).exists() && source.isFile() && track.getDocument().id==-10 && track.messageOwner.attachPath.equals(originalPath);
 assert MessagesController.getInstance(0).getUserFull(101).saved_music.id==500 && events.updates==1;
 // Simulate process cache eviction: stable external identity must still resolve through persisted metadata.
 java.lang.reflect.Field cache=ProfileMusicUpload.class.getDeclaredField("documents");cache.setAccessible(true);
 ((android.util.LruCache<?,?>)cache.get(null)).evictAll();assert ProfileMusicUpload.getDocument(track).id==500;
 Actions.saveToProfile(track,false,UploadTest::done);save=(TLRPC.TL_account_saveMusic)network.last;
 assert save.unsave && save.id.id==500 && files.uploads==1;
 network.reply(new TLRPC.TL_boolTrue(),null);assert !Actions.isSavedToProfile(track);
 // Reuse an uploaded document; on an expired reference reupload ONCE, never send a negative id.
 Actions.saveToProfile(track,true,UploadTest::done);assert files.uploads==1;
 network.reply(null,error("FILE_REFERENCE_EXPIRED"));assert files.uploads==2 && Actions.isProfileSavePending(track);
 uploaded(0);registered(0,501);assert ((TLRPC.TL_account_saveMusic)network.last).id.id==501;
 network.reply(null,error("FILE_REFERENCE_EXPIRED"));assert files.uploads==2 && failure.text.equals("FILE_REFERENCE_EXPIRED") && !Actions.isProfileSavePending(track);
 // Download and FileLoader failures release pending state and let the user retry.
 MessageObject download=message(-11,0,originalPath);MusicOnline.fail=true;Actions.saveToProfile(download,true,UploadTest::done);
 assert failure.text.equals("REGRAM_MUSIC_DOWNLOAD_FAILED") && !Actions.isProfileSavePending(download);MusicOnline.fail=false;
 Actions.saveToProfile(download,true,UploadTest::done);uploadPath=files.path;
 events.emit(NotificationCenter.fileUploadFailed,new String(uploadPath));
 assert failure.text.equals("REGRAM_MUSIC_UPLOAD_FAILED") && !Actions.isProfileSavePending(download);
 assert !new File(uploadPath).exists() && events.observers()==0;
 Actions.saveToProfile(download,true,UploadTest::done);uploadPath=files.path;
 AndroidUtilities.expire();assert failure.text.equals("REGRAM_MUSIC_TIMEOUT") && !Actions.isProfileSavePending(download);
 assert events.observers()==0 && !new File(uploadPath).exists();int completed=callbacks;
 events.emit(NotificationCenter.fileUploaded,new String(uploadPath),new TLRPC.InputFile());assert callbacks==completed;
 // An explicit logout also cancels immediately, without waiting for the watchdog.
 MessageObject logout=message(-13,0,originalPath);Actions.saveToProfile(logout,true,UploadTest::done);
 events.emit(NotificationCenter.appDidLogout);assert failure.text.equals("REGRAM_MUSIC_ACCOUNT_CHANGED");
 assert !Actions.isProfileSavePending(logout) && events.observers()==0 && AndroidUtilities.timers.isEmpty();
 // Identical external IDs in two accounts must not suppress or mix their uploads.
 MessageObject a=message(-12,0,originalPath),b=message(-12,1,originalPath);
 Actions.saveToProfile(a,true,UploadTest::done);Actions.saveToProfile(b,true,UploadTest::done);
 assert Actions.isProfileSavePending(a) && Actions.isProfileSavePending(b);
 uploaded(1);registered(1,600);ConnectionsManager.getInstance(1).reply(new TLRPC.TL_boolTrue(),null);
 assert Actions.isSavedToProfile(b) && !Actions.isSavedToProfile(a) && Actions.isProfileSavePending(a);
 // Logout / slot reuse during an upload may not write into the replacement account.
 UserConfig.getInstance(0).owner=303;uploaded(0);
 assert failure.text.equals("REGRAM_MUSIC_ACCOUNT_CHANGED") && !Actions.isProfileSavePending(a);
 assert ProfileMusicUpload.getDocument(a)==null;UserConfig.getInstance(0).owner=101;
 // A BoolFalse is an error, not a successful profile save.
 Actions.saveToProfile(track,true,UploadTest::done);network.reply(new TLRPC.TL_boolFalse(),null);
 assert failure.text.equals("REGRAM_MUSIC_SAVE_FAILED") && !Actions.isSavedToProfile(track);
 // Account-save timeout releases the pending key; late responses cannot report success.
 Actions.saveToProfile(track,true,UploadTest::done);AndroidUtilities.expire();completed=callbacks;
 network.reply(new TLRPC.TL_boolTrue(),null);assert callbacks==completed && !Actions.isSavedToProfile(track);
 assert AndroidUtilities.timers.isEmpty() && events.observers()==0;
 // Synchronous transport failures must not strand the button in a pending state.
 network.failSend=true;Actions.saveToProfile(track,true,UploadTest::done);network.failSend=false;
 assert failure.text.equals("REGRAM_MUSIC_SAVE_FAILED") && !Actions.isProfileSavePending(track);
 assert AndroidUtilities.timers.isEmpty();
 // A response for the old owner cannot mutate an account slot after logout.
 Actions.saveToProfile(track,true,UploadTest::done);UserConfig.getInstance(0).owner=303;
 network.reply(new TLRPC.TL_boolTrue(),null);assert failure.text.equals("REGRAM_MUSIC_ACCOUNT_CHANGED");
 UserConfig.getInstance(0).owner=101;assert !Actions.isSavedToProfile(track) && !Actions.isProfileSavePending(track);
 // Removing profile music also refreshes an expired uploaded reference once.
 Actions.saveToProfile(track,false,UploadTest::done);network.reply(null,error("FILE_REFERENCE_EXPIRED"));
 uploaded(0);registered(0,501);assert ((TLRPC.TL_account_saveMusic)network.last).unsave;
 network.reply(new TLRPC.TL_boolTrue(),null);assert failure==null && !Actions.isSavedToProfile(track);
 assert AndroidUtilities.timers.isEmpty() && events.observers()==0;
 }
}'''
    sources['app/regram/player/ProfileMusicUpload.java'] = (PLAYER / 'ProfileMusicUpload.java').read_text()
    files = []
    for name, body in sources.items():
        path = tmp_path / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(body)
        files.append(str(path))
    subprocess.run(['javac', '-d', str(tmp_path), *files], check=True, capture_output=True, text=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'app.regram.player.UploadTest', str(tmp_path)],
                   check=True, capture_output=True, text=True, timeout=30)


def test_profile_upload_messages_are_localized():
    resources = [ET.parse(ROOT / f'TMessagesProj/src/main/res/{folder}/regram_profile_music.xml').getroot()
                 for folder in ('values', 'values-ru')]
    assert {node.attrib['name'] for node in resources[0]} == {node.attrib['name'] for node in resources[1]}
    assert len(resources[0]) == 5
