"""Real artwork worker code with host doubles: retries, cache hits and callback isolation."""
from pathlib import Path

from test_native_visual_settings import compile_run

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'


def test_artwork_workers_release_pending_callbacks_and_retry_expired_or_failed_work(tmp_path):
    sources = {
        f'app/regram/player/{name}.java': (JAVA / f'app/regram/player/{name}.java').read_text()
        for name in ('AudioFileCover', 'PlayerArtwork')
    }
    sources.update({
        'android/os/SystemClock.java': '''package android.os;public class SystemClock {
            public static long now=1000;public static long elapsedRealtime(){return now;}}''',
        'android/text/TextUtils.java': '''package android.text;public class TextUtils {
            public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}''',
        'android/util/LruCache.java': '''package android.util;import java.util.*;
            public class LruCache<K,V> {final int max;final LinkedHashMap<K,V> map=new LinkedHashMap<>(16,.75f,true);
            public LruCache(int max){this.max=max;}public V get(K k){return map.get(k);}
            protected int sizeOf(K k,V v){return 1;} public void evictAll(){map.clear();}
            public V remove(K k){return map.remove(k);}public void put(K k,V v){map.put(k,v);
            if(map.size()>max)map.remove(map.keySet().iterator().next());}}''',
        'android/graphics/Bitmap.java': '''package android.graphics;public class Bitmap {
            public boolean isRecycled(){return false;} public int getAllocationByteCount(){return 128;}}''',
        'org/telegram/tgnet/TLRPC.java': '''package org.telegram.tgnet;public class TLRPC {
            public static class Document {public long id=42;}}''',
        'org/telegram/messenger/MessageObject.java': '''package org.telegram.messenger;public class MessageObject {
            public static class Owner {public String attachPath;}public Owner messageOwner=new Owner();
            public int currentAccount;public String title="song";public org.telegram.tgnet.TLRPC.Document getDocument(){return new org.telegram.tgnet.TLRPC.Document();}
            public boolean isVoice(){return false;}public boolean isRoundVideo(){return false;}
            public String getMusicAuthor(boolean fallback){return "artist";}
            public String getMusicTitle(boolean fallback){return title;}public double getDuration(){return 42;}}''',
        'org/telegram/messenger/FileLog.java': '''package org.telegram.messenger;public class FileLog {
            public static int errors;public static void e(Throwable e){errors++;}}''',
        'org/telegram/messenger/DispatchQueue.java': '''package org.telegram.messenger;import java.util.*;
            public class DispatchQueue {static ArrayDeque<Runnable> jobs=new ArrayDeque<>();
            public DispatchQueue(String name){}public void postRunnable(Runnable r){jobs.add(r);}
            public static int count(){return jobs.size();}public static void drain(){while(!jobs.isEmpty())jobs.remove().run();}}''',
        'org/telegram/messenger/AndroidUtilities.java': '''package org.telegram.messenger;import java.util.*;
            public class AndroidUtilities {static ArrayDeque<Runnable> ui=new ArrayDeque<>();
            public static void runOnUIThread(Runnable r){ui.add(r);}public static void drain(){while(!ui.isEmpty())ui.remove().run();}}''',
        'org/telegram/messenger/ApplicationLoader.java': '''package org.telegram.messenger;import java.io.*;
            public class ApplicationLoader {public static class Context {public File dir;
            public File getCacheDir(){return dir;}}public static Context applicationContext=new Context();}''',
        'org/telegram/messenger/Utilities.java': '''package org.telegram.messenger;public class Utilities {
            public static String MD5(String s){return Integer.toHexString(s.hashCode());}}''',
        'org/telegram/messenger/FileLoader.java': '''package org.telegram.messenger;import java.io.*;
            public class FileLoader {public static FileLoader getInstance(int a){return new FileLoader();}
            public File getPathToAttach(Object d){return null;}}''',
        'org/telegram/messenger/audioinfo/AudioInfo.java': '''package org.telegram.messenger.audioinfo;
            import java.io.*;import android.graphics.Bitmap;public class AudioInfo {
            public static boolean fail;public static int calls;public static Bitmap cover=new Bitmap();
            public static AudioInfo getAudioInfo(File f){calls++;if(fail)throw new IllegalStateException();return new AudioInfo();}
            public Bitmap getSmallCover(){return cover;}}''',
        'app/regram/player/OnlineLyrics.java': '''package app.regram.player;public class OnlineLyrics {
            public static int calls;public static String url;public static boolean fail;
            static class Query {String title;Query(String artist,String title,Object album,int duration){this.title=title;}
            boolean valid(){return true;}String key(){return title;}}
            static String findArtwork(Query q){calls++;if(fail)throw new IllegalStateException();return url;}}''',
        'app/regram/player/ArtworkTest.java': '''package app.regram.player;
            import java.io.*;import org.telegram.messenger.*;import org.telegram.messenger.audioinfo.AudioInfo;
            import android.os.SystemClock;import android.graphics.Bitmap;
            public class ArtworkTest {
             static int delivered;
             static void flush(){DispatchQueue.drain();AndroidUtilities.drain();}
             public static void main(String[] args)throws Exception {
              File root=java.nio.file.Files.createTempDirectory("artwork-test").toFile();
              ApplicationLoader.applicationContext.dir=root;
              MessageObject song=new MessageObject();
              PlayerArtwork.fetch(song,url->{throw new AssertionError("Missing URL");});flush();
              assert OnlineLyrics.calls==1;
              for(int i=0;i<10000;i++)PlayerArtwork.fetch(song,url->delivered++);
              assert DispatchQueue.count()==0 && delivered==0;
              SystemClock.now+=3L*24*60*60*1000+1;
              File[] misses=new File(root,"player_artwork").listFiles();
              for(File miss:misses)if(miss.getName().endsWith(".none"))assert miss.setLastModified(1);
              OnlineLyrics.url="https://example.test/cover.jpg";
              PlayerArtwork.fetch(song,url->{throw new IllegalStateException("bad subscriber");});
              PlayerArtwork.fetch(song,url->{assert url.equals(OnlineLyrics.url);delivered++;});
              assert DispatchQueue.count()==1;flush();assert OnlineLyrics.calls==2 && delivered==1;
              PlayerArtwork.fetch(song,url->delivered++);assert delivered==2 && DispatchQueue.count()==0;
              assert PlayerArtwork.cached(song).equals(OnlineLyrics.url);
              MessageObject retry=new MessageObject();retry.title="retry";OnlineLyrics.fail=true;
              PlayerArtwork.fetch(retry,url->delivered++);flush();assert delivered==2;
              OnlineLyrics.fail=false;PlayerArtwork.fetch(retry,url->delivered++);flush();assert delivered==3;
              File audio=new File(root,"track.mp3");try(FileOutputStream out=new FileOutputStream(audio)){out.write(1);}
              song.messageOwner.attachPath=audio.getAbsolutePath();AudioInfo.fail=true;
              AudioFileCover.loadSmallCover(song,b->delivered++);flush();assert delivered==3;
              AudioInfo.fail=false;
              AudioFileCover.loadSmallCover(song,b->{throw new IllegalStateException("bad cover subscriber");});
              AudioFileCover.loadSmallCover(song,b->{assert b==AudioInfo.cover;delivered++;});
              assert DispatchQueue.count()==1;flush();assert delivered==4 && AudioInfo.calls==2;
              AudioFileCover.loadSmallCover(song,b->delivered++);assert delivered==5 && AudioInfo.calls==2;
              assert FileLog.errors==4; // network failure, metadata failure and two broken subscribers
              for(File file:new File(root,"player_artwork").listFiles())file.delete();
              new File(root,"player_artwork").delete();audio.delete();root.delete();
             }
            }''',
    })
    compile_run(tmp_path, sources, 'app.regram.player.ArtworkTest')
