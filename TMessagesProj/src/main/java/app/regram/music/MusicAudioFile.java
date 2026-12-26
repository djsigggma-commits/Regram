package app.regram.music;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/** Strip video from YouTube's combined MP4 fallback without transcoding or an ffmpeg process. */
final class MusicAudioFile {
    private MusicAudioFile() {}

    static File audioOnly(File source, AtomicInteger progress) throws IOException {
        if (!source.getName().endsWith(".mp4")) return source;
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        File temporary = new File(source.getAbsolutePath() + ".m4a.part");
        boolean started = false;
        try {
            extractor.setDataSource(source.getAbsolutePath());
            int audio = -1; boolean video = false;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/") && audio < 0) audio = i;
                if (mime != null && mime.startsWith("video/")) video = true;
            }
            if (!video) return source;
            if (audio < 0) throw new IOException("No audio track");
            MediaFormat format = extractor.getTrackFormat(audio);
            int size = format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE) ? format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE) : 1024 * 1024;
            if (size > 4 * 1024 * 1024) throw new IOException("Audio packet too large");
            ByteBuffer buffer = ByteBuffer.allocate(Math.max(65536, size));
            extractor.selectTrack(audio);
            muxer = new MediaMuxer(temporary.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int output = muxer.addTrack(format); muxer.start(); started = true;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (true) {
                if (progress.get() < 0) throw new InterruptedIOException("Music session closed");
                buffer.clear(); int count = extractor.readSampleData(buffer, 0);
                if (count < 0) break;
                if ((extractor.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_ENCRYPTED) != 0) throw new IOException("Encrypted audio is not supported");
                info.set(0, count, extractor.getSampleTime(), extractor.getSampleFlags());
                muxer.writeSampleData(output, buffer, info); extractor.advance();
            }
            muxer.stop(); started = false; muxer.release(); muxer = null;
            File target = new File(source.getAbsolutePath() + ".m4a");
            if (temporary.length() == 0 || !temporary.renameTo(target)) throw new IOException("Cannot commit audio file");
            source.delete(); return target;
        } finally {
            extractor.release();
            if (muxer != null) {
                if (started) try { muxer.stop(); } catch (RuntimeException ignored) {}
                muxer.release();
            }
            temporary.delete();
        }
    }
}
