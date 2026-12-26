"""Execute the real player menu/profile handlers with lightweight JVM UI doubles."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

ROOT = Path(__file__).resolve().parents[1]
PLAYER = ROOT / "TMessagesProj/src/main/java/app/regram/player/PlayerSheet.java"


def method(text, signature):
    start = text.index(signature)
    opening = text.index("{", start)
    depth = 1
    end = opening + 1
    while depth:
        depth += (text[end] == "{") - (text[end] == "}")
        end += 1
    return text[start:end]


def test_profile_menu_saves_to_telegram_not_library_likes(tmp_path):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK unavailable")
    text = PLAYER.read_text()
    methods = "\n".join(method(text, signature) for signature in (
        "private void showMenu(View anchor)",
        "private void toggleProfile()",
        "private void setSavedToProfile(MessageObject mo, boolean save)",
    ))
    resources = "static class R {" + "".join(
        "static class " + kind + " {" + "".join(
            f"static final int {name}={i};" for i, name in enumerate(
                sorted(set(re.findall(r"R\." + kind + r"\.(\w+)", methods))), 1)
        ) + "}" for kind in ("string", "drawable", "raw")
    ) + "}"
    harness = r"""
import java.util.*;
public class ProfileMenuTest {
    static class MusicSoundDialog {
        static int opens;
        static void show(Object activity, Theme.ResourcesProvider provider) { assert activity != null; opens++; }
    }
    static class SleepTimer {
        static String label(int account){return "Sleep timer";} static void show(Object activity,int account){}
    }
    static class MessageObject {
        boolean saved, pending, protectedTrack, external, document=true;
        int currentAccount;
        Object getDocument(){return document ? this : null;}
        int getId(){return 42;}
    }
    static class View {}
    static class Theme {static class ResourcesProvider {}}
    static class Colors {Theme.ResourcesProvider provider(Object p){return null;}}
    static class ItemOptions {
        static ItemOptions lastRoot;
        Map<String,Runnable> entries=new HashMap<>();
        static ItemOptions makeOptions(Object c,Object p,Object a,boolean b){return lastRoot=new ItemOptions();}
        ItemOptions makeSwipeback(){return new ItemOptions();}
        void add(int icon,String label,Runnable action){entries.put(label,action);}
        void addIf(boolean enabled,int icon,String label,Runnable action){if(enabled)add(icon,label,action);}
        void addGap(){} void addText(String s,int a,int b){} void dismiss(){}
        void openSwipeback(ItemOptions o){} void closeSwipeback(){} void show(){} void setGravity(int i){}
        ItemOptions getLast(){return this;} void setRightIcon(int i){}
    }
    static class TLRPC {static class TL_error {String text="SERVER_ERROR";}}
    static class PlayerActions {
        static int saves; static MessageObject target; static boolean requestedSave;
        interface Callback {void run(TLRPC.TL_error error);}
        static Callback callback;
        static boolean noForwards(MessageObject m){return m.protectedTrack;}
        static boolean isSavedToProfile(MessageObject m){return m.saved;}
        static boolean isProfileSavePending(MessageObject m){return m.pending;}
        static void saveToProfile(MessageObject m,boolean save,Callback cb){
            saves++;target=m;requestedSave=save;m.pending=true;callback=cb;
        }
        static void complete(TLRPC.TL_error error){target.pending=false;if(error==null)target.saved=requestedSave;callback.run(error);}
        static void forwardTo(Object a,MessageObject m,long id){} static void forward(Object a,MessageObject m){}
        static void saveToMusic(Object a,MessageObject m,Object r,Object p){}
        static void share(Object a,MessageObject m){} static void showInChat(Object a,MessageObject m){}
    }
    static class MediaController {
        static MediaController instance=new MediaController();boolean library;
        MessagesController.SavedMusicList currentSavedMusicList;
        static MediaController getInstance(){return instance;}
        boolean isMusicLibraryPlaylist(){return library;} void cleanup(){}
    }
    static class MusicLibrary {
        static MusicLibrary instance=new MusicLibrary();int likes;
        static MusicLibrary getInstance(int a){return instance;}
        MessageObject resolve(MessageObject m){return m;} void toggleLike(MessageObject m){likes++;}
    }
    static class MessagesController {static class SavedMusicList {
        long dialogId;List<MessageObject> list=new ArrayList<>();void remove(MessageObject m){list.remove(m);}
    }}
    static class UserConfig {static UserConfig getInstance(int a){return new UserConfig();}long getClientUserId(){return 1;}}
    static class NotificationCenter {
        static int musicListLoaded;static NotificationCenter getInstance(int a){return new NotificationCenter();}
        void postNotificationName(int id,Object o){}
    }
    static class BulletinFactory {
        static int errors,success,progress;
        static BulletinFactory of(Object r,Object p){return new BulletinFactory();}
        void showForError(Object e){errors++;}
        BulletinFactory createSimpleBulletin(int icon,String s){
            if(s.equals(getString(R.string.RegramMusicProfileUploading)))progress++;else success++;
            return this;
        }
        BulletinFactory createErrorBulletin(String s){errors++;return this;}void show(){}
    }
    static class PlayerStyle {static boolean showActions(){return true;}}
    static class Gravity {static int LEFT,RIGHT;}
    static class LocaleController {static boolean isRTL;}
    static class Button {int changes;void setActive(boolean b,boolean a){changes++;}void setRadius(int i,boolean a){}}
    static class Icon {void setFillStroke(boolean b){}}
    Object activity=new Object(),container,resourcesProvider,root;
    Colors colors=new Colors();MessageObject current=new MessageObject();
    Button likeButton=new Button();Icon heartIcon=new Icon();boolean lyricsMode;
    static int dp(int n){return n;} static String getString(int n){return Integer.toString(n);}
    void updateLike(boolean b){} void dismissImmediately(){} void addPlaybackOptions(ItemOptions o,Runnable r){}
    void setLyricsMode(boolean a,boolean b){} void showLyricsSources(){} void openQueue(){} void cycleSpeed(){} void openEditor(){} void openClassic(){}
    // METHODS
    ItemOptions menu(){showMenu(new View());return ItemOptions.lastRoot;}
    public static void main(String[] args){
        ProfileMenuTest p=new ProfileMenuTest();
        String add=getString(R.string.AudioAddToProfile);
        MediaController.instance.library=true;
        ItemOptions menu=p.menu();
        menu.entries.get(getString(R.string.RegramMusicSound)).run();
        assert MusicSoundDialog.opens==1 && PlayerActions.saves==0 && MusicLibrary.instance.likes==0;
        assert menu.entries.containsKey(add) : "Add to Profile must be in the top-level menu";
        menu.entries.get(add).run();
        assert PlayerActions.saves==1 && PlayerActions.requestedSave;
        assert MusicLibrary.instance.likes==0 : "Profile action must not toggle library likes";
        assert p.likeButton.changes==0 : "Library heart must remain independent";
        menu.entries.get(add).run();
        assert PlayerActions.saves==1 : "Pending saves must not be duplicated";
        PlayerActions.complete(null);
        assert BulletinFactory.success==1 && !p.menu().entries.containsKey(add);
        p.toggleProfile();assert MusicLibrary.instance.likes==1 && PlayerActions.saves==1;

        p.current=new MessageObject();p.current.protectedTrack=true;
        assert !p.menu().entries.containsKey(add);
        p.setSavedToProfile(p.current,true);assert PlayerActions.saves==1;
        p.current.protectedTrack=false;p.current.external=true;
        assert p.menu().entries.containsKey(add) : "YouTube/SoundCloud tracks need the profile action too";
        p.current.external=false;p.current.document=false;
        assert !p.menu().entries.containsKey(add);
        p.setSavedToProfile(p.current,true);assert PlayerActions.saves==1;

        // The action belongs to the track for which the menu was opened.
        p.current=new MessageObject();MessageObject opened=p.current;menu=p.menu();
        p.current=new MessageObject();menu.entries.get(add).run();
        assert PlayerActions.target==opened && PlayerActions.saves==2;
        PlayerActions.complete(new TLRPC.TL_error());assert BulletinFactory.errors==1 && !opened.saved;

        // Outside the library the original heart still saves/removes profile music.
        MediaController.instance.library=false;
        p.toggleProfile();assert PlayerActions.saves==3 && PlayerActions.requestedSave;
        assert p.likeButton.changes==1;PlayerActions.complete(null);
        p.toggleProfile();assert PlayerActions.saves==4 && !PlayerActions.requestedSave;
        PlayerActions.complete(null);assert !p.current.saved;

        // The exact external-track menu shown in the screen recording must work.
        MediaController.instance.library=true;
        p.current=new MessageObject();p.current.external=true;
        p.menu().entries.get(add).run();
        assert PlayerActions.saves==5 && PlayerActions.requestedSave;
        assert BulletinFactory.progress==1 && MusicLibrary.instance.likes==1;
        PlayerActions.complete(null);
        String remove=getString(R.string.ProfilePlaylistRemoveFromProfile);
        assert p.menu().entries.containsKey(remove) && !p.menu().entries.containsKey(add);
        p.menu().entries.get(remove).run();
        assert PlayerActions.saves==6 && !PlayerActions.requestedSave;
        PlayerActions.complete(null);assert !p.current.saved;
        assert p.menu().entries.containsKey(add);
        TLRPC.TL_error localError=new TLRPC.TL_error();localError.text="REGRAM_MUSIC_DOWNLOAD_FAILED";
        p.menu().entries.get(add).run();PlayerActions.complete(localError);
        assert BulletinFactory.errors==2 && !p.current.saved;
    }
}
"""
    harness = harness.replace("// METHODS", resources + "\n" + methods)
    # The fully qualified external-track predicate needs its actual package shape.
    # A nested type mirrors that lookup without importing the Android implementation.
    harness = harness.replace("public class ProfileMenuTest {", """public class ProfileMenuTest {
    static class app {static class regram {static class music {static class MusicOnline {
        static boolean isExternal(MessageObject m){return m.external;}
    }}}}
""")
    path = tmp_path / "ProfileMenuTest.java"
    path.write_text(harness)
    subprocess.run(["javac", "-d", str(tmp_path), str(path)], check=True, capture_output=True, text=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "ProfileMenuTest"], check=True, capture_output=True, text=True)
