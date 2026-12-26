package org.webrtc.audio;

import android.media.AudioRecord;
import android.media.AudioTrack;

/** Optional host routing, without a dependency from the WebRTC module to the app. */
public final class AudioDeviceRoutingHooks {
    public interface Delegate {
        boolean bindMicrophone(AudioRecord record);
        void bindPlayback(AudioTrack track);
    }

    private static volatile Delegate delegate;

    private AudioDeviceRoutingHooks() {}

    public static void setDelegate(Delegate value) {
        delegate = value;
    }

    static boolean bindMicrophone(AudioRecord record) {
        Delegate current = delegate;
        return current == null || current.bindMicrophone(record);
    }

    static void bindPlayback(AudioTrack track) {
        Delegate current = delegate;
        if (current != null) current.bindPlayback(track);
    }
}
