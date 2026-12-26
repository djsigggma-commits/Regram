package app.regram.player;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.TeeAudioProcessor;
import java.nio.ByteBuffer;

/** Replaces, rather than chains a second copy after, the music player's visualizer tee. */
@UnstableApi
public final class MusicProcessor extends BaseAudioProcessor {
    private final TeeAudioProcessor.AudioBufferSink sink;
    private MusicDsp dsp;

    public MusicProcessor(TeeAudioProcessor.AudioBufferSink sink) { this.sink = sink; }

    @Override protected AudioFormat onConfigure(AudioFormat input) { return input; }

    @Override protected void onFlush(StreamMetadata metadata) {
        AudioFormat f = inputAudioFormat;
        dsp = f.encoding == C.ENCODING_PCM_16BIT && f.sampleRate >= 8000 && (f.channelCount == 1 || f.channelCount == 2)
                ? new MusicDsp(f.sampleRate, f.channelCount) : null;
        if (isActive()) sink.flush(f.sampleRate, f.channelCount, f.encoding);
    }

    @Override public void queueInput(ByteBuffer input) {
        if (!input.hasRemaining()) return;
        ByteBuffer output = replaceOutputBuffer(input.remaining());
        if (dsp == null) output.put(input);
        else {
            MusicSound.Meter meter = MusicSound.preview;
            int peaks = dsp.process(input, output, MusicSound.current, meter != null);
            if (meter != null) meter.publish(peaks);
        }
        output.flip();
        sink.handleBuffer(output.asReadOnlyBuffer().order(output.order()));
    }

    @Override protected void onQueueEndOfStream() {
        if (isActive()) sink.flush(inputAudioFormat.sampleRate, inputAudioFormat.channelCount, inputAudioFormat.encoding);
    }

    @Override protected void onReset() { dsp = null; }
}
