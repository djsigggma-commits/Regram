"""Exercise the reply and rich-text palette decisions with contrasting theme keys."""
from pathlib import Path
import shutil
import subprocess

import pytest

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/org/telegram'


def test_allleft_rich_and_reply_colors(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    rich = (JAVA / 'messenger/RichMessageLayout.java').read_text()
    line = (JAVA / 'ui/Components/ReplyMessageLine.java').read_text()
    widget = (JAVA / 'ui/Components/RichWidgetBlock.java').read_text()
    assert 'laidOutAsOutgoing = isOut();' in rich and 'laidOutAsOutgoing != isOut()' in rich
    assert 'messageObject == null || isOut() || messageObject.shouldDrawWithoutBackground()' in rich
    assert 'root.isOut() ? Theme.key_chat_messageLinkOut : Theme.key_chat_messageLinkIn' in rich
    assert 'object.isOutOwner()' not in widget and 'timeCorner(width, root.isOut())' in widget
    assert line.count('.isOutOwner()') == 2  # encrypted chat sender lookups, not color selection
    assert line.count('.isOutOwner() ? UserConfig.getInstance(') == 2
    methods = rich[rich.index('    public boolean isOut()'):rich.index('    public static final int COMPACT_MEDIA_RADIUS')]
    methods += rich[rich.index('        public int getTextColor()'):rich.index('        public Typeface getTypeface()')]
    methods += line[line.index('    private int wasMessageId;'):line.index('    private int resolveCollectionColor(')]
    methods += line[line.index('    private void oeResetReplyColors('):line.index('    // check(null,')]
    methods += line[line.index('    public int check(MessageObject'):line.index('    public boolean hasSticker()')]
    harness = '''
public class Palette {
    static class Theme {
        static class ResourcesProvider {boolean isDark(){return true;}}
        static final int key_chat_messageTextIn=0xffeeeeee, key_chat_messageTextOut=0xff161616,
          key_chat_inReplyNameText=0xff88ddff, key_chat_outReplyNameText=0xff002211,
          key_chat_inReplyLine=11, key_chat_outReplyLine=12, key_chat_outReplyLine2=13,
          key_chat_inCodeBackground=14, key_chat_compact_outReplyBackground=15, key_chat_stickerReplyNameText=16;
        static int[] keys_avatar_nameInMessage={30,31,32,33,34,35,36};
        static boolean isCurrentThemeDark(){return true;}
        static int getColor(int key,ResourcesProvider p){return key;}
        static Integer getCompactColor(int key,ResourcesProvider p){return key;}
        static int getCompactOutBubbleColor(ResourcesProvider p){return 17;}
        static int multAlpha(int color,float alpha){return color;}
    }
    static class TLRPC {
        static class TL_peerColorCollectible {}
        static class User {TL_peerColorCollectible color;}
        static class Chat extends User {boolean signature_profiles;}
        static class TL_messageMediaContact {long user_id;}
        static class Msg {Msg fwd_from,reply_to,reply_from,from_id;String from_name;long channel_id,user_id;}
    }
    static class MessageObject {
        boolean owner=true, left=true, compact, sticker;
        int currentAccount,overrideLinkColor=-1; long overrideLinkEmoji=-1;
        TLRPC.TL_peerColorCollectible overrideLinkPeerColor;
        TLRPC.Msg messageOwner=new TLRPC.Msg(); MessageObject replyMessageObject;
        static class Ad {int color;long background_emoji_id;} Ad sponsoredColor;
        boolean isOutOwner(){return owner;} boolean isOutOwnerForLayout(){return owner && !left;}
        boolean isCompactMode(){return compact;} boolean shouldDrawWithoutBackground(){return sticker;}
        boolean isFromUser(){return true;} boolean isFromChannel(){return false;} boolean isSponsored(){return false;}
        int getId(){return 1;} long getDialogId(){return 1;} long getFromChatId(){return 1;}
        static TLRPC.TL_messageMediaContact getMedia(TLRPC.Msg m){return null;}
    }
    static class MessagesController {
        static class PeerColor {int getColor(int n, Theme.ResourcesProvider p){return 10+n;}}
        static class PeerColors {PeerColor getColor(int id){return null;}} PeerColors peerColors;
        static MessagesController getInstance(int a){return new MessagesController();}
        TLRPC.User getUser(long id){return new TLRPC.User();} TLRPC.Chat getChat(long id){return null;}
    }
    static class DialogObject {static boolean isEncryptedDialog(long d){return false;} static long getPeerDialogId(Object p){return 1;}}
    static class UserConfig {static int selectedAccount;static UserConfig getInstance(int a){return null;}TLRPC.User getCurrentUser(){return null;}}
    static class UserObject {static int getColorId(Object o){return 2;}static long getEmojiId(Object o){return 0;}}
    static class ChatObject extends UserObject {}
    static class TextUtils {static boolean isEmpty(String s){return s==null;}}
    static class ThemeBind {static int generation(){return 1;}}
    static class Color {static int TRANSPARENT=0,WHITE=-1;}
    static class ColorUtils {static int compositeColors(int a,int b){return a;}}
    static class ChatMessageCell {boolean isCellAttachedToWindow(){return false;}boolean isAttachedToWindow(){return false;}}
    static class AnimatedEmojiDrawable {
        static final int CACHE_TYPE_ALERT_PREVIEW_STATIC=0;
        static class SwapAnimatedEmojiDrawable {SwapAnimatedEmojiDrawable(Object v,boolean b,int d,int t){} void attach(){} boolean set(long id,boolean b){return false;}}
    }
    static class AnimatedColor {int set(int c){return c;}}
    AnimatedColor nameColorAnimated=new AnimatedColor(); ChatMessageCell parentView;
    AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emoji,sticker;
    boolean hasColor2,hasColor3,reversedOut,sponsored,emojiLoaded,themedDefault,peerColors=true;
    int color1,color2,color3,backgroundColor,nameColor,emojiColor,switchedCount,themedDefaultType,themedDefaultGeneration;
    long emojiDocumentId,stickerDocumentId; Theme.ResourcesProvider themedDefaultProvider;
    int dp(int d){return d;} int getColor(){return color1;} int getThemedColor(int c){return c;}
    boolean oeReplyColors(){return peerColors;} boolean oeReplyEmoji(){return false;} boolean oeReplyBackground(){return true;}
    int resolveCollectionColor(MessageObject m,TLRPC.TL_peerColorCollectible c,Theme.ResourcesProvider p){return 77;}
    final int TEXT_FLAG_BLOCKS=3, TEXT_FLAG_BLOCK_QUOTE_CAPTION=1, TEXT_FLAG_BLOCK_CAPTION=2;
    int flags; Palette root=this; MessageObject messageObject=new MessageObject();
    METHODS
    int check(int type){return check(messageObject,null,null,null,type);}
    static void expect(boolean ok){if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        Palette p=new Palette(); MessageObject m=p.messageObject;
        m.compact=true;
        expect(m.isOutOwner() && p.isCompactIn() && p.getTextColor()==Theme.key_chat_messageTextIn);
        p.flags=p.TEXT_FLAG_BLOCK_QUOTE_CAPTION;
        expect(p.getTextColor()==Theme.key_chat_inReplyNameText);
        expect(p.check(TYPE_REPLY)==Theme.key_chat_inReplyNameText && p.color1==Theme.key_chat_inReplyLine);
        expect(p.check(TYPE_CODE)==Theme.key_chat_inReplyNameText && p.color1==Theme.key_chat_inCodeBackground);
        m.overrideLinkColor=2;
        expect(p.check(TYPE_REPLY)==32 && p.check(TYPE_QUOTE)==32);
        m.overrideLinkColor=99; m.replyMessageObject=new MessageObject(); m.replyMessageObject.left=false;
        expect(p.check(TYPE_REPLY)==Theme.key_chat_inReplyLine); // missing peer color, target on the other side
        p.peerColors=false; expect(p.check(TYPE_REPLY)==Theme.key_chat_inReplyNameText);
        p.peerColors=true; m.overrideLinkPeerColor=new TLRPC.TL_peerColorCollectible();
        expect(p.check(TYPE_REPLY)==77);
        m.left=false; p.flags=0;
        expect(!p.isCompactIn() && p.getTextColor()==Theme.key_chat_messageTextOut);
        expect(p.check(TYPE_REPLY)==Theme.key_chat_outReplyNameText && p.color1==Theme.key_chat_outReplyLine);
        m.owner=false; m.overrideLinkPeerColor=null; m.sticker=true;
        expect(p.getTextColor()==Theme.key_chat_messageTextIn && p.check(TYPE_REPLY)==Theme.key_chat_stickerReplyNameText);
        p.messageObject=null; expect(!p.isOut() && p.check(TYPE_REPLY)==Theme.key_chat_inReplyNameText);
        System.out.println("AllLeft palette OK");
    }
}
'''.replace('METHODS', methods)
    source = tmp_path / 'Palette.java'
    source.write_text(harness)
    subprocess.run(['javac', '-d', tmp_path, source], check=True, timeout=20)
    subprocess.run(['java', '-cp', tmp_path, 'Palette'], check=True, timeout=15)
