import hashlib
import json
import xml.etree.ElementTree as ET

from test_quick_actions import APP, JAVA, ROOT, execute, method


def test_templates_manifest_resources_and_private_storage():
    m = json.loads((ROOT / 'docs/changes/templates.json').read_text())
    files = {**m['added'], **{entry['path']: entry['sha256'] for entry in m['modified']}}
    for name in ('sound',):
        for change in json.loads((ROOT / f'docs/changes/{name}.json').read_text())['modified']:
            if change['path'] in files:
                assert files[change['path']] == change['before_sha256']
                files[change['path']] = change['sha256']
    for path, digest in files.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    en, ru = [{node.attrib['name'] for node in ET.parse(JAVA.parent/'res'/lang/'regram_templates.xml').getroot() if node.text}
              for lang in ('values', 'values-ru')]
    assert en == ru and {'RegramChatStyle', 'RegramTemplates', 'RegramInsertTemplate'} <= en
    for rules, n in [('regram_backup_rules', 1), ('regram_data_extraction_rules', 2)]:
        tree = ET.parse(JAVA.parent / 'res/xml' / (rules + '.xml'))
        assert len(tree.findall(".//exclude[@domain='sharedpref'][@path='regram_chat_tools.xml']")) == n
    assert 'ChatTools.clearAccount(currentAccount, getClientUserId());' in (JAVA / 'org/telegram/messenger/UserConfig.java').read_text()
    screen = (APP / 'chats/ReplyTemplatesActivity.java').read_text()
    assert 'insertLocalTemplate(expanded)' in screen and 'RegramInsertTemplate' in screen
    assert not any(token in screen for token in ('sendMessage(', 'sendText(', 'setFieldText(', 'ClipboardManager'))
    assert 'chat.getDialogId() != peer' in screen and 'chat.getCurrentAccount() != account' in screen
    chat = (JAVA / 'org/telegram/ui/ChatActivity.java').read_text()
    assert 'themeDelegate.reloadLocalStyle()' in chat
    factory = method(chat, 'private MessageDrawable makeBubble(')
    assert factory.count('new MessageDrawable(') == 8
    assert 'ChatTools.Style.load(' not in (JAVA / 'org/telegram/ui/ActionBar/MessageDrawable.java').read_text()


def test_real_template_storage_scope_expansion_and_chat_style(tmp_path):
    source = (APP / 'chats/ChatTools.java').read_text()
    execute(tmp_path, '''
        static class UserConfig {
            static UserConfig[] users = {new UserConfig(), new UserConfig()};
            static UserConfig getInstance(int a){return users[a];}
            long owner=42;long getClientUserId(){return owner;}
        }
        static class BubbleShape {static final int MAX_RADIUS=16,MAX_JOINED=12;}
        static class SharedPreferences {
            Map<String,String> data=new HashMap<>(); Set<String> removals=new HashSet<>();
            String getString(String k,String d){return data.getOrDefault(k,d);}
            boolean contains(String k){return data.containsKey(k);}
            Map<String,String> getAll(){return data;}
            SharedPreferences edit(){return this;}
            SharedPreferences putString(String k,String v){data.put(k,v);return this;}
            SharedPreferences remove(String k){removals.add(k);return this;}
            void apply(){for(String key:removals)data.remove(key);removals.clear();}
        }
        static class Context {
            static final int MODE_PRIVATE=0;
            SharedPreferences prefs=new SharedPreferences();
            SharedPreferences getSharedPreferences(String k,int mode){assert k.equals("regram_chat_tools") && mode==0;return prefs;}
        }
        static class ApplicationLoader {static Context applicationContext=new Context();}
    ''' + 'static ' + source[source.index('public final class ChatTools'):] + r'''
        public static void main(String[] args){
            assert !ChatTools.save(0,0,null,"a","b");
            assert !ChatTools.save(0,42,null,"a\nb","b");
            assert !ChatTools.save(0,42,null,"a"," \n  ");
            assert !ChatTools.save(0,42,null," ","test");
            assert !ChatTools.save(0,42,null,"a","x".repeat(2049));
            assert ChatTools.save(0,42,null," Test ","Hi {name}!\n{date} {time} {unknown} {name}\n");
            var t=ChatTools.templates(0,42).get(0);
            assert t.title.equals("Test") && t.slot==0;
            assert t.expand("$2{date}","Mon","21:15").equals("Hi $2{date}!\nMon 21:15 {unknown} $2{date}\n");
            assert ChatTools.templates(1,42).isEmpty();
            assert ChatTools.save(0,42,t,"Updated","ok");
            assert !ChatTools.save(0,42,t,null,null);
            for(int i=1;i<32;i++) assert ChatTools.save(0,42,null,"title "+i,"body");
            assert !ChatTools.save(0,42,null,"full","body");
            assert ChatTools.save(0,42,ChatTools.templates(0,42).get(2),null,null);
            assert ChatTools.save(0,42,null,"new","body");
            assert ChatTools.templates(0,42).get(2).title.equals("new");
            assert ChatTools.Style.parse("0,17,1,1,2")==null;
            assert ChatTools.Style.parse("0,1,13,1,2")==null;
            assert ChatTools.Style.parse("0,1,2,-2,2")==null;
            assert ChatTools.Style.parse("0,1,2,80,81")==null;
            assert ChatTools.Style.parse("0,1,2,80,80,")==null;
            assert ChatTools.Style.parse("-1,-1,-1,-1,-1")==null;
            int[] values={0,16,12,-1,80};
            assert ChatTools.Style.save(0,42,-7,values);
            assert ChatTools.Style.load(0,42,7)==null && ChatTools.Style.load(1,42,-7)==null;
            var style=ChatTools.Style.load(0,42,-7);style.draft()[0]=8;
            assert style.radius(false)==0 && style.radius(true)==16 && style.joined()==12;
            assert style.alpha(false)==-1 && style.alpha(true)==51;
            assert ChatTools.Style.save(0,42,-7,new int[]{-1,-1,-1,-1,-1});
            assert ChatTools.Style.load(0,42,-7)==null;
            assert ChatTools.Style.save(0,42,-7,values);
            UserConfig.users[0].owner=421;
            assert !ChatTools.save(0,42,null,"old","account");
            assert !ChatTools.Style.save(0,42,9,values);
            assert ChatTools.templates(0,42).isEmpty() && ChatTools.templates(0,421).isEmpty();
            assert ChatTools.save(0,421,null,"other","user");
            assert ChatTools.save(1,42,null,"other","account");
            ChatTools.clearAccount(0,42);
            assert ApplicationLoader.applicationContext.prefs.data.size()==2;
            assert ChatTools.templates(1,42).size()==1 && ChatTools.templates(0,421).size()==1;
        }
    ''')


def test_template_insert_draft_only_unicode_reversed_selection_and_enter(tmp_path):
    enter = (JAVA / 'org/telegram/ui/Components/ChatActivityEnterView.java').read_text()
    insert = method(enter, 'public boolean insertLocalTemplate(')
    assert 'sendMessage(' not in insert and '!isPaste && editingMessageObject == null' in enter
    execute(tmp_path, r'''
        static class TextUtils {static boolean isEmpty(String s){return s==null||s.isEmpty();}}
        boolean isPaste,locked,editing;
        int currentLimit=-1;
        boolean isEditingMessage(){return editing;}
        boolean isRecordingAudioVideo(){return false;}
        boolean isRecordLocked(){return locked;}
        boolean hasAudioToSend(){return false;}
        Checks accountInstance=this;Checks getMessagesController(){return this;}int getMaxMessageLength(){return 10;}
        class Editable implements CharSequence {
            String text="a🦊xyb";boolean fail;
            public char charAt(int n){return text.charAt(n);}public int length(){return text.length();}
            public CharSequence subSequence(int a,int b){return text.substring(a,b);}
            void replace(int a,int b,String s){assert isPaste; if(fail)throw new IllegalStateException();text=text.substring(0,a)+s+text.substring(b);}
        }
        class Field {
            int start=5,end=3; Editable draft=new Editable();
            boolean isShown(){return true;}boolean isEnabled(){return true;}
            Editable getText(){return draft;}
            int getSelectionStart(){return start;}int getSelectionEnd(){return end;}
            void setSelection(int i){start=end=i;}
        }
        Field messageEditText=new Field();
    ''' + insert + r'''
        public static void main(String[] args){
            Checks c=new Checks();Field f=c.messageEditText;
            c.currentLimit=4;assert !c.insertLocalTemplate("ok");assert f.draft.text.equals("a🦊xyb");
            c.currentLimit=5;assert c.insertLocalTemplate("😆\n");assert !c.isPaste;
            assert f.start==6 && f.draft.text.equals("a🦊😆\nb");
            c.currentLimit=-1;c.locked=true;assert !c.insertLocalTemplate("X");c.locked=false;
            c.editing=true;assert !c.insertLocalTemplate("X");c.editing=false;
            f.start=f.end=f.draft.length();assert c.insertLocalTemplate("\n");assert !c.isPaste;
            f.draft.fail=true;try{c.insertLocalTemplate("!");throw new AssertionError();}catch(IllegalStateException ok){}
            assert !c.isPaste;
        }
    ''')
