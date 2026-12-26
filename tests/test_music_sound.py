"""Exercise the exact PCM implementation with deterministic, generated audio, not personal media."""
import hashlib
import json
import subprocess
import xml.etree.ElementTree as ET

from test_quick_actions import APP, JAVA, ROOT


def test_music_sound_sources_and_music_only_route():
    m = json.loads((ROOT / 'docs/changes/sound.json').read_text())
    files = {**m['added'], **{p['path']: p['sha256'] for p in m['modified']}}
    for change in json.loads((ROOT / 'docs/changes/external-listens.json').read_text())['modified']:
        assert files[change['path']] == change['before_sha256']
        files[change['path']] = change['sha256']
    for path, digest in files.items():
        assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
    en, ru = [{item.attrib['name'] for item in ET.parse(JAVA.parent / 'res' / lang / 'regram_sound.xml').getroot() if item.text}
              for lang in ('values', 'values-ru')]
    assert en == ru and {'RegramMusicSound', 'RegramSoundBand', 'RegramSoundMeter', 'RegramSoundNormalize'} <= en
    ctl = (JAVA / 'org/telegram/messenger/MediaController.java').read_text()
    assert ctl.count('audioPlayer.enableMusicProcessing()') == 1
    reporter = ctl[:ctl.index('reporter = new MusicListenReporter(')].rsplit('if (messageObject != null && messageObject.isMusic()', 1)[-1]
    assert '&& !app.regram.music.MusicOnline.isExternal(messageObject)' in reporter.split('{', 1)[0]
    assert 'if (messageObject.isMusic() && !messageObject.isVoice() && !messageObject.isRoundVideo()) {\n                    audioPlayer.enableMusicProcessing();' in ctl
    player = (JAVA / 'org/telegram/ui/Components/VideoPlayer.java').read_text()
    assert 'processMusic ? new app.regram.player.MusicProcessor(sink) : new TeeAudioProcessor(sink)' in player
    processor = (APP / 'player/MusicProcessor.java').read_text()
    assert 'f.encoding == C.ENCODING_PCM_16BIT' in processor and 'f.channelCount == 1 || f.channelCount == 2' in processor
    assert 'if (dsp == null) output.put(input)' in processor and 'sink.handleBuffer(output.asReadOnlyBuffer()' in processor
    assert 'getSharedPreferences' not in processor and 'AudioRecord' not in processor
    dialog = (APP / 'player/MusicSoundDialog.java').read_text()
    assert 'MusicSound.finish(form.token, true)' in dialog and 'MusicSound.finish(token, false)' in dialog
    assert 'MusicSoundDialog.show(' in (APP / 'player/PlayerSheet.java').read_text()
    assert 'MusicSoundDialog.show(' in (APP / 'settings/ShortcutsActivity.java').read_text()


def compile_run(tmp_path, body, extra=()):
    test = tmp_path / 'AudioTest.java'
    test.write_text('''package app.regram.player;
        import java.nio.*;
        import java.util.*;
        import app.regram.player.MusicDsp.Curve;
        public class AudioTest {
        static ByteBuffer buf(int n){return ByteBuffer.allocateDirect(n).order(ByteOrder.nativeOrder());}
    ''' + body + '\n}')
    subprocess.run(['javac', '-d', tmp_path, APP / 'player/MusicDsp.java', test, *extra], check=True)
    return subprocess.check_output(['java', '-ea', '-cp', tmp_path, 'app.regram.player.AudioTest'], text=True)


def test_music_tones_normalization_meter_and_bypass(tmp_path):
    print(compile_run(tmp_path, '''
        static double sine(int hz, int amplitude, Curve curve, int seconds, int rate) {
            MusicDsp dsp = new MusicDsp(rate, 2);
            ByteBuffer in = buf(4 * 513), out = buf(4 * 513);
            int frames = rate * seconds;
            double sum = 0;
            for(int s=0; s<frames; s+=513) {
                int size = Math.min(513, frames-s);
                in.clear();out.clear();
                for(int i=0;i<size;i++){
                    int v=(int)Math.round(amplitude*Math.sin(2*Math.PI*hz*(i+s)/rate));
                    in.putShort((short)v).putShort((short)0);
                }
                in.flip();int peaks=dsp.process(in,out,curve,true);out.flip();
                assert in.remaining()==0 && out.remaining()==size*4;
                int max=0;
                for(int i=0; i<size; i++){
                    int v=out.getShort();max=Math.max(max,Math.abs(v));
                    assert out.getShort()==0 : "stereo leakage";
                    if(i+s>=frames-rate/2)sum+=(double)v*v;
                }
                assert peaks>>>16==max && (peaks & 65535)==0;
            }
            return Math.sqrt(sum/(rate/2));
        }
        public static void main(String[] args){
            for(int i=0;i<5;i++){
                int hz=MusicDsp.frequency(i);
                double dry=sine(hz,4000,Curve.FLAT,1,48000);
                for(int gain:new int[]{-6,6}){
                    int[] bands=new int[5];bands[i]=gain;
                    double wet=sine(hz,4000,new Curve(bands,false),1,48000);
                    double measured=20*Math.log10(wet/dry);
                    System.out.printf(Locale.ROOT,"%d Hz %+.3f dB%n",hz,measured);
                    assert Math.abs(measured-gain)<0.02;
                }
            }
            Curve normalize=new Curve(new int[5],true);
            double loud=sine(1000,24000,normalize,3,48000);
            double quiet=sine(1000,2000,normalize,8,48000);
            System.out.printf(Locale.ROOT,"Left channel RMS: loud %.1f, quiet %.1f%n",loud,quiet);
            assert loud>5600 && loud<6000 && quiet>2750 && quiet<2900;
            assert sine(1000,0,normalize,2,48000)==0;
            assert sine(1000,10,normalize,3,48000)<8;
            assert sine(1000,4000,new Curve(new int[]{0,0,0,0,6},false),1,16000)<2830;
            Random random=new Random(13);
            byte[] data=new byte[4096];random.nextBytes(data);
            for(int channels:new int[]{1,2}){
                MusicDsp dsp=new MusicDsp(44100,channels);
                ByteBuffer in=buf(data.length+4),out=buf(data.length);
                for(boolean show:new boolean[]{false,true}){
                    in.clear();in.position(4);in.put(data);in.flip();in.position(4);out.clear();
                    dsp.process(in,out,Curve.FLAT,show);out.flip();
                    assert !in.hasRemaining() && out.equals(ByteBuffer.wrap(data));
                }
                in.clear();in.putShort(Short.MIN_VALUE).putShort((short)9);in.flip();out.clear();
                int peaks=dsp.process(in,out,Curve.FLAT,true);
                assert peaks>>>16==32768 && (peaks&65535)==(channels==1?32768:9);
                Curve full=new Curve(new int[]{6,6,6,6,6},true);
                for(int block=0;block<40;block++){
                    in.clear();out.clear();in.put(data).flip();
                    dsp.process(in,out,block<30?full:Curve.FLAT,true);out.flip();
                    if(block==39)assert out.equals(ByteBuffer.wrap(data));
                }
            }
            ByteBuffer in=buf(96000),out=buf(96000);
            for(int i=0;i<48000;i++)in.putShort((short)(32000*Math.sin(i*Math.PI/24)));
            in.flip();new MusicDsp(48000,1).process(in,out,new Curve(new int[]{0,0,6,0,0},false),false);out.flip();
            assert out.getShort(2*12012)>32000 && out.getShort(2*12036)<-32000 : "overload wrapped around";
        }
    '''))


def test_music_settings_live_apply_cancel_and_peak_coalescing(tmp_path):
    source = (APP / 'player/MusicSound.java').read_text()
    prefs = tmp_path / 'MusicSound.java'
    prefs.write_text('''package app.regram.player;
        import java.util.concurrent.atomic.AtomicInteger;
        class SharedPreferences {
            int saved=-1,writes;
            int getInt(String key,int fallback){return saved<0?fallback:saved;}
            SharedPreferences edit(){return this;}
            SharedPreferences putInt(String key,int code){saved=code;return this;}
            void apply(){writes++;}
        }
        class Context {
            static final int MODE_PRIVATE=0;
            SharedPreferences prefs=new SharedPreferences();
            SharedPreferences getSharedPreferences(String k,int mode){return prefs;}
        }
        class ApplicationLoader {static Context applicationContext=new Context();}
    ''' + source[source.index('public final class MusicSound'):])
    compile_run(tmp_path, '''
        public static void main(String[] args){
            for(int db=-6;db<=6;db++){
                int[] gains={db,-db,0,db,db};Curve c=new Curve(gains,true);
                assert Curve.decode(c.encode()).normalize && Arrays.equals(Curve.decode(c.encode()).draft(),gains);
                gains[0]=99;c.draft()[0]=99;assert c.draft()[0]==db;
            }
            assert Curve.decode(-1)==Curve.FLAT && Curve.decode(0x6666f)==Curve.FLAT;
            var prefs=ApplicationLoader.applicationContext.prefs;
            Curve bass=new Curve(new int[]{5,2,0,-1,0},true);
            var first=MusicSound.begin();MusicSound.change(first,bass);
            assert MusicSound.current==bass && prefs.writes==0;
            MusicSound.finish(first,false);assert MusicSound.current.flat && !MusicSound.current.normalize;
            var second=MusicSound.begin();MusicSound.change(second,bass);MusicSound.finish(second,true);
            MusicSound.finish(second,false);assert prefs.writes==1 && prefs.saved==bass.encode();
            var old=MusicSound.begin();var active=MusicSound.begin();MusicSound.change(active,Curve.FLAT);
            MusicSound.change(old,bass);MusicSound.finish(old,true);assert MusicSound.current.flat;
            active.publish(0x80000007);active.publish(0x00017fff);assert active.read()==0x80007fff && active.read()==0;
            MusicSound.finish(active,false);assert MusicSound.current==bass && MusicSound.preview==null && prefs.writes==1;
        }
    ''', [prefs])
