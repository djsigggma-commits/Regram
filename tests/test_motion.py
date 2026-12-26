import hashlib
import json
import xml.etree.ElementTree as ET

from test_quick_actions import APP, JAVA, ROOT, execute, method


def test_chat_customization_manifest_and_resources():
    m = json.loads((ROOT / 'docs/changes/motion.json').read_text())
    files = {**m['added'], **{entry['path']: entry['sha256'] for entry in m['modified']}}
    for change in json.loads((ROOT / 'docs/changes/templates.json').read_text())['modified']:
        if change['path'] in files:
            assert files[change['path']] == change['before_sha256']
            files[change['path']] = change['sha256']
    for path, digest in files.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    en, ru = [{node.attrib['name'] for node in ET.parse(JAVA.parent/'res'/lang/'regram_motion.xml').getroot() if node.text}
              for lang in ('values', 'values-ru')]
    assert en == ru
    settings = (APP/'settings/OpenExteraChatsActivity.java').read_text()
    for row in ['messageSwipes', 'bubbleEditor']:
        assert f'{row}Row = addRow("{row}")' in settings
        assert 'OEChats' + row[0].upper() + row[1:] in en


def test_swipe_and_shape_product_rules(tmp_path):
    body = '''
        static class Item { int x; int Int(){return x;} }
        static class ChatsConfig {
            static void ensureLoaded() {}
            static Item incomingRadius = new Item(), outgoingRadius = new Item(), joinedRadius = new Item();
            static Item swipeIncoming = new Item(), swipeOutgoing = new Item(), swipeDistance = new Item();
        }
        static class QuickTheme {static int bubbleRadius(int original){return original+1;}}
    '''
    for f in ('chats/MessageSwipe.java', 'appearance/BubbleShape.java'):
        source = (APP / f).read_text()
        body += 'static ' + source[source.index('public final class'):]
    execute(tmp_path, body + '''
        public static void main(String[] args) {
            for(int i = -10; i <= 100; ++i) {
                ChatsConfig.swipeIncoming.x = i;
                ChatsConfig.swipeOutgoing.x = 2;
                ChatsConfig.swipeDistance.x = i;
                assert MessageSwipe.action(false) == (0 <= i && i <= 3 ? i : MessageSwipe.REPLY);
                assert MessageSwipe.action(true) == MessageSwipe.SELECT;
                assert MessageSwipe.distance() == (List.of(40,50,60,70).contains(i) ? i : 50);
                ChatsConfig.incomingRadius.x = i;
                ChatsConfig.outgoingRadius.x = 9;
                ChatsConfig.joinedRadius.x = i;
                assert BubbleShape.radius(false, 17) == (0 <= i && i <= 16 ? i : 18);
                assert BubbleShape.radius(true, 17) == 9;
                assert BubbleShape.joined() == (0 <= i && i <= 12 ? i : 6);
            }
        }
    ''')


def test_gestures_keep_native_menu_checks_and_bubble_cache_tracks_geometry():
    chat = (JAVA/'org/telegram/ui/ChatActivity.java').read_text()
    assert 'MessageSwipe.action(message.isOutOwner())' in chat
    assert 'MessageSwipe.action(message.isOutOwnerForLayout())' not in chat
    assert 'e.getActionMasked() == MotionEvent.ACTION_UP' in chat[chat.index('boolean released = startedTrackingSlidingView'):][:200]
    custom = chat[chat.index('private void openSwipeAction('):].split('});', 1)[0]
    for check in ('cell.getMessageObject() != target', 'target.isSponsored()', 'target.isEphemeral()', 'isPaused()', 'createMenu(cell, menu, !menu'):
        assert check in custom
    for forbidden in ('sendMessage(', 'sendReaction(', 'deleteMessages(', 'processSelectedOption('):
        assert forbidden not in custom
    drawable = (JAVA/'org/telegram/ui/ActionBar/MessageDrawable.java').read_text()
    assert drawable.count('newRad = shapeCacheKey();') == 2
    assert drawable.count('nearRad = joinedRadiusPx(rad);') == 2
    assert 'Math.min(radius, dp(local < 0 ? BubbleShape.joined() : local))' in drawable
    assert 'radius != lastRadius || joined != lastJoined || flags != lastFlags' in drawable
    assert 'return invalidatePath(bounds, bottom, top) || changed' in drawable
    editor = (APP/'settings/BubbleEditorActivity.java').read_text()
    assert 'shape.editorPath(' in editor
    assert 'isSwipeBackEnabled(MotionEvent event)' in editor and 'bar.getGlobalVisibleRect(sliderBounds)' in editor
    assert 'track.leftMargin = track.rightMargin' in editor
    assert '.setConfigInt(' not in editor.split('apply.setOnClickListener')[0]


def test_path_and_bitmap_cache_keys_change_independently(tmp_path):
    source = (JAVA/'org/telegram/ui/ActionBar/MessageDrawable.java').read_text()
    execute(tmp_path, '''
        static class Path {}
        static class Rect {
            int left, top, right, bottom;
            boolean isEmpty(){ return right <= left || bottom <= top; }
            void set(Rect r){left=r.left;top=r.top;right=r.right;bottom=r.bottom;}
        }
        static class SharedConfig {static int bubbleRadius;}
        static class BubbleShape {
            static int near;
            static int radius(boolean out,int original) {return original;}
            static int joined(){return near;}
        }
        static boolean tail, isOut;
        static boolean oeRemoveMessageTail(){return tail;}
        static int dp(int value){return 3*value;}
        static class ChatTools {static class Style {
            int radius(boolean out){return 9;} int joined(){return 2;}
        }}
        static ChatTools.Style style;
        ChatTools.Style localStyle(){return style;}
    ''' + method(source, 'public static class PathDrawParams') + method(source, 'private int bubbleRadiusPx()')
        + method(source, 'private int joinedRadiusPx(') + method(source, 'private int shapeCacheKey()') + '''
        public static void main(String[] args) {
            Checks drawable = new Checks();
            HashSet<Integer> keys = new HashSet<>();
            for(int r=0;r<=24;r++) for(int n=0;n<=Math.min(r,12);n++) {
                SharedConfig.bubbleRadius = r;
                BubbleShape.near = n;
                tail=false; assert keys.add(drawable.shapeCacheKey());
                tail=true; assert keys.add(drawable.shapeCacheKey());
            }
            style=new ChatTools.Style(); assert drawable.bubbleRadiusPx()==27 && drawable.joinedRadiusPx(27)==6;
            assert drawable.joinedRadiusPx(3)==3;
            style=null;
            PathDrawParams cache = new PathDrawParams();
            Rect bounds = new Rect();bounds.right=450;bounds.bottom=150;
            for(int i=0;i<8;i++) {
                boolean out=(i&1)!=0, top=(i&2)!=0, bot=(i&4)!=0;
                assert cache.invalidatePath(bounds,true,true,42,18,out,top,bot);
                assert !cache.invalidatePath(bounds,true,true,42,18,out,top,bot);
                assert cache.invalidatePath(bounds,true,true,42,6,out,top,bot);
                assert cache.invalidatePath(bounds,true,true,48,6,out,top,bot);
                tail=!tail;
                assert cache.invalidatePath(bounds,true,true,48,6,out,top,bot);
                assert !cache.invalidatePath(bounds,true,true,48,6,out,top,bot);
                assert cache.invalidatePath(bounds,true,true,42,18,out,top,bot);
            }
        }
    ''')
