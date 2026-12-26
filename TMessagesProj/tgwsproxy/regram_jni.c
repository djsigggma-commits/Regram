//go:build android || regram_jni

// re:gram bridge to TgWsProxy Android 1.11.10. GPL-3.0.
#include <jni.h>
#include "_cgo_export.h"

JNIEXPORT jint JNICALL Java_app_regram_proxy_TgWsNative_start(
        JNIEnv *env, jclass type, jint port, jstring rawSecret, jstring policy) {
    if (!rawSecret || !policy) return -4;
    const char *secret = (*env)->GetStringUTFChars(env, rawSecret, NULL);
    if (!secret) return -4;
    const char *config = (*env)->GetStringUTFChars(env, policy, NULL);
    int result = -4;
    if (config) {
        result = StartMtProtoProxy("127.0.0.1", port, (char *) secret, (char *) config, 0);
        (*env)->ReleaseStringUTFChars(env, policy, config);
    }
    (*env)->ReleaseStringUTFChars(env, rawSecret, secret);
    return result;
}

JNIEXPORT void JNICALL Java_app_regram_proxy_TgWsNative_stop(JNIEnv *env, jclass type) {
    StopMtProtoProxy();
}

JNIEXPORT void JNICALL Java_app_regram_proxy_TgWsNative_resetCooldowns(JNIEnv *env, jclass type) {
    ResetCFDomainCooldowns();
}

JNIEXPORT jstring JNICALL Java_app_regram_proxy_TgWsNative_status(JNIEnv *env, jclass type) {
    char *text = GetMtProtoProxyStatus();
    if (!text) return NULL;
    // Status keys and backend names are ASCII. Don't pass arbitrary UTF-8 errors to JNI.
    for (unsigned char *p = (unsigned char *) text; *p; ++p) {
        if (*p > 127) *p = '?';
    }
    jstring result = (*env)->NewStringUTF(env, text);
    FreeString(text);
    return result;
}
