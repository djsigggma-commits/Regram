"""Executable navigation preference/geometry regressions (not Android frame tests)."""
from pathlib import Path

from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
LAYOUT = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/ActionBar/ActionBarLayout.java"


def test_existing_layout_uses_changed_preferences_without_restarting(tmp_path):
    source = LAYOUT.read_text()
    accessors = "\n".join(method(source, signature) for signature in (
        "private static boolean useSpringAnimation()",
        "private static boolean useSpringSwipeback()",
        "private boolean useSpringMotion()",
        "private boolean useActionBarCrossfade()",
    ))
    java = '''public class MotionTest {
        static final int BACK_ANIMATION_SPRING=1;
        boolean transitionAnimationInProgress;
        static class UtilsConfig {
            static final int TRANSITION_SPRING=2;
            static int mode;
            static int transitionAnimation(){return mode;}
        }
        static class Setting {
            int value;int Int(){return value;}boolean Bool(){return value!=0;}
        }
        static class NaConfig {
            static NaConfig INSTANCE=new NaConfig();Setting style=new Setting(),crossfade=new Setting();
            Setting getBackAnimationStyle(){return style;}
            Setting getSpringAnimationCrossfade(){return crossfade;}
        }
        ACCESSORS
        boolean spring(){return useSpringMotion();}
        boolean crossfade(){return useActionBarCrossfade();}
        public static void main(String[] args){
            MotionTest first=new MotionTest(),second=new MotionTest();
            assert !first.spring() && !second.spring();
            NaConfig.INSTANCE.style.value=1;
            assert first.spring() && second.spring() : "Existing layouts must update";
            assert !first.crossfade();NaConfig.INSTANCE.crossfade.value=1;
            assert first.crossfade() && second.crossfade();
            NaConfig.INSTANCE.crossfade.value=0;assert !first.crossfade() && first.spring();
            for(int style:new int[]{0,2,3}){
                NaConfig.INSTANCE.style.value=style;NaConfig.INSTANCE.crossfade.value=1;
                assert !first.spring() && !second.spring() && !first.crossfade();
            }
            NaConfig.INSTANCE.style.value=1;assert first.spring() && first.crossfade();
            first.transitionAnimationInProgress=true;
            for(int style:new int[]{0,1,2,3}){
                NaConfig.INSTANCE.style.value=style;
                for(int mode:new int[]{0,1,2}){
                    UtilsConfig.mode=mode;
                    assert first.spring()==(mode==2) && first.crossfade()==(mode==2);
                    assert second.spring()==(style==1) && second.crossfade()==(style==1);
                }
            }
        }
    }'''.replace("ACCESSORS", accessors)
    compile_run(tmp_path, {"MotionTest.java": java}, "MotionTest")


def test_real_spring_progress_moves_both_opening_and_closing_routes(tmp_path):
    progress = method(LAYOUT.read_text(), "private void applySpringProgress(")
    java = '''public class ProgressTest {
        static final float SPRING_MULTIPLIER=1000;
        float animationProgress,swipeProgress,springRouteYRatio,inner;
        boolean springIsLayout,openingAnimation,springIsBack,m3PredictiveBack,predictiveBackInProgress;
        static class Utilities {static float clamp01(float v){return Math.max(0,Math.min(1,v));}}
        static class MathUtils {static float clamp(float v,float lo,float hi){return Math.max(lo,Math.min(hi,v));}}
        static class AndroidUtilities {static float lerp(float a,float b,float p){return a+(b-a)*p;}}
        static class Container {
            float x,y,sx=1,sy=1;
            void setTranslationX(float v){x=v;}void setTranslationY(float v){y=v;}
            void setScaleX(float v){sx=v;}void setScaleY(float v){sy=v;}
            int getMeasuredWidth(){return 1000;}int getMeasuredHeight(){return 2000;}
        }
        static class BaseFragment {float progress;void onTransitionAnimationProgress(boolean open,float p){progress=p;}}
        Container containerView=new Container(),containerViewBack=new Container();
        BaseFragment newFragment=new BaseFragment(),oldFragment=new BaseFragment();
        BaseFragment getBackgroundFragment(){return newFragment;}BaseFragment getLastFragment(){return oldFragment;}
        boolean useActionBarCrossfade(){return true;}
        int getWidth(){return 1000;}int getPaddingLeft(){return 0;}int getPaddingRight(){return 0;}
        int dp(int n){return n;}void setInnerTranslationX(float v){inner=v;}
        PROGRESS
        static void near(float actual,float expected){assert Math.abs(actual-expected)<0.001 : actual+" != "+expected;}
        public static void main(String[] args){
            ProgressTest t=new ProgressTest();t.springIsLayout=true;t.openingAnimation=true;
            t.applySpringProgress(0);near(t.containerView.x,1000);near(t.containerView.sx,0.85f);
            t.applySpringProgress(500);near(t.containerView.x,500);near(t.containerViewBack.x,-175);
            near(t.containerView.sx,0.925f);near(t.swipeProgress,0.5f);
            t.applySpringProgress(1000);near(t.containerView.x,0);near(t.containerView.sx,1);
            near(t.newFragment.progress,1);near(t.oldFragment.progress,1);
            t.openingAnimation=false;t.applySpringProgress(0);
            near(t.containerViewBack.x,0);near(t.containerView.x,-350);near(t.containerViewBack.sx,1);
            t.applySpringProgress(1000);near(t.containerViewBack.x,1000);near(t.containerViewBack.sx,0.85f);
            near(t.containerView.x,0);
            t.springIsLayout=false;t.springIsBack=true;t.applySpringProgress(250);
            near(t.containerView.x,250);near(t.containerView.sx,0.9625f);near(t.newFragment.progress,0.75f);
            t.applySpringProgress(0);near(t.containerView.x,0);near(t.containerView.sx,1);
            t.springIsBack=false;t.applySpringProgress(1000);near(t.containerView.x,1000);
            near(t.oldFragment.progress,1);near(t.newFragment.progress,1);
        }
    }'''.replace("PROGRESS", progress)
    compile_run(tmp_path, {"ProgressTest.java": java}, "ProgressTest")


def test_all_navigation_paths_use_live_preferences_and_crossfade_is_ready():
    source = LAYOUT.read_text()
    assert "USE_SPRING_ANIMATION" not in source
    assert "USE_ACTIONBAR_CROSSFADE" not in source
    for signature in (
        "private void startLayoutAnimation(",
        "public void expandPreviewFragment()",
        "public boolean presentFragment(NavigationParams params)",
    ):
        assert "useSpringAnimation()" in method(source, signature)
    for signature in ("private void animateBackEndAnimation(", "private void prepareForMoving()"):
        assert "useSpringSwipeback()" in method(source, signature)
    init = source.index("menuDrawable = new MenuDrawable")
    assert "if (useActionBarCrossfade())" not in source[max(0, init-180):init]
    assert "containerView.setAlpha(1f);" in method(source, "public boolean presentFragment(NavigationParams params)")
    # Specialized fragment morphs remain supported, rather than skipping their cleanup.
    assert "fragment.onCustomTransitionAnimation(true" in source
    assert "currentFragment.onCustomTransitionAnimation(false" in source
