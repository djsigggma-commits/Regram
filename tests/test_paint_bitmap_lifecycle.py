"""Execute real paint bitmap/animation lifecycle methods with JVM doubles.

These reproduce the recycled blur bitmap crash; they do not render Android/GL frames.
"""
from pathlib import Path

from test_native_visual_settings import compile_run, method

ROOT = Path(__file__).resolve().parents[1]
PAINT = ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Components/Paint"


def methods(file, *signatures):
    text = (PAINT / file).read_text()
    return "\n".join(method(text, signature) for signature in signatures)


def test_real_blur_brush_survives_pause_and_releases_only_owned_bitmaps(tmp_path):
    actual = methods("Painting.java", "public void setBrush(", "public void onShutdown()",
                     "void releaseBlurBitmap()", "public void cleanResources(")
    java = '''import java.util.*; public class BitmapTest {
        static class Bitmap {
            int w,h;boolean recycled;
            Bitmap(int w,int h){this.w=w;this.h=h;}
            static class Config {static int ARGB_8888;}
            static Bitmap createBitmap(int w,int h,int c){assert w>0&&h>0;return new Bitmap(w,h);}
            int getWidth(){return w;}int getHeight(){return h;}
            boolean isRecycled(){return recycled;}void recycle(){assert !recycled;recycled=true;}
        }
        static class Paint {static int ANTI_ALIAS_FLAG;Paint(int f){}}
        static class Canvas {
            static int draws;
            Canvas(Bitmap b){assert !b.isRecycled() : "Canvas received recycled bitmap";}
            void save(){}void restore(){}void scale(float a,float b){}void rotate(int r){}void translate(int a,int b){}
            void drawBitmap(Bitmap b,int x,int y,Paint p){assert !b.isRecycled();assert p!=null;draws++;}
        }
        static class Brush {static class Blurer extends Brush {}}
        static class Texture {
            Bitmap bitmap;int cleans;
            Texture(Bitmap b){bitmap=b;}
            void cleanResources(boolean recycle){cleans++;if(recycle && bitmap!=null && !bitmap.isRecycled())bitmap.recycle();}
        }
        static class Shader {void cleanResources(){}}
        static class RenderView {Bitmap getResultBitmap(boolean a,boolean b){return new Bitmap(16,16);}}
        static class Utilities {static void stackBlurBitmap(Bitmap b,int radius){assert !b.isRecycled();}}
        static class GLES20 {static void glDeleteFramebuffers(int n,int[] b,int o){}static void glDeleteTextures(int n,int[] b,int o){}}
        boolean disposed;Brush brush;Object blurManager;int imageBitmapRotation;
        Bitmap imageBitmap=new Bitmap(64,32),bluredBitmap;Paint imageBitmapPaint;
        RenderView renderView=new RenderView();Texture bluredTexture,originalBitmapTexture,bitmapTexture,bitmapSourceTexture,bitmapBlurTexture;
        int reusableFramebuffer,paintTexture,helperTexture;int[] buffers=new int[1];
        Map<Integer,Texture> brushTextures=new HashMap<>();Map<String,Shader> shaders;
        ACTUAL
        public static void main(String[] args){
            BitmapTest p=new BitmapTest();Brush blur=new Brush.Blurer();
            p.originalBitmapTexture=new Texture(p.imageBitmap);
            p.setBrush(blur);Bitmap cached=p.bluredBitmap;Texture texture=p.bluredTexture;
            p.cleanResources(false);
            assert !cached.isRecycled() && !p.imageBitmap.isRecycled();
            assert p.bluredTexture==texture && p.bluredBitmap==cached;
            p.setBrush(blur);assert p.bluredBitmap==cached && Canvas.draws==4;
            // Defensive recovery if an old cache was already invalidated.
            cached.recycle();p.setBrush(blur);assert p.bluredBitmap!=cached && !p.bluredBitmap.isRecycled();
            cached=p.bluredBitmap;p.onShutdown();p.cleanResources(false);
            assert cached.isRecycled() && p.bluredBitmap==null && p.bluredTexture==null;
            assert !p.imageBitmap.isRecycled() : "Borrowed editor image must not be recycled";
            int count=Canvas.draws;p.setBrush(blur);assert Canvas.draws==count;
            p.cleanResources(false); // Idempotent teardown.
            p=new BitmapTest();p.imageBitmap=new Bitmap(1,1);p.setBrush(blur);
            assert p.bluredBitmap.w==1 && p.bluredBitmap.h==1;
            p.imageBitmap.recycle();count=Canvas.draws;p.setBrush(blur);assert Canvas.draws==count;
            p=new BitmapTest();p.setBrush(blur);cached=p.bluredBitmap;
            p.onShutdown();p.releaseBlurBitmap();assert cached.isRecycled();
            p.releaseBlurBitmap();
        }
    }'''.replace("ACTUAL", actual)
    compile_run(tmp_path, {"BitmapTest.java": java}, "BitmapTest")


def test_real_fill_cancellation_never_commits_or_restores_brush(tmp_path):
    actual = methods("Input.java", "private void fill(", "private void cancelAnimations()", "public void cancel()")
    java = '''import java.util.*; public class InputTest {
        static class Animator {}
        static class AnimatorListenerAdapter {public void onAnimationEnd(Animator a){}}
        static class ValueAnimator extends Animator {
            interface Update {void run(ValueAnimator a);}
            List<AnimatorListenerAdapter> listeners=new ArrayList<>();List<Update> updates=new ArrayList<>();
            boolean cancelled;
            static ValueAnimator ofFloat(float a,float b){return new ValueAnimator();}
            void addUpdateListener(Update l){updates.add(l);}void addListener(AnimatorListenerAdapter l){listeners.add(l);}
            void removeAllUpdateListeners(){updates.clear();}void removeAllListeners(){listeners.clear();}
            Object getAnimatedValue(){return 0.5f;}void setDuration(int n){}void setInterpolator(Object o){}void start(){}
            void finish(){for(AnimatorListenerAdapter l:new ArrayList<>(listeners))l.onAnimationEnd(this);}
            void cancel(){cancelled=true;finish();}
        }
        static class Brush {
            boolean isEraser(){return this instanceof Eraser;}
            static class Elliptical extends Brush {}static class Neon extends Brush {}
            static class Radial extends Brush {}static class Eraser extends Brush {}
        }
        static class Point {double x,y;Point(double x,double y,int z){this.x=x;this.y=y;}}
        static class Size {int width=100,height=100;}
        static float distance(float x,float y,float a,float b){return (float)Math.hypot(x-a,y-b);}
        static class Path {Path(Point[] p){}void setup(int c,float r,Brush b){}}
        static class Painting {
            boolean masking,hasBlur;int commits;
            void clearStroke(){}Size getSize(){return new Size();}void paintStroke(Path p,boolean a,boolean b,Object c){}
            void commitPath(Path p,int c,boolean undo,Object done){commits++;}
        }
        static class RenderView {
            Painting p=new Painting();Painting getPainting(){return p;}
            Brush getCurrentBrush(){return new Brush.Radial();}int getCurrentColor(){return 1;}
            void onBeganDrawing(){}void onFinishedDrawing(boolean moved){}
        }
        static class AndroidUtilities {static int cancelled;static void cancelRunOnUIThread(Runnable r){cancelled++;}}
        static class Detector {void clear(){}}
        static class BotWebViewVibrationEffect {
            static BotWebViewVibrationEffect IMPACT_HEAVY=new BotWebViewVibrationEffect();void vibrate(){}
        }
        static class CubicBezierInterpolator {static Object EASE_OUT_QUINT;}
        RenderView renderView=new RenderView();boolean canFill=true,lastAngleSet,beganDrawing,ignore;
        Point lastLocation=new Point(0,0,1);int pointsCount,realPointsCount;double thicknessCount,thicknessSum;
        ValueAnimator arrowAnimator,fillAnimator;Detector detector=new Detector();Runnable fillWithCurrentBrush=()->{};
        ACTUAL
        public static void main(String[] args){
            InputTest p=new InputTest();int[] done={0};
            p.fill(new Brush.Eraser(),false,()->done[0]++);
            ValueAnimator old=p.fillAnimator;AnimatorListenerAdapter stale=old.listeners.get(0);
            p.arrowAnimator=ValueAnimator.ofFloat(0,1);ValueAnimator arrow=p.arrowAnimator;
            arrow.addListener(new AnimatorListenerAdapter(){public void onAnimationEnd(Animator a){throw new AssertionError("cancel committed arrow");}});
            p.cancel();assert old.cancelled && arrow.cancelled;
            assert old.updates.isEmpty() && old.listeners.isEmpty();
            old.finish();stale.onAnimationEnd(old);
            assert p.renderView.p.commits==0 && done[0]==0;
            assert !p.canFill && p.fillAnimator==null && p.arrowAnimator==null;
            p.cancel();assert AndroidUtilities.cancelled==2;
            // Replacing a clear animation must cancel, not finish, the previous one.
            p.canFill=true;p.fill(new Brush.Eraser(),false,()->done[0]++);old=p.fillAnimator;
            p.canFill=true;p.fill(new Brush.Eraser(),false,()->done[0]++);
            assert old.cancelled && done[0]==0 && p.renderView.p.commits==0;
            p.fillAnimator.finish();assert done[0]==1 && p.renderView.p.commits==1;
        }
    }'''.replace("ACTUAL", actual)
    compile_run(tmp_path, {"InputTest.java": java}, "InputTest")


def test_real_render_callbacks_ignore_paused_closed_and_replaced_contexts(tmp_path):
    actual = methods("RenderView.java", "public void clearAll()", "public void performInContext(", "public void shutdown()")
    java = '''import java.util.*; public class RenderTest {
        static class View {static int GONE;}
        static class Painting {
            boolean paused,disposed;int brushes,cleaned,released;
            boolean isPaused(){return paused;}void setBrush(Object brush){assert !disposed;brushes++;}
            void onShutdown(){disposed=true;}void cleanResources(boolean recycle){cleaned++;}
            void releaseBlurBitmap(){released++;}
        }
        static class Input {Runnable completion;int cancels;void clear(Runnable r){completion=r;}void cancel(){cancels++;}}
        static class CanvasInternal {
            boolean initialized=true,current=true;int stopped;List<Runnable> tasks=new ArrayList<>();
            void postRunnable(Runnable r){tasks.add(r);}boolean setCurrentContext(){return current;}
            void shutdown(){stopped++;}void drain(){for(Runnable r:new ArrayList<>(tasks))r.run();tasks.clear();}
        }
        boolean shuttingDown,transformedBitmap;Painting painting=new Painting();Input input=new Input();
        Object brush;CanvasInternal internal=new CanvasInternal();void setVisibility(int v){}
        ACTUAL
        public static void main(String[] args){
            RenderTest r=new RenderTest();r.clearAll();Runnable done=r.input.completion;
            r.painting.paused=true;done.run();assert r.painting.brushes==0;
            r.painting.paused=false;done.run();assert r.painting.brushes==1;
            CanvasInternal canvas=r.internal;r.shutdown();done.run();
            assert r.painting.brushes==1 && r.painting.disposed && r.input.cancels==1;
            canvas.drain();assert r.painting.cleaned==1 && r.internal==null && canvas.stopped==1;
            r.shutdown();assert r.input.cancels==1;r.clearAll();assert r.input.completion==done;
            r=new RenderTest();r.internal=null;r.shutdown();assert r.painting.released==1 && r.painting.cleaned==0;
            r=new RenderTest();int[] ran={0};canvas=r.internal;
            r.performInContext(()->ran[0]++);r.internal=new CanvasInternal();canvas.drain();assert ran[0]==0;
            r.internal.current=false;r.performInContext(()->ran[0]++);r.internal.drain();assert ran[0]==0;
            r.internal.current=true;r.performInContext(()->ran[0]++);r.internal.drain();assert ran[0]==1;
        }
    }'''.replace("ACTUAL", actual)
    compile_run(tmp_path, {"RenderTest.java": java}, "RenderTest")


def test_surface_loss_cancels_input_before_releasing_painting_resources():
    source = (PAINT / "RenderView.java").read_text()
    destroyed = method(source, "public boolean onSurfaceTextureDestroyed(")
    assert destroyed.index("input.cancel()") < destroyed.index("painting.onPause(")
    assert "internal == canvas" in destroyed
    assert "shuttingDown || surface == null" in source
    assert "shuttingDown || internal == null" in source
