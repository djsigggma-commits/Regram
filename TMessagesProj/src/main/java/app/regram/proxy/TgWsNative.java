package app.regram.proxy;

/** JNI entry points kept by the project's native-method R8 rule. */
final class TgWsNative {
    static {
        System.loadLibrary("tgwsproxy");
    }

    private TgWsNative() {}

    static native int start(int port, String rawSecret, String policy);
    static native void stop();
    static native void resetCooldowns();
    static native String status();
}
