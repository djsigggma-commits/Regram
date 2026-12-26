"""Exercise the transition math and link mapping on the host JDK, without Android rendering."""
from pathlib import Path

from test_native_visual_settings import compile_run, method

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


def test_aosp_slide_fade_and_system_scale(tmp_path):
    helper = (JAVA / 'app/regram/utils/WindowTransitionAnimationHelper.java').read_text()
    constants = helper[helper.index('private static final float DURATION'):helper.index('public final Drawable background')]
    methods = '\n'.join(method(helper, sig) for sig in (
        'private static float getDuration()', 'public static void apply(', 'private static float fade('))
    code = '''public class WindowTest {
        static float clamp01(float x){return Math.max(0, Math.min(1, x));}
        static int dp(int x){return x*2;}
        static class ApplicationLoader {
            static ApplicationLoader applicationContext=new ApplicationLoader();
            Object getContentResolver(){return null;}
        }
        static class Settings {static class Global {
            static String TRANSITION_ANIMATION_SCALE="scale";
            static float scale;
            static float getFloat(Object resolver,String key,float fallback){return scale;}
        }}
        static class CubicBezierInterpolator {
            static CubicBezierInterpolator Emphasized=new CubicBezierInterpolator();
            float getInterpolation(float x){return x*x;}
        }
        static class View {
            float x,alpha;
            void setTranslationX(float v){x=v;}
            void setAlpha(float v){alpha=v;}
        }
        METHODS
        public static void main(String[] args){
            assert getDuration()==1f;
            Settings.Global.scale=2f;assert getDuration()==900f;
            ApplicationLoader.applicationContext=null;assert getDuration()==450f;
            View a=new View(), b=new View();
            apply(a,b,true,-1);assert a.x==192 && a.alpha==0 && b.x==0 && b.alpha==1;
            apply(a,b,true,90f/450f);assert Math.abs(a.alpha-40f/83)<0.001;
            apply(a,b,true,0.5f);assert a.x==144 && b.x==-48 && a.alpha==1;
            apply(a,b,true,2);assert a.x==0 && b.x==-192 && a.alpha==1;
            apply(a,b,false,0);assert a.x==-192 && b.x==0 && b.alpha==1 && a.alpha==1;
            apply(a,b,false,75f/450f);assert Math.abs(b.alpha-43f/83)<0.001;
            apply(a,b,false,0.5f);assert a.x==-144 && b.x==48 && b.alpha==0;
            apply(a,b,false,1);assert a.x==0 && b.x==192 && b.alpha==0 && a.alpha==1;
        }
    }'''.replace('METHODS', constants + methods)
    compile_run(tmp_path, {'WindowTest.java': code}, 'WindowTest')


def test_interrupted_transition_releases_edges_and_cancels_pending_frames(tmp_path):
    layout = (JAVA / 'org/telegram/ui/ActionBar/ActionBarLayout.java').read_text()
    for signature in ('private void onOpenAnimationEnd()', 'private void onCloseAnimationEnd()'):
        assert 'finishAospTransition();' in method(layout, signature)
    code = '''public class CleanupTest {
        static class WindowTransitionAnimationHelper {
            int releases;
            void release(){releases++;}
        }
        static class View {
            float alpha=0.5f,x=32f;
            void setAlpha(float v){alpha=v;}
            void setTranslationX(float v){x=v;}
        }
        static class AndroidUtilities {
            static Runnable cancelled;
            static void cancelRunOnUIThread(Runnable task){cancelled=task;}
        }
        WindowTransitionAnimationHelper aospTransition=new WindowTransitionAnimationHelper();
        View containerView=new View(),containerViewBack=new View();
        Runnable animationRunnable=()->{},delayedOpenAnimationRunnable=()->{},removed;
        void removeCallbacks(Runnable task){removed=task;}
        void invalidate(){}
        FINISH
        public static void main(String[] args){
            CleanupTest t=new CleanupTest();
            WindowTransitionAnimationHelper transition=t.aospTransition;
            Runnable frame=t.animationRunnable,delay=t.delayedOpenAnimationRunnable;
            t.finishAospTransition();t.finishAospTransition();
            assert transition.releases==1 && t.aospTransition==null;
            assert t.removed==frame && t.animationRunnable==null;
            assert AndroidUtilities.cancelled==delay && t.delayedOpenAnimationRunnable==null;
            assert t.containerView.alpha==1 && t.containerViewBack.alpha==1;
            assert t.containerView.x==0 && t.containerViewBack.x==0;
        }
    }'''.replace('FINISH', method(layout, 'private void finishAospTransition()'))
    compile_run(tmp_path, {'CleanupTest.java': code}, 'CleanupTest')


def test_transition_link_does_not_take_over_plugin_or_unrelated_links(tmp_path):
    source = (JAVA / 'tw/nekomimi/nekogram/helpers/SettingsHelper.java').read_text()
    code = '''public class LinkTest {
        static class Uri {
            String path,alias,plugin,row;
            Uri(String path,String alias,String plugin){this.path=path;this.alias=alias;this.plugin=plugin;}
            String getPath(){return path;}
            String getQueryParameter(String key){return key.equals("p")?plugin:alias;}
            Uri buildUpon(){return new Uri(path,alias,plugin);}
            Uri path(String s){path=s;return this;}
            Uri clearQuery(){alias=plugin=null;return this;}
            Uri appendQueryParameter(String key,String value){assert key.equals("r");row=value;return this;}
            Uri build(){return this;}
        }
        static String linkPathFor(String key){assert key.equals("exteraless_navigation");return "regramoff/navigation";}
        NORMALIZE
        public static void main(String[] args){
            Uri result=normalizeSettingsLink(new Uri("/exteraSettings","transitionAnimation",null));
            assert result.path.equals("/regramoff/navigation") && result.row.equals("transitionAnimation");
            for(Uri other:new Uri[]{new Uri("/exterasettings","transitionAnimation","plugin"),
                    new Uri("/exterasettings","other",null),new Uri("/exteraSettings",null,null),
                    new Uri("/other","transitionAnimation",null)})assert normalizeSettingsLink(other)==other;
        }
    }'''.replace('NORMALIZE', method(source, 'public static Uri normalizeSettingsLink('))
    compile_run(tmp_path, {'LinkTest.java': code}, 'LinkTest')
