/* JNI bridge between com.mozkhan.shop.voice.TinyAsr and Telegram's TinyASR engine (https://github.com/dkaraush/tinyasr,
 * GPL-3.0-or-later). Text crosses as UTF-8 byte arrays: JNI strings are "modified UTF-8" and are not safe for that. */
#include <jni.h>
#include <string.h>
#include <stdlib.h>
#include "tinyasr.h"

#define FN(name) JNIEXPORT JNICALL Java_com_mozkhan_shop_voice_TinyAsr_##name

static void fail(JNIEnv *env, const char *msg) {
    (*env)->ThrowNew(env, (*env)->FindClass(env, "java/lang/IllegalStateException"), msg);
}

static jbyteArray bytes(JNIEnv *env, const char *s) {
    jsize n = s ? (jsize)strlen(s) : 0;
    jbyteArray a = (*env)->NewByteArray(env, n);
    if (a && n) (*env)->SetByteArrayRegion(env, a, 0, n, (const jbyte *)s);
    return a;
}

jlong FN(load)(JNIEnv *env, jobject self, jstring asr, jstring vad, jint threads) {
    char err[512] = {0};
    const char *a = (*env)->GetStringUTFChars(env, asr, NULL);
    const char *v = (*env)->GetStringUTFChars(env, vad, NULL);
    tinyasr_models *m = tinyasr_load_file(a, v, err, sizeof err);
    (*env)->ReleaseStringUTFChars(env, asr, a);
    (*env)->ReleaseStringUTFChars(env, vad, v);
    if (!m) { fail(env, err[0] ? err : "model load failed"); return 0; }
    tinyasr_set_threads(m, (uint32_t)threads);
    return (jlong)(intptr_t)m;
}

void FN(free)(JNIEnv *env, jobject self, jlong m) { tinyasr_free((tinyasr_models *)(intptr_t)m); }

/* context: words the shop uses (UTF-8, may be empty); they bias the recognition towards them */
jlong FN(sessionNew)(JNIEnv *env, jobject self, jlong m, jbyteArray context) {
    char err[512] = {0};
    tinyasr_session *s = tinyasr_session_new((tinyasr_models *)(intptr_t)m, "fa", NULL, 0, 0, err, sizeof err);
    if (!s) { fail(env, err[0] ? err : "session failed"); return 0; }
    jsize n = (*env)->GetArrayLength(env, context);
    if (n > 0) {
        char *c = (char *)malloc((size_t)n + 1);
        if (c) {
            (*env)->GetByteArrayRegion(env, context, 0, n, (jbyte *)c);
            c[n] = 0;
            tinyasr_session_set_context(s, NULL, c, NULL, 0);
            free(c);
        }
    }
    return (jlong)(intptr_t)s;
}

jbyteArray FN(push)(JNIEnv *env, jobject self, jlong s, jfloatArray pcm, jint n) {
    float *p = (*env)->GetFloatArrayElements(env, pcm, NULL);
    const char *json = tinyasr_session_push((tinyasr_session *)(intptr_t)s, p, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, pcm, p, JNI_ABORT);
    return bytes(env, json);
}

jbyteArray FN(finish)(JNIEnv *env, jobject self, jlong s) {
    return bytes(env, tinyasr_session_finish((tinyasr_session *)(intptr_t)s));
}

void FN(sessionFree)(JNIEnv *env, jobject self, jlong s) { tinyasr_session_free((tinyasr_session *)(intptr_t)s); }
